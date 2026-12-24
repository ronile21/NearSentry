# NearSentry Garmin Watch App

Target: Garmin Fenix 7X (`fenix7x`).

Connect IQ application ID:

`d3bc778912b844e69b096a9e1a3e8b42`

This ID is also compiled into the Android Garmin messenger and must remain identical.

## V2 touch controls

The Fenix 7X touch screen is used directly in V2.

- Tap `SYSTEM: OFF` to start protection.
- Tap `SYSTEM: ON` to stop protection when no alarm is active.
- During ALARM, tap `MUTE` / `UNMUTE` to control watch-local output.
- Physical START/STOP and DOWN controls remain supported.

A real separation alarm is recoverable: when phone connectivity is confirmed again, V2 clears stale disconnected/alarm state, stops watch output and returns to ARMED. TEST_ALARM remains diagnostic and does not auto-clear merely because the phone is connected.

## Behavior

The watch app stores the phone's ARMED/DISARMED state and synchronizes the configured grace interval.

While the NearSentry watch app is in the foreground, it polls Garmin's `System.getDeviceSettings().phoneConnected` state once per second. If the phone stays disconnected longer than the synchronized grace period, it starts a repeating vibration/tone alarm.

The app also receives these phone commands:

- `ARMED`
- `DISARMED`
- `ALARM`
- `ALARM_STOP`
- `FLIGHT`, `WARN`, `FIND`, `FIND_STOP`, `RINGING`, `RING_STOP`
- `TEST_ALARM`
- `PAIR_BEGIN`, `PAIR_NONCE`, `PAIR_COMMIT`, `PAIR_CANCEL`

See `docs/02-specifications/WATCH_PROTOCOL.md`. During pairing the watch shows six digits: START accepts them, BACK refuses. The texts follow the watch language (English, Hebrew, Russian, Spanish, French, German).

A Connect IQ background service registers for phone-app messages. When armed it also registers Garmin's minimum periodic background check (five minutes). If that background check sees the phone disconnected, it requests an application wake and marks an alarm pending.

## Garmin platform limitation

Connect IQ does not allow `Toybox.Attention.vibrate()` or `playTone()` from a background process. There is also no immediate background event for a phone-disconnect transition.

Consequently:

- immediate NearSentry-controlled watch vibration is available while the watch app is active;
- background phone messages can request an application wake;
- an armed background fallback can detect disconnection on Garmin's minimum five-minute temporal interval and request a wake;
- the Garmin system's own Phone Connectivity Alert remains the only platform-level immediate background disconnect alert when the NearSentry device app is not active.

This limitation is a Garmin runtime constraint, not a NearSentry state-machine decision.

## Build

From the repository root:

```bat
GARMIN_BUILD_WATCH.BAT
```

The build output is:

`watch\garmin\build\NearSentry-fenix7x.prg`

A developer signing key is required. The build script first looks for `watch\garmin\developer_key.der`, then for the optional `CIQ_DEVELOPER_KEY` environment variable. If no key is available, use VS Code → Command Palette → **Monkey C: Generate a Developer Key** and save it as `watch\garmin\developer_key.der`. Developer keys are ignored by Git.

The script supports both Connect IQ SDK layouts where `monkeyc.bat` is located in the SDK root (including SDK 9.2.0 on Windows) and older layouts where it is under `bin\`.

## Sideload

Connect the Fenix 7X to the computer and copy the generated PRG to:

`GARMIN\APPS\`

Then disconnect the watch safely and launch NearSentry from the watch's Apps list.


## Unit tests (protocol rules)

`test/NearSentryProtocolTest.mc` checks the ordering/admission vectors from `docs/02-specifications/WATCH_PROTOCOL.md`. It is built with a separate jungle so the production build is unaffected:

```bash
monkeyc -f monkey-test.jungle -o build/NearSentry-test.prg -y "$CIQ_DEVELOPER_KEY" -d fenix7x -t
monkeydo build/NearSentry-test.prg fenix7x -t
```

The sources and tests compile in the engineering environment with the Connect IQ 8.4.1 compiler and a **substitute** device definition (the real Fenix 7X definition needs an authenticated SDK Manager download). That build cannot be installed on a watch and the tests were not run. Compilation and the on-device cases in `docs/06-operations/HARDWARE_VALIDATION_PLAN.md` remain required.
