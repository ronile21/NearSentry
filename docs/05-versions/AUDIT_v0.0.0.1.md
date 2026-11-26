# Audit of v0.0.0.1 — Findings Ledger

- Audit date: 2026-11-23 (initial review), 2026-11-26 (remediation)
- Audited commit: `eb35be7` (tag `v0.0.0.1`)
- Status of v0.0.0.1: **released and frozen**. Its code and release notes are not rewritten. This ledger is an addendum: it records what the audit found and where each fix ships.

Evidence levels used below:

- **Automated** — deterministic JVM/Dart test in this repository, run by CI and locally (commands in `docs/04-testing/TEST_STRATEGY.md`).
- **Hardware pending** — behavior that only a real Samsung phone + Fenix 7X can prove. Nothing in this column is claimed as verified until evidence is recorded in `docs/06-operations/HARDWARE_VALIDATION.md`.

| ID | Finding | Severity | Resolution | Ships in | Automated evidence | Hardware |
|---|---|---|---|---|---|---|
| F-01 | Grace timer used `Handler.postAtTime` with an `elapsedRealtime` deadline (`uptimeMillis` domain). Alarm was delayed by total deep-sleep time since boot. | High | `DeadlineTimer`: relative delays only, monotonic re-check on every wake-up | 0.0.1.1 | `DeadlineTimerTest`, `ProtectionCoordinatorTest.alarmIsNotDelayedByEarlierDeepSleep` (virtual-time model with separate uptime/elapsed clocks) | HV-DOZE-01 |
| F-02 | No wake lock, no Doze-capable timer, no liveness supervision; docs claimed "durable timers". | High | Partial wake lock through GRACE/ALARM; `setAndAllowWhileIdle` health alarm; periodic monitor refresh with response timeout; self-heal | 0.0.1.1 | `ProtectionCoordinatorTest` health/wake-lock cases, `AndroidAdaptersTest` | HV-DOZE-01..03 |
| F-03 | Dismissal used `BIOMETRIC_STRONG\|DEVICE_CREDENTIAL`, rejected by AndroidX on API 28–29; `AlarmActivity` returned silently on failure; no error callbacks. | High | `DismissalAuthPolicy` per API level, `DismissalAuthenticator` with explicit outcomes, visible status in `AlarmActivity` (ADR-0012) | 0.0.2.1 | `DismissalAuthPolicyTest`, `DismissalAuthenticatorTest` | HV-AUTH-01..04 |
| F-04 | `ALARM + anchor present → PROTECTED` clears an alarm without authentication. | Medium (intentional) | **Behavior preserved** (approved product decision). Risk and mitigation options documented in ADR-0014; owner decision D-2 requested. | 0.0.2.1 (docs) | state-machine vectors, `alarmRecoveryReturnsToProtectedAndStopsEffects` | HV-ALARM-04 |
| F-05 | Watch STOP authorization boundary undocumented; replayed/old `CONTROL` could act. | Medium | Boundary documented (ADR-0011); STOP refused during ALARM (already true) and now covered by tests; control replay protection (`wepoch`/`cseq`) | 0.0.0.2 / 0.0.3.1 | `watchStopCannotDismissAnActiveAlarm`, `staleWatchStopReplayCannotDisarmALaterSession` | HV-WATCH-05 |
| F-06 | Watch `START` silently switched developer simulation mode off. | Low | Behavior preserved and documented (ADR-0010); now recorded in telemetry | 0.0.1.1 | `watchStartLeavesSimulationAndRecordsIt` | — |
| F-07 | Monitoring notification always said "Monitoring your trusted device"; DEGRADED had no notification; ARMING could hang forever. | High | State-reflecting notification, high-priority degraded notification, 20 s ARMING timeout, prerequisite watcher, boot/process recovery | 0.0.1.1 | `ProtectionCoordinatorTest` degradation cases, `AndroidAdaptersTest` | HV-DEGRADE-01..04 |
| F-08 | Repo/branch/tag inconsistencies: AGENTS.md demanded branch `v0.0.0.1` for all work; docs claimed tag/branch states that differ per branch. | Medium | Verified remote state; documented in `RELEASE_PLAN.md` and ADR-0008; AGENTS/BRANCHING updated | 0.1.0.1 | `scripts/check-version-consistency.py` (CI) | — |
| F-09 | CI covered only Dart + `flutter build`; no Kotlin tests, no Garmin build, branch filter excluded version branches. | Medium | New workflow (Dart, Flutter, Kotlin + coverage, APK, Garmin where SDK is available, dependency/secret checks) | 0.1.0.1 | `.github/workflows/ci.yml` | — |
| F-10 | Missing tests: no coordinator/runtime tests, no persistence, adapter, protocol, bridge or conformance tests. | High | 120 Kotlin tests, 69 Dart domain tests, 17 Flutter tests, Dart model/controller/conformance tests, shared state-machine vectors | 0.0.1.1–0.1.0.1 | see test strategy | — |
| F-11 | No physical-device validation of final v0.0.0.1 commit; reconnect-recovery shipped unverified. | High | Validation kit + scripts + exact binaries/commit; **not yet executed** | 0.1.0.1 | n/a | **PENDING — requires owner hardware** |
| F-12 | Armed intent / anchor / settings written with `apply()` (async); process death could lose "armed". | High | Synchronous `commit()` for intent, identity, settings | 0.0.1.1 | `SentryRepositoryTest` | — |
| F-13 | `GARMIN` adapter logged device names/identifiers and full inbound payloads at INFO. | Low (privacy) | Trace feeds in-app diagnostics only; logcat only when explicitly enabled | 0.0.1.1 | review | — |
| F-14 | Garmin monitor shared mutable state between SDK callbacks and main thread. | Medium | Volatile fields + synchronized device map | 0.0.1.1 | review; hardware to confirm callback threading | HV-DOZE-02 |
| F-15 | Phone→watch messages unordered/unacknowledged: a delayed `ARMED` could silence a newer `ALARM`; lost messages left watch desynchronized. | High | Protocol v2: `epoch`/`seq`, strictly-newer admission on the watch, ACK correlation, bounded retry, stale-epoch resync (ADR-0013) | 0.0.3.1 | `WatchProtocolTest`, `WatchSynchronizationTest` | HV-WATCH-01..04 |
| F-16 | Dart reference engine diverged from the native engine (ARMING + anchor absent / service restart). | Medium | Fixed; both engines verified against the same 60 vectors | 0.0.1.1 | `state_machine_conformance_test.dart`, `StateMachineConformanceTest` | — |
| F-17 | Telemetry `appVersion` hard-coded to `0.0.0.1`. | Low | Version taken from the installed package | 0.0.1.1 | `ProtectionCoordinatorTest.everyAcceptedTransitionIsRecordedWithCause` | — |

## Open items (not defects fixed by this work)

| ID | Item | Why open |
|---|---|---|
| R-01 | `GRACE + DEGRADED → DEGRADED` drops a pending separation alarm. A visible degraded notification is raised, but a thief who also kills monitoring during the grace window avoids the alarm. | Changing it is a security-policy decision (false alarms vs missed alarms). Owner decision **D-1**; recommendation in ADR-0014. |
| R-02 | Connect IQ `phoneConnected`/device-status delivery while Android is in Doze and while the watch app is backgrounded is not guaranteed by Garmin. | Platform limitation; must be measured (HV-DOZE-02, HV-WATCH-06) and recorded. |
| R-03 | Monkey C sources could not be compiled or run in the engineering environment (Garmin device definitions require an authenticated SDK Manager download). | Compile + on-watch tests are part of the owner hardware gate. |
