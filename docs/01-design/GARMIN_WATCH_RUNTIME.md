# Garmin Watch Runtime, Controls, Background Policy and Alarm

Version: 0.0.0.2

## Implemented controls

V2 supports both touch-screen controls and physical Garmin keys.

The primary on-screen control is a large `SYSTEM: ON/OFF` switch. Tapping it starts or stops protection when no alarm is active. During an active alarm, the security rule remains unchanged: the system switch cannot disarm the active alarm. A separate on-screen MUTE/UNMUTE button controls only watch-local alarm output.

Physical controls remain available as fallback. V2 uses symbolic Garmin keys (`KEY_ENTER` / `KEY_START` and `KEY_DOWN`) rather than numeric key codes.

On the Fenix five-button layout:
- top-right START/STOP is the Select behavior
- bottom-left DOWN is the Next/Down behavior

NearSentry maps START/STOP to protection START/STOP. During an active alarm, DOWN toggles watch-local MUTE/UNMUTE.

## START

START requires the watch to currently report PHONE CONNECTED.

START persists the watch armed state, clears stale alarm/mute state, enables the background policy and sends a best-effort CONTROL/START message to Android.

While the Connect IQ UI remains foreground, NearSentry polls `System.getDeviceSettings().phoneConnected` once per second and applies the configured grace interval.

## STOP

STOP clears the watch armed state, pending alarm and mute state, deletes the temporal watchdog and sends CONTROL/STOP to Android.

STOP is blocked while ALARM is active. An escalated Android alarm still requires Android authentication.

## MUTE

DOWN is a watch-local MUTE control during ALARM.

MUTE:
- persists `alarmMuted=true`
- stops the repeating watch alarm timer
- replaces ongoing vibration with a zero-duty vibration profile
- prevents all subsequent watch tone/vibration pulses
- leaves `alarmPending=true`
- leaves the watch screen in ALARM
- does not disarm protection
- does not mute or dismiss the Android alarm

DOWN again performs UNMUTE and resumes watch output.

Connect IQ does not expose a documented stop-tone method. The predefined tone already emitted is short; MUTE prevents subsequent tones while the current short tone is allowed to finish.

## Touch input

`NearSentryInputDelegate` extends `WatchUi.InputDelegate`.

- `onTap()` reads `ClickEvent.getCoordinates()` and routes taps through explicit hit-test regions in `NearSentryView`.
- Taps outside a visible control are ignored.
- SYSTEM ON/OFF uses the same controller path as physical START/STOP.
- MUTE/UNMUTE is visible and active only during ALARM.
- `onKey()` preserves physical controls without allowing generic taps to be interpreted as Select.

## Foreground alarm path

1. Check `phoneConnected` every second.
2. First disconnected sample records a monotonic disconnect time.
3. Reconnection during grace cancels escalation.
4. Sustained disconnection sets a pending alarm.
5. The watch enters ALARM.
6. Vibration plus alternating loud Garmin tones repeat every 2.5 seconds.
7. DOWN can mute only the watch output.

This path does not depend on Android sending an ALARM after Bluetooth has already disappeared.

## Background and battery policy

Connect IQ does not provide an unrestricted one-second daemon for a watch app.

NearSentry therefore uses:
- event-driven phone-app message events
- a five-minute temporal watchdog only while armed
- no one-second timer after the watch UI exits
- no background sound/vibration loop
- watchdog deletion when stopped

The temporal service checks `phoneConnected`. On a detected disconnect it persists an alarm and requests application wake.

The five-minute fallback is not a three-second background guarantee. Garmin's native phone connectivity alert should be enabled for immediate platform-level background attention.

## Watch to Android controls

The watch sends:
- `CONTROL / START`
- `CONTROL / STOP`

Android registers a Connect IQ application listener at runtime startup and retries briefly while the Garmin SDK becomes ready.

`GarminAnchorMonitor.stop()` unregisters device events only. It deliberately does not call `unregisterAllForEvents()`, because that would remove the independent application-message listener.

If the Android process has been fully killed, watch-to-phone CONTROL remains best-effort; Connect IQ callbacks are not an Android process-wake guarantee.

## Code map

