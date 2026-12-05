package com.nearsentry.sentry

/**
 * 0.1.0.2 - optional Bluetooth signal evidence.
 *
 * RSSI is a noisy radio-signal indicator, never a distance (AGENTS.md). Nothing in this file
 * converts a signal level to metres. The Garmin Connect IQ companion API used by this project does
 * not document an RSSI value for the connected watch, so on the supported hardware the capability
 * is expected to be [SignalCapability.UNAVAILABLE] (unverified on the Fenix 7X). The pipeline is
 * adapter-agnostic: any anchor monitor that fills [AnchorObservation.rssi] turns it on, and the
 * disconnect-only protection (the deadline-enforced baseline) is unchanged either way.
 */
enum class SignalCapability { UNAVAILABLE, AVAILABLE }

enum class SignalQuality { UNKNOWN, STALE, POOR, FAIR, GOOD }

enum class SignalTrend { UNKNOWN, STABLE, WEAKENING, STRENGTHENING }

data class SignalSample(
    val timestampMs: Long,
    val rssiDbm: Int,
    val source: String,
)

data class SignalState(
    val capability: SignalCapability,
    val quality: SignalQuality,
    val trend: SignalTrend,
    /** Median-filtered, calibration-corrected level; a signal level, not a distance. */
    val filteredDbm: Double?,
    val ageMs: Long?,
    val sampleCount: Int,
    val rejectedSamples: Int,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "capability" to capability.name.lowercase(),
        "quality" to quality.name.lowercase(),
        "trend" to trend.name.lowercase(),
        "filteredDbm" to filteredDbm,
        "ageMs" to ageMs,
        "sampleCount" to sampleCount,
        "rejectedSamples" to rejectedSamples,
    )

    companion object {
        val UNAVAILABLE = SignalState(
            capability = SignalCapability.UNAVAILABLE,
            quality = SignalQuality.UNKNOWN,
            trend = SignalTrend.UNKNOWN,
            filteredDbm = null,
            ageMs = null,
            sampleCount = 0,
            rejectedSamples = 0,
        )
    }
}

/**
 * Filters timestamped RSSI samples. Rejects out-of-order, duplicate and physically implausible
 * samples (counted, never silently dropped), reports staleness explicitly, and exposes a trend
 * instead of an instantaneous value.
 *
 * @param calibrationOffsetDb per-adapter correction added to every sample
 */
class SignalProcessor(
    private val calibrationOffsetDb: Int = 0,
    private val window: Int = 9,
    private val staleAfterMs: Long = 10_000,
    private val trendThresholdDb: Double = 4.0,
) {
    private val samples = ArrayDeque<SignalSample>()
    private var rejected = 0
    private var lastTimestamp = Long.MIN_VALUE

    init {
        require(window >= 3) { "window must hold at least 3 samples" }
    }

    /** Returns false (and counts the sample as rejected) if it cannot be used. */
    fun add(sample: SignalSample): Boolean {
        if (sample.rssiDbm !in PLAUSIBLE_RANGE || sample.timestampMs <= lastTimestamp) {
            rejected++
            return false
        }
        lastTimestamp = sample.timestampMs
        samples.addLast(sample.copy(rssiDbm = sample.rssiDbm + calibrationOffsetDb))
        while (samples.size > window) samples.removeFirst()
        return true
    }

    fun clear() {
        samples.clear()
        lastTimestamp = Long.MIN_VALUE
    }

    fun state(nowMs: Long): SignalState {
        if (samples.isEmpty()) {
            return SignalState.UNAVAILABLE.copy(
                capability = if (rejected > 0) SignalCapability.AVAILABLE else SignalCapability.UNAVAILABLE,
                rejectedSamples = rejected,
            )
        }
        val age = (nowMs - samples.last().timestampMs).coerceAtLeast(0)
        val filtered = median(samples.map { it.rssiDbm.toDouble() })
        val quality = when {
            age > staleAfterMs -> SignalQuality.STALE
            filtered >= GOOD_DBM -> SignalQuality.GOOD
            filtered >= FAIR_DBM -> SignalQuality.FAIR
            else -> SignalQuality.POOR
        }
        return SignalState(
            capability = SignalCapability.AVAILABLE,
            quality = quality,
            trend = if (age > staleAfterMs) SignalTrend.UNKNOWN else trend(),
            filteredDbm = filtered,
            ageMs = age,
            sampleCount = samples.size,
            rejectedSamples = rejected,
        )
    }

    private fun trend(): SignalTrend {
        if (samples.size < 6) return SignalTrend.UNKNOWN
        val values = samples.map { it.rssiDbm.toDouble() }
        val half = values.size / 2
        val older = median(values.subList(0, half))
        val newer = median(values.subList(values.size - half, values.size))
        return when {
            newer - older <= -trendThresholdDb -> SignalTrend.WEAKENING
            newer - older >= trendThresholdDb -> SignalTrend.STRENGTHENING
            else -> SignalTrend.STABLE
        }
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    companion object {
        val PLAUSIBLE_RANGE = -127..0
        const val GOOD_DBM = -70.0
        const val FAIR_DBM = -85.0
    }
}
