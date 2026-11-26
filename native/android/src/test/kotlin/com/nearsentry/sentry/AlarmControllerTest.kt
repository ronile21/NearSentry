package com.nearsentry.sentry

import android.app.NotificationManager
import android.content.Context
import android.os.Vibrator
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
class AlarmControllerTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager
    private lateinit var controller: AlarmController

    private val settings = SentrySettings(
        onboardingComplete = true,
        graceSeconds = 3,
        soundEnabled = true,
        vibrationEnabled = true,
        telemetryRetention = 250,
        simulationMode = false,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        controller = AlarmController(context)
    }

    private fun alarmNotification() =
        shadowOf(manager).getNotification(AlarmController.ALARM_NOTIFICATION_ID)

    @Test
    fun startPostsAFullScreenAlarmNotificationAndMarksActive() {
        controller.start(settings)
        assertTrue(controller.isActive())
        val notification = alarmNotification()
        assertNotNull(notification)
        assertNotNull("full-screen intent must be set", notification.fullScreenIntent)
        assertTrue(notification.extras.getString("android.title").orEmpty().contains("alarm"))
        assertTrue(
            "alarm must not be swipe-dismissible",
            notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0,
        )
    }

    @Test
    fun startIsIdempotent() {
        controller.start(settings)
        val first = shadowOf(manager).size()
        controller.start(settings)
        controller.start(settings)
        assertEquals(first, shadowOf(manager).size())
        assertTrue(controller.isActive())
    }

    @Test
    fun stopCancelsTheNotificationAndIsIdempotent() {
        controller.start(settings)
        controller.stop()
        assertFalse(controller.isActive())
        assertNull(alarmNotification())
        controller.stop() // no crash, no effect
        assertFalse(controller.isActive())
    }

    @Test
    fun stopWithoutStartDoesNothing() {
        controller.stop()
        assertFalse(controller.isActive())
    }

    @Test
    fun vibrationFollowsTheSetting() {
        val vibrator = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
            as android.os.VibratorManager
        controller.start(settings.copy(vibrationEnabled = true))
        assertTrue(shadowOf(vibrator.defaultVibrator as Vibrator).isVibrating)
        controller.stop()
        assertFalse(shadowOf(vibrator.defaultVibrator as Vibrator).isVibrating)
    }

    @Test
    fun vibrationDisabledSettingIsHonoured() {
        val vibrator = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
            as android.os.VibratorManager
        controller.start(settings.copy(vibrationEnabled = false, soundEnabled = false))
        assertFalse(shadowOf(vibrator.defaultVibrator as Vibrator).isVibrating)
        assertNotNull("notification still shows with effects disabled", alarmNotification())
    }

    @Test
    fun alarmRaisesAndRestoresTheAlarmStreamVolume() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        audio.setStreamVolume(android.media.AudioManager.STREAM_ALARM, 2, 0)
        controller.start(settings)
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
        assertEquals(max, audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM))
        controller.stop()
        assertEquals(2, audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM))
    }

    @Test
    fun channelsAreCreatedWithTheExpectedImportance() {
        val alarm = manager.getNotificationChannel(AlarmController.ALARM_CHANNEL)
        val monitoring = manager.getNotificationChannel(AlarmController.MONITORING_CHANNEL)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarm.importance)
        assertEquals(NotificationManager.IMPORTANCE_LOW, monitoring.importance)
    }
}
