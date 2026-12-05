# Android Background Execution Design

## Foreground service

When armed, `SentryService` runs as an Android foreground service with:

- `android:foregroundServiceType="connectedDevice"`
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_CONNECTED_DEVICE`
- runtime `BLUETOOTH_CONNECT` prerequisite on modern Android

This matches Android's connected-device foreground-service model.

## Ownership

The service/native runtime owns:
- active anchor monitoring
- native monotonic grace timer
- alarm escalation
- durable armed intent
- telemetry
- service runtime generation

Flutter may disappear without becoming a protection-state event.

## Process/service recreation

If process state is rebuilt while protection was intentionally armed:
1. do not claim PROTECTED
2. enter degraded/revalidation semantics
3. restart monitor under the foreground service
4. require a fresh anchor observation

## OEM limits

A foreground service materially improves survivability but is not an OS-level guarantee. Samsung/Pixel/OEM battery controls must be validated on physical devices. The UI exposes battery optimization status as a recommended prerequisite.

## Timers, wake lock and Doze (ADR-0009)

- Deadlines are `elapsedRealtime` values; the scheduler is only asked for relative delays and the deadline is re-checked on every wake-up (`DeadlineTimer`).
- A partial wake lock is held through GRACE and ALARM.
- A health tick runs every 30 s while awake and through an inexact `setAndAllowWhileIdle` alarm every 120 s. It checks prerequisites and service liveness, asks the Garmin monitor to publish a fresh observation (5 s response timeout), refreshes the alarm wake lock, retries unconfirmed watch commands, and self-heals DEGRADED when the cause is gone.
- A `BluetoothAdapter.ACTION_STATE_CHANGED` receiver (registered by the service) reacts immediately to Bluetooth being switched off or on.
- `SCHEDULE_EXACT_ALARM` is deliberately not used.

What Android does **not** guarantee (and NearSentry therefore reports as DEGRADED rather than hiding): service start from the background on Android 12+, Doze alarm punctuality, OEM process killing, delivery of Garmin Connect callbacks while Garmin Connect Mobile is itself frozen.

## Reboot and process death (ADR-0015)

Armed intent survives (`commit()`); a recreated runtime starts DEGRADED; `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED` raise a notification and attempt a revalidating service start; the UI and the health alarm also restart the service. PROTECTED is never shown until a fresh PRESENT observation arrives.

## Radio loss, airplane mode and flight mode (ADR-0016)

`SentryService` registers a receiver for `ACTION_AIRPLANE_MODE_CHANGED` next to the Bluetooth state receiver; the health tick re-checks both, so a missed broadcast cannot leave the runtime in FLIGHT or hide a radio loss. Radio loss while protected shows the full-screen "is it you?" challenge (`ChallengeActivity`, notification id 4104) and holds a wake lock for the 30 s window. FLIGHT, its start time and "radio seen off" are persisted and restored after process death and reboot. Unverified: whether Samsung/One UI keeps Bluetooth alive in airplane mode; whether the activity can launch over the lock screen without the full-screen-intent permission (the notification still sounds).
