package com.nearsentry.sentry

import org.json.JSONObject

/**
 * 0.1.0.44 - local reliability analytics. Counters and durations only, stored on the device, never uploaded
 * (no network permission is used by this module) and resettable via the DELETE_DATA authorization.
 * Numbers describe THIS phone/watch pair; they are not distances and not proof of protection.
 */
class ReliabilityStats(private val store: SentryStore) {
    data class Totals(
        val armedMs: Long = 0, val protectedMs: Long = 0, val degradedMs: Long = 0,
        val graceEntries: Long = 0, val graceRecovered: Long = 0, val graceRecoveredMsSum: Long = 0,
        val alarms: Long = 0, val degradations: Long = 0, val challenges: Long = 0,
    )

    private var totals = load()
    private var lastState: NativeProtectionState = NativeProtectionState.DISARMED
    private var lastAtMs = 0L
    private var graceStartedAtMs = 0L

    private fun load(): Totals = try {
        val j = JSONObject(store.blob(KEY) ?: "{}")
        Totals(j.optLong("armed"), j.optLong("prot"), j.optLong("deg"), j.optLong("graceN"),
            j.optLong("graceRec"), j.optLong("graceRecMs"), j.optLong("alarms"), j.optLong("degN"), j.optLong("chal"))
    } catch (_: Exception) { Totals() }

    /** Called on every state change with the monotonic time; also accounts the time spent in the previous state. */
    fun onTransition(next: NativeProtectionState, nowMs: Long) {
        accountUntil(nowMs)
        var t = totals
        if (next != lastState) {
            if (next == NativeProtectionState.GRACE) { t = t.copy(graceEntries = t.graceEntries + 1); graceStartedAtMs = nowMs }
            if (lastState == NativeProtectionState.GRACE && next == NativeProtectionState.PROTECTED) {
                t = t.copy(graceRecovered = t.graceRecovered + 1, graceRecoveredMsSum = t.graceRecoveredMsSum + (nowMs - graceStartedAtMs).coerceAtLeast(0))
            }
            if (next == NativeProtectionState.ALARM) t = t.copy(alarms = t.alarms + 1)
            if (next == NativeProtectionState.DEGRADED) t = t.copy(degradations = t.degradations + 1)
            if (next == NativeProtectionState.CHALLENGE) t = t.copy(challenges = t.challenges + 1)
        }
        totals = t
        lastState = next
        lastAtMs = nowMs
        persist()
    }

    private fun accountUntil(nowMs: Long) {
        val span = if (lastAtMs == 0L) 0L else (nowMs - lastAtMs).coerceAtLeast(0)
        if (span == 0L) return
        var t = totals
        when (lastState) {
            NativeProtectionState.DISARMED -> Unit
            NativeProtectionState.PROTECTED -> t = t.copy(armedMs = t.armedMs + span, protectedMs = t.protectedMs + span)
            NativeProtectionState.DEGRADED -> t = t.copy(armedMs = t.armedMs + span, degradedMs = t.degradedMs + span)
            else -> t = t.copy(armedMs = t.armedMs + span)
        }
        totals = t
    }

    private fun persist() {
        val t = totals
        store.saveBlob(KEY, JSONObject().put("armed", t.armedMs).put("prot", t.protectedMs).put("deg", t.degradedMs)
            .put("graceN", t.graceEntries).put("graceRec", t.graceRecovered).put("graceRecMs", t.graceRecoveredMsSum)
            .put("alarms", t.alarms).put("degN", t.degradations).put("chal", t.challenges).toString())
    }

    fun reset() { totals = Totals(); persist() }

    fun report(nowMs: Long): Map<String, Any?> {
        accountUntil(nowMs); lastAtMs = nowMs
        val t = totals
        return mapOf(
            "armedMs" to t.armedMs, "protectedMs" to t.protectedMs, "degradedMs" to t.degradedMs,
            "protectedRatio" to if (t.armedMs > 0) t.protectedMs.toDouble() / t.armedMs else null,
            "graceEntries" to t.graceEntries, "graceRecovered" to t.graceRecovered,
            "recoveredRatio" to if (t.graceEntries > 0) t.graceRecovered.toDouble() / t.graceEntries else null,
            "meanRecoveryMs" to if (t.graceRecovered > 0) t.graceRecoveredMsSum / t.graceRecovered else null,
            "alarms" to t.alarms, "degradations" to t.degradations, "challenges" to t.challenges,
        )
    }

