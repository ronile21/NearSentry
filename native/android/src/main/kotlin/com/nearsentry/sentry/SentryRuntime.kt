package com.nearsentry.sentry

import android.content.Context

/** Process-wide wiring of the production [ProtectionCoordinator]. */
object SentryRuntime {
    private class Wiring(
        val coordinator: ProtectionCoordinator,
        val ticker: AndroidHealthTicker,
    )

    @Volatile
    private var instance: Wiring? = null

    /** Process-wide so a stale prompt result from a recreated Activity can never run an action. */
    val authSession: AuthSession by lazy { AuthSession(SystemMonotonicClock()) }

    fun get(context: Context): ProtectionCoordinator = wiring(context).coordinator

    /** Doze-capable alarm fired: run a health check and re-arm the alarm. */
    fun onHealthAlarm(context: Context) {
        val wiring = wiring(context)
        wiring.coordinator.onHealthTick()
        wiring.ticker.rescheduleAlarmIfRunning()
    }

    private fun wiring(context: Context): Wiring {
        return instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }
    }

    private fun build(context: Context): Wiring {
        val scheduler = HandlerTaskScheduler()
        val ticker = AndroidHealthTicker(context, scheduler)
        val coordinator = ProtectionCoordinator(
            store = SentryRepository(context),
            prerequisites = PrerequisiteChecker(context),
            monitor = GarminAnchorMonitor(context),
            watch = GarminWatchMessenger(context),
            alarm = AlarmController(context),
            host = ServiceHostControl(context),
            notifier = AndroidHealthNotifier(context),
            clock = SystemMonotonicClock(),
            scheduler = scheduler,
            wakeLock = PartialWakeLock(context),
            ticker = ticker,
            appVersion = appVersion(context),
            motion = AndroidMotionSource(context),
            location = AndroidLocationSource(context),
            phoneLocker = AndroidPhoneLocker(context),
        )
        return Wiring(coordinator, ticker)
    }

    private fun appVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    } catch (_: Exception) {
        "unknown"
    }
}
