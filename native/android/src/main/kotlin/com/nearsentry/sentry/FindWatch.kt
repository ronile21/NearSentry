package com.nearsentry.sentry

/**
 * 0.1.0.34 - outcome of one "find my watch" request. An ACK proves that the watch app received the request, never that
 * it was heard or felt, and a request that is not answered in time is reported as unconfirmed.
 */
class FindWatchTracker(
    private val clock: MonotonicClock,
    scheduler: TaskScheduler,
    private val changed: () -> Unit,
) {
    enum class Phase { IDLE, REQUESTING, ACKNOWLEDGED, UNAVAILABLE, UNCONFIRMED, FINISHED }

    private val timer = DeadlineTimer(clock, scheduler)
    private var startedMs: Long? = null
    private var seq = -1
    var phase = Phase.IDLE
        private set
    var detail: String? = null
        private set

    /** False when the previous request is still too recent (rate limit). */
    fun mayStart(): Boolean = startedMs?.let { clock.elapsedMs() - it >= MIN_INTERVAL_MS } ?: true

    fun started(requestSeq: Int) {
        startedMs = clock.elapsedMs()
        seq = requestSeq
        set(Phase.REQUESTING, null)
        timer.start(clock.elapsedMs() + ACK_TIMEOUT_MS) { set(Phase.UNCONFIRMED, null) }
    }

    /** Transport result reported by Connect IQ before any ACK. */
    fun onTransport(requestSeq: Int, status: String) {
        if (requestSeq != seq || phase != Phase.REQUESTING || status == "watch:message_success") return
        timer.cancel()
        set(Phase.UNAVAILABLE, status.removePrefix("watch:"))
    }

    fun onAck(ackSeq: Int?, status: String) {
        if (ackSeq != seq || (phase != Phase.REQUESTING && phase != Phase.UNCONFIRMED)) return
        if (status.startsWith("refused") || status == "auth_rejected") {
            timer.cancel()
            set(Phase.UNAVAILABLE, status)
            return
        }
        set(Phase.ACKNOWLEDGED, status)
        timer.start(clock.elapsedMs() + ProtectionCoordinator.FIND_WATCH_MS) { set(Phase.FINISHED, null) }
    }

    fun stopped() {
        timer.cancel()
        if (phase != Phase.IDLE) set(Phase.FINISHED, "cancelled")
    }

    private fun set(next: Phase, why: String?) {
        phase = next
        detail = why
        changed()
    }

    fun status(): Map<String, Any?> = mapOf("phase" to phase.name.lowercase(), "detail" to detail)

    companion object {
        const val MIN_INTERVAL_MS = 5_000L
        const val ACK_TIMEOUT_MS = 10_000L
    }
}
