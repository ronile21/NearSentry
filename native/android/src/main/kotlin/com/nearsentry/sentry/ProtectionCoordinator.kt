package com.nearsentry.sentry

import java.time.Instant

/**
 * Owns every protection decision of the Android runtime.
 *
 * It composes the deterministic [NativeProtectionEngine] with durable intent,
 * timers, alarm effects, watch messaging and health supervision. All platform
 * access goes through the ports in `Ports.kt`; this class is confined to one
 * thread (see the threading contract there).
 *
 * Invariants:
 *  - PROTECTED is only ever entered from a fresh, positive anchor observation.
 *  - Any loss of monitoring health while armed is surfaced as DEGRADED with a
 *    user-visible notification; it is never presented as healthy.
 *  - Grace deadlines are in the monotonic domain and are enforced while a
 *    wake lock keeps the CPU running.
 */
class ProtectionCoordinator(
    private val store: SentryStore,
    private val prerequisites: PrerequisitePort,
    private val monitor: AnchorMonitor,
    private val watch: WatchLink,
    private val alarm: AlarmEffects,
    private val host: HostControl,
    private val notifier: HealthNotifier,
    private val clock: MonotonicClock,
    private val scheduler: TaskScheduler,
    wakeLock: WakeLockPort,
    private val ticker: HealthTicker,
    private val appVersion: String,
    private val wallClock: () -> String = { Instant.now().toString() },
    private val epochSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
    motion: MotionSource = NoMotionSource,
    private val location: LocationSource = NoLocationSource,
    private val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    phoneLocker: PhoneLocker = NoPhoneLocker,
    secretVault: SecretVault = NoSecretVault,
) {
    /** 0.1.0.12-0.1.0.47 feature layer (ADR-0018). */
    private val hub = FeatureHub(store, clock, scheduler, alarm, location, phoneLocker, epochSeconds, secretVault)
    private var uncleanStartPending = store.armedIntended() && store.flightStartedEpochSeconds() == 0L

    /**
     * Counts wake-lock holding time for the power report; behaviour is unchanged. Inside this initializer
     * `wakeLock` is the constructor parameter (the platform lock), everywhere else it is this counting wrapper.
     */
    private val wakeLock: WakeLockPort = CountingWakeLock(wakeLock, clock) { hub.power }
    private val engine = NativeProtectionEngine()
    private val intelligence = ProtectionIntelligence(store, epochSeconds, motion)
    private val graceTimer = DeadlineTimer(clock, scheduler)
    private val armingTimer = DeadlineTimer(clock, scheduler)
    private val challengeTimer = DeadlineTimer(clock, scheduler)
    private var challengeDeadlineMs: Long? = null
    private var alarmReturnNoted = false

    private var eventSink: ((Map<String, Any?>) -> Unit)? = null
    private var serviceHealthy = false
    private var runtimeGeneration = store.runtimeGeneration()
    private var lastAnchorStatus = "unknown"
    private var lastMessage = "Protection is off"
    private var degradedReason: String? = null
    private var lastObservationAtMs = 0L
    private var lastWatchAppStatus = "not_checked"
    private var lastWatchCommand = "none"
    private var lastWatchAck = "none"
    private var lastWatchTransportTrace = "none"
    private var watchListenAttempt = 0
    private var countdown: Cancellable? = null

    private var watchEpoch = store.nextWatchEpoch(epochSeconds().toInt())
    private var watchSeq = 0
    private var pendingWatch: PendingWatchCommand? = null
    private var pendingWatchTimer: Cancellable? = null
    private var watchSync = "idle"
    private val controlDeduplicator = WatchProtocol.ControlDeduplicator()
    private val pairing = LinkPairing(hub.transport, clock, scheduler, ::sendPairing, ::onPairingChanged)
    private val findWatchTracker = FindWatchTracker(clock, scheduler) { publishSnapshot() }
    private val rejectionNotedAtMs = mutableMapOf<String, Long>()

    private class PendingWatchCommand(
        val command: String,
        val reason: String,
        val requestOpen: Boolean,
        var firstSeq: Int,
        var lastSeq: Int,
        var attempts: Int,
    )

    init {
        watch.setInboundListener { payload ->
            scheduler.postDelayed(0) { handleWatchInbound(payload) }
        }
        watch.setTraceListener { value ->
            scheduler.postDelayed(0) {
                lastWatchTransportTrace = value
                publishSnapshot()
            }
        }
        engine.setGraceMs(intelligence.baseGraceMs())
        engine.autoClearAlarm = store.settings().alarmClearPolicy == AlarmClearPolicy.AUTO_CLEAR
        engine.restoreAsDegradedIfArmed(store.armedIntended())
        if (store.armedIntended() && store.flightStartedEpochSeconds() > 0L) {
            // The owner declared flight mode before the process died: it stays declared and visible.
            engine.restoreAsFlight()
            lastMessage = FLIGHT_MESSAGE
        } else if (store.armedIntended()) {
            degradedReason = "process_restarted_revalidation_required"
            lastMessage = "Protection runtime requires revalidation after process restart"
        }
        hub.onLocatingEnded = {
            sendWatchCommand("RING_STOP", requestOpen = false, reason = "phone_quiet", allowInSimulation = true)
        }
        scheduleWatchListenerRegistration(0)
    }

    // ---------------------------------------------------------------- queries

    fun setEventSink(sink: ((Map<String, Any?>) -> Unit)?) {
        eventSink = sink
    }

    fun settings(): Map<String, Any?> {
        val value = store.settings()
        return mapOf(
            "onboardingComplete" to value.onboardingComplete,
            "graceSeconds" to value.graceSeconds,
            "soundEnabled" to value.soundEnabled,
            "vibrationEnabled" to value.vibrationEnabled,
            "telemetryRetention" to value.telemetryRetention,
            "simulationMode" to value.simulationMode,
            "alarmClearPolicy" to value.alarmClearPolicy,
            "sensitivity" to value.sensitivity.name.lowercase(),
            "falseAlarmReduction" to value.falseAlarmReduction,
            "extensionMaxMs" to value.extensionMaxMs,
            "adaptiveSensitivity" to value.adaptiveSensitivity,
            "alarmVolumePercent" to value.alarmVolumePercent,
            "configRevision" to value.configRevision,
        )
    }

    fun telemetry(): List<Map<String, Any?>> = store.telemetry()

    fun enrolledAnchorId(): String? = store.anchorId()

    fun activeProfile(): ProtectionProfile? = intelligence.book.active()

    fun profile(id: String?): ProtectionProfile? = intelligence.book.find(id)

    fun autoProfilesEnabled(): Boolean = intelligence.rules.enabled

    fun state(): NativeProtectionState = engine.state

    fun snapshot(): Map<String, Any?> {
        val remaining = engine.graceDeadlineMs?.let {
            (it - clock.elapsedMs()).coerceAtLeast(0)
        }
        return mapOf(
            "state" to engine.state.name.lowercase(),
            "serviceHealthy" to serviceHealthy,
            "anchorName" to store.anchorName(),
            "anchorStatus" to lastAnchorStatus,
            "simulationMode" to store.settings().simulationMode,
            "runtimeGeneration" to runtimeGeneration,
            "watchAppStatus" to lastWatchAppStatus,
            "watchLastCommand" to lastWatchCommand,
            "watchLastAck" to lastWatchAck,
            "watchTransportTrace" to lastWatchTransportTrace,
            "watchSync" to watchSync,
            "watchEpoch" to watchEpoch,
            "message" to lastMessage,
            "degradedReason" to degradedReason,
            "graceRemainingMs" to remaining,
            "challengeRemainingMs" to challengeDeadlineMs?.let {
                (it - clock.elapsedMs()).coerceAtLeast(0)
            },
            "flightStartedEpochSeconds" to
                store.flightStartedEpochSeconds().takeIf { it > 0L },
            "airplaneMode" to prerequisites.airplaneModeOn(),
            "alarmClearPolicy" to store.settings().alarmClearPolicy,
            "prerequisites" to prerequisites.snapshot(),
            "observationAgeMs" to observationAgeMs(),
            "locationPermission" to location.capability().name.lowercase(),
            "link" to hub.transport.status() + ("pairing" to pairing.status()),
            "findWatch" to findWatchTracker.status(),
        ) + intelligence.snapshot(clock.elapsedMs()) +
            hub.snapshot(clock.elapsedMs(), engine.state, engine.graceDeadlineMs)
    }

    private fun observationAgeMs(): Long? =
        lastObservationAtMs.takeIf { it > 0L }?.let { (clock.elapsedMs() - it).coerceAtLeast(0) }

    fun publishSnapshot() {
        eventSink?.invoke(mapOf("type" to "snapshot", "payload" to snapshot()))
        notifySurfaces()
    }

    /** 0.1.0.40/0.1.0.41: home-screen widget and Quick Settings tile follow the native state, never the UI. */
    private var surfaceListener: ((StatusPresentation) -> Unit)? = null
    private var lastSurface: StatusPresentation? = null

    fun setSurfaceListener(listener: ((StatusPresentation) -> Unit)?) {
        surfaceListener = listener
        lastSurface = null
        notifySurfaces()
    }

    private fun notifySurfaces() {
        val listener = surfaceListener ?: return
        val presentation = StatusPresentation.of(
            engine.state, hub.tamper.isNotEmpty() || !hub.journal.verify().ok,
        )
        if (presentation == lastSurface) return
        lastSurface = presentation
        listener(presentation)
    }

    fun availableAnchors(): List<Map<String, Any?>> {
        if (store.settings().simulationMode) {
            return listOf(
                mapOf(
                    "id" to "simulator",
                    "name" to "NearSentry Simulator",
                    "status" to "present",
                ),
            )
        }
        return monitor.availableAnchors().map {
            mapOf("id" to it.id, "name" to it.name, "status" to it.status)
        }
    }

    // --------------------------------------------------------------- settings

    /** Validates [values] and returns the settings that WOULD result; nothing is persisted. */
    fun previewSettings(values: Map<String, Any?>): SentrySettings {
        ConfigValidator.requireValid(values)
        val current = store.settings()
        val updated = SentrySettings(
            onboardingComplete =
                values["onboardingComplete"] as? Boolean ?: current.onboardingComplete,
            graceSeconds =
                (values["graceSeconds"] as? Number)?.toInt() ?: current.graceSeconds,
            soundEnabled = values["soundEnabled"] as? Boolean ?: current.soundEnabled,
            vibrationEnabled =
                values["vibrationEnabled"] as? Boolean ?: current.vibrationEnabled,
            telemetryRetention =
                (values["telemetryRetention"] as? Number)?.toInt()
                    ?: current.telemetryRetention,
            simulationMode =
                values["simulationMode"] as? Boolean ?: current.simulationMode,
            alarmClearPolicy = AlarmClearPolicy.normalize(
                values["alarmClearPolicy"] as? String ?: current.alarmClearPolicy,
            ),
            sensitivity = (values["sensitivity"] as? String)?.let { Sensitivity.parse(it) }
                ?: current.sensitivity,
            falseAlarmReduction =
                values["falseAlarmReduction"] as? Boolean ?: current.falseAlarmReduction,
            extensionMaxMs =
                (values["extensionMaxMs"] as? Number)?.toInt() ?: current.extensionMaxMs,
            adaptiveSensitivity =
                values["adaptiveSensitivity"] as? Boolean ?: current.adaptiveSensitivity,
            alarmVolumePercent =
                (values["alarmVolumePercent"] as? Number)?.toInt() ?: current.alarmVolumePercent,
            configRevision = current.configRevision + 1,
        )
        // Combination rules need the final values (for example HIGH + extension).
        if (updated.sensitivity == Sensitivity.HIGH && updated.falseAlarmReduction) {
            throw ConfigRejectedException(
                listOf(ConfigError("falseAlarmReduction", "conflict", "cannot be combined with high sensitivity")),
            )
        }
        return updated
    }

    /** True when applying [values] would make protection easier to defeat (needs authentication). */
    fun settingsWouldWeaken(values: Map<String, Any?>): Boolean =
        ConfigValidator.weakens(store.settings(), previewSettings(values))

    fun updateSettings(values: Map<String, Any?>) {
        val current = store.settings()
        val updated = previewSettings(values)
        store.saveSettings(updated)
        hub.authorizedConfigChange(updated.configRevision)
        hub.note("settings", "updated:rev" + updated.configRevision)
        engine.autoClearAlarm = updated.alarmClearPolicy == AlarmClearPolicy.AUTO_CLEAR
        // Never mutate the timing of a grace period that is already running (nor an alarm).
        applyEffectiveGrace()
        if (engine.state == NativeProtectionState.PROTECTED && !updated.simulationMode) {
            sendWatchCommand("ARMED", requestOpen = false, reason = "settings_updated")
        }
        if (current.simulationMode != updated.simulationMode && store.armedIntended()) {
            degrade("monitor_mode_changed_rearm_required", "settings")
        }
        publishSnapshot()
    }

    private fun applyEffectiveGrace() {
        if (engine.state != NativeProtectionState.GRACE && engine.state != NativeProtectionState.ALARM) {
            engine.setGraceMs(intelligence.baseGraceMs())
        }
    }

    // ------------------------------------------------- feature layer (ADR-0018)

    fun features(): Map<String, Any?> = hub.features.toMap()

    fun featuresWouldWeaken(values: Map<String, Any?>): Boolean = hub.featuresWouldWeaken(values)

    fun featuresTouchPhoneLock(values: Map<String, Any?>): Boolean = hub.touchesPhoneLock(values)

    fun updateFeatures(values: Map<String, Any?>) {
        val before = hub.features
        hub.updateFeatures(values)
        // The watch learns its own switches from the next state command; send it now.
        val now = hub.features
        val watchSwitchChanged = before.bidirectional != now.bidirectional ||
            before.watchAlert != now.watchAlert || before.watchSound != now.watchSound
        if (watchSwitchChanged && engine.state == NativeProtectionState.PROTECTED &&
            !store.settings().simulationMode
        ) {
            sendWatchCommand("ARMED", requestOpen = false, reason = "features_updated")
        }
        publishSnapshot()
    }

    private fun onElevated() {
        if (engine.state != NativeProtectionState.GRACE) return
        val plan = hub.plan(store.settings(), AlarmStage.ELEVATED, watchSync == "confirmed", true)
        alarm.elevate(EffectPlanner.apply(store.settings(), plan))
        if (plan.watchAlert) sendWatchCommand("WARN", requestOpen = false, reason = "elevated")
        publishSnapshot()
    }

    /** 0.1.0.13: short demonstration of the planned effects; refused unless protection is off. */
    fun previewEffects() {
        check(engine.state == NativeProtectionState.DISARMED) { "Effects can only be previewed while protection is off" }
        val plan = hub.plan(store.settings(), AlarmStage.FULL, watchSync == "confirmed", true)
        alarm.preview(EffectPlanner.apply(store.settings(), plan), plan.phoneFlash)
    }

    /** 0.1.0.33 (watch asks) / owner stop. */
    fun findPhone(start: Boolean): Boolean {
        val ok = hub.findPhone(start, engine.state)
        publishSnapshot()
        return ok
    }

    /** 0.1.0.34: ask the watch to vibrate and show a bounded "find me" notice. */
    fun findWatch() {
        check(!store.anchorId().isNullOrBlank()) { "Choose a trusted watch first" }
        check(!store.settings().simulationMode) { "Not available in simulation mode" }
        check(engine.state != NativeProtectionState.ALARM) { "The alarm is already running on the watch" }
        check(findWatchTracker.mayStart()) { "Wait a few seconds before ringing again" }
        // Registered before sending, so an immediate transport failure is attributed to this request.
        findWatchTracker.started(watchSeq + 1)
        sendWatchCommand("FIND", requestOpen = true, reason = "find_watch")
        hub.note("find_watch", "requested")
    }

    /** Cancels only the find notice; it cannot touch an alarm (the watch handles FIND_STOP as advisory). */
    fun stopFindWatch() {
        sendWatchCommand("FIND_STOP", requestOpen = false, reason = "find_cancelled")
        findWatchTracker.stopped()
    }

    fun journal(): List<Map<String, Any?>> = hub.journal.recent()

    fun journalIntact(): Boolean = hub.journal.verify().ok

    fun queryJournal(type: String?, text: String?, days: Int): Map<String, Any?> {
        val since = if (days <= 0) 0L else epochSeconds() - days * 86_400L
        return mapOf(
            "entries" to hub.journal.query(type, text, since, SecurityJournal.MAX_ENTRIES),
            "types" to hub.journal.types(), "intact" to journalIntact(),
            "capacity" to SecurityJournal.MAX_ENTRIES,
        )
    }

    fun exportJournal(): String {
        hub.note("journal", "exported")
        return hub.journal.exportRedacted(appVersion)
    }

    fun labelIncident(id: String, label: String?): Boolean = hub.incidents.label(id, label)

    fun deleteIncident(id: String): Boolean {
        val removed = hub.incidents.delete(id)
        if (removed) hub.note("data", "incident_deleted")
        return removed
    }

    fun incidentMetrics(days: Int): Map<String, Any?> =
        IncidentMetrics.report(hub.incidents.all(), epochSeconds(), days, IncidentLog.MAX_ENTRIES)

    // -------------------------------------------------- secure watch link (ADR-0019)

    /** The caller authenticated the owner. Only while protection is off, so pairing can never disturb an incident. */
    fun beginPairing() {
        check(engine.state == NativeProtectionState.DISARMED) { "Switch protection off before pairing the watch" }
        check(!store.settings().simulationMode) { "Not available in simulation mode" }
        val anchor = store.anchorId()
        check(!anchor.isNullOrBlank()) { "Choose a trusted watch first" }
        pairing.begin(anchor)
    }

    fun confirmPairing(): Boolean = pairing.confirm()

    fun cancelPairing() = pairing.cancel()

    /** Tells the watch with a signed message first, then forgets the key. The caller authenticated the owner. */
    fun unpairWatch() {
        check(engine.state == NativeProtectionState.DISARMED) { "Switch protection off before removing the link" }
        if (!hub.transport.paired) return
        sendWatchCommand("UNPAIR", requestOpen = false, reason = "owner_unpaired")
        hub.transport.forget()
        hub.note("transport", "unpaired")
        publishSnapshot()
    }

    private fun sendPairing(payload: Map<String, Any>, open: Boolean) {
        watch.send(store.anchorId(), payload, open) { status ->
            scheduler.postDelayed(0) {
                lastWatchAppStatus = status
                publishSnapshot()
            }
        }
    }

    private fun onPairingChanged(event: String) {
        hub.note("transport", "pairing_$event")
        // The first signed message: brings the watch in step with this phone, also after a lost key left it alarming.
        if (event == "paired") sendWatchCommand("DISARMED", requestOpen = false, reason = "paired")
        publishSnapshot()
    }

    fun incidents(): List<Map<String, Any?>> = hub.incidents.all().asReversed().map { it.toMap() }

    fun reliabilityReport(): Map<String, Any?> = hub.reliability.report(clock.elapsedMs())

    fun powerReport(): Map<String, Any?> = hub.power.report(clock.elapsedMs())

    /** 0.1.0.46: asks the watch and the monitor for fresh evidence; the caller reads [diagnostics] shortly after. */
    fun startDiagnostics() {
        pingWatch()
        if (store.armedIntended() && !store.settings().simulationMode) monitor.refresh()
    }

    fun diagnostics(): Map<String, Any?> = hub.diagnostics(
        DiagnosticInputs(
            prerequisites = prerequisites.snapshot(),
            anchorEnrolled = !store.anchorId().isNullOrBlank(),
            watchAppStatus = lastWatchAppStatus,
            watchSync = watchSync,
            state = engine.state,
            journalIntact = true,
            tamper = emptyList(),
            signalCapability = intelligence.signal.state(clock.elapsedMs()).capability.name.lowercase(),
            motionCapability = intelligence.motionCapability().name.lowercase(),
            locationCapability = location.capability().name.lowercase(),
            serviceHealthy = serviceHealthy,
            lastObservationAgeMs = observationAgeMs(),
            simulation = store.settings().simulationMode,
        ),
    )

    fun exportBackup(passphrase: String): String {
        val backup = ConfigBackup.export(store, passphrase)
        hub.note("backup", "exported")
        return backup
    }

    fun restoreBackup(backup: String, passphrase: String): Int {
        check(engine.state == NativeProtectionState.DISARMED) { "Restore is only possible while protection is off" }
        val restored = ConfigBackup.restore(store, backup, passphrase)
        hub.authorizedConfigChange(store.settings().configRevision)
        hub.note("backup", "restored:$restored")
        intelligence.reloadDocuments()
        hub.reloadFeatures()
        engine.autoClearAlarm = store.settings().alarmClearPolicy == AlarmClearPolicy.AUTO_CLEAR
        applyEffectiveGrace()
        publishSnapshot()
        return restored
    }

    fun previewRestore(backup: String, passphrase: String): List<Map<String, Any?>> =
        ConfigBackup.preview(store, backup, passphrase)

    /** Deletes incident history, journal and analytics (never settings or protection state). */
    fun deleteStoredData() {
        hub.incidents.clear()
        hub.journal.clear()
        hub.reliability.reset()
        hub.power.reset()
        hub.clearDiagnosticRuns()
        hub.note("data", "deleted")
        publishSnapshot()
    }

    fun setLanguage(code: String): Boolean {
        val ok = hub.setLanguage(code)
        if (ok) {
            // Redraw what Android shows outside the app in the new language.
            if (store.armedIntended()) notifier.showStatus(engine.state, lastMessage)
            lastSurface = null
            publishSnapshot()
        }
        return ok
    }

    // --------------------------------------------------------------- profiles

    private fun incidentRunning() =
        engine.state == NativeProtectionState.GRACE ||
            engine.state == NativeProtectionState.ALARM ||
            engine.state == NativeProtectionState.CHALLENGE

    /**
     * Selects a profile (null = plain settings). While an incident is running the change is queued
     * and applied when it ends. Leaving a locked (maximum) profile requires [authenticated].
     */
    fun selectProfile(id: String?, authenticated: Boolean = false, automatic: Boolean = false) {
        if (!automatic && intelligence.rules.enabled) {
            // A manual choice suspends automatic selection for a while (0.1.0.10).
            intelligence.manualOverrideUntilMs = clock.elapsedMs() + MANUAL_OVERRIDE_MS
        }
        val active = intelligence.book.active()
        if (active?.locked == true && id != active.id && !authenticated) {
            throw IllegalStateException("Authenticate to leave ${active.name}")
        }
        // Validates the id (throws ProfileException for unknown ids).
        val next = intelligence.book.select(id)
        if (incidentRunning()) {
            intelligence.defer(id)
            recordNote("profile_change_deferred", "incident_running:${id ?: "none"}", "user")
        } else {
            intelligence.commitBook(next)
            applyEffectiveGrace()
            recordNote("profile_selected", id ?: "none", if (automatic) "auto_profile_rule" else "user")
            hub.note("profile", "selected:" + (id ?: "none") + if (automatic) ":auto" else "")
            if (engine.state == NativeProtectionState.PROTECTED && !store.settings().simulationMode) {
                sendWatchCommand("ARMED", requestOpen = false, reason = "profile_selected")
            }
        }
        publishSnapshot()
    }

    fun saveProfile(
        id: String?,
        name: String,
        graceSeconds: Int,
        sensitivity: String,
        falseAlarmReduction: Boolean,
        extensionMaxMs: Int,
    ) {
        val sens = Sensitivity.parse(sensitivity)
        val book = intelligence.book
        val next = if (id == null) {
            book.create(name, graceSeconds, sens, falseAlarmReduction, extensionMaxMs)
        } else {
            book.update(id, name, graceSeconds, sens, falseAlarmReduction, extensionMaxMs)
        }
        // Editing the ACTIVE profile mid-incident must not change the running incident.
        intelligence.commitBook(next)
        hub.note("profile", if (id == null) "created" else "edited:$id")
        if (!incidentRunning()) applyEffectiveGrace()
        publishSnapshot()
    }

    fun deleteProfile(id: String) {
        val active = intelligence.book.active()
        if (active?.id == id && active.locked) throw IllegalStateException("Authenticate to leave ${active.name}")
        intelligence.commitBook(intelligence.book.delete(id))
        hub.note("profile", "deleted:$id")
        if (!incidentRunning()) applyEffectiveGrace()
        publishSnapshot()
    }

    // ---------------------------------------------------- automatic profiles

    fun saveRule(values: Map<String, Any?>) {
        // "Here" is read once from the phone's last fix; the position is not shown to or chosen by a map service.
        val here = if (values["useCurrentLocation"] == true) {
            location.lastFix()?.takeIf { it.ageMs(epochSeconds() * 1000) <= RULE_FIX_MAX_AGE_MS }
                ?: throw RuleException("location", "No recent phone location is available")
        } else {
            null
        }
        val rule = ProfileRule(
            id = values["id"] as? String ?: java.util.UUID.randomUUID().toString(),
            profileId = values["profileId"] as? String ?: "",
            kind = runCatching { RuleKind.valueOf((values["kind"] as? String ?: "").uppercase()) }
                .getOrElse { throw RuleException("kind", "Unknown rule kind") },
            latitude = here?.latitude ?: (values["latitude"] as? Number)?.toDouble() ?: 0.0,
            longitude = here?.longitude ?: (values["longitude"] as? Number)?.toDouble() ?: 0.0,
            radiusM = (values["radiusM"] as? Number)?.toInt() ?: 0,
            startMinute = (values["startMinute"] as? Number)?.toInt() ?: 0,
            endMinute = (values["endMinute"] as? Number)?.toInt() ?: 0,
            daysMask = (values["daysMask"] as? Number)?.toInt() ?: 0x7F,
            priority = (values["priority"] as? Number)?.toInt() ?: 0,
        )
        intelligence.commitRules(intelligence.rules.upsert(rule, intelligence.book))
        // The kind only: a rule's coordinates never enter the journal.
        hub.note("rule", "saved:" + rule.kind.name.lowercase())
        publishSnapshot()
    }

    fun deleteRule(id: String) {
        intelligence.commitRules(intelligence.rules.remove(id))
        hub.note("rule", "deleted")
        publishSnapshot()
    }

    fun configureAutoProfiles(enabled: Boolean, fallbackProfileId: String?) {
        if (fallbackProfileId != null && intelligence.book.find(fallbackProfileId) == null) {
            throw RuleException("profile", "Unknown fallback profile")
        }
        intelligence.commitRules(intelligence.rules.copy(enabled = enabled, fallbackProfileId = fallbackProfileId))
        hub.note("rule", if (enabled) "automation_on" else "automation_off")
        publishSnapshot()
    }

    fun resumeAutomaticProfiles() {
        intelligence.manualOverrideUntilMs = 0
        publishSnapshot()
    }

    private fun evaluateAutoProfile() {
        val rules = intelligence.rules
        if (!rules.enabled || incidentRunning()) return
        val nowEpochMs = epochSeconds() * 1000
        val local = java.time.Instant.ofEpochMilli(nowEpochMs).atZone(zone)
        val active = intelligence.book.active()
        val selection = intelligence.evaluator.evaluate(
            nowMs = clock.elapsedMs(),
            nowEpochMs = nowEpochMs,
            fix = location.lastFix(),
            localMinuteOfDay = local.hour * 60 + local.minute,
            dayOfWeek = local.dayOfWeek.value - 1,
            book = rules,
            currentProfileId = active?.id,
            currentLocked = active?.locked == true,
            manualOverrideActive = clock.elapsedMs() < intelligence.manualOverrideUntilMs,
        )
        if (selection.change) {
            recordNote("auto_profile_rule", "${selection.reason}->${selection.target ?: "none"}", "profile_rules")
            runCatching { selectProfile(selection.target, automatic = true) }
        }
    }

    fun resetAdaptiveCalibration() {
        intelligence.resetCalibration()
        publishSnapshot()
    }

    fun enrollAnchor(id: String) {
        require(id.isNotBlank()) { "Anchor id is required" }
        val descriptor = availableAnchors().firstOrNull { it["id"] == id }
            ?: throw IllegalStateException("Selected anchor is not currently available")
        val current = store.anchorId()
        // The running monitor follows one device; replacing it needs a fresh, deliberate arming.
        check(current.isNullOrBlank() || current == id || engine.state == NativeProtectionState.DISARMED) {
            "Switch protection off before changing the trusted device"
        }
        if (current != id) {
            pairing.cancel("anchor_changed")
            if (hub.transport.belongsToOther(id)) {
                // The key belongs to the previous watch; the new one has to be paired by the owner.
                hub.transport.forget()
                hub.note("transport", "unpaired_anchor_changed")
            }
            hub.note("anchor", if (current.isNullOrBlank()) "enrolled" else "replaced")
        }
        store.saveAnchor(id, descriptor["name"].toString())
        watchListenAttempt = 0
        scheduleWatchListenerRegistration(0)
        lastMessage = "Trusted device configured"
        publishSnapshot()
    }

    // ------------------------------------------------------------- user intent

    fun arm() {
        if (engine.state == NativeProtectionState.ALARM) {
            throw IllegalStateException("Authenticate to dismiss the active alarm first")
        }
        val failing = prerequisites.failingRequired()
        if (failing.isNotEmpty()) {
            throw IllegalStateException(
                "Required Android prerequisites are not satisfied: ${failing.joinToString(",")}",
            )
        }
        if (store.anchorId().isNullOrBlank()) {
            throw IllegalStateException("A trusted anchor must be enrolled before arming")
        }

        pairing.cancel("protection_started")
        store.setArmedIntended(true)
        hub.note("arm", "requested")
        transition(NativeEngineEvent(NativeEventType.ARM, clock.elapsedMs()), "arm", "user")
        try {
            host.startMonitoringService()
        } catch (error: Exception) {
            // Android refused to start the service: protection cannot run.
            // Roll back instead of reporting an ARMING state that never completes.
            store.setArmedIntended(false)
            transition(
                NativeEngineEvent(NativeEventType.DISARM, clock.elapsedMs()),
                "arm_failed",
                "android_service",
            )
            throw IllegalStateException(
                "Monitoring service could not be started: ${error.message}",
                error,
            )
        }
        ensureHealthTicker()
    }

    fun disarm(source: String) {
        if (engine.state == NativeProtectionState.ALARM) {
            throw IllegalStateException("Active alarms require authenticated dismissal")
        }
        if (engine.state == NativeProtectionState.CHALLENGE) {
            throw IllegalStateException("Confirm it is you first: authenticate on the phone")
        }
        hub.note("disarm", source)
        transition(
            NativeEngineEvent(NativeEventType.DISARM, clock.elapsedMs()),
            "disarm",
            source,
        )
        shutDownProtection("Protection is off")
    }

    fun authenticatedDismissal() {
        if (engine.state != NativeProtectionState.ALARM) return
        hub.note("auth", "alarm_dismissed")
        transition(
            NativeEngineEvent(NativeEventType.AUTHENTICATED_DISMISSAL, clock.elapsedMs()),
            "authenticated_dismissal",
            "android_authentication",
        )
        shutDownProtection("Alarm dismissed after authentication")
    }

    /**
     * The owner authenticated (fingerprint/PIN, verified by the caller) and declares flight/sleep
     * mode. Allowed only from PROTECTED so that no separation can already be pending (ADR-0016).
     */
    fun declareFlightMode() {
        if (engine.state != NativeProtectionState.PROTECTED) {
            throw IllegalStateException(
                "Flight mode can only be declared while protection is active (PROTECTED)",
            )
        }
        transition(
            NativeEngineEvent(NativeEventType.DECLARE_FLIGHT, clock.elapsedMs()),
            "declare_flight",
            "owner_authenticated",
        )
        hub.note("auth", "flight_declared")
    }

    /** The owner answered the "is it you?" challenge with a successful authentication. */
    fun confirmChallenge() {
        if (engine.state != NativeProtectionState.CHALLENGE) return
        transition(
            NativeEngineEvent(NativeEventType.CHALLENGE_CONFIRMED, clock.elapsedMs()),
            "challenge_confirmed",
            "owner_authenticated",
        )
        hub.note("auth", "challenge_confirmed")
    }

    /** The owner ends flight mode (more protection, so no authentication is needed). */
    fun endFlightMode() {
        if (engine.state != NativeProtectionState.FLIGHT) return
        transition(
            NativeEngineEvent(NativeEventType.RADIO_ON, clock.elapsedMs()),
            "end_flight_mode",
            "user",
        )
        startMonitoringIfArmed()
    }

    private fun shutDownProtection(message: String) {
        store.setArmedIntended(false)
        store.setFlightStartedEpochSeconds(0L)
        store.setFlightRadioSeenOff(false)
        graceTimer.cancel()
        armingTimer.cancel()
        challengeTimer.cancel()
        challengeDeadlineMs = null
        intelligence.stopMotion()
        notifier.clearChallenge()
        stopCountdown()
        ticker.stop()
        wakeLock.release()
        monitor.stop()
        alarm.stop()
        notifier.clearDegraded()
        degradedReason = null
        host.stopMonitoringService()
        lastMessage = message
        publishSnapshot()
    }

    // -------------------------------------------------------- service lifecycle

    fun onServiceStarted() {
        runtimeGeneration = store.nextRuntimeGeneration()
        watchListenAttempt = 0
        scheduleWatchListenerRegistration(0)
        serviceHealthy = true
        if (store.armedIntended()) {
            ensureHealthTicker()
            if (engine.state == NativeProtectionState.DEGRADED) {
                transition(
                    NativeEngineEvent(
                        NativeEventType.RUNTIME_RECOVERED,
                        clock.elapsedMs(),
                        "service_started",
                    ),
                    "runtime_recovered",
                    "android_service",
                )
            }
        }
        publishSnapshot()
    }

    fun startMonitoringIfArmed() {
        if (!store.armedIntended()) return
        if (engine.state == NativeProtectionState.FLIGHT ||
            engine.state == NativeProtectionState.CHALLENGE
        ) {
            // Monitoring is intentionally suspended (declared flight) or the owner is being verified.
            publishSnapshot()
            return
        }
        val failing = prerequisites.failingRequired()
        if (failing.isNotEmpty()) {
            handleFailingPrerequisites(failing, "android")
            return
        }
        ensureHealthTicker()
        lastObservationAtMs = clock.elapsedMs()
        intelligence.startMotion()

        val id = store.anchorId()
        if (store.settings().simulationMode) {
            handleObservation(simulated(id ?: "simulator", AnchorStatus.PRESENT, "simulation_monitor_started"))
            return
        }
        monitor.start(id) { observation ->
            scheduler.postDelayed(0) { handleObservation(observation) }
        }
    }

    fun onServiceStopped() {
        serviceHealthy = false
        if (store.armedIntended()) {
            degrade("foreground_service_stopped", "android_service")
        }
        publishSnapshot()
    }

    /** Called after device reboot or app update. Never claims PROTECTED without revalidation. */
    fun onBootCompleted() {
        if (!store.armedIntended()) return
        if (store.flightStartedEpochSeconds() > 0L) {
            engine.restoreAsFlight()
            lastMessage = FLIGHT_MESSAGE
            notifier.showStatus(NativeProtectionState.FLIGHT, lastMessage)
            try {
                host.startMonitoringService()
            } catch (_: Exception) {
                // Flight mode needs no live monitoring; the owner sees FLIGHT MODE on the next open.
            }
            publishSnapshot()
            return
        }
        engine.restoreAsDegradedIfArmed(true)
        degradedReason = "device_restarted_revalidation_required"
        lastMessage = "Device restarted: revalidating protection"
        notifier.degraded("device_restarted_revalidation_required")
        try {
            host.startMonitoringService()
        } catch (error: Exception) {
            degradedReason = "service_start_blocked_after_restart"
            lastMessage = "Open NearSentry to resume protection (Android blocked the service start)"
            notifier.degraded("service_start_blocked_after_restart")
        }
        publishSnapshot()
    }

    /** Called when the UI opens: restart monitoring if intent says armed but nothing runs. */
    fun resumeIfIntendedArmed() {
        if (!store.armedIntended() || serviceHealthy) return
        try {
            host.startMonitoringService()
        } catch (_: Exception) {
            degradedReason = "service_start_blocked"
            lastMessage = "Monitoring service is not running and could not be started"
        }
        publishSnapshot()
    }

    /** Bluetooth/airplane/permission/notification state changed. */
    fun onPrerequisitesChanged() {
        if (!store.armedIntended()) return
        val failing = prerequisites.failingRequired()
        when (engine.state) {
            NativeProtectionState.ARMING,
            NativeProtectionState.PROTECTED,
            NativeProtectionState.GRACE,
            -> if (failing.isNotEmpty()) handleFailingPrerequisites(failing, "android")

            NativeProtectionState.FLIGHT -> onFlightPrerequisitesChanged(failing)

            NativeProtectionState.DEGRADED -> if (failing.isEmpty()) {
                startMonitoringIfArmed()
            }

            else -> Unit
        }
    }

    /**
     * Lost Bluetooth is not a plain "degradation": it is exactly what airplane mode or a thief
     * switching the radio off looks like. It raises the "is it you?" challenge (ADR-0016). Any
     * other missing prerequisite stays a visible degradation (and, during GRACE, an alarm: D-1).
     */
    private fun handleFailingPrerequisites(failing: List<String>, source: String) {
        val others = failing.filter { it != RADIO_PREREQUISITE }
        if (others.isNotEmpty()) {
            degrade("required_prerequisite_lost:${failing.joinToString(",")}", source)
            return
        }
        if (failing.contains(RADIO_PREREQUISITE)) raiseRadioLoss(source)
    }

    private fun raiseRadioLoss(source: String) {
        val cause = if (prerequisites.airplaneModeOn()) "airplane_mode" else "bluetooth_disabled"
        transition(
            NativeEngineEvent(NativeEventType.RADIO_OFF, clock.elapsedMs(), "radio_off:$cause"),
            "radio_off",
            source,
        )
    }

    private fun radioIsOff(failing: List<String>) =
        failing.contains(RADIO_PREREQUISITE) || prerequisites.airplaneModeOn()

    private fun onFlightPrerequisitesChanged(failing: List<String>) {
        if (radioIsOff(failing)) {
            // Includes Bluetooth switched on inside airplane mode (earbuds): that does not end
            // the owner's declaration.
            if (!store.flightRadioSeenOff()) store.setFlightRadioSeenOff(true)
            return
        }
        // The radio is back and airplane mode is off. Only counts as "landed" if the radio was
        // actually seen off first; a declaration made while still connected must persist until
        // the owner really switches the radio off (and back on).
        if (store.flightRadioSeenOff()) {
            transition(
                NativeEngineEvent(NativeEventType.RADIO_ON, clock.elapsedMs()),
                "radio_on",
                "android",
            )
            startMonitoringIfArmed()
        }
    }

    // ----------------------------------------------------------- health ticker

    fun onHealthTick() {
        hub.power.healthTick()
        retryUnconfirmedWatchCommand()
        hub.observeTamper(store.armedIntended(), prerequisites.failingRequired(), uncleanStartPending)
        uncleanStartPending = false
        if (!store.armedIntended()) return
        when (engine.state) {
            NativeProtectionState.DISARMED -> Unit
            NativeProtectionState.ALARM -> wakeLock.acquire(ALARM_WAKE_HOLD_MS)
            NativeProtectionState.DEGRADED -> selfHeal()
            NativeProtectionState.CHALLENGE -> wakeLock.acquire(CHALLENGE_MS + WAKE_MARGIN_MS)
            NativeProtectionState.FLIGHT -> verifyFlight()
            NativeProtectionState.ARMING,
            NativeProtectionState.PROTECTED,
            NativeProtectionState.GRACE,
            -> {
                verifyHealth()
                evaluateAutoProfile()
            }
        }
    }

    private fun verifyFlight() {
        val startedAt = store.flightStartedEpochSeconds()
        if (startedAt > 0L && epochSeconds() - startedAt >= FLIGHT_MAX_SECONDS) {
            transition(
                NativeEngineEvent(NativeEventType.FLIGHT_EXPIRED, clock.elapsedMs()),
                "flight_expired",
                "health_check",
            )
            return
        }
        // A missed broadcast must not leave the owner in flight mode after landing.
        onFlightPrerequisitesChanged(prerequisites.failingRequired())
    }

    private fun verifyHealth() {
        val failing = prerequisites.failingRequired()
        if (failing.isNotEmpty()) {
            handleFailingPrerequisites(failing, "health_check")
            return
        }
        if (!serviceHealthy) {
            degrade("foreground_service_not_running", "health_check")
            return
        }
        if (store.settings().simulationMode) return

        // refresh() re-reads the device status and must publish a fresh observation.
        // If none arrives in time the monitor is wedged and the signal is untrustworthy.
        val requestedAt = clock.elapsedMs()
        monitor.refresh()
        scheduler.postDelayed(REFRESH_RESPONSE_TIMEOUT_MS) {
            val watched = engine.state == NativeProtectionState.ARMING ||
                engine.state == NativeProtectionState.PROTECTED ||
                engine.state == NativeProtectionState.GRACE
            if (watched && lastObservationAtMs < requestedAt) {
                degrade("monitor_not_responding", "health_check")
            }
        }
    }

    private fun selfHeal() {
        if (prerequisites.failingRequired().isNotEmpty()) return
        if (!serviceHealthy) {
            try {
                host.startMonitoringService()
            } catch (_: Exception) {
                return
            }
        }
        startMonitoringIfArmed()
    }

    private fun ensureHealthTicker() {
        ticker.start(HEALTH_INTERVAL_MS) { onHealthTick() }
    }

    // -------------------------------------------------------------- simulation

    fun simulate(action: String) {
        if (!store.settings().simulationMode) {
            throw IllegalStateException("Developer simulation mode is disabled")
        }
        val id = store.anchorId() ?: "simulator"
        when (action) {
            "connected", "recovery" -> handleObservation(simulated(id, AnchorStatus.PRESENT, action))
            "disconnected" -> handleObservation(simulated(id, AnchorStatus.ABSENT, action))
            "transientDisconnect" -> {
                handleObservation(simulated(id, AnchorStatus.ABSENT, action))
                scheduler.postDelayed(1_000) {
                    handleObservation(simulated(id, AnchorStatus.PRESENT, "auto_recovery"))
                }
            }
            "degraded" -> degrade("simulated_monitor_degraded", "developer_simulator")
            "radioOff" -> raiseRadioLoss("developer_simulator")
            "radioOn" -> transition(
                NativeEngineEvent(NativeEventType.RADIO_ON, clock.elapsedMs()),
                "radio_on",
                "developer_simulator",
            )
            "alarm" -> {
                if (engine.state == NativeProtectionState.PROTECTED) {
                    handleObservation(simulated(id, AnchorStatus.ABSENT, action))
                }
                val deadline = engine.graceDeadlineMs ?: clock.elapsedMs()
                scheduler.postDelayed(0) {
                    transition(
                        NativeEngineEvent(NativeEventType.GRACE_EXPIRED, deadline),
                        "simulated_grace_expiry",
                        "developer_simulator",
                    )
                }
            }
            "serviceRestart" -> {
                degrade("simulated_service_restart", "developer_simulator")
                transition(
                    NativeEngineEvent(NativeEventType.RUNTIME_RECOVERED, clock.elapsedMs()),
                    "simulated_runtime_recovery",
                    "developer_simulator",
                )
                handleObservation(simulated(id, AnchorStatus.PRESENT, "service_restart"))
            }
            else -> throw IllegalArgumentException("Unknown simulation action: $action")
        }
    }

    // ------------------------------------------------------------ watch commands

    fun pingWatch() = sendWatchCommand("PING", false, "manual_ping", allowInSimulation = true)

    fun testWatchAlarm() {
        requireNoIncident()
        sendWatchCommand("TEST_ALARM", true, "manual_test", allowInSimulation = true)
    }

    /** Ends a TEST alarm only. ALARM_STOP also switches the watch off, so it is never sent while protection runs. */
    fun stopWatchAlarm() {
        requireNoIncident()
        val command = if (engine.state == NativeProtectionState.DISARMED) "ALARM_STOP" else "ARMED"
        sendWatchCommand(command, false, "manual_test_stop", allowInSimulation = true)
    }

    private fun requireNoIncident() =
        check(engine.state == NativeProtectionState.DISARMED || engine.state == NativeProtectionState.PROTECTED) {
            "The watch alarm can only be tested while protection is off or healthy"
        }

    // ------------------------------------------------------------- observations

    private fun handleObservation(observation: AnchorObservation) {
        lastAnchorStatus = observation.status.name.lowercase()
        lastObservationAtMs = clock.elapsedMs()
        intelligence.onObservation(observation, lastObservationAtMs)

        when (observation.status) {
            AnchorStatus.PRESENT -> {
                if (engine.state == NativeProtectionState.DEGRADED) {
                    transition(
                        NativeEngineEvent(
                            NativeEventType.RUNTIME_RECOVERED,
                            observation.monotonicTimestampMs,
                        ),
                        "anchor_monitor_recovered",
                        observation.source,
                        observation,
                    )
                }
                transition(
                    NativeEngineEvent(
                        NativeEventType.ANCHOR_PRESENT,
                        observation.monotonicTimestampMs,
                    ),
                    "anchor_present",
                    observation.source,
                    observation,
                )
                noteAlarmPersistsIfAnchorReturned(observation.source)
                maybeSendEarlyWarning()
            }

            AnchorStatus.ABSENT -> {
                alarmReturnNoted = false
                if (engine.state == NativeProtectionState.PROTECTED) {
                    // The advisory layer picks the grace for THIS separation (bounded, ADR-0017).
                    val decision = intelligence.onLoss(clock.elapsedMs())
                    engine.setGraceMs(decision.graceMs)
                    recordNote(
                        "grace_decision",
                        "graceMs=${decision.graceMs};base=${decision.baseMs};ext=${decision.extensionMs};" +
                            "short=${decision.shortenedByMs};risk=${intelligence.lastRisk.level.name.lowercase()}" +
                            "(${intelligence.lastRisk.score});loss=${intelligence.lastAssessment.lossClass.name.lowercase()};" +
                            "reasons=${decision.reasons.joinToString(",")}",
                        "protection_intelligence",
                    )
                }
                transition(
                    NativeEngineEvent(
                        NativeEventType.ANCHOR_ABSENT,
                        observation.monotonicTimestampMs,
                    ),
                    "anchor_absent",
                    observation.source,
                    observation,
                )
            }

            AnchorStatus.UNKNOWN ->
                degrade(observation.diagnosticReason, observation.source, observation)
        }
    }

    private fun maybeSendEarlyWarning() {
        val now = clock.elapsedMs()
        val warning = intelligence.earlyWarning.evaluate(
            nowMs = now,
            protectedNow = engine.state == NativeProtectionState.PROTECTED,
            signal = intelligence.signal.state(now),
            recentLosses = intelligence.link.recentLosses(now),
        ) ?: return
        intelligence.activeWarning = warning
        recordNote("early_warning", warning.reason, "early_warning_policy")
        // Advisory and best effort: never awaited, never blocks the separation deadline.
        sendWatchCommand("WARN", requestOpen = false, reason = warning.reason)
    }

    private fun degrade(reason: String, source: String, observation: AnchorObservation? = null) {
        transition(
            NativeEngineEvent(NativeEventType.DEGRADED, clock.elapsedMs(), reason),
            "runtime_degraded",
            source,
            observation,
        )
    }

    // -------------------------------------------------------------- transitions

    private fun transition(
        event: NativeEngineEvent,
        trigger: String,
        source: String,
        observation: AnchorObservation? = null,
    ) {
        val result = engine.apply(event)
        if (!result.accepted) {
            publishSnapshot()
            return
        }

        degradedReason =
            if (result.current == NativeProtectionState.DEGRADED) result.reason else null
        lastMessage = when (result.current) {
            NativeProtectionState.DISARMED -> "Protection is off"
            NativeProtectionState.ARMING -> "Validating trusted device presence…"
            NativeProtectionState.PROTECTED -> "Monitoring is healthy"
            NativeProtectionState.GRACE -> "Trusted device connection was lost"
            NativeProtectionState.ALARM -> "Separation alarm is active"
            NativeProtectionState.DEGRADED ->
                "Monitoring cannot currently produce a trustworthy signal (${result.reason})"
            NativeProtectionState.CHALLENGE ->
                "Bluetooth or airplane mode changed: authenticate or the alarm will sound"
            NativeProtectionState.FLIGHT -> FLIGHT_MESSAGE
        }

        store.appendTelemetry(
            TelemetryRecord(
                wallTimestamp = wallClock(),
                monotonicMs = event.monotonicMs,
                previousState = result.previous.name.lowercase(),
                nextState = result.current.name.lowercase(),
                trigger = trigger,
                source = source,
                detail = observation?.diagnosticReason ?: result.reason,
                anchorId = observation?.anchorId ?: store.anchorId(),
                rssi = observation?.rssi,
                confidence = observation?.confidence,
                runtimeGeneration = runtimeGeneration,
                appVersion = appVersion,
            ),
        )
        eventSink?.invoke(
            mapOf("type" to "telemetry", "payload" to store.telemetry().firstOrNull()),
        )

        applyStateEffects(result, event)
        publishSnapshot()
    }

    private fun applyStateEffects(result: NativeTransition, event: NativeEngineEvent) {
        val entered = result.current != result.previous

        // Timers and wake locks follow the state, never the event.
        if (result.current == NativeProtectionState.GRACE) {
            val deadline = result.graceDeadlineMs ?: event.monotonicMs
            if (result.previous != NativeProtectionState.GRACE) {
                wakeLock.acquire(
                    (deadline - clock.elapsedMs()).coerceAtLeast(0) + WAKE_MARGIN_MS,
                )
                graceTimer.start(deadline) { onGraceDeadlineReached() }
                startCountdown()
                hub.onGraceEntered(deadline, result.reason, intelligence.baseGraceMs(), store.settings().configRevision) {
                    onElevated()
                }
            }
        } else {
            graceTimer.cancel()
            stopCountdown()
        }

        if (result.current == NativeProtectionState.ARMING) {
            if (result.previous != NativeProtectionState.ARMING) {
                // A fresh observation is required; do not trust a stale one from before.
                lastAnchorStatus = "unknown"
                val revalidating = engine.revalidating
                val window = if (revalidating) REVALIDATION_MS else ARMING_TIMEOUT_MS
                armingTimer.start(clock.elapsedMs() + window) {
                    if (engine.state != NativeProtectionState.ARMING) return@start
                    if (engine.revalidating && lastAnchorStatus == "absent") {
                        // The anchor never came back: fail secure instead of degrading silently.
                        transition(
                            NativeEngineEvent(
                                NativeEventType.REVALIDATION_EXPIRED,
                                clock.elapsedMs(),
                            ),
                            "revalidation_expired",
                            "arming_timer",
                        )
                    } else {
                        degrade("arming_validation_timeout", "arming_timer")
                    }
                }
            }
        } else {
            armingTimer.cancel()
        }

        if (result.current == NativeProtectionState.CHALLENGE) {
            if (result.previous != NativeProtectionState.CHALLENGE) {
                val deadline = clock.elapsedMs() + CHALLENGE_MS
                challengeDeadlineMs = deadline
                wakeLock.acquire(CHALLENGE_MS + WAKE_MARGIN_MS)
                challengeTimer.start(deadline) { onChallengeDeadlineReached() }
                notifier.showChallenge(CHALLENGE_MS)
            }
        } else if (result.previous == NativeProtectionState.CHALLENGE) {
            challengeTimer.cancel()
            challengeDeadlineMs = null
            notifier.clearChallenge()
        }

        if (result.current == NativeProtectionState.FLIGHT &&
            result.previous != NativeProtectionState.FLIGHT
        ) {
            store.setFlightStartedEpochSeconds(epochSeconds())
            store.setFlightRadioSeenOff(radioIsOff(prerequisites.failingRequired()))
        } else if (result.previous == NativeProtectionState.FLIGHT &&
            result.current != NativeProtectionState.FLIGHT
        ) {
            store.setFlightStartedEpochSeconds(0L)
            store.setFlightRadioSeenOff(false)
        }
        if (result.current == NativeProtectionState.ALARM) alarmReturnNoted = false

        when (result.current) {
            NativeProtectionState.ALARM -> {
                wakeLock.acquire(ALARM_WAKE_HOLD_MS)
                val plainSeparation = !(result.reason.startsWith("degraded") || result.reason.contains("challenge") ||
                    result.reason.contains("radio") || result.reason.contains("flight"))
                val plan = hub.plan(store.settings(), AlarmStage.FULL, watchSync == "confirmed", plainSeparation)
                alarm.start(EffectPlanner.apply(store.settings(), plan))
                if (entered) hub.onAlarmEntered(plan, result.reason)
            }
            NativeProtectionState.GRACE, NativeProtectionState.CHALLENGE -> Unit
            else -> {
                wakeLock.release()
                if (result.previous == NativeProtectionState.ALARM) alarm.stop()
            }
        }

        if (result.current == NativeProtectionState.DISARMED &&
            result.reason == "anchor_not_present_at_arm"
        ) {
            store.setArmedIntended(false)
            monitor.stop()
            ticker.stop()
            scheduler.postDelayed(0) { host.stopMonitoringService() }
        }

        // User-visible health surface.
        if (result.current == NativeProtectionState.DEGRADED && entered) {
            notifier.degraded(result.reason)
        } else if (result.current != NativeProtectionState.DEGRADED &&
            result.previous == NativeProtectionState.DEGRADED
        ) {
            notifier.clearDegraded()
        }
        if (store.armedIntended() && result.current != NativeProtectionState.DISARMED) {
            notifier.showStatus(result.current, lastMessage)
        }

        if (result.previous == NativeProtectionState.GRACE &&
            result.current == NativeProtectionState.PROTECTED
        ) {
            intelligence.onRecoveredDuringGrace(clock.elapsedMs())
        }
        if (entered) intelligence.activeWarning = null
        if (result.current == NativeProtectionState.ALARM && entered) intelligence.onAlarm()
        hub.onTransition(result.previous, result.current)
        if (result.current == NativeProtectionState.PROTECTED ||
            result.previous == NativeProtectionState.GRACE
        ) {
            applyEffectiveGrace()
        }
        if (intelligence.hasPending() && !incidentRunning()) {
            if (intelligence.applyPending()) {
                applyEffectiveGrace()
                recordNote("profile_selected", intelligence.book.activeId ?: "none", "deferred_selection")
            }
        }

        if (entered) notifyWatchOfTransition(result)
    }

    private fun notifyWatchOfTransition(result: NativeTransition) {
        when (result.current) {
            NativeProtectionState.PROTECTED ->
                sendWatchCommand("ARMED", requestOpen = false, reason = result.reason)

            NativeProtectionState.ALARM ->
                sendWatchCommand("ALARM", requestOpen = true, reason = result.reason)

            // The watch must not alarm on the planned link loss of a declared flight (ADR-0016).
            NativeProtectionState.FLIGHT ->
                sendWatchCommand("FLIGHT", requestOpen = false, reason = result.reason)

            NativeProtectionState.DISARMED -> {
                val command =
                    if (result.previous == NativeProtectionState.ALARM) "ALARM_STOP" else "DISARMED"
                sendWatchCommand(command, requestOpen = false, reason = result.reason)
            }

            else -> Unit
        }
    }

    private fun onChallengeDeadlineReached() {
        if (engine.state != NativeProtectionState.CHALLENGE) return
        transition(
            NativeEngineEvent(NativeEventType.CHALLENGE_EXPIRED, clock.elapsedMs()),
            "challenge_expired",
            "monotonic_timer",
        )
    }

    /**
     * D-2: with the default policy the returning trusted device does not clear a real alarm.
     * Record it once per separation and keep the watch mirroring the alarm.
     */
    private fun noteAlarmPersistsIfAnchorReturned(source: String) {
        if (engine.state != NativeProtectionState.ALARM || engine.autoClearAlarm || alarmReturnNoted) return
        alarmReturnNoted = true
        recordNote("alarm_persists_anchor_returned", "authentication_required_to_dismiss", source)
        sendWatchCommand("ALARM", requestOpen = true, reason = "anchor_returned_authentication_required")
    }

    private fun onGraceDeadlineReached() {
        transition(
            NativeEngineEvent(NativeEventType.GRACE_EXPIRED, clock.elapsedMs()),
            "grace_expired",
            "monotonic_timer",
        )
    }

    private fun startCountdown() {
        stopCountdown()
        fun tick() {
            if (engine.state != NativeProtectionState.GRACE) return
            publishSnapshot()
            countdown = scheduler.postDelayed(COUNTDOWN_TICK_MS) { tick() }
        }
        tick()
    }

    private fun stopCountdown() {
        countdown?.cancel()
        countdown = null
    }

    // ------------------------------------------------------------ watch inbound

    private fun handleWatchInbound(payload: Map<String, Any?>) {
        val type = payload["type"]?.toString()?.uppercase()
        if (type == "PAIR") {
            // Carries its own proofs and is ignored unless the owner started a pairing on this phone.
            pairing.onWatchMessage(payload)
            publishSnapshot()
            return
        }
        val verdict = hub.transport.verify(payload)
        if (verdict != TransportAuth.Verdict.OK) {
            rejectWatchMessage(verdict.name.lowercase())
            return
        }
        when (type) {
            "ACK" -> {
                val ack = WatchProtocol.parseAck(payload)
                lastWatchAck = "${ack.command} / ${ack.status} / armed=${ack.armed ?: "unknown"}"
                if (ack.command == "FIND") findWatchTracker.onAck(ack.seq, ack.status)
                if (ack.status == "auth_rejected") {
                    // The watch is paired and could not verify us: the command was NOT applied.
                    lastWatchAppStatus = "watch:auth_rejected"
                    noteRejection("watch_refused_phone")
                    publishSnapshot()
                    return
                }
                lastWatchAppStatus = "watch:ack_received"
                if (ack.status == "stale") resyncWatchEpoch(payload) else confirmPendingWatchCommand(ack)
            }

            "CONTROL" -> handleWatchControl(payload)
            else -> lastWatchAck = "unrecognized message"
        }
        publishSnapshot()
    }

    private fun rejectWatchMessage(code: String) {
        lastWatchAppStatus = "watch:rejected_$code"
        noteRejection("rejected_$code")
        publishSnapshot()
    }

    /** At most one entry per reason and window, so a flood of forged messages cannot push out older evidence. */
    private fun noteRejection(code: String) {
        val now = clock.elapsedMs()
        val last = rejectionNotedAtMs[code]
        if (last != null && now - last < REJECTION_NOTE_INTERVAL_MS) return
        rejectionNotedAtMs[code] = now
        hub.note("transport", code)
    }

    private fun handleWatchControl(payload: Map<String, Any?>) {
        if (hub.transport.paired) {
            if (!hub.transport.acceptControl(payload)) {
                lastWatchAppStatus = "watch:control_duplicate_ignored"
                noteRejection("rejected_replay")
                return
            }
        } else if (!controlDeduplicator.accept(payload)) {
            lastWatchAppStatus = "watch:control_duplicate_ignored"
            return
        }
        val action = payload["action"]?.toString()?.uppercase() ?: "UNKNOWN"
        lastWatchAck = "CONTROL / $action"

        when (action) {
            "START" -> watchStart()
            "STOP" -> watchStop()
            "FIND_PHONE" -> {
                val ok = hub.findPhone(true, engine.state)
                lastWatchAppStatus = if (ok) "watch:find_phone_started" else "watch:find_phone_refused"
                // The watch shows what the phone really does; "ringing" means started, not heard.
                if (ok) {
                    sendWatchCommand("RINGING", requestOpen = false, reason = "phone_ringing", allowInSimulation = true)
                } else {
                    val why = if (engine.state == NativeProtectionState.ALARM) "refused_alarm" else "refused_disabled"
                    sendWatchCommand("RING_STOP", requestOpen = false, reason = why, allowInSimulation = true)
                }
            }
            "FIND_PHONE_STOP" -> {
                hub.findPhone(false, engine.state)
                lastWatchAppStatus = "watch:find_phone_stopped"
            }
            else -> {
                lastWatchAppStatus = "watch:control_unknown"
                lastMessage = "Unknown Garmin watch control action: $action"
            }
        }
    }

    /**
     * Watch START always arms *real* protection. If developer simulation mode is
     * on it is switched off first (a watch can never arm a simulated session),
     * and the override is recorded in telemetry. See ADR-0010.
     */
    private fun watchStart() {
        try {
            val current = store.settings()
            if (current.simulationMode) {
                store.saveSettings(current.copy(simulationMode = false))
                recordNote("watch_control_start", "simulation_mode_disabled_by_watch_start")
            }
            if (engine.state == NativeProtectionState.ALARM) {
                lastWatchAppStatus = "watch:control_start_rejected_alarm"
                lastMessage = "Watch START rejected while alarm is active"
                sendWatchCommand("ALARM", true, "watch_start_rejected_alarm", allowInSimulation = true)
                return
            }
            if (!store.armedIntended()) {
                arm()
            } else {
                host.startMonitoringService()
                if (engine.state == NativeProtectionState.PROTECTED) {
                    sendWatchCommand("ARMED", false, "watch_start_already_protected")
                }
            }
            lastWatchAppStatus = "watch:control_start_received"
            lastMessage = "Protection started from Garmin watch"
        } catch (error: Exception) {
            lastWatchAppStatus = "watch:control_start_rejected:${error.javaClass.simpleName}"
            lastMessage = error.message ?: "Watch START was rejected"
            sendWatchCommand("DISARMED", false, "watch_start_rejected", allowInSimulation = true)
        }
    }

    /**
     * Watch STOP disarms only when no alarm is active. While ALARM it is refused:
     * dismissal requires Android-side authentication. See ADR-0011.
     */
    private fun watchStop() {
        if (engine.state == NativeProtectionState.ALARM) {
            lastWatchAppStatus = "watch:control_stop_requires_phone_auth"
            lastMessage = "Authenticate on Android to dismiss the active alarm"
            sendWatchCommand("ALARM", true, "watch_stop_rejected_alarm", allowInSimulation = true)
            return
        }
        try {
            if (store.armedIntended() || engine.state != NativeProtectionState.DISARMED) {
                disarm("watch_control")
            } else {
                sendWatchCommand("DISARMED", false, "watch_control_already_stopped", allowInSimulation = true)
            }
            lastWatchAppStatus = "watch:control_stop_received"
            lastMessage = "Protection stopped from Garmin watch"
        } catch (error: Exception) {
            lastWatchAppStatus = "watch:control_stop_rejected:${error.javaClass.simpleName}"
            lastMessage = error.message ?: "Watch STOP was rejected"
        }
    }

    private fun recordNote(trigger: String, detail: String, source: String = "watch_control") {
        val state = engine.state.name.lowercase()
        store.appendTelemetry(
            TelemetryRecord(
                wallTimestamp = wallClock(),
                monotonicMs = clock.elapsedMs(),
                previousState = state,
                nextState = state,
                trigger = trigger,
                source = source,
                detail = detail,
                anchorId = store.anchorId(),
                rssi = null,
                confidence = null,
                runtimeGeneration = runtimeGeneration,
                appVersion = appVersion,
            ),
        )
    }

    private fun scheduleWatchListenerRegistration(delayMs: Long) {
        scheduler.postDelayed(delayMs) {
            val anchorId = store.anchorId()
            if (anchorId.isNullOrBlank()) {
                lastWatchTransportTrace = "listen:no_anchor"
                publishSnapshot()
                return@postDelayed
            }
            watch.listen(anchorId) { status ->
                scheduler.postDelayed(0) {
                    lastWatchTransportTrace = status
                    if (status == "watch:listen_registered") {
                        watchListenAttempt = 0
                    } else if (watchListenAttempt < MAX_LISTEN_RETRIES) {
                        watchListenAttempt += 1
                        scheduleWatchListenerRegistration(LISTEN_RETRY_STEP_MS * watchListenAttempt)
                    }
                    publishSnapshot()
                }
            }
        }
    }

    private fun sendWatchCommand(
        command: String,
        requestOpen: Boolean,
        reason: String,
        allowInSimulation: Boolean = false,
    ) {
        lastWatchCommand = command
        if (store.settings().simulationMode && !allowInSimulation) {
            lastWatchAppStatus = "watch:simulation_skipped"
            lastWatchTransportTrace = "simulation_skipped:$command"
            publishSnapshot()
            return
        }
        val seq = ++watchSeq
        if (command in WatchProtocol.RELIABLE_COMMANDS) {
            // A newer state command supersedes any older unconfirmed one.
            pendingWatch = PendingWatchCommand(command, reason, requestOpen, seq, seq, 1)
            watchSync = "pending"
            armWatchRetry()
        }
        transmitToWatch(command, reason, requestOpen, seq)
    }

    private fun noticeMs(command: String): Long = when (command) {
        "WARN" -> intelligence.earlyWarning.ttlMs
        "FIND" -> FIND_WATCH_MS
        "RINGING" -> FeatureHub.LOCATE_MAX_MS
        else -> 0L
    }

    private fun transmitToWatch(command: String, reason: String, requestOpen: Boolean, seq: Int) {
        val payload = WatchProtocol.outbound(
            command = command,
            graceMs = intelligence.baseGraceMs().toInt(),
            reason = reason,
            epoch = watchEpoch,
            seq = seq,
            autoClear = engine.autoClearAlarm,
            flightMs = if (command == "FLIGHT") FLIGHT_MAX_SECONDS * 1000L else 0L,
            warnMs = noticeMs(command),
            bidirectional = hub.features.bidirectional,
            watchAlert = hub.features.watchAlert,
            watchSound = hub.features.watchSound,
        )
        hub.power.watchMessage()
        watch.send(store.anchorId(), hub.transport.sign(payload), requestOpen) { status ->
            scheduler.postDelayed(0) {
                lastWatchAppStatus = status
                if (command == "FIND") findWatchTracker.onTransport(seq, status)
                publishSnapshot()
            }
        }
    }

    private fun armWatchRetry() {
        pendingWatchTimer?.cancel()
        pendingWatchTimer = scheduler.postDelayed(WATCH_ACK_TIMEOUT_MS) { onWatchAckTimeout() }
    }

    private fun onWatchAckTimeout() {
        val pending = pendingWatch ?: return
        if (pending.attempts >= WATCH_MAX_ATTEMPTS) {
            watchSync = "unconfirmed"
            publishSnapshot()
            return
        }
        pending.attempts += 1
        pending.lastSeq = ++watchSeq
        transmitToWatch(pending.command, pending.reason, pending.requestOpen, pending.lastSeq)
        armWatchRetry()
    }

    private fun confirmPendingWatchCommand(ack: WatchProtocol.Ack) {
        val pending = pendingWatch ?: return
        val matchesSeq = ack.epoch == watchEpoch && ack.seq != null &&
            ack.seq in pending.firstSeq..pending.lastSeq
        // Legacy watch app (protocol 1) acknowledges by command name only.
        val matchesLegacy = ack.seq == null && ack.command == pending.command
        if (!matchesSeq && !matchesLegacy) return
        pendingWatch = null
        pendingWatchTimer?.cancel()
        pendingWatchTimer = null
        watchSync = "confirmed"
    }

    /**
     * The watch rejected our message as stale although it is newer from our point of
     * view (watch remembers a higher epoch, e.g. after a clock regression). Jump above
     * the watch's epoch and re-offer the pending command so the pair cannot lock up.
     */
    private fun resyncWatchEpoch(payload: Map<String, Any?>) {
        val known = (payload["knownEpoch"] as? Number)?.toInt() ?: return
        // Same or lower epoch: a delayed duplicate of an already-applied message.
        if (known <= watchEpoch) return
        watchEpoch = store.nextWatchEpoch(known + 1)
        watchSeq = 0
        lastWatchAppStatus = "watch:epoch_resynchronized"
        val pending = pendingWatch ?: return
        pending.attempts = 1
        pending.lastSeq = ++watchSeq
        pending.firstSeq = pending.lastSeq
        transmitToWatch(pending.command, pending.reason, pending.requestOpen, pending.lastSeq)
        armWatchRetry()
    }

    /** Re-offers an unconfirmed state command; called from the health tick. */
    private fun retryUnconfirmedWatchCommand() {
        val pending = pendingWatch ?: return
        if (watchSync != "unconfirmed") return
        pending.attempts = 1
        pending.lastSeq = ++watchSeq
        watchSync = "pending"
        transmitToWatch(pending.command, pending.reason, pending.requestOpen, pending.lastSeq)
        armWatchRetry()
    }

    private fun simulated(id: String, status: AnchorStatus, reason: String) = AnchorObservation(
        anchorId = id,
        monotonicTimestampMs = clock.elapsedMs(),
        status = status,
        source = "developer_simulator",
        confidence = "simulated",
        diagnosticReason = reason,
    )

    companion object {
        /** A manual profile choice pauses automatic selection for this long. */
        const val MANUAL_OVERRIDE_MS = 4L * 60 * 60 * 1000

        /** The only required prerequisite whose loss is treated as a radio loss (airplane mode, Bluetooth off). */
        const val RADIO_PREREQUISITE = "bluetoothEnabled"

        /** Time the owner has to authenticate after radio loss (ADR-0016). */
        const val CHALLENGE_MS = 30_000L

        /** Window to see the anchor again after leaving flight mode or recovering from DEGRADED. */
        const val REVALIDATION_MS = 60_000L

        /** A declared flight/sleep mode is bounded; afterwards the owner is challenged again. */
        const val FLIGHT_MAX_SECONDS = 24L * 60 * 60
        const val FIND_WATCH_MS = 8_000L
        const val REJECTION_NOTE_INTERVAL_MS = 10L * 60 * 1000
        const val FLIGHT_MESSAGE = "FLIGHT MODE: separation from the trusted device is NOT monitored"
        const val WATCH_ACK_TIMEOUT_MS = 4_000L
        const val RULE_FIX_MAX_AGE_MS = 10 * 60_000L
        const val WATCH_MAX_ATTEMPTS = 3
        const val ARMING_TIMEOUT_MS = 20_000L
        const val HEALTH_INTERVAL_MS = 30_000L
        const val REFRESH_RESPONSE_TIMEOUT_MS = 5_000L
        const val WAKE_MARGIN_MS = 10_000L
        const val ALARM_WAKE_HOLD_MS = 120_000L
        const val COUNTDOWN_TICK_MS = 200L
        const val MAX_LISTEN_RETRIES = 4
        const val LISTEN_RETRY_STEP_MS = 750L
    }
}


private class CountingWakeLock(
    private val inner: WakeLockPort,
    private val clock: MonotonicClock,
    private val power: () -> PowerStats,
) : WakeLockPort {
    override fun acquire(maxHoldMs: Long) {
        power().wakeLockAcquired(clock.elapsedMs())
        inner.acquire(maxHoldMs)
    }

    override fun release() {
        power().wakeLockReleased(clock.elapsedMs())
        inner.release()
    }
}
