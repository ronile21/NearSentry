package com.nearsentry.sentry

import org.json.JSONArray
import org.json.JSONObject

/**
 * 0.1.0.5 - opt-in, bounded adaptive sensitivity.
 *
 * Learns ONE thing from the owner's own environment: how long benign link losses last (losses that
 * recovered by themselves inside the grace window, in PROTECTED context). From the 90th percentile it
 * derives a suggested extension for [GracePolicy]. It never learns from a loss that ended in an alarm
 * (an attack must not train the system to accept it), never exceeds the owner's maximum or the hard
 * cap, and falls back to nothing (no extension) when it has too little data or the stored
 * calibration is corrupt.
 */
data class Calibration(
    val version: Int = VERSION,
    /** Durations (ms) of the most recent benign losses, oldest first. */
    val benignLossMs: List<Long> = emptyList(),
    val updatedEpochSeconds: Long = 0,
) {
    fun toJson(): String = JSONObject()
        .put("version", version)
        .put("updatedEpochSeconds", updatedEpochSeconds)
        .put("benignLossMs", JSONArray(benignLossMs))
        .toString()

    companion object {
        const val VERSION = 1
        const val MAX_SAMPLES = 20

        /** Corrupt, empty or foreign-version data yields an empty calibration (safe default). */
        fun fromJson(raw: String?): Calibration {
            if (raw.isNullOrBlank()) return Calibration()
            return try {
                val json = JSONObject(raw)
                if (json.optInt("version", -1) != VERSION) return Calibration()
                val array = json.optJSONArray("benignLossMs") ?: JSONArray()
                val values = (0 until array.length()).mapNotNull { index ->
                    array.optLong(index, -1).takeIf { it in 1..GracePolicy.MAX_GRACE_MS }
                }.takeLast(MAX_SAMPLES)
                Calibration(VERSION, values, json.optLong("updatedEpochSeconds", 0))
            } catch (_: Exception) {
                Calibration()
            }
        }
    }
}

class AdaptiveCalibrator(initial: Calibration = Calibration()) {
    var calibration: Calibration = initial
        private set

    /**
     * @param durationMs how long the link was lost before it returned
     * @param endedInAlarm true when the loss ended in an alarm; such losses are never learned from
     */
    fun observeLoss(durationMs: Long, endedInAlarm: Boolean, wallEpochSeconds: Long): Boolean {
        if (endedInAlarm || durationMs <= 0 || durationMs > GracePolicy.MAX_GRACE_MS) return false
        val updated = (calibration.benignLossMs + durationMs).takeLast(Calibration.MAX_SAMPLES)
        calibration = calibration.copy(benignLossMs = updated, updatedEpochSeconds = wallEpochSeconds)
        return true
    }

    fun reset() {
        calibration = Calibration()
    }

    /**
     * Suggested total extension in ms (0 = none). The 90th percentile of benign losses plus a 500 ms
     * margin, minus the configured grace, clamped to [0, [maxMs]]. Needs at least [MIN_SAMPLES].
     */
    fun learnedExtensionMs(baseGraceMs: Long, maxMs: Long): Long {
        val values = calibration.benignLossMs
        if (values.size < MIN_SAMPLES) return 0
        val sorted = values.sorted()
        val p90 = sorted[((sorted.size - 1) * 0.9).toInt().coerceIn(0, sorted.size - 1)]
        return (p90 + 500 - baseGraceMs).coerceIn(0, maxMs.coerceIn(0, GracePolicy.MAX_EXTENSION_MS))
    }

    companion object {
        const val MIN_SAMPLES = 5
    }
}
