package com.nearsentry.sentry

import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidAdaptersTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    @Test
    fun handlerSchedulerRunsTasksOnTheMainLooperAndHonoursCancel() {
        val scheduler = HandlerTaskScheduler()
        var ran = 0
        scheduler.postDelayed(100) { ran++ }
        val cancelled = scheduler.postDelayed(100) { ran += 100 }
        cancelled.cancel()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150))
        assertEquals(1, ran)
    }

    @Test
    fun monitoringNotificationNeverClaimsProtectionWhenDegraded() {
        val titles = NativeProtectionState.values().associateWith {
            MonitoringNotification.build(context, it, "msg")
                .extras.getString("android.title").orEmpty()
        }
        assertTrue(titles.getValue(NativeProtectionState.PROTECTED).contains("active"))
        assertFalse(titles.getValue(NativeProtectionState.DEGRADED).contains("active"))
        assertTrue(titles.getValue(NativeProtectionState.DEGRADED).contains("DEGRADED"))
        assertTrue(titles.getValue(NativeProtectionState.ALARM).contains("ALARM"))
        assertEquals(NativeProtectionState.values().size, titles.values.toSet().size)
    }

    @Test
    fun degradedNotificationIsPostedAndCleared() {
        val notifier = AndroidHealthNotifier(context)
        notifier.degraded("bluetooth_off")
        val posted = shadowOf(manager).getNotification(AndroidHealthNotifier.DEGRADED_NOTIFICATION_ID)
        assertNotNull(posted)
        assertTrue(posted.extras.getString("android.text").orEmpty().contains("bluetooth_off"))
        assertTrue(
            posted.extras.getString("android.title").orEmpty().contains("NOT protecting"),
        )
        notifier.clearDegraded()
        assertNull(shadowOf(manager).getNotification(AndroidHealthNotifier.DEGRADED_NOTIFICATION_ID))
    }

    @Test
    fun statusNotificationReplacesTheMonitoringNotification() {
        val notifier = AndroidHealthNotifier(context)
        notifier.showStatus(NativeProtectionState.PROTECTED, "healthy")
        notifier.showStatus(NativeProtectionState.DEGRADED, "bad")
        val posted = shadowOf(manager).getNotification(AlarmController.MONITORING_NOTIFICATION_ID)
        assertTrue(posted.extras.getString("android.title").orEmpty().contains("DEGRADED"))
    }

    @Test
    fun partialWakeLockIsAcquiredAndReleased() {
        val lock = PartialWakeLock(context)
        lock.acquire(5_000)
        assertTrue(org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock().isHeld)
        lock.release()
        assertFalse(org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock().isHeld)
        lock.release() // idempotent
    }

    @Test
    fun healthTickerIsIdempotentAndRegistersADozeCapableAlarm() {
        val scheduler = HandlerTaskScheduler()
        val ticker = AndroidHealthTicker(context, scheduler, alarmIntervalMs = 1_000)
        var ticks = 0
        ticker.start(500) { ticks++ }
        ticker.start(500) { ticks++ } // second start must not double the loop
        val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager)
        assertEquals(1, alarms.scheduledAlarms.size)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_100))
        assertEquals(2, ticks)
        ticker.stop()
        assertEquals(0, alarms.scheduledAlarms.size)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2_000))
        assertEquals(2, ticks)
    }

    @Test
    fun failingPrerequisitesAreNamedWhenPermissionsAreMissing() {
        val checker = PrerequisiteChecker(context)
        val failing = checker.failingRequired()
        // Robolectric default: Bluetooth adapter absent/disabled, notifications permission not granted.
        assertTrue(failing.contains("bluetoothEnabled"))
        val ids = checker.snapshot().map { it["id"] }
        assertTrue(ids.containsAll(listOf("bluetoothPermission", "notificationPermission", "fullScreenIntent")))
    }
}
