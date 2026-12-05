package com.nearsentry.sentry

/**
 * Advisory policy layer (0.1.0.2 - 0.1.0.9): signal evidence, link evidence, loss assessment, risk,
 * adaptive calibration and profiles. It is owned by the coordinator, confined to its thread, and it
 * has exactly one effect on enforcement: it chooses the grace for a separation at the moment the
 * link is lost ([onLoss]). Everything else is observability.
 */
class ProtectionIntelligence(
    private val store: SentryStore,
    private val epochSeconds: () -> Long,
    private val motionSource: MotionSource = NoMotionSource,
) {
    val signal = SignalProcessor()
    val link = LinkEvidence()
    val motion = MotionClassifier()
    private var calibrator = AdaptiveCalibrator(Calibration.fromJson(store.blob(KEY_CALIBRATION)))
    var book: ProfileBook = ProfileBook.fromJson(store.blob(KEY_PROFILES))
        private set

    // 0.1.0.10 automatic profile rules
    var rules: RuleBook = RuleBook.fromJson(store.blob(KEY_RULES))
        private set
    val evaluator = RuleEvaluator()
    var manualOverrideUntilMs = 0L

    // 0.1.0.11 advisory early warning
    val earlyWarning = EarlyWarningPolicy()
    var activeWarning: EarlyWarning? = null

    fun motionCapability() = motionSource.capability()

    /** Re-reads the durable feature documents after a backup restore (never during an incident). */
    fun reloadDocuments() {
        calibrator = AdaptiveCalibrator(Calibration.fromJson(store.blob(KEY_CALIBRATION)))
        book = ProfileBook.fromJson(store.blob(KEY_PROFILES))
        rules = RuleBook.fromJson(store.blob(KEY_RULES))
        evaluator.reset()
    }

    fun commitRules(next: RuleBook) {
        rules = next
        store.saveBlob(KEY_RULES, next.toJson())
        evaluator.reset()
    }

    /** Profile chosen while an incident was running; applied once the incident ends. */
    var pendingProfileId: String? = null
        private set
    private var pendingActive = false

    var lastAssessment: LossAssessment = LossAssessment.NONE
        private set
    var lastRisk: RiskResult = RiskResult.NONE
        private set
    var lastGrace: GraceDecision? = null
        private set
    private var lossStartMs: Long? = null

    // ----------------------------------------------------------- configuration

    fun effective(): EffectiveConfig = EffectiveConfig.resolve(store.settings(), book.active())

    private fun params(): GraceParams {
        val cfg = effective()
        val base = cfg.graceSeconds * 1000L
        val learned = if (cfg.adaptiveSensitivity) {
            calibrator.learnedExtensionMs(base, cfg.extensionMaxMs.toLong())
        } else {
            null
        }
        return GraceParams(
            baseGraceMs = base,
            sensitivity = cfg.sensitivity,
            falseAlarmReduction = cfg.falseAlarmReduction,
            extensionMaxMs = cfg.extensionMaxMs.toLong(),
            learnedExtensionMs = learned,
        )
    }

    fun baseGraceMs(): Long = effective().graceSeconds * 1000L

    // -------------------------------------------------------------- evidence

    fun startMotion() {
        motionSource.start { motion.add(it) }
    }

    fun stopMotion() {
        motionSource.stop()
        motion.clear()
    }

    fun onObservation(observation: AnchorObservation, nowMs: Long) {
        observation.rssi?.let {
            signal.add(SignalSample(observation.monotonicTimestampMs, it, observation.source))
        }
        when (observation.status) {
            AnchorStatus.PRESENT -> link.onPresence(true, nowMs)
            AnchorStatus.ABSENT -> link.onPresence(false, nowMs)
            AnchorStatus.UNKNOWN -> Unit
        }
    }

    /** Computes and remembers the grace for a separation that starts now. */
    fun onLoss(nowMs: Long): GraceDecision {
        val assessment = LossClassifier.assess(link, signal.state(nowMs), nowMs)
        val risk = RiskScorer.score(
            RiskInputs(
                lossClass = assessment.lossClass,
                transientSuspected = assessment.transientSuspected,
                phoneMotion = motion.phoneState(nowMs),
                signalTrend = assessment.signalTrend,
                profileId = effective().profileId,
            ),
        )
        val decision = GracePolicy.decide(params(), assessment, risk)
        lastAssessment = assessment
        lastRisk = risk
        lastGrace = decision
        lossStartMs = nowMs
        return decision
    }

    /** The link returned while the grace was running: a benign loss the calibrator may learn from. */
    fun onRecoveredDuringGrace(nowMs: Long) {
        val start = lossStartMs ?: return
        lossStartMs = null
        if (effective().adaptiveSensitivity &&
            calibrator.observeLoss(nowMs - start, endedInAlarm = false, wallEpochSeconds = epochSeconds())
        ) {
            store.saveBlob(KEY_CALIBRATION, calibrator.calibration.toJson())
        }
    }

    /** A separation ended in an alarm: never learned from. */
    fun onAlarm() {
        lossStartMs = null
    }

    fun resetCalibration() {
        calibrator.reset()
        store.saveBlob(KEY_CALIBRATION, calibrator.calibration.toJson())
    }

    // --------------------------------------------------------------- profiles

    /** Persists and applies [next] as the active book. */
    fun commitBook(next: ProfileBook) {
        book = next
        store.saveBlob(KEY_PROFILES, next.toJson())
    }

    fun defer(profileId: String?) {
        pendingProfileId = profileId
        pendingActive = true
    }

    /** Applies a deferred selection. Returns true when the active profile changed. */
    fun applyPending(): Boolean {
        if (!pendingActive) return false
        val id = pendingProfileId
        pendingActive = false
        pendingProfileId = null
        if (id != null && book.find(id) == null) return false
        if (id == book.activeId) return false
        commitBook(book.select(id))
        return true
    }

    fun hasPending(): Boolean = pendingActive

    // ------------------------------------------------------------ observability

    fun snapshot(nowMs: Long): Map<String, Any?> = mapOf(
        "signal" to signal.state(nowMs).toMap(),
        "motion" to MotionEvidence(
            phone = motion.phoneState(nowMs),
            watch = MotionState.UNKNOWN,
            capability = motionSource.capability(),
            ageMs = motion.lastSampleAgeMs(nowMs),
        ).toMap(),
        "assessment" to lastAssessment.toMap(),
        "risk" to lastRisk.toMap(),
        "graceDecision" to lastGrace?.toMap(),
        "effectiveConfig" to effective().toMap(),
        "profiles" to book.all().map { it.toMap() },
        "activeProfileId" to book.activeId,
        "pendingProfileId" to if (pendingActive) (pendingProfileId ?: "none") else null,
        "calibrationSamples" to calibrator.calibration.benignLossMs.size,
        "autoProfiles" to mapOf(
            "enabled" to rules.enabled,
            "fallbackProfileId" to rules.fallbackProfileId,
            "overrideRemainingMs" to (manualOverrideUntilMs - nowMs).coerceAtLeast(0),
            "rules" to rules.rules.map { it.toMap() },
        ),
        "earlyWarning" to activeWarning?.takeIf { it.remainingMs(nowMs) > 0 }?.let {
            mapOf("reason" to it.reason, "remainingMs" to it.remainingMs(nowMs))
        },
    )

    companion object {
        const val KEY_CALIBRATION = "calibration"
        const val KEY_PROFILES = "profiles"
        const val KEY_RULES = "rules"
    }
}
