# Hardware Validation Plan (Samsung Android + Garmin Fenix 7X)

Status of this plan: **prepared, not executed.** Nothing below has been run on hardware by the engineering process. Every row stays `UNVERIFIED` in `HARDWARE_VALIDATION.md` until the owner (or a delegate with the devices) records evidence. Simulators, mocks, compilation and the automated suites are necessary but are not substitutes.

## 0. What to validate

Validate exactly the commit/binaries below. If anything is rebuilt from another commit, restart the plan.

| Item | Value |
|---|---|
| Commit | `git rev-parse HEAD` of the branch being accepted (recorded in `docs/05-versions/v0.1.0.1.md`) |
| Android | `app/build/outputs/flutter-apk/app-debug.apk` built by `scripts/hardware/build-android.sh` (debug build, so `run-as` can read telemetry) |
| Watch | `watch/garmin/build/NearSentry-fenix7x.prg` built by `scripts/hardware/build-garmin.sh` (needs Connect IQ SDK + `fenix7x` device definition + developer key) |
| Devices | one Samsung phone (record model, One UI, Android API), one Fenix 7X (record firmware), Garmin Connect Mobile version |

## 1. Install (≈15 min)

1. Phone: enable developer options, USB debugging.
2. `scripts/hardware/build-android.sh && scripts/hardware/install-android.sh`
3. Watch: `scripts/hardware/build-garmin.sh`, copy `bin/NearSentry.prg` to `GARMIN/APPS` over USB.
4. In Garmin Connect Mobile enable the Fenix and, on the watch, **Phone Connectivity Alert** (system-level fallback).
5. Start evidence capture before every case: `scripts/hardware/capture-evidence.sh <case-id>` (Ctrl-C to stop). It writes `evidence/<case-id>-<timestamp>/` with filtered logcat, `dumpsys` snapshots and the telemetry store. Attach the folder and a short video/photo of the watch face for visual cases.

Record for every run: phone model, Android version, battery % start/end, Garmin Connect version, watch firmware, grace period, whether battery optimisation exemption is on.

## 2. Cases

Pass criteria are observable; "telemetry" means the History/Diagnostics screens or the exported store.

### Lifecycle (FR-002, FR-005..007, FR-011)

| ID | Procedure | Pass |
|---|---|---|
| HV-ENROLL-01 | Fresh install; onboarding; enrol the Fenix | Anchor name shown; only one anchor |
| HV-PERM-01 | Deny Nearby devices / notifications / switch Bluetooth off, try to arm | Arm refused with the missing prerequisite named |
| HV-LIFE-01 | Arm from phone | ARMING → PROTECTED within 5 s; watch shows ARMED; `watchSync=confirmed` |
| HV-LIFE-02 | Walk away until Bluetooth drops (or toggle phone Bluetooth briefly < grace) | Brief loss: no alarm, back to PROTECTED. Sustained loss: GRACE then ALARM at grace ± 1 s; phone sound+vibration+full-screen; watch vibration+tone |
| HV-LIFE-03 | Measure latency: 10 separations, stopwatch from physical disconnect to phone alarm | Record median/p95 vs configured grace |
| HV-LIFE-04 | Reconnect after ALARM with `alarmClearPolicy = require_auth` (default) | Alarm keeps sounding on phone; watch does not un-mute; only fingerprint/PIN dismisses (ADR-0016, D-2) |
| HV-LIFE-04b | Same with `alarmClearPolicy = auto_clear` | Alarm effects stop on phone and watch; PROTECTED; watch shows RECOVERED/ARMED |
| HV-LIFE-06 | While protected, disable watch Bluetooth / walk away; then (still in GRACE) switch phone Bluetooth off | Immediate ALARM (D-1), not DEGRADED; watch also alarms |
| HV-LIFE-05 | Swipe the Flutter app away, then separate | Alarm still fires (native runtime independent of UI) |

### Doze, background, battery (F-01, F-02, FR-004, FR-017)

