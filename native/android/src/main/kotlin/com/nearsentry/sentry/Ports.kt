package com.nearsentry.sentry

/**
 * Platform ports used by [ProtectionCoordinator].
 *
 * The coordinator contains every protection decision and has no Android
 * dependency, so the complete lifecycle (grace, alarm, recovery, degradation)
 * is verifiable on a plain JVM. Android specifics live in `AndroidAdapters.kt`.
 *
 * Threading contract: the coordinator is confined to a single thread (the
 * Android main thread in production, the test thread in tests). Adapters that
 * receive callbacks on other threads must re-post them through [TaskScheduler].
 */

/** Monotonic clock that keeps counting through deep sleep (`elapsedRealtime`). */
interface MonotonicClock {
    fun elapsedMs(): Long
}

fun interface Cancellable {
    fun cancel()
}

/** Single-thread task scheduler. A delay of 0 means "post to the owning thread". */
interface TaskScheduler {
    fun postDelayed(delayMs: Long, task: Runnable): Cancellable
}

/** Partial wake lock that keeps the CPU running through GRACE/ALARM. */
interface WakeLockPort {
    /** Idempotent: re-acquiring refreshes the safety timeout. */
    fun acquire(maxHoldMs: Long)
    fun release()
}

/** Periodic liveness tick that must also fire while the device is dozing. */
interface HealthTicker {
    fun start(intervalMs: Long, tick: () -> Unit)
    fun stop()
}

interface HostControl {
    /** Starts the foreground monitoring service. Throws if Android refuses. */
    fun startMonitoringService()
    fun stopMonitoringService()
}

interface AlarmEffects {
    fun start(settings: SentrySettings)
    fun stop()

    /** 0.1.0.12: pre-alarm attention (heads-up notification, short vibration); never a siren. */
    fun elevate(settings: SentrySettings) {}

    /** 0.1.0.13: camera-flash channel while the alarm is active. */
    fun flash(on: Boolean) {}

    /** 0.1.0.33: bounded phone-locating sound, independent of the alarm. */
    fun locate(on: Boolean) {}

    /** 0.1.0.13: short demonstration of the planned effects (only used while disarmed). */
    fun preview(settings: SentrySettings, flash: Boolean) {}
}

/** 0.1.0.18: optional phone lock. Locking is a platform capability that needs an explicit owner grant. */
enum class LockCapability { UNAVAILABLE, NOT_GRANTED, AVAILABLE }

interface PhoneLocker {
    fun capability(): LockCapability
    /** Returns true only when the platform accepted the lock request. */
    fun lockNow(): Boolean
}

object NoPhoneLocker : PhoneLocker {
    override fun capability() = LockCapability.UNAVAILABLE
    override fun lockNow() = false
}

/** Watch transport. Callbacks may arrive on any thread. */
interface WatchLink {
    fun setInboundListener(listener: ((Map<String, Any?>) -> Unit)?)
    fun setTraceListener(listener: ((String) -> Unit)?)
    fun listen(anchorId: String?, callback: (String) -> Unit)
    fun send(
        anchorId: String?,
        payload: Map<String, Any>,
        requestOpen: Boolean,
        callback: (String) -> Unit,
    )
}

interface PrerequisitePort {
    fun snapshot(): List<Map<String, Any?>>

    /** Ids of required prerequisites that are currently not satisfied. */
    fun failingRequired(): List<String>

    /** Whether Android airplane mode is currently on (diagnostic context for radio loss). */
    fun airplaneModeOn(): Boolean = false
}

/** User-visible health surface (notifications). Must never show "healthy" when degraded. */
interface HealthNotifier {
    fun showStatus(state: NativeProtectionState, message: String)
    fun degraded(reason: String)
    fun clearDegraded()

    /** Loud "is it you?" prompt that opens the authentication screen; must also work over the lock screen. */
    fun showChallenge(windowMs: Long)
    fun clearChallenge()
}

/** Persistence port. Writes must be durable before the call returns. */
interface SentryStore {
    fun settings(): SentrySettings
    fun saveSettings(settings: SentrySettings)
    fun anchorId(): String?
    fun anchorName(): String?
    fun saveAnchor(id: String, name: String)
    fun armedIntended(): Boolean
    fun setArmedIntended(value: Boolean)
    fun nextRuntimeGeneration(): Int

    /** Wall-clock seconds at which the owner declared flight mode; 0 when not in flight mode. Survives process death. */
    fun flightStartedEpochSeconds(): Long
    fun setFlightStartedEpochSeconds(value: Long)

    /** True once the radio was actually observed off during the declared flight mode (persisted). */
    fun flightRadioSeenOff(): Boolean
    fun setFlightRadioSeenOff(value: Boolean)

    /**
     * Persisted counter identifying this phone-runtime incarnation for watch ordering.
     * Returns `max(previous + 1, floor)`, so it never decreases even if app data is
     * cleared (the floor is wall-clock seconds, see ADR-0013).
     */
    fun nextWatchEpoch(floor: Int): Int
    fun runtimeGeneration(): Int
    fun appendTelemetry(record: TelemetryRecord)
    fun telemetry(): List<Map<String, Any?>>

    /**
     * Small durable key/value documents owned by feature modules (profiles, calibration, rules,
     * incidents, ...). Writes are synchronous. A null return means "never written".
     */
    fun blob(key: String): String?
    fun saveBlob(key: String, value: String)
}
