package com.nearsentry.sentry

/**
 * Owner of the 0.1.0.12-0.1.0.47 feature layer (alarm stages, effect plans, incident log and map data,
 * journal, tamper findings, analytics, find-device, phone lock, diagnostics). Confined to the coordinator's thread.
 *
 * Contract with enforcement (ADR-0018): nothing in here can delay, suppress or clear an alarm. The hub observes
 * transitions, adds the pre-alarm stage, chooses effect channels under fail-secure rules, and records evidence.
 */
class FeatureHub(
    private val store: SentryStore,
    private val clock: MonotonicClock,
    scheduler: TaskScheduler,
    private val alarm: AlarmEffects,
    private val location: LocationSource,
    private val phoneLocker: PhoneLocker,
    private val epochSeconds: () -> Long,
) {
    var features: FeatureSettings = FeatureSettings.fromJson(store.blob(FeatureSettings.KEY))
        private set
    val incidents = IncidentLog(store)
    val journal = SecurityJournal(store)
    val reliability = ReliabilityStats(store)
    val power = PowerStats(store)
    val transport = TransportAuth(store)
    var tamper: List<TamperFinding> = emptyList()
        private set
    var lastPlan: EffectPlan? = null
        private set
    var locating = false
        private set

    private val elevateTimer = DeadlineTimer(clock, scheduler)
    private val locateTimer = DeadlineTimer(clock, scheduler)
    private var graceStartedMs = 0L
    private var previousFailing: List<String> = emptyList()
    private var lastWallMs = 0L
    private var lastMonoMs = 0L
    private var lastAuthorizedRevision = store.settings().configRevision
    private var lastObservedRevision = lastAuthorizedRevision

    // ---------------------------------------------------------- language (0.1.0.43)

    var language: String = store.blob(LANGUAGE_KEY)?.takeIf { it in LANGUAGES } ?: "system"
        private set

    /** The UI language is presentation only; it never touches protection. Unknown codes are rejected. */
    fun setLanguage(code: String): Boolean {
        if (code !in LANGUAGES) return false
        language = code
        store.saveBlob(LANGUAGE_KEY, code)
        return true
    }

    // ------------------------------------------------------------ journal

    fun note(type: String, detail: String) = journal.append(type, detail, epochSeconds())

    // ---------------------------------------------------------- features

    fun previewFeatures(values: Map<String, Any?>): FeatureSettings = features.with(values)

    fun featuresWouldWeaken(values: Map<String, Any?>): Boolean = features.weakens(previewFeatures(values))

    fun touchesPhoneLock(values: Map<String, Any?>): Boolean = features.touchesPhoneLock(previewFeatures(values))

    fun updateFeatures(values: Map<String, Any?>) {
        val next = previewFeatures(values)
        // Phone lock is only ever switched on when the platform grant exists; never promise a lock we cannot do.
        require(!(next.phoneLockOnTheft && phoneLocker.capability() != LockCapability.AVAILABLE)) { "phone_lock_not_available" }
        val changed = features.toMap().filter { (k, v) -> next.toMap()[k] != v }.keys
        features = next
        store.saveBlob(FeatureSettings.KEY, next.toJson())
        if (changed.isNotEmpty()) note("features", "changed:" + changed.sorted().joinToString(","))
    }

    // ------------------------------------------------------------ stages

    /** Called when the coordinator enters GRACE. [onElevate] runs at half of the original grace. */
    fun onGraceEntered(graceDeadlineMs: Long, trigger: String, graceMs: Long, revision: Long, onElevate: () -> Unit) {
        graceStartedMs = clock.elapsedMs()
        val fix = if (features.recordLocation) location.lastFix() else null
        incidents.begin(trigger, epochSeconds(), graceMs, revision, fix)
        note("grace", trigger)
        val at = if (features.elevatedStage) AlarmLifecycle.elevateAtMs(graceStartedMs, graceDeadlineMs) else null
        if (at != null) {
            elevateTimer.start(at) {
                if (incidents.advance(AlarmStage.ELEVATED)) {
                    note("stage", "elevated")
                    onElevate()
                }
            }
        }
    }

    fun currentStage(state: NativeProtectionState, deadlineMs: Long?): AlarmStage =
        if (state == NativeProtectionState.GRACE && deadlineMs != null) {
            incidents.current()?.stage?.takeIf { it != AlarmStage.NONE }
                ?: AlarmLifecycle.stageAt(state, clock.elapsedMs(), graceStartedMs, deadlineMs)
        } else {
            AlarmLifecycle.stageAt(state, clock.elapsedMs(), graceStartedMs, deadlineMs ?: 0L)
        }

    fun plan(settings: SentrySettings, stage: AlarmStage, watchConfirmed: Boolean, plainSeparation: Boolean): EffectPlan {
        val p = EffectPlanner.plan(settings, features, watchConfirmed, stage, plainSeparation)
        lastPlan = p
        return p
    }

    /** Alarm entered: advance to FULL, start extra channels, lock the phone when the owner enabled and granted it. */
    fun onAlarmEntered(plan: EffectPlan, reason: String) {
        elevateTimer.cancel()
        if (incidents.current() == null) {
            incidents.begin(reason, epochSeconds(), 0, store.settings().configRevision,
                if (features.recordLocation) location.lastFix() else null)
        }
        incidents.advance(AlarmStage.FULL)
        note("alarm", reason)
        if (plan.phoneFlash) alarm.flash(true)
        if (features.phoneLockOnTheft && phoneLocker.capability() == LockCapability.AVAILABLE) {
            val locked = phoneLocker.lockNow()
            note("phone_lock", if (locked) "requested" else "refused")
        }
    }

    fun onAlarmEnded() {
        alarm.flash(false)
    }

    fun onIncidentEnded(outcome: String) {
        elevateTimer.cancel()
        incidents.close(outcome, epochSeconds())
        note("incident_end", outcome)
    }

    fun onTransition(previous: NativeProtectionState, current: NativeProtectionState) {
        if (previous == current) return
        reliability.onTransition(current, clock.elapsedMs())
        if (current == NativeProtectionState.DEGRADED || current == NativeProtectionState.CHALLENGE ||
            current == NativeProtectionState.FLIGHT || current == NativeProtectionState.DISARMED ||
            current == NativeProtectionState.PROTECTED
        ) {
            note("state", current.name.lowercase())
        }
        val inIncident = current == NativeProtectionState.GRACE || current == NativeProtectionState.ALARM
        if (!inIncident && incidents.current() != null) {
            onAlarmEnded()
            onIncidentEnded(
                when (current) {
                    NativeProtectionState.PROTECTED -> if (previous == NativeProtectionState.ALARM) "alarm_cleared" else "recovered"
                    NativeProtectionState.DISARMED -> "dismissed"
                    else -> "ended_" + current.name.lowercase()
                },
            )
        }
    }

    // ------------------------------------------------------- find devices

    /** 0.1.0.33. Returns false when refused (feature off). Bounded; never interferes with a running alarm. */
    fun findPhone(start: Boolean, state: NativeProtectionState): Boolean {
        if (!start) { stopLocating(); return true }
        if (!features.findPhone) { note("find_phone", "refused_disabled"); return false }
        if (state == NativeProtectionState.ALARM) return false
        locating = true
        alarm.locate(true)
        locateTimer.start(clock.elapsedMs() + LOCATE_MAX_MS) { stopLocating() }
        note("find_phone", "started")
        return true
    }

    fun stopLocating() {
        if (!locating) return
        locating = false
        locateTimer.cancel()
        alarm.locate(false)
        note("find_phone", "stopped")
    }

    // ----------------------------------------------------------- tamper

    fun authorizedConfigChange(revision: Long) {
        lastAuthorizedRevision = revision
        lastObservedRevision = revision
    }

    fun observeTamper(armedIntended: Boolean, failingRequired: List<String>, uncleanStop: Boolean) {
        val wall = epochSeconds() * 1000L
        val mono = clock.elapsedMs()
        val skew = if (lastWallMs == 0L) 0L else (wall - lastWallMs) - (mono - lastMonoMs)
        lastWallMs = wall
        lastMonoMs = mono
        val found = TamperObserver.evaluate(
            TamperInputs(
                armedIntended, failingRequired, previousFailing, skew,
                store.settings().configRevision, lastAuthorizedRevision, journal.verify().ok, uncleanStop,
            ),
        )
        previousFailing = failingRequired
        // Journal only NEW findings, so a persistent condition does not flood the bounded journal.
        val known = tamper.map { it.id }.toSet()
        found.filter { it.id !in known }.forEach { note("tamper", it.id + ":" + it.severity) }
        tamper = found
    }

    // ------------------------------------------------------ diagnostics

    fun diagnostics(input: DiagnosticInputs): List<Map<String, Any?>> =
        SelfDiagnostics.run(input.copy(journalIntact = journal.verify().ok, tamper = tamper)).map { it.toMap() }

    fun snapshot(nowMs: Long, state: NativeProtectionState, deadlineMs: Long?): Map<String, Any?> = mapOf(
        "features" to features.toMap(),
        "stage" to currentStage(state, deadlineMs).name.lowercase(),
        "effectPlan" to lastPlan?.toMap(),
        "incident" to incidents.current()?.toMap(),
        "locatingPhone" to locating,
        "phoneLock" to phoneLocker.capability().name.lowercase(),
        "tamper" to tamper.map { it.toMap() },
        "journalIntact" to journal.verify().ok,
        "transport" to transport.status(),
        "language" to language,
    )

    companion object {
        const val LOCATE_MAX_MS = 60_000L
        const val LANGUAGE_KEY = "language"
        val LANGUAGES = setOf("system", "en", "he", "ru", "es", "fr", "de")
    }
}
