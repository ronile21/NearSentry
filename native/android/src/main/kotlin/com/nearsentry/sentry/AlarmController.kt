package com.nearsentry.sentry

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat

class AlarmController(
    private val context: Context,
) : AlarmEffects {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val alarmAudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    private val audioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(alarmAudioAttributes)
            .setOnAudioFocusChangeListener { change ->
                Log.i(TAG, "Audio focus changed: $change")
            }
            .build()

    private var mediaPlayer: MediaPlayer? = null
    private var active = false
    private var previousAlarmVolume: Int? = null
    private var audioFocusGranted = false
    private var volumePercent = 100
    private var locating = false
    private var previewing = false
    private val main = Handler(Looper.getMainLooper())
    private var flashing = false
    private var torchOn = false

    init {
        createChannels()
    }

    @Synchronized
    override fun start(settings: SentrySettings) {
        if (active) return
        active = true
        volumePercent = settings.alarmVolumePercent
        // The full alarm supersedes the pre-alarm notice and any locate/preview sound.
        notificationManager.cancel(PRE_ALARM_NOTIFICATION_ID)
        if (locating || previewing) {
            stopAlarmAudio()
            locating = false
            previewing = false
        }

        val fullScreenIntent = PendingIntent.getActivity(
            context,
            1001,
            Intent(context, AlarmActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, ALARM_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("NearSentry separation alarm")
            .setContentText("Your trusted device is no longer nearby.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .build()

        notificationManager.notify(ALARM_NOTIFICATION_ID, notification)

        if (settings.soundEnabled) {
            startAlarmAudio()
        } else {
            Log.i(TAG, "Alarm sound disabled by NearSentry settings")
        }

        if (settings.vibrationEnabled) {
            val effect = VibrationEffect.createWaveform(
                longArrayOf(0, 700, 250, 700, 250),
                1,
            )
            vibrator()?.vibrate(effect)
        }
    }

    @Synchronized
    override fun stop() {
        notificationManager.cancel(PRE_ALARM_NOTIFICATION_ID)
        flash(false)
        if (!active) return
        active = false

        stopAlarmAudio()
        vibrator()?.cancel()
        notificationManager.cancel(ALARM_NOTIFICATION_ID)
    }

    fun isActive(): Boolean = active

    /** 0.1.0.12: attention only - a heads-up notification and two short pulses, never sound. */
    @Synchronized
    override fun elevate(settings: SentrySettings) {
        if (active) return
        val intent = PendingIntent.getActivity(
            context, 1002,
            Intent(context, AlarmActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notificationManager.notify(
            PRE_ALARM_NOTIFICATION_ID,
            NotificationCompat.Builder(context, ALARM_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("NearSentry: trusted device is out of range")
                .setContentText("The alarm will start unless it comes back.")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOnlyAlertOnce(true)
                .setContentIntent(intent)
                .build(),
        )
        if (settings.vibrationEnabled) {
            vibrator()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1))
        }
    }

    /** 0.1.0.13: blink the camera torch while the alarm runs; silently unavailable on devices without one. */
    @Synchronized
    override fun flash(on: Boolean) {
        if (!on) {
            flashing = false
            main.removeCallbacks(torchBlink)
            setTorch(false)
            return
        }
        if (flashing) return
        flashing = true
        main.post(torchBlink)
    }

    private val torchBlink = object : Runnable {
        override fun run() {
            if (!flashing) return
            torchOn = !torchOn
            setTorch(torchOn)
            main.postDelayed(this, 400)
        }
    }

    private fun setTorch(on: Boolean) {
        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            manager.setTorchMode(id, on)
        } catch (error: Exception) {
            Log.w(TAG, "Torch unavailable: ${error.javaClass.simpleName}")
            flashing = false
        }
    }

    /** 0.1.0.33: ring the phone so the owner can find it. Never starts while a real alarm is active. */
    @Synchronized
    override fun locate(on: Boolean) {
        if (on) {
            if (active || locating) return
            locating = true
            startAlarmAudio()
        } else if (locating) {
            locating = false
            stopAlarmAudio()
        }
    }

    /** 0.1.0.13: three-second demonstration of the planned channels; no alarm notification. */
    @Synchronized
    override fun preview(settings: SentrySettings, flash: Boolean) {
        if (active || locating || previewing) return
        previewing = true
        volumePercent = settings.alarmVolumePercent
        if (settings.soundEnabled) startAlarmAudio()
        if (settings.vibrationEnabled) {
            vibrator()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), -1))
        }
        if (flash) flash(true)
        main.postDelayed({
            synchronized(this) {
                if (!previewing) return@postDelayed
                previewing = false
                stopAlarmAudio()
                vibrator()?.cancel()
                flash(false)
            }
        }, 3000)
    }

    private fun startAlarmAudio() {
        val focusResult = audioManager.requestAudioFocus(audioFocusRequest)
        audioFocusGranted = focusResult == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.i(TAG, "Audio focus request result: $focusResult")

        if (!audioManager.isVolumeFixed) {
            previousAlarmVolume =
                audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            val maxVolume =
                audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            // 0.1.0.8: the configured level, never below the validated floor.
            val target = (maxVolume * volumePercent.coerceIn(ConfigLimits.VOLUME_MIN, 100) / 100)
                .coerceIn(1, maxVolume)
            try {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_ALARM,
                    target,
                    0,
                )
                Log.i(
                    TAG,
                    "Alarm stream volume raised from $previousAlarmVolume to $maxVolume",
                )
            } catch (error: SecurityException) {
                Log.w(TAG, "Unable to raise alarm stream volume", error)
            }
        }

        val uri =
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (uri == null) {
            Log.e(TAG, "No system alarm or notification sound URI is available")
            return
        }

        try {
            mediaPlayer?.release()
            mediaPlayer =
                MediaPlayer().apply {
                    setAudioAttributes(alarmAudioAttributes)
                    setDataSource(context, uri)
                    isLooping = true
                    setVolume(1.0f, 1.0f)
                    prepare()
                    start()
                }
            Log.i(TAG, "Alarm audio started with URI: $uri")
        } catch (error: Exception) {
            Log.e(TAG, "Failed to start alarm audio", error)
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }

    private fun stopAlarmAudio() {
        try {
            mediaPlayer?.stop()
        } catch (_: IllegalStateException) {
        }
        mediaPlayer?.release()
        mediaPlayer = null

        if (audioFocusGranted) {
            audioManager.abandonAudioFocusRequest(audioFocusRequest)
            audioFocusGranted = false
        }

        val originalVolume = previousAlarmVolume
        previousAlarmVolume = null
        if (originalVolume != null && !audioManager.isVolumeFixed) {
            try {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_ALARM,
                    originalVolume,
                    0,
                )
                Log.i(TAG, "Alarm stream volume restored to $originalVolume")
            } catch (error: SecurityException) {
                Log.w(TAG, "Unable to restore alarm stream volume", error)
            }
        }
    }

    private fun vibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager)
                .defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun createChannels() {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                ALARM_CHANNEL,
                "NearSentry alarms",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Security separation alarms"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                MONITORING_CHANNEL,
                "NearSentry protection",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Persistent protection status while NearSentry is armed"
                setSound(null, null)
            },
        )
    }

    companion object {
        private const val TAG = "NearSentryAlarm"
        const val ALARM_CHANNEL = "nearsentry_alarm_v1"
        const val MONITORING_CHANNEL = "nearsentry_monitoring_v1"
        const val ALARM_NOTIFICATION_ID = 4102
        const val PRE_ALARM_NOTIFICATION_ID = 4103
        const val MONITORING_NOTIFICATION_ID = 4101
    }
}
