# Hardware Validation Matrix

Record evidence per row before declaring a combination supported.

| Phone | Android | Garmin | Firmware | Garmin Connect | Scenario | Result | Notes |
|---|---|---|---|---|---|---|---|
| TBD | TBD | TBD | TBD | TBD | normal disconnect/reconnect | UNVERIFIED | |
| TBD | TBD | TBD | TBD | TBD | screen off 30 min | UNVERIFIED | |
| TBD | TBD | TBD | TBD | TBD | Flutter UI killed | UNVERIFIED | |
| TBD | TBD | TBD | TBD | TBD | Bluetooth toggle | UNVERIFIED | |
| TBD | TBD | TBD | TBD | TBD | watch reboot | UNVERIFIED | |
| TBD | TBD | TBD | TBD | TBD | battery saver | UNVERIFIED | |
| TBD | TBD | TBD | TBD | TBD | overnight soak | UNVERIFIED | |
| TBD | TBD | Fenix 7X | TBD | TBD | watch app foreground separation alarm | UNVERIFIED | Build/install and physical vibration/tone test required |
| TBD | TBD | Fenix 7X | TBD | TBD | Android -> watch TEST_ALARM | UNVERIFIED | Requires sideloaded watch PRG |
| TBD | TBD | Fenix 7X | TBD | TBD | watch background phone message | UNVERIFIED | Validate wake request behavior |
| TBD | TBD | Fenix 7X | TBD | TBD | watch background disconnect fallback | UNVERIFIED | Garmin temporal minimum is five minutes |
| TBD | TBD | Fenix 7X | TBD | TBD | V2 touch SYSTEM ON/OFF | UNVERIFIED | Verify tap hit target and Android/watch state synchronization |
| TBD | TBD | Fenix 7X | TBD | TBD | V2 touch MUTE/UNMUTE | UNVERIFIED | Verify only watch-local alarm output changes |
| TBD | TBD | Fenix 7X | TBD | TBD | V2 alarm reconnect recovery | UNVERIFIED | Verify PHONE CONNECTED + ARMED + RECOVERED after real reconnect |

## Numbered cases for 0.1.0.1 (see `HARDWARE_VALIDATION_PLAN.md`)

All rows below are **UNVERIFIED**: no hardware run has been performed. Replace a row only with recorded evidence (device, Android/firmware versions, commit, evidence folder).

| Case | Scope | Result | Evidence |
|---|---|---|---|
| HV-ENROLL-01, HV-PERM-01 | enrol / prerequisites | UNVERIFIED | — |
| HV-LIFE-01..05 | arm, separation, latency, recovery, UI killed | UNVERIFIED | — |
| HV-DOZE-01..03, HV-BATT-01 | deep sleep, Doze, OEM, battery | UNVERIFIED | — |
| HV-DEGRADE-01..04, HV-REBOOT-01 | Bluetooth off, permission revoked, force-stop, Garmin Connect killed, reboot | UNVERIFIED | — |
| HV-AUTH-01..04, HV-ALARM-04 | dismissal, no screen lock, API 28–29, lock-screen alarm | UNVERIFIED | — |
| HV-WATCH-01..07 | protocol sync, watch arm, watch BT off, diagnostics, STOP during alarm, background, watch UX | UNVERIFIED | — |
| HV-UI-01 | UI walkthrough | UNVERIFIED | — |

## Measurements

For each supported combination capture:
- median / p95 separation detection latency
- false alarms per hour
- missed separation count
- reconnect/recovery latency
- service restart count
- battery delta over controlled duration


## Garmin watch-specific acceptance

Record:
- whether `ARMED` is received after phone protection reaches PROTECTED
- whether foreground `phoneConnected=false` is observed on separation
- elapsed time from disconnect to watch vibration versus configured grace
- whether `TEST_ALARM` opens/prompts the watch app and vibrates
- whether `ALARM_STOP` stops the repeating foreground alarm
- exact behavior of `Background.requestApplicationWake()` on the tested firmware
- whether Garmin's native Phone Connectivity Alert is enabled for immediate system-level background notification