| ID | Procedure | Pass |
|---|---|---|
| HV-DOZE-01 | Arm; screen off; leave phone idle 60 min (`adb shell dumpsys deviceidle` shows `deep`); then separate | Alarm fires at grace ± 2 s despite earlier sleep. Record actual delay |
| HV-DOZE-02 | Same, but record whether Connect IQ status callbacks arrive while idle; run `adb shell dumpsys deviceidle force-idle` then separate | Either alarm fires, or DEGRADED appears within 5 min and notifies; **never** silent PROTECTED. Record which |
| HV-DOZE-03 | Battery saver on, then OEM "put unused apps to sleep" on | Same criterion as HV-DOZE-02; record OEM behaviour |
| HV-BATT-01 | Armed 8 h overnight, screen off, no separation | Battery delta recorded; false alarms = 0; service restarts recorded |

### Degradation (F-07, FR-013)

| ID | Procedure | Pass |
|---|---|---|
| HV-DEGRADE-01 | Armed → switch Bluetooth off | Within 2 s: DEGRADED + notification "NOT protecting"; Bluetooth on again → PROTECTED within 30 s (health tick) |
| HV-DEGRADE-02 | Armed → revoke Nearby devices permission in system settings | App process ends; on relaunch/health alarm DEGRADED visible; never PROTECTED |
| HV-DEGRADE-03 | Armed → `adb shell am force-stop com.nearsentry.app` | No claim of protection; after reopening the app, service restarts and revalidates |
| HV-DEGRADE-04 | Armed → quit Garmin Connect Mobile (force stop) | DEGRADED(`monitor_not_responding` or `connectiq_*`) within ~1 health interval; notification |
| HV-REBOOT-01 | Armed → reboot phone | After boot: notification "revalidating"; PROTECTED only after anchor seen; if Android blocks the service start the notification asks to open the app |

### Radio loss, challenge and flight mode (ADR-0016, FR-018..FR-021)

Record for the Samsung phone and Fenix 7X whether Bluetooth stays on, and whether the Garmin link survives, when airplane mode is switched on (and whether re-enabling Bluetooth inside airplane mode keeps it). The software cannot assume this.

| ID | Procedure | Pass |
|---|---|---|
| HV-RADIO-01 | Protected, anchor present → switch phone Bluetooth off | "Is it you?" screen over the lock screen within 2 s; countdown 30 s |
| HV-RADIO-02 | Same, answer with fingerprint/PIN | FLIGHT shown on phone and watch; no alarm |
| HV-RADIO-03 | Same, do nothing (and a second run: cancel the prompt) | Phone ALARM at 30 s ± 1 s; watch alarms once reachable |
| HV-RADIO-04 | Protected → airplane mode on (record whether BT/watch link stayed up) → answer prompt → sleep 1 h → airplane off | FLIGHT during; after radio returns, ARMING (revalidating) → PROTECTED within 60 s with the watch near; no alarm |
| HV-RADIO-05 | Declare flight mode from the dashboard (fingerprint/PIN), keep radio on | FLIGHT persists while the anchor is present; link loss does not alarm; no alarm on watch |
| HV-RADIO-06 | Leave FLIGHT with the watch **away** from the phone | Alarm within 60 s of radio return (revalidation), never a silent disarm |
| HV-RADIO-07 | In FLIGHT, reboot the phone | Boot restores FLIGHT (not PROTECTED); radio return revalidates |
| HV-RADIO-08 | FLIGHT for 24 h (or shorten by adjusting the persisted start in a debug build) | New challenge at the limit |
| HV-RADIO-09 | Put the watch on its charger away from the phone with protection armed | Record what happens (alarm expected: the owner stated charging is done nearby); record whether Connect IQ exposes a charging state |

### Authentication (F-03, FR-009)

| ID | Procedure | Pass |
|---|---|---|
| HV-AUTH-01 | ALARM, tap dismiss, authenticate with fingerprint/PIN | Disarmed, effects stop, watch stopped |
| HV-AUTH-02 | ALARM, dismiss, cancel prompt; wrong fingerprint | Alarm stays active; message shown |
| HV-AUTH-03 | Device with **no** screen lock | Message "No screen lock…" shown; alarm active; ends on reconnect |
| HV-AUTH-04 | Repeat HV-AUTH-01 on an Android 9/10 device if available | Dismissal works with `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`; record result or mark N/A |
| HV-ALARM-04 | Lock screen on, phone face down | Full-screen alarm over lock screen, or notification + audio when full-screen intent is denied; alarm stream volume raised and restored |

### Watch (F-05, F-15, FR-015, FR-016)