    companion object { const val KEY = "reliability" }
}

/**
 * 0.1.0.44: per-incident metrics over a chosen window, computed from the stored incidents. Every number carries its
 * sample size, and an incident the owner never judged stays "unlabelled"; it is not guessed to be real or false.
 */
object IncidentMetrics {
    /** Bump when a definition below changes, so two reports are only compared when the versions match. */
    const val DEFINITION_VERSION = 1

    fun report(incidents: List<Incident>, nowEpochSeconds: Long, days: Int, capacity: Int): Map<String, Any?> {
        val since = if (days <= 0) 0L else nowEpochSeconds - days * 86_400L
        val scope = incidents.filter { !it.open && it.startedEpochSeconds >= since }
        val recovered = scope.filter { it.outcome == "recovered" }
        val durations = recovered.mapNotNull { it.durationMs }.sorted()
        return mapOf(
            "definitionVersion" to DEFINITION_VERSION, "days" to days, "incidents" to scope.size,
            "recovered" to recovered.size, "reachedAlarm" to scope.count { it.stage == AlarmStage.FULL },
            "labelledFalse" to scope.count { it.label == "false_alarm" },
            "labelledReal" to scope.count { it.label == "real" },
            "unlabelled" to scope.count { it.label == null },
            "recoverySamples" to durations.size, "recoveryMissing" to recovered.size - durations.size,
            "recoveryMedianMs" to durations.getOrNull(durations.size / 2),
            "recoveryMaxMs" to durations.lastOrNull(),
            // The store is bounded: when full, older incidents of the window may already have been dropped.
            "historyFull" to (incidents.size >= capacity),
        )
    }
}

/** 0.1.0.45 - power counters. The monitoring cadence is NOT reduced to save battery while armed (ADR-0018). */
class PowerStats(private val store: SentryStore) {
    private var wakeLockMs = 0L
    private var wakeAcquiredAtMs = 0L
    private var healthTicks = 0L
    private var watchMessages = 0L
    private var sensorWindowMs = 0L

    init {
        runCatching {
            val j = JSONObject(store.blob(KEY) ?: "{}")
            wakeLockMs = j.optLong("wake"); healthTicks = j.optLong("ticks")
            watchMessages = j.optLong("msgs"); sensorWindowMs = j.optLong("sensor")
        }
    }

    fun wakeLockAcquired(nowMs: Long) { if (wakeAcquiredAtMs == 0L) wakeAcquiredAtMs = nowMs }
    fun wakeLockReleased(nowMs: Long) {
        if (wakeAcquiredAtMs != 0L) { wakeLockMs += (nowMs - wakeAcquiredAtMs).coerceAtLeast(0); wakeAcquiredAtMs = 0L; persist() }
    }
    fun healthTick() { healthTicks++ }
    fun watchMessage() { watchMessages++ }
    fun sensorActive(ms: Long) { sensorWindowMs += ms.coerceAtLeast(0) }

    fun persist() {
        store.saveBlob(KEY, JSONObject().put("wake", wakeLockMs).put("ticks", healthTicks)
            .put("msgs", watchMessages).put("sensor", sensorWindowMs).toString())
    }

    fun reset() { wakeLockMs = 0; healthTicks = 0; watchMessages = 0; sensorWindowMs = 0; persist() }

    fun report(nowMs: Long): Map<String, Any?> {
        val live = if (wakeAcquiredAtMs != 0L) (nowMs - wakeAcquiredAtMs).coerceAtLeast(0) else 0L
        return mapOf("wakeLockMs" to wakeLockMs + live, "healthTicks" to healthTicks, "watchMessages" to watchMessages,
            "sensorMs" to sensorWindowMs, "note" to "Counters only; battery drain is not measured by the app.")
    }

    companion object { const val KEY = "power" }
}

