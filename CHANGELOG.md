# Changelog

All notable NearSentry product releases are recorded here.

## [0.1.0.47] - Unreleased (engineering-complete on the session branch; hardware validation pending)

### Added
- **Advisory protection intelligence (0.1.0.2–0.1.0.11, ADR-0017):** signal/link evidence, loss assessment, risk scoring, opt-in bounded false-alarm reduction, opt-in adaptive learning, motion evidence, validated configuration, profiles, automatic profile rules, watch early warning (`WARN`).
- **Alarm lifecycle and effects (0.1.0.12–0.1.0.15, ADR-0018):** one incident identity with a forward-only elevated pre-alarm stage, independent effect channels (flash, watch alert), fail-secure silent mode, effect preview, locked maximum profile.
- **Security (0.1.0.16–0.1.0.21):** tamper observer, authorization matrix with single-use tickets, optional force-lock on theft alarm, authenticated phone-watch link with owner-verified pairing on both devices (ADR-0019), hash-chained security journal with filters and redacted export.
- **Recovery and tools (0.1.0.32–0.1.0.36):** bidirectional protection switch, find phone from watch, find watch from phone, last known location, local incident map.
- **Surfaces (0.1.0.39–0.1.0.47):** health card on the dashboard, home-screen widget, Quick Settings tile, watch UI refinements, six languages (en/he/ru/es/fr/de, RTL) on all phone screens, notifications, widget, tile and the watch, local reliability analytics, power counters, self-diagnostics with repair guidance, AES-GCM encrypted configuration backup with preview and rollback.
- **Completion of 2026-12-24:** outcomes for find watch/phone, incident details, labels, deletion and filters, self check with statuses and history, reliability time window, place rules, shortcuts for widget and tile.
- **Agents:** 15 permanent professional roles and 15 ANTI agents with a challenge protocol under `.agents/`, available in Claude Code through the generated `.claude/agents/`; CI checks pairs, paths and generated files.

### Fixed
- Find-phone state could stay on after an alarm; the pre-alarm notification replaced the challenge notification; the test "stop alarm" button could reach a real alarm on the watch; the watch background process reset stored settings.
- An incident interrupted by a restart could later be counted as recovered.
- During an alarm or an "is it you?" countdown the action button is the first item on the dashboard.
- CI: removed the crashing `setup-android` step.

### Changed
- Unknown configuration values are now rejected instead of normalised; alarm volume is honoured; version metadata is 0.1.0.47.

### Known limits
- No hardware evidence for any of the above. Garmin is not verified to expose RSSI or a charging state.
- The debug APK builds. The watch app was compiled only against a substitute device definition; a real build needs the owner's Connect IQ SDK.
- Translations were not reviewed by native speakers.

## [0.1.0.1] - Unreleased (engineering-complete release candidate; hardware validation pending)

### Added
- CI workflow, `scripts/verify.sh`, version/metadata, local-first, coverage-floor and Monkey C static gates.
- Hardware validation plan with numbered cases and build/install/evidence scripts.
- v0.0.0.1 audit ledger, reconciled release plan, requirement traceability, phone/watch protocol specification, ADR-0008..0015.

### Changed
- Version metadata unified at 0.1.0.1.
- **D-1 fail-secure (ADR-0016):** monitoring lost while the anchor is already absent now raises ALARM instead of silently dropping the pending alarm.
- **D-2 `alarmClearPolicy` (ADR-0016):** a returning anchor no longer clears a real alarm by default; fingerprint/PIN is required. The owner can select `auto_clear` in Settings.
- Phone→watch protocol carries `autoClear`; new tracked `FLIGHT` command with `flightMs`.
- Forward plan reduced to the owner's Garmin Fenix 7X + Samsung phone; versions 0.1.0.22–0.1.0.31, 0.1.0.37, 0.1.0.38, 0.1.0.49 and 0.1.0.51 removed.

### Added (ADR-0016)
- "Is it you?" challenge (fingerprint/PIN, 30 s, then alarm) when Bluetooth or airplane mode is switched on while protected.
- Owner-declared, bounded (24 h) FLIGHT mode with authenticated entry, persisted across process death/reboot, anchor revalidation on exit and no silent disarm.
- States CHALLENGE and FLIGHT, 7 new events, 155 generated conformance vectors; Watch FLIGHT display and flight-aware disconnect handling.

## [0.0.3.1] - Unreleased

### Added
- Phone/watch protocol 2: ordered (`epoch`/`seq`), acknowledged, retried and resynchronising state delivery; replay-protected watch controls; `watchSync` diagnostics.

### Fixed
- A delayed or duplicated `ARMED` could silence a newer `ALARM` on the watch.

## [0.0.2.1] - Unreleased

### Fixed
- Alarm dismissal on Android 9–10 (unsupported authenticator combination) and silent failure when authentication is unavailable; the alarm screen now explains the reason.
- Alarm screen crashed on Android 8.0 (API 27-only calls).
- Refused actions (missing prerequisites, authentication failure) are shown in the app instead of being swallowed.

## [0.0.1.1] - Unreleased

### Fixed
- Grace deadline mixed `elapsedRealtime` with the uptime clock and was delayed by deep sleep; alarm effects were not protected by a wake lock.
- DEGRADED was invisible: the ongoing notification always claimed protection; ARMING could hang; no reboot/process-death handling.
- Armed intent and settings were written asynchronously.
- Dart reference engine diverged from the native engine in two transitions.
- Telemetry `appVersion` was hard-coded.

