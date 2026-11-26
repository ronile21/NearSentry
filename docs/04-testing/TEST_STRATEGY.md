# Test Strategy

## Layer 1 — pure Dart domain

Run:
- format
- analyze
- unit tests

Coverage targets:
- arm/validation
- disconnect -> grace
- monotonic deadline
- recovery before deadline
- duplicate absent event does not extend deadline
- alarm persistence after anchor recovery
- degraded -> revalidation
- explicit invalid transition

## Layer 2 — Flutter presentation

Widget tests cover core status rendering:
- protected
- grace countdown
- alarm

Further device-level UI validation covers onboarding, permission setup, settings, diagnostics and native bridge behavior.

## Layer 3 — Kotlin native

Run (`app/android` as working directory; needs Android SDK; see `scripts/verify.sh`):

```bash
./gradlew :sentry:testDebugUnitTest :sentry:createDebugUnitTestCoverageReport
```

- `ProtectionCoordinator` holds every protection decision behind ports (`Ports.kt`) and is tested on a virtual platform (`VirtualTime`: separate *uptime* and *elapsed* clocks, `deepSleep()` advances only elapsed) with fakes for storage, monitor, watch, alarm, host, notifier, wake lock and ticker. These tests cover grace/alarm/recovery, degradation, health supervision, boot/process recovery, watch control, protocol ordering/retry/resync, settings and telemetry.
- `StateMachineConformanceTest` and the Dart `state_machine_conformance_test` run the same 60-vector table.
- Robolectric component tests cover `SentryRepository` (persistence, clamping, retention, corruption), Android adapters (scheduler, wake lock, Doze health ticker, notifications), `AlarmController` effects and the `DismissalAuthenticator` failure path. Robolectric needs the `android-all` jar; offline sandboxes set `ROBOLECTRIC_DEPENDENCY_DIR`.
- Not unit-testable and therefore hardware-only: `GarminAnchorMonitor`, `GarminWatchMessenger` (Garmin SDK), `AlarmActivity` interaction, BiometricPrompt success/cancel callbacks, Doze/OEM behaviour. They are excluded from the unit coverage claim and covered by the hardware plan.

Coverage target: ≥ 90 % line coverage of the testable decision logic (`ProtectionCoordinator`, `NativeProtectionEngine`, `WatchProtocol`, `DeadlineTimer`, `SentryRepository`) enforced by `scripts/check-coverage.py` in CI. Coverage is a floor, not the proof: the cases above assert behaviour.

Android/device validation must also cover:
- service lifecycle
- persistence
- alarm idempotency
- BiometricPrompt dismissal
- permission mapping
- process recreation

## Layer 4 — Garmin hardware

Mocks/simulator do not prove Garmin reliability. Required real-device cases:
- normal connection/separation/recovery
- screen off
- Flutter killed
- Garmin Connect backgrounded
- Bluetooth toggle
- watch reboot
- phone reboot
- battery saver/OEM optimization

## Layer 5 — soak

Run multi-hour/day armed sessions and record:
- detection latency
- false alarms/hour
- missed separations
- recovery latency
- service restarts
- battery consumption

## CI status

Repository workflow definitions may exist, but GitHub Actions is disabled for this repository. Do not treat workflow configuration as executed validation.