/** 0.1.0.46 - self-diagnostics: every finding says what is wrong, why it matters and what the owner can do. */
data class DiagnosticFinding(
    val id: String, val severity: String, val title: String, val guidance: String, val repair: String?,
) {
    fun toMap(): Map<String, Any?> =
        mapOf("id" to id, "severity" to severity, "title" to title, "guidance" to guidance, "repair" to repair)
}

data class DiagnosticInputs(
    val prerequisites: List<Map<String, Any?>>,
    val anchorEnrolled: Boolean,
    val watchAppStatus: String,
    val watchSync: String,
    val state: NativeProtectionState,
    val journalIntact: Boolean,
    val tamper: List<TamperFinding>,
    val signalCapability: String,
    val motionCapability: String,
    val locationCapability: String,
    val linkPaired: Boolean = false,
    val linkKeyLost: Boolean = false,
    val serviceHealthy: Boolean = true,
    val lastObservationAgeMs: Long? = null,
    val simulation: Boolean = false,
    val storageWritable: Boolean = true,
)

/** 0.1.0.46: one line per check, including the healthy ones. */
data class DiagnosticCheck(val id: String, val status: String, val reason: String) {
    fun toMap(epochSeconds: Long): Map<String, Any?> =
        mapOf("id" to id, "status" to status, "reason" to reason, "checkedEpochSeconds" to epochSeconds)
}

object SelfDiagnostics {
    private val REPAIRS = mapOf(
        "bluetoothPermission" to "open_app_permissions",
        "bluetoothEnabled" to "open_bluetooth_settings",
        "notificationPermission" to "open_notification_settings",
        "batteryOptimization" to "open_battery_settings",
        "fullScreenIntent" to "open_fullscreen_settings",
    )

    /** Transport results that prove the watch app is installed and reachable. */
    private fun watchReachable(status: String) =
        status in setOf("watch:message_success", "watch:ack_received", "watch:epoch_resynchronized", "installed") ||
            status.startsWith("watch:control_") || status.startsWith("watch:find_phone_")

    private fun watchUnknown(status: String) = status == "not_checked" || status == "watch:simulation_skipped"

    fun checks(input: DiagnosticInputs): List<DiagnosticCheck> {
        val out = input.prerequisites.map { p ->
            val ready = p["ready"] == true
            DiagnosticCheck(
                p["id"].toString(), if (ready) "healthy" else if (p["required"] == true) "unavailable" else "degraded",
                if (ready) "ready" else "not_ready",
            )
        }.toMutableList()
        val armed = input.state != NativeProtectionState.DISARMED
        fun add(id: String, status: String, reason: String) { out += DiagnosticCheck(id, status, reason) }

        add("enrollment", if (input.anchorEnrolled) "healthy" else "unavailable", if (input.anchorEnrolled) "enrolled" else "no_anchor")
        when {
            !armed -> add("service", "unknown", "protection_off")
            input.serviceHealthy -> add("service", "healthy", "running")
            else -> add("service", "unavailable", "not_running")
        }
        val age = input.lastObservationAgeMs
        when {
            input.simulation -> add("monitor", "unknown", "simulation_mode")
            !armed || age == null -> add("monitor", "unknown", "no_observation")
            age <= MONITOR_FRESH_MS -> add("monitor", "healthy", "fresh_observation")
            else -> add("monitor", "degraded", "stale_observation")
        }
        when {
            watchUnknown(input.watchAppStatus) -> add("watch_app", "unknown", "not_checked")
            watchReachable(input.watchAppStatus) -> add("watch_app", "healthy", "reachable")
            else -> add("watch_app", "degraded", input.watchAppStatus.removePrefix("watch:").take(40))
        }
        when (input.watchSync) {
            "confirmed" -> add("watch_sync", "healthy", "confirmed")
            "unconfirmed" -> add("watch_sync", "degraded", "unconfirmed")
            else -> add("watch_sync", "unknown", input.watchSync)
        }
        when {
            input.linkKeyLost -> add("link_auth", "unavailable", "key_lost")
            input.linkPaired -> add("link_auth", "healthy", "paired")
            else -> add("link_auth", "degraded", "not_paired")
        }
        add("storage", if (input.storageWritable) "healthy" else "unavailable", if (input.storageWritable) "read_back" else "write_failed")
        add("journal", if (input.journalIntact) "healthy" else "degraded", if (input.journalIntact) "intact" else "broken")
        for ((id, capability) in listOf("signal" to input.signalCapability, "motion" to input.motionCapability, "location" to input.locationCapability)) {
            add(id, if (capability == "available") "healthy" else if (capability == "no_permission") "unavailable" else "unsupported", capability)
        }
        return out
    }