### Added
- Doze-capable health supervision, prerequisite watcher, boot receiver, "NOT protecting" notification, `degradedReason`.

## [0.0.0.2] - Unreleased

### Added
- Added creator branding and visible version identity to both Android and Garmin apps: NearSentry by Roni / v0.0.0.2.
- Added an Android About screen with creator and version metadata; private email support is wired and will display once the exact address is configured.
- Touch-screen controls on the Garmin watch app.
- Large on-screen SYSTEM ON/OFF toggle that arms or disarms NearSentry while retaining the physical START/STOP control.
- On-screen MUTE/UNMUTE button during an active watch alarm.

### Fixed
- Garmin reconnect state is reconciled from device-setting callbacks, foreground polling, and confirmed phone-app messages.
- Real separation alarms persist an explicit `alarmRecoverable` flag so reconnect recovery survives watch-app lifecycle/reopen.
- Reconnect after a real separation alarm clears stale DISCONNECTED/ALARM state, stops watch alarm output, and returns to ARMED without turning protection off.
- Dart and Android state-machine tests are aligned with ALARM + trusted-anchor recovery -> PROTECTED.


## [0.0.0.1] - 2026-09-23

### Added
- Fenix 7X physical controls: START/STOP toggles protection and DOWN toggles persistent watch-local MUTE/UNMUTE during ALARM without disarming or dismissing Android.
- Watch-to-Android CONTROL/START and CONTROL/STOP synchronization plus passive Android Connect IQ listener registration.
- Armed-only Garmin background policy: event-driven phone messages and a five-minute watchdog; one-second connection polling remains foreground-only for battery efficiency.
- Fenix 7X Connect IQ companion app with synchronized armed state, foreground phone-disconnect detection, watch vibration/tone alarm, background phone-message handling, five-minute Garmin background fallback, diagnostics and build tooling.
- Android-to-watch command bridge using the official Garmin Connect IQ Mobile SDK and the shared NearSentry watch application ID.
- First end-to-end NearSentry MVP.
- Flutter Material 3 application with onboarding, setup, dashboard, grace/alarm UX, history, settings, and diagnostics.
- Deterministic pure Dart protection engine with explicit invalid transitions and monotonic grace deadlines.
- Android connected-device foreground service and native enforcement state engine.
- Official Garmin Connect IQ Companion App SDK adapter for device-status observations.
- Durable local settings, trusted-anchor enrollment, armed intent, runtime generation, and bounded telemetry.
- Idempotent phone alarm controller with notification, system alarm audio, vibration, and full-screen intent path where Android permits.
- Biometric/device-credential alarm dismissal.
- Explicit developer simulation mode for connected/disconnected/transient/recovery/degraded/alarm/service-restart flows.
- Native/Dart state-machine architecture ADR and Garmin SDK ADR.
- Physical-device validation matrix and developer guide.

### Added
- NearSentry Android launcher icon with shield/proximity visual identity.
- `ANDROID_BUILD_INSTALL.BAT` for fast incremental build, in-place install, and launch on the directly connected Android device without cleaning or uninstalling.

### Fixed
- Real separation alarms now auto-recover when the trusted phone reconnects: watch and Android alarm effects stop and monitoring returns to ARMED/PROTECTED without disarming.
- Garmin anchor monitoring now unregisters only device-status callbacks on stop and preserves the independent application-message listener used by Fenix controls.
- Garmin Android watch messaging now owns explicit Connect IQ SDK initialization/readiness, queues the most recent command until `onSdkReady()`, and exposes transport-stage diagnostics for SDK, device, app and send operations.
- Garmin watch app now registers foreground phone messaging during both `onStart()` and `getInitialView()`, and resets persisted Last-command diagnostics to `BOOT-1` on each foreground startup so stale messages cannot be mistaken for live transport.
- Added self-repair for the trusted Garmin anchor after watch reset/re-pair: when the stored device identifier is stale but exactly one connected Garmin with the same enrolled name is present, NearSentry refreshes the stored identifier before watch messaging.
- Added bidirectional Garmin watch handshake and diagnostics: PING/ACK, foreground/background command acknowledgements, Android app-event registration, and visible last-ACK state.
- Silent phone alarm path: alarm playback now uses MediaPlayer with USAGE_ALARM, requests transient exclusive audio focus, temporarily raises STREAM_ALARM to maximum, loops playback, restores the previous alarm volume on dismissal, and logs audio diagnostics.
- Android resource linking failure caused by invalid alarm-theme lock-screen style attributes; lock-screen/screen-on behavior remains implemented through the Activity API and manifest.
- Dart 3.10 compile failure caused by a non-constant `Duration.isNegative` assertion in the const protection policy.
- Deprecated Flutter radio selection API in trusted-device setup.
- Android full-clean installer no longer requires a globally installed Gradle distribution and now validates the active version branch and direct ADB authorization.

### Validation

Physically verified during development on Samsung Android + Garmin Fenix 7X:
- Android build/install
- Garmin build/install prior to the final recovery patch
- live Android-to-watch messaging
- watch START/STOP arming
- foreground disconnect escalation
- watch vibration and audible alarm

Final release-candidate rebuild and reconnect-recovery verification are required after the last recovery patch.

### Known limitations
- short-grace custom watch disconnect detection is foreground-only because Connect IQ does not provide a continuous one-second background daemon
- background watch protection uses event-driven messages plus a five-minute temporal watchdog
- OEM/background/battery/full-screen behavior is not exhaustively validated across Android devices

