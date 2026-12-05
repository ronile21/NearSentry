package com.nearsentry.sentry

/**
 * 0.1.0.6 - capability-gated motion evidence.
 *
 * Motion is only context: "the phone is being carried while the link is lost" raises risk, "the
 * phone is perfectly still" lowers it a little. No motion reading can override a confirmed
 * separation (ADR-0017). Missing, stale or conflicting readings are [MotionState.UNKNOWN] and never
 * reduce risk.
 */
enum class MotionState { UNKNOWN, STATIONARY, MOVING }

enum class MotionCapability { UNAVAILABLE, AVAILABLE }

data class MotionSample(val timestampMs: Long, val magnitude: Float)

data class MotionEvidence(
    val phone: MotionState,
    /**
     * Always [MotionState.UNKNOWN] on the Fenix 7X: Connect IQ watch apps can only read sensors in
     * the foreground, so no background watch motion is promised (GARMIN_WATCH_RUNTIME.md).
     */
    val watch: MotionState,
    val capability: MotionCapability,
    val ageMs: Long?,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "phone" to phone.name.lowercase(),
        "watch" to watch.name.lowercase(),
        "capability" to capability.name.lowercase(),
        "ageMs" to ageMs,
    )

    companion object {
        val UNKNOWN = MotionEvidence(
            MotionState.UNKNOWN,
            MotionState.UNKNOWN,
            MotionCapability.UNAVAILABLE,
            null,
        )
    }
}

/**
 * Classifies acceleration-magnitude windows. Variance of the magnitude (m/s^2)^2 is
 * orientation-independent, so the phone's mounting does not matter. Hysteresis avoids flapping.
 */
class MotionClassifier(
    private val windowMs: Long = 5_000,
    private val minSamples: Int = 10,
    private val staleAfterMs: Long = 15_000,
    private val stationaryBelow: Double = 0.02,
    private val movingAbove: Double = 0.30,
) {
    private val samples = ArrayDeque<MotionSample>()
    private var last = MotionState.UNKNOWN

    fun add(sample: MotionSample) {
        if (samples.isNotEmpty() && sample.timestampMs <= samples.last().timestampMs) return
        samples.addLast(sample)
        while (samples.isNotEmpty() && sample.timestampMs - samples.first().timestampMs > windowMs) {
            samples.removeFirst()
        }
    }

    fun clear() {
        samples.clear()
        last = MotionState.UNKNOWN
    }

    fun phoneState(nowMs: Long): MotionState {
        val newest = samples.lastOrNull()
        if (newest == null || nowMs - newest.timestampMs > staleAfterMs || samples.size < minSamples) {
            last = MotionState.UNKNOWN
            return last
        }
        val mean = samples.map { it.magnitude.toDouble() }.average()
        val variance = samples.map { (it.magnitude - mean) * (it.magnitude - mean) }.average()
        last = when {
            variance >= movingAbove -> MotionState.MOVING
            variance <= stationaryBelow -> MotionState.STATIONARY
            // Between the thresholds: keep the previous definite answer, otherwise unknown.
            else -> if (last == MotionState.UNKNOWN) MotionState.UNKNOWN else last
        }
        return last
    }

    fun lastSampleAgeMs(nowMs: Long): Long? = samples.lastOrNull()?.let { (nowMs - it.timestampMs).coerceAtLeast(0) }
}

/** Platform port: produces acceleration magnitude samples. */
interface MotionSource {
    fun capability(): MotionCapability
    fun start(listener: (MotionSample) -> Unit)
    fun stop()
}

object NoMotionSource : MotionSource {
    override fun capability() = MotionCapability.UNAVAILABLE
    override fun start(listener: (MotionSample) -> Unit) = Unit
    override fun stop() = Unit
}