| ID | Procedure | Pass |
|---|---|---|
| HV-WATCH-01 | Arm from phone, then on watch observe state | Watch ARMED, ACK visible in Diagnostics |
| HV-WATCH-02 | Arm from watch (START and touch toggle) | Phone ARMING→PROTECTED; watch consistent |
| HV-WATCH-03 | Turn watch Bluetooth off during arming and ALARM, then on | `watchSync` goes `pending`→`unconfirmed`, then converges to `confirmed` after reconnect (health tick) |
| HV-WATCH-04 | Phone Diagnostics: Ping, Test alarm, Stop alarm | Watch reacts; test alarm does **not** auto-clear on connect |
| HV-WATCH-05 | During real ALARM press STOP / touch OFF on watch | Phone stays ALARM; watch shows blocked; MUTE silences watch only |
| HV-WATCH-06 | Watch app closed (background) while armed: separate | Record: Garmin background behaviour (5-min fallback / Phone Connectivity Alert); no claim of short-grace background alarm |
| HV-WATCH-08 | Watch in FLIGHT: switch watch/phone link off | Watch shows FLIGHT (yellow) and does not alarm for at most the announced window |
| HV-WATCH-07 | Watch UX: touch targets, branding, mute/unmute, reconnect screens (v0.0.0.2 scope) | Matches `GARMIN_WATCH_RUNTIME.md` |

### UI (FR-010)

| ID | Procedure | Pass |
|---|---|---|
| HV-UI-01 | Onboarding, setup, dashboard, history, settings, diagnostics, About | Screens render, no overflow on the test phone, grace countdown visible |

### Forward versions 0.1.0.2–0.1.0.47 (ADR-0017/0018) - ALL NOT EXECUTED

Every case below is UNVERIFIED. No claim of device behaviour for these versions may be made until the evidence is recorded here.