- `NearSentryInputDelegate.mc`: START/STOP and DOWN behavior mapping.
- `NearSentryController.mc`: foreground polling, grace, local START/STOP, alarm, MUTE.
- `NearSentryBackgroundPolicy.mc`: event registration and armed-only five-minute watchdog.
- `NearSentryServiceDelegate.mc`: background commands and fallback disconnect check.
- `NearSentryState.mc`: durable armed/alarm/mute/grace state.
- `NearSentryTransport.mc`: ACK and CONTROL messages.
- `NearSentryView.mc`: functional status and button hints.
- Android `GarminWatchMessenger.kt`: phone-to-watch transport and watch-to-phone listener registration.
- Android `GarminAnchorMonitor.kt`: Garmin device-status monitoring only.
- Android `SentryRuntime.kt`: CONTROL/START and CONTROL/STOP enforcement.

## Physical validation

1. Install both the Android APK and watch PRG.
2. Open NearSentry on Fenix and verify `Last: BOOT-2`.
3. With PHONE CONNECTED, press START/STOP and verify ARMED.
4. Close/reopen the app; ARMED must persist.
5. With the app foreground, disable Android Bluetooth.
6. After grace, verify ALARM, vibration and tone.
7. Press DOWN and verify WATCH MUTED and no further watch pulses.
8. Confirm Android alarm remains active.
9. Press DOWN again and verify watch output resumes.
10. Restore Bluetooth; a real separation alarm must stop and the watch must show PHONE CONNECTED + ARMED + Last: RECOVERED.
11. Verify Android also returns to PROTECTED.
12. Trigger TEST_ALARM separately and verify ordinary connection does not auto-clear the diagnostic alarm.
13. Tap SYSTEM ON/OFF and verify the same state transition as physical START/STOP.
14. During ALARM, tap MUTE/UNMUTE and verify only watch-local output changes.

## Garmin references

- BehaviorDelegate: https://developer.garmin.com/connect-iq/api-docs/Toybox/WatchUi/BehaviorDelegate.html
- Five-button interaction model: https://developer.garmin.com/connect-iq/user-experience-guidelines/designing-workflows-and-interactions/
- Background: https://developer.garmin.com/connect-iq/api-docs/Toybox/Background.html
- Attention: https://developer.garmin.com/connect-iq/api-docs/Toybox/Attention.html


## Automatic recovery after reconnect

A real separation alarm is recoverable.

When the watch foreground detector has entered ALARM because `phoneConnected` stayed false beyond grace, a later transition back to connected:

1. stops the watch alarm timer
2. stops further vibration/tone pulses
3. clears `alarmPending` and MUTE
4. keeps `armed=true`
5. returns the UI to ARMED
6. records `Last: RECOVERED`

Android follows the same policy: ALARM + trusted anchor present -> PROTECTED. The phone alarm controller is stopped by the normal state transition effects.

This behavior is intentionally not applied to `TEST_ALARM`, so a diagnostic alarm does not disappear just because the devices were already connected.


## V2 reconnect reconciliation

V2 persists an explicit `alarmRecoverable` flag. This fixes the V1 lifecycle hole where the controller could forget that an active alarm originated from a real separation after the app was reopened.

Connection state is reconciled from three independent foreground signals:

1. `System.getDeviceSettings().phoneConnected` polling.
2. `onDeviceSettingChanged(:phoneConnected, ...)`.
3. A successfully received phone-app message, which is direct evidence that the transport is reachable.

For a recoverable separation alarm, confirmed reconnect clears the pending alarm, stops watch output, sets PHONE CONNECTED, retains `armed=true`, and records `Last: RECOVERED`.

`TEST_ALARM` persists `alarmRecoverable=false` and therefore is not auto-cleared by ordinary connectivity.

## FLIGHT and alarm-clear policy (ADR-0016)

- `FLIGHT` command (with `flightMs`): the watch shows FLIGHT in yellow and suppresses its own phone-disconnect alarm only until the window expires; after expiry normal disconnect handling resumes.
- `autoClear`: when false (default) a returning phone does not clear a watch alarm and a repeated `ALARM` does not un-mute it; the watch follows the phone's state.
- Implemented in `NearSentryState.mc`, `NearSentryController.mc`, `NearSentryServiceDelegate.mc`, `NearSentryView.mc`, with two new tests in `NearSentryProtocolTest.mc`. Compiled with a substitute device definition; **not run** in the engineering environment. Whether Connect IQ exposes a charging state is unverified (HV-RADIO-09).
