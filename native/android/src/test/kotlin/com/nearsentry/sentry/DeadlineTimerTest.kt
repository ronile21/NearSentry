package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadlineTimerTest {
    private val time = VirtualTime()
    private val timer = DeadlineTimer(time, time)

    @Test
    fun firesExactlyAtDeadline() {
        var fired = 0
        timer.start(time.elapsedMs() + 3_000) { fired++ }
        time.advance(2_999)
        assertEquals(0, fired)
        time.advance(1)
        assertEquals(1, fired)
        assertFalse(timer.isRunning)
    }

    /** Regression F-01: deep sleep before the grace period must not delay the deadline. */
    @Test
    fun deepSleepBeforeStartDoesNotShiftDeadline() {
        time.deepSleep(6 * 60 * 60 * 1000L)
        var fired = 0
        timer.start(time.elapsedMs() + 3_000) { fired++ }
        time.advance(3_000)
        assertEquals(1, fired)
    }

    /** The CPU slept past the deadline: the deadline is reached as soon as it wakes. */
    @Test
    fun deepSleepAcrossDeadlineFiresOnNextWakeup() {
        var fired = 0
        timer.start(time.elapsedMs() + 3_000) { fired++ }
        time.deepSleep(60_000)
        time.advance(1)
        // The scheduler's own (uptime) delay has not elapsed yet; it fires when due,
        // and the monotonic check then confirms the deadline was crossed.
        time.advance(3_000)
        assertEquals(1, fired)
    }

    @Test
    fun earlyWakeupReArmsForRemainingTime() {
        var fired = 0
        val deadline = time.elapsedMs() + 5_000
        timer.start(deadline) { fired++ }
        // Scheduler wakes at 2s; monotonic clock says 3s remain: must re-arm, not fire.
        time.advance(2_000)
        assertEquals(0, fired)
        assertTrue(timer.isRunning)
        time.advance(3_000)
        assertEquals(1, fired)
    }

    @Test
    fun cancelPreventsFiring() {
        var fired = 0
        timer.start(time.elapsedMs() + 1_000) { fired++ }
        timer.cancel()
        time.advance(5_000)
        assertEquals(0, fired)
        assertFalse(timer.isRunning)
    }

    @Test
    fun restartSupersedesPreviousDeadline() {
        val fired = mutableListOf<String>()
        timer.start(time.elapsedMs() + 1_000) { fired += "first" }
        timer.start(time.elapsedMs() + 4_000) { fired += "second" }
        time.advance(1_500)
        assertTrue(fired.isEmpty())
        time.advance(2_500)
        assertEquals(listOf("second"), fired)
    }

    @Test
    fun pastDeadlineFiresImmediately() {
        var fired = 0
        timer.start(time.elapsedMs() - 10) { fired++ }
        time.runPending()
        assertEquals(1, fired)
    }
}