| Case | Action | Expected |
|---|---|---|
| HV-INT-02a | (0.1.0.2) Arm; walk away/return with the watch; read Diagnostics → Signal | Capability shows `unavailable` unless Garmin exposes RSSI; no distance is displayed. Record the real capability. |
| HV-INT-03a | (0.1.0.3) Enable reduction; briefly move the watch out of range and back | No alarm when the link flaps within the bound; alarm at grace+extension for a real separation |
| HV-INT-04a | (0.1.0.4) Separate quickly vs. walk slowly away | Diagnostics shows the assessment; alarm time follows the configured grace |
| HV-INT-05a | (0.1.0.5) Enable learning; produce several short benign losses; reset learned data | Samples counter increases; reset returns to 0; alarms never become slower than configured |
| HV-INT-06a | (0.1.0.6) Phone still on a table vs. carried, watch away | Motion state in Diagnostics matches; no effect on the configured grace except shortening via risk |
| HV-INT-07a | (0.1.0.7) Separate while the phone is moving vs. still | Risk shown with explanation; alarm no later than the configured grace |
| HV-INT-08a | (0.1.0.8) Change grace/sensitivity from Settings; weaken protection | Strengthening applies at once; weakening asks for fingerprint/PIN; out-of-range impossible |
| HV-INT-09a | (0.1.0.9) Select profiles, including during a separation | Switch applied after the incident; effective grace shown |
| HV-INT-10a | (0.1.0.10) Create a time rule and a place rule; cross them | Profile switches with hysteresis; manual choice pauses automation; location denied ⇒ fallback |
| HV-INT-11a | (0.1.0.11) Weaken the link (walk toward the edge of range) | Watch shows WARNING and a short vibration; no state change; expires by itself |
| HV-INT-12a | (0.1.0.12) Separate with a 10 s grace | At ~5 s: heads-up + short vibration on phone and watch WARN; siren only at 10 s ± 1 s |
| HV-INT-13a | (0.1.0.13) Preview effects; run an alarm with flash on | Sound/vibration/flash as configured; flash stops with the alarm; preview refused while armed |
| HV-INT-14a | (0.1.0.14) Silent mode on; separate with the watch worn; repeat with the watch Bluetooth off | Watch alerts, phone silent; with the watch unreachable the phone sounds |
| HV-INT-15a | (0.1.0.15) Select Maximum; try to switch profile/disarm | Switch needs fingerprint/PIN; grace per profile |
| HV-INT-16a | (0.1.0.16) While armed switch notifications off / change the clock | Visible finding within one health tick (≤ 30 s) and degradation as before |
| HV-INT-17a | (0.1.0.17) Run each STRONG action in the matrix (disarm, weaken, backup export/restore, delete data, phone-lock change) | Each asks for fingerprint/PIN; cancel changes nothing |
| HV-INT-18a | (0.1.0.18) Grant device admin; enable; trigger an alarm | Screen locks when the alarm starts; revoke the grant ⇒ setting reports not granted; no lock without opt-in |
| HV-AUTH-T1 | (0.1.0.19) Protection off; Tools, Secure watch link; pair with the watch app open; compare the digits; confirm on both | Same six digits on both screens; both report paired; arming and alarms work afterwards |
| HV-AUTH-T3 | (0.1.0.19) Start pairing and refuse on the watch; repeat and wait 2 minutes | No key on either side; reason shown |
| HV-AUTH-T4 | (0.1.0.19) While paired clear the app data of the phone app, then separate | The watch still alarms and marks it as unverified; pairing again works |
| HV-AUTH-T2 | (0.1.0.20) While paired send a control from a second, unpaired installation of the watch app (or resend a captured one) | Ignored and journaled; protection state unchanged |
| HV-INT-21a | (0.1.0.21) Run a separation, dismiss, open Security journal | Entries present with integrity passed |
| HV-INT-32a | (0.1.0.32) Walk away from the phone with only the watch; then switch the setting off and repeat | Watch alarms; with the setting off it shows "Phone-loss alarm OFF" and does not alarm |
| HV-INT-33a | (0.1.0.33) Press UP on the watch with the phone in a bag | Phone rings loudly; stops on the second press, in the app or after 60 s |
| HV-INT-34a | (0.1.0.34) Tap "Ring" with the watch nearby, with the watch app closed and with the watch out of range | Watch vibrates/beeps; the app shows received, not confirmed or unreachable accordingly |
| HV-INT-35a | (0.1.0.35) Enable (allow and then refuse the location permission), arm, lock the phone, separate, open Incidents | Position with age, accuracy and source; with the permission refused monitoring runs normally and no place is stored |
| HV-INT-36a | (0.1.0.36) Open Incidents with ≥ 2 located incidents | Points plotted, newest highlighted, no network traffic |
| HV-UI-02 | (0.1.0.39) Open the dashboard in each state | No green/healthy presentation outside PROTECTED without findings |
| HV-UI-03 | (0.1.0.40) Add the widget; arm, separate, kill the app | Widget follows the state; after process death the age keeps counting |
| HV-UI-04 | (0.1.0.41) Add the tile; tap while off, while protected, during an alarm | Arms; opens the app; opens the app |
| HV-WATCH-09 | (0.1.0.42) Review the watch screen in each state on the Fenix 7X | Text fits, nothing overlaps, states unambiguous |
| HV-WATCH-10 | (0.1.0.43) Set the watch to Hebrew and Russian; open the app | Letters are displayed and Hebrew reads right to left; otherwise record which strings fail |
| HV-UI-05 | (0.1.0.43) Switch each language; check Hebrew RTL layout on the phone | Screens readable, no clipping |
| HV-INT-44a | (0.1.0.44) Use for a day; open Reliability | Plausible numbers; reset works |
| HV-BATT-01 | (0.1.0.45) Armed for 8 h; compare battery use with and without the features | Record real drain (not measurable here) |
| HV-INT-46a | (0.1.0.46) Disable Bluetooth/notifications, open Self check, use Fix | Finding shown with a working Fix button |
| HV-INT-47a | (0.1.0.47) Export, change settings, restore on the phone (and onto a reinstalled app) | Settings return; wrong passphrase rejected; restore refused while armed |

## 3. Recording results

For each case add a row to `HARDWARE_VALIDATION.md`: phone, Android, watch, firmware, Garmin Connect version, case id, result (`PASS`/`FAIL`/`N/A`), commit, evidence folder name, notes. A `FAIL` is a defect: open it in the audit ledger, never edit the criteria.

## 4. Platform limitations that apply (do not claim otherwise)

- Android cannot guarantee that the process survives power-off, radio disablement, force-stop, OEM killing or factory reset.
- Connect IQ has no continuously running one-second background daemon; the short-grace watch alarm is foreground-only; background is event-driven plus a 5-minute watchdog.
- RSSI is not distance; presence is the Garmin link state.
