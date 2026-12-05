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
)

object SelfDiagnostics {
    private val REPAIRS = mapOf(
        "bluetoothPermission" to "open_app_permissions",
        "bluetoothEnabled" to "open_bluetooth_settings",
        "notificationPermission" to "open_notification_settings",
        "batteryOptimization" to "open_battery_settings",
        "fullScreenIntent" to "open_fullscreen_settings",
    )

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
        when (input.watchAppStatus) {
            "installed", "not_checked" -> Unit
            else -> out += DiagnosticFinding("watch_app", "medium", "Watch app status: ${input.watchAppStatus}",
                "Install or reopen the NearSentry app on the watch (Garmin Connect IQ).", "open_watch_help")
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
                "Location rules and last-known location are off.", "open_app_permissions")
        }
        return out.sortedBy { rank(it.severity) }
    }

    private fun rank(severity: String) = when (severity) { "high" -> 0; "medium" -> 1; "low" -> 2; else -> 3 }
}