    private const val MONITOR_FRESH_MS = 2 * ProtectionCoordinator.HEALTH_INTERVAL_MS + 5_000

    fun run(input: DiagnosticInputs): List<DiagnosticFinding> {
        val out = mutableListOf<DiagnosticFinding>()
        for (p in input.prerequisites) {
            if (p["ready"] == true) continue
            val id = p["id"].toString()
            val required = p["required"] == true
            out += DiagnosticFinding("prereq:$id", if (required) "high" else "low", (p["label"] ?: id).toString() + " is not ready",
                (p["detail"] ?: "").toString(), REPAIRS[id])
        }
        if (!input.anchorEnrolled) {
            out += DiagnosticFinding("anchor_missing", "high", "No trusted watch is enrolled", "Pick your Garmin watch in Setup.", "enroll_anchor")
        }
        if (input.watchAppStatus == "watch:auth_rejected") {
            out += DiagnosticFinding("link_rejected", "high", "The watch does not accept this phone's messages",
                "Pair the watch again under Tools, Secure watch link.", null)
        } else if (!watchUnknown(input.watchAppStatus) && !watchReachable(input.watchAppStatus)) {
            out += DiagnosticFinding("watch_app", "medium", "The watch app cannot be reached",
                "Install or reopen the NearSentry app on the watch (Garmin Connect IQ).", null)
        }
        if (input.linkKeyLost) {
            out += DiagnosticFinding("link_key_lost", "high", "The secure watch link lost its key",
                "Pair the watch again under Tools, Secure watch link.", null)
        } else if (!input.linkPaired && input.anchorEnrolled) {
            out += DiagnosticFinding("link_not_paired", "low", "Messages with the watch are not authenticated",
                "Pair the watch under Tools, Secure watch link.", null)
        }
        if (!input.storageWritable) {
            out += DiagnosticFinding("storage", "high", "Settings cannot be saved on this phone",
                "Free some storage space and run this check again.", null)
        }
        if (input.watchSync == "unconfirmed") {
            out += DiagnosticFinding("watch_unconfirmed", "medium", "The watch did not confirm the last command",
                "Keep the watch within range and open its NearSentry app; the phone retries automatically.", null)
        }
        if (input.state == NativeProtectionState.DEGRADED) {
            out += DiagnosticFinding("state_degraded", "high", "Protection is degraded", "Fix the items above, then arm again.", null)
        }
        if (!input.journalIntact) {
            out += DiagnosticFinding("journal_broken", "high", "Security journal integrity check failed",
                "Something modified the journal. Review recent changes and consider clearing it after review.", null)
        }
        for (t in input.tamper) {
            out += DiagnosticFinding("tamper:" + t.id, t.severity, "Possible tampering: " + t.id, t.detail, null)
        }
        // Capability lines are informational: unavailable evidence never means "protected".
        if (input.signalCapability == "unavailable") {
            out += DiagnosticFinding("signal_unavailable", "info", "Signal strength is not available",
                "Smart proximity hints are disabled; separation is still detected by the link loss.", null)
        }
        if (input.motionCapability == "unavailable") {
            out += DiagnosticFinding("motion_unavailable", "info", "Motion sensing is not available", "Motion hints are off.", null)
        }
        if (input.locationCapability != "available") {
            out += DiagnosticFinding("location_unavailable", "info", "Location is not available",
                "Location rules and last-known location are off.",
                if (input.locationCapability == "no_permission") "request_location_permission" else null)
        }
        return out.sortedBy { rank(it.severity) }
    }

    private fun rank(severity: String) = when (severity) { "high" -> 0; "medium" -> 1; "low" -> 2; else -> 3 }
}
