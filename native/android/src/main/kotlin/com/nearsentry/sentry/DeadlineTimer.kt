package com.nearsentry.sentry

/**
 * One-shot timer whose deadline lives in the monotonic clock domain.
 *
 * Android scheduler delays are measured on a clock that stops during deep
 * sleep, while grace deadlines are measured on `elapsedRealtime`. Mixing the two
 * (as `Handler.postAtTime` with an elapsed value does) shifts the alarm by the
 * total deep-sleep time since boot. This timer therefore only ever asks the
 * scheduler for a *relative* delay, and on every wake-up re-checks the monotonic
 * clock: an early wake-up re-arms for the remaining time, a late wake-up fires
 * immediately.
 */
class DeadlineTimer(
    private val clock: MonotonicClock,
    private val scheduler: TaskScheduler,
) {
    private var handle: Cancellable? = null
    private var generation = 0

    val isRunning: Boolean get() = handle != null

    fun start(deadlineElapsedMs: Long, onExpired: () -> Unit) {
        cancel()
        arm(deadlineElapsedMs, ++generation, onExpired)
    }

    fun cancel() {
        generation++
        handle?.cancel()
        handle = null
    }

    private fun arm(deadline: Long, owner: Int, onExpired: () -> Unit) {
        val remaining = (deadline - clock.elapsedMs()).coerceAtLeast(0)
        handle = scheduler.postDelayed(remaining) {
            if (owner != generation) return@postDelayed
            if (deadline - clock.elapsedMs() <= 0) {
                handle = null
                onExpired()
            } else {
                arm(deadline, owner, onExpired)
            }
        }
    }
}
