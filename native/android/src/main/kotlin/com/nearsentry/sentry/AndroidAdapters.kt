package com.nearsentry.sentry

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class SystemMonotonicClock : MonotonicClock {
    override fun elapsedMs(): Long = SystemClock.elapsedRealtime()
}

/**
 * Main-thread scheduler. It only ever uses relative delays; absolute deadlines
 * are enforced by [DeadlineTimer] in the `elapsedRealtime` domain.
 */
class HandlerTaskScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : TaskScheduler {
    override fun postDelayed(delayMs: Long, task: Runnable): Cancellable {
        handler.postDelayed(task, delayMs.coerceAtLeast(0))
        return Cancellable { handler.removeCallbacks(task) }
    }
}

class PartialWakeLock(context: Context) : WakeLockPort {
    private val lock =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NearSentry:protection")
            .apply { setReferenceCounted(false) }

    override fun acquire(maxHoldMs: Long) {
        lock.acquire(maxHoldMs.coerceAtLeast(1_000))
    }

    override fun release() {
        if (lock.isHeld) lock.release()
    }
}

class ServiceHostControl(context: Context) : HostControl {
    private val appContext = context.applicationContext

    override fun startMonitoringService() {
        ContextCompat.startForegroundService(
            appContext,
            Intent(appContext, SentryService::class.java),
        )
    }

    override fun stopMonitoringService() {
        appContext.stopService(Intent(appContext, SentryService::class.java))
    }
}

/**
 * Liveness tick. While the device is awake a main-thread loop drives it; an
 * inexact `setAndAllowWhileIdle` alarm additionally fires inside Doze maintenance
 * windows and restarts a killed process (see [HealthTickReceiver]). Android
 * throttles the alarm in Doze, so it bounds - but does not guarantee - detection
 * latency of silent monitor failures. See docs/01-design/ANDROID_BACKGROUND_EXECUTION.md.
 */
class AndroidHealthTicker(
    context: Context,
    private val scheduler: TaskScheduler,
    private val alarmIntervalMs: Long = DEFAULT_ALARM_INTERVAL_MS,
) : HealthTicker {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private var loop: Cancellable? = null
    private var running = false
    private var intervalMs = 0L
    private var tickFn: (() -> Unit)? = null

    override fun start(intervalMs: Long, tick: () -> Unit) {
        tickFn = tick
        if (running) return
        running = true
        this.intervalMs = intervalMs
        scheduleLoop()
        scheduleAlarm()
    }

    override fun stop() {
        running = false
        loop?.cancel()
        loop = null
        alarmManager.cancel(pendingIntent())
    }

    /** Re-arms the Doze-capable alarm after it fired. No-op when stopped. */
    fun rescheduleAlarmIfRunning() {
        if (running) scheduleAlarm()
    }

    private fun scheduleLoop() {
        loop = scheduler.postDelayed(intervalMs) {
            if (!running) return@postDelayed
            tickFn?.invoke()
            scheduleLoop()
        }
    }

    private fun scheduleAlarm() {
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + alarmIntervalMs,
                pendingIntent(),
            )
        } catch (error: SecurityException) {
            Log.w(TAG, "Doze-capable health alarm refused by the OS", error)
        }
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        appContext,
        REQUEST_CODE,
        Intent(appContext, HealthTickReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val TAG = "NearSentryHealth"
        private const val REQUEST_CODE = 2001
        const val DEFAULT_ALARM_INTERVAL_MS = 120_000L
    }
}

class HealthTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        SentryRuntime.onHealthAlarm(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> SentryRuntime.get(context).onBootCompleted()
        }
    }
}

object MonitoringNotification {
    fun build(
        context: Context,
        state: NativeProtectionState,
    ): Notification {
        val (title, text) = when (state) {
            NativeProtectionState.PROTECTED -> R.string.ns_monitor_protected to R.string.ns_monitor_protected_text
            NativeProtectionState.ARMING -> R.string.ns_monitor_arming to R.string.ns_monitor_arming_text
            NativeProtectionState.GRACE -> R.string.ns_monitor_grace to R.string.ns_monitor_grace_text
            NativeProtectionState.ALARM -> R.string.ns_monitor_alarm to R.string.ns_monitor_alarm_text
            NativeProtectionState.DEGRADED -> R.string.ns_monitor_degraded to R.string.ns_monitor_degraded_text
            NativeProtectionState.DISARMED -> R.string.ns_monitor_off to R.string.ns_monitor_off_text
            NativeProtectionState.CHALLENGE -> R.string.ns_monitor_challenge to R.string.ns_monitor_challenge_text
            NativeProtectionState.FLIGHT -> R.string.ns_monitor_flight to R.string.ns_monitor_flight_text
        }
        val strings = NativeText.context(context)
        val message = strings.getString(text)
        return NotificationCompat.Builder(context, AlarmController.MONITORING_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(strings.getString(title))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(launchIntent(context))
            .build()
    }

    fun launchIntent(context: Context): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return null
        return PendingIntent.getActivity(
            context,
            3001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class AndroidHealthNotifier(private val context: Context) : HealthNotifier {
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        manager.createNotificationChannel(
            NotificationChannel(
                HEALTH_CHANNEL,
                NativeText.get(context, R.string.ns_channel_health),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = NativeText.get(context, R.string.ns_channel_health_about)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    override fun showStatus(state: NativeProtectionState, message: String) {
        manager.notify(
            AlarmController.MONITORING_NOTIFICATION_ID,
            MonitoringNotification.build(context, state),
        )
    }

    override fun degraded(reason: String) {
        val text = NativeText.get(context, R.string.ns_degraded_text, reason)
        val notification = NotificationCompat.Builder(context, HEALTH_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(NativeText.get(context, R.string.ns_degraded_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(false)
            .setContentIntent(MonitoringNotification.launchIntent(context))
            .build()
        manager.notify(DEGRADED_NOTIFICATION_ID, notification)
    }

    override fun clearDegraded() {
        manager.cancel(DEGRADED_NOTIFICATION_ID)
    }

    override fun showChallenge(windowMs: Long) {
        val seconds = (windowMs / 1000).coerceAtLeast(1)
        val text = NativeText.get(context, R.string.ns_challenge_text)
        val open = PendingIntent.getActivity(
            context,
            CHALLENGE_REQUEST_CODE,
            Intent(context, ChallengeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, HEALTH_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(NativeText.get(context, R.string.ns_challenge_title, seconds))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(windowMs)
            .setFullScreenIntent(open, true)
            .setContentIntent(open)
            .build()
        manager.notify(CHALLENGE_NOTIFICATION_ID, notification)
    }

    override fun clearChallenge() {
        manager.cancel(CHALLENGE_NOTIFICATION_ID)
    }

    companion object {
        const val HEALTH_CHANNEL = "nearsentry_health_v1"
        const val DEGRADED_NOTIFICATION_ID = 4103
        const val CHALLENGE_NOTIFICATION_ID = 4104
        private const val CHALLENGE_REQUEST_CODE = 1002
    }
}
