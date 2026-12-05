package com.nearsentry.sentry

/**
 * 0.1.0.3 / 0.1.0.4 - link evidence, transient-loss assessment and loss classification.
 *
 * Everything here is ADVISORY. It never decides that an alarm is not needed: the configured grace
 * deadline (and the bounded, opt-in extension in [GracePolicy]) stay the only things that
 * postpone an alarm, and an unknown assessment never prevents one (ADR-0017).
 */
enum class LossClass { ABRUPT, GRADUAL, UNKNOWN }

data class LossAssessment(
    val lossClass: LossClass,
    /** The loss looks like a radio hiccup: the link was stable and flapped recently. */
    val transientSuspected: Boolean,
    val reasons: List<String>,
    val stableBeforeLossMs: Long?,
    val recentLossCount: Int,
    val signalTrend: SignalTrend,
    val signalQuality: SignalQuality,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "lossClass" to lossClass.name.lowercase(),
        "transientSuspected" to transientSuspected,
        "reasons" to reasons,
        "stableBeforeLossMs" to stableBeforeLossMs,
        "recentLossCount" to recentLossCount,
        "signalTrend" to signalTrend.name.lowercase(),
        "signalQuality" to signalQuality.name.lowercase(),
    )

    companion object {
        val NONE = LossAssessment(
            lossClass = LossClass.UNKNOWN,
            transientSuspected = false,
            reasons = emptyList(),
            stableBeforeLossMs = null,
            recentLossCount = 0,
            signalTrend = SignalTrend.UNKNOWN,
            signalQuality = SignalQuality.UNKNOWN,
        )
    }
}

/** Tracks presence changes in the monotonic domain. Pure: all time is passed in. */
class LinkEvidence(
    private val flapWindowMs: Long = 60_000,
    private val maxHistory: Int = 32,
) {
    private var present: Boolean? = null
    private var lastChangeMs = 0L
    private val lossTimestamps = ArrayDeque<Long>()
    private var stableBeforeLoss: Long? = null

    /** Records a definite observation. UNKNOWN observations must not be fed in. */
    fun onPresence(isPresent: Boolean, nowMs: Long) {
        if (present == isPresent) return
        if (present == true && !isPresent) {
            stableBeforeLoss = (nowMs - lastChangeMs).coerceAtLeast(0)
            lossTimestamps.addLast(nowMs)
            while (lossTimestamps.size > maxHistory) lossTimestamps.removeFirst()
        }
        present = isPresent
        lastChangeMs = nowMs
    }

    fun reset() {
        present = null
        lastChangeMs = 0
        lossTimestamps.clear()
        stableBeforeLoss = null
    }

    /** Number of losses (including the current one) within the flap window. */
    fun recentLosses(nowMs: Long): Int = lossTimestamps.count { nowMs - it <= flapWindowMs }

    fun stableBeforeLossMs(): Long? = stableBeforeLoss

    /** Milliseconds the link has been continuously present, or null when absent/unknown. */
    fun stablePresentMs(nowMs: Long): Long? =
        if (present == true) (nowMs - lastChangeMs).coerceAtLeast(0) else null
}

object LossClassifier {
    /** A link that was solidly present this long before the loss is not a "hiccup" candidate. */
    const val STABLE_LINK_MS = 30_000L

    fun assess(evidence: LinkEvidence, signal: SignalState, nowMs: Long): LossAssessment {
        val reasons = ArrayList<String>()
        val recent = evidence.recentLosses(nowMs)
        val stable = evidence.stableBeforeLossMs()
        val signalFresh = signal.capability == SignalCapability.AVAILABLE &&
            signal.quality != SignalQuality.STALE &&
            signal.quality != SignalQuality.UNKNOWN

        val lossClass = when {
            !signalFresh -> {
                reasons += "no_fresh_signal_evidence"
                LossClass.UNKNOWN
            }
            signal.trend == SignalTrend.WEAKENING || signal.quality == SignalQuality.POOR -> {
                reasons += "signal_weakened_before_loss"
                LossClass.GRADUAL
            }
            signal.trend == SignalTrend.STABLE &&
                (signal.quality == SignalQuality.GOOD || signal.quality == SignalQuality.FAIR) -> {
                reasons += "signal_stable_then_lost"
                LossClass.ABRUPT
            }
            else -> {
                reasons += "signal_evidence_inconclusive"
                LossClass.UNKNOWN
            }
        }

        // Transient: the link flapped (>=2 losses in the window) but had been solid before this loss.
        // One isolated loss is never called transient: that would be exactly a real separation.
        val transient = recent >= 2 && stable != null && stable >= MIN_STABLE_FOR_TRANSIENT_MS
        if (transient) reasons += "link_flapping_after_stable_period"
        if (recent >= 2 && !transient) reasons += "link_flapping_without_stable_period"

        return LossAssessment(
            lossClass = lossClass,
            transientSuspected = transient,
            reasons = reasons,
            stableBeforeLossMs = stable,
            recentLossCount = recent,
            signalTrend = signal.trend,
            signalQuality = signal.quality,
        )
    }

    const val MIN_STABLE_FOR_TRANSIENT_MS = 1_000L
}
