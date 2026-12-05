package com.nearsentry.sentry

/**
 * 0.1.0.11 - advisory watch early warning.
 *
 * A best-effort `WARN` message tells the watch that the link looks unstable BEFORE it is lost. It is
 * advisory: it never delays, replaces or suppresses the separation alarm, delivery is not
 * guaranteed (no ACK is awaited), and without signal evidence the only trigger is link flapping.
 */
data class EarlyWarning(val reason: String, val issuedAtMs: Long, val ttlMs: Long) {
    fun expiresAtMs(): Long = issuedAtMs + ttlMs
    fun remainingMs(nowMs: Long): Long = (expiresAtMs() - nowMs).coerceAtLeast(0)
}

class EarlyWarningPolicy(
    private val minIntervalMs: Long = 30_000,
    val ttlMs: Long = 10_000,
    private val flapThreshold: Int = 2,
) {
    private var lastIssuedMs: Long? = null

    /** Returns a warning to send now, or null (rate limited / nothing to warn about). */
    fun evaluate(
        nowMs: Long,
        protectedNow: Boolean,
        signal: SignalState,
        recentLosses: Int,
    ): EarlyWarning? {
        if (!protectedNow) return null
        val reason = when {
            signal.capability == SignalCapability.AVAILABLE && signal.quality == SignalQuality.POOR -> "signal_poor"
            signal.trend == SignalTrend.WEAKENING -> "signal_weakening"
            recentLosses >= flapThreshold -> "link_unstable"
            else -> return null
        }
        lastIssuedMs?.let { if (nowMs - it < minIntervalMs) return null }
        lastIssuedMs = nowMs
        return EarlyWarning(reason, nowMs, ttlMs)
    }

    fun reset() {
        lastIssuedMs = null
    }
}
