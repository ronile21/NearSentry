# Owner-approved forward release plan (0.1.0.2–0.1.0.51)

Approval: 2026-11-27, project owner, ChatGPT NearSentry planning conversation. 34 versions remain approved after the 2026-12-05 scope reduction (14 removed by the owner); 2 explicitly rejected (0.1.0.48, 0.1.0.50). This is a prospective scope specification, not implementation or release evidence. Baseline: 0.1.0.1 Closed Alpha RC; see [release record](v0.1.0.1.md) and [baseline release plan](RELEASE_PLAN.md). The current VERSION and historical release records are unchanged.

## Implementation status (2026-12-05 session)

Versions 0.1.0.2–0.1.0.21, 0.1.0.32–0.1.0.36 and 0.1.0.39–0.1.0.47 (34) have engineering implementations with automated tests and per-version records (`v0.1.0.N.md`). **None has hardware evidence.** On 2026-12-24 the gaps recorded on 2026-12-05 were closed: the watch side of 0.1.0.19/0.1.0.20 (ADR-0019), full localization (0.1.0.43) and the missing screens; see the "Completed on 2026-12-24" part of each record. Every per-version section below still describes the original approved scope.

## Scope reduction (owner decision, 2026-12-05)

The only supported hardware is the owner's **Garmin Fenix 7X** and the owner's **Samsung Android phone**. All planning for other devices and for distribution was removed: other Garmin models, Wear OS, Samsung Galaxy Watch, Google Pixel Watch, BLE tags, multiple anchors and assets, composite multi-anchor policies, bag/luggage protection, consent-based family protection and production distribution. See ADR-0016. Removed identifiers stay reserved gaps (never renumbered or recycled). Their detailed specifications were deleted from `docs/02-specifications/forward/`; the history remains in git.

## Governance and dependencies

- Preserve the exact owner-approved four-part identifiers. Rejected gaps 0.1.0.48 and 0.1.0.50 and the removed gaps 0.1.0.22, 0.1.0.23, 0.1.0.24, 0.1.0.25, 0.1.0.26, 0.1.0.27, 0.1.0.28, 0.1.0.29, 0.1.0.30, 0.1.0.31, 0.1.0.37, 0.1.0.38, 0.1.0.49, 0.1.0.51 are intentional; never recycle them without explicit owner approval. No renumbering.
- All approved entries are PLANNED / NOT VERIFIED at approval. Approval authorizes scope, not merge, tagging, store publishing, new external dependencies or a claim of feature completion. Owner retains final release authority.
- Sequential engineering baseline: each version inherits accepted predecessors; skipped versions are not dependencies. Independent investigation can proceed, but release acceptance requires prerequisite evidence.
- Before closing future versions, resolve baseline hardware gate: Garmin Monkey C compilation/tests, physical Samsung Android + Fenix 7X E2E, hardware validation evidence and outstanding owner decisions D-1/D-2. Do not conceal the baseline release gap. The session report, not this plan, records prior automated results.
- Keep local-first architecture, native Android enforcement, deterministic policy and adapter boundaries. Never equate RSSI with physical distance. Capability discovery, observation freshness and explicit DEGRADED/UNKNOWN states are mandatory. Flutter is a projection, not the security authority.
- Preserve current approved alarm, authentication and recovery policies until explicitly superseded by an ADR and owner decision. New profiles, risk scores, sensors and advisory warnings must not silently delay confirmed-loss escalation or permit unauthorized disarm.
- Android/Garmin/Wear OS feature availability is a feasibility gate, not a promise. Verify current official SDK/platform/store documentation during implementation, record exact API/OS/firmware versions, and use supported fallbacks. Unsupported combinations remain explicitly unsupported or unverified. No claim of prevention of shutdown, radio disablement, OS kill or reset.
- No iOS/Apple Watch, cloud alert sharing or implied remote family tracking. Local-first family protection is the approved planning interpretation; a backend, external location transfer or changed security policy requires separate owner approval.

## Common implementation and acceptance contract (applies to every approved version)

1. Before coding, create the version record using the repository template; map applicable requirement IDs, affected components, dependencies, threat/failure model, scope exclusions, migrations, capability matrix and measurable acceptance criteria. Any unresolved threshold or platform feasibility must be recorded before implementation; never invent measured performance.
2. Implement deterministic domain behavior, native security enforcement, documented contracts, versioned persistence and explicit failure states. Use ADRs for material architecture/security changes; preserve historical ADRs and approved behavior.
3. Add positive, negative, boundary, regression and relevant concurrency/lifecycle/security tests. Include cross-layer contract and E2E tests where relevant. Keep existing coverage gates (90% floor for measured critical decision logic) and require all critical transitions and defect regressions; no fake test evidence.
4. Run applicable Dart/Flutter/Kotlin analysis, tests, Android build, lint, Garmin/Wear OS compilation and platform-specific checks. Record exact commit, command, environment, result and artifact. Run full baseline regression; distinguish local checks from CI execution.
5. Execute numbered physical phone/watch cases for changed behavior, including foreground/background and connection recovery where applicable. Record model, firmware, Android version, permissions, timestamps, actual effects and evidence. New supported hardware must be qualified; mocks/emulators do not substitute for hardware. Mark inaccessible hardware UNVERIFIED, not passed.
6. Document observed battery/latency/false-positive results where relevant against a recorded baseline. Define and obtain agreement on quantitative budgets before declaring improvement. For location/security/privacy, test permission denial, offline operation and data deletion as applicable.
7. Update requirements/design/specs/ADRs, version record, CHANGELOG and release notes together with code; ensure VERSION and binary metadata consistency at implementation time. Document known limitations and residual risk. A blocked requirement is not completed merely because a fallback exists.
8. Engineering-complete requires passed applicable automated gates and documented hardware-only procedures. Owner acceptance requires physical evidence, resolved blocking decisions, correct version branch/tag/closure process and no unresolved critical/high defects. Do not advance release claims past an unaccepted prerequisite.

## Version index

| Version | Approved scope | Planning status |
|---|---|---|
| 0.1.0.2 | Bluetooth signal-based proximity | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.3 | False-alarm reduction | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.4 | Abrupt versus gradual separation | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.5 | Adaptive sensitivity | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.6 | Motion sensor fusion | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.7 | Real-time risk scoring | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.8 | Configurable protection parameters | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.9 | Protection profiles | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.10 | Automatic profile selection | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.11 | Watch early warning | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.12 | Multi-stage alarm lifecycle | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.13 | Independent alarm effects | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.14 | Watch-only silent mode | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.15 | Maximum protection mode | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.16 | Protection tamper detection | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.17 | Expanded biometric authorization | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.18 | Optional phone lock on theft event | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.19 | Authenticated transport | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.20 | Impersonation and replay resistance | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.21 | Protected security event journal | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.22 | Garmin Fenix expansion | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.23 | Garmin Epix and Enduro expansion | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.24 | Garmin Forerunner and Venu expansion | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.25 | Additional Garmin models | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.26 | Wear OS integration | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.27 | Samsung Galaxy Watch qualification | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.28 | Google Pixel Watch qualification | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.29 | BLE tags and proximity devices | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.30 | Multiple trusted anchors | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.31 | Composite protection policies | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.32 | Bidirectional device protection | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.33 | Find phone from watch | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.34 | Find watch from phone | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.35 | Last known phone location | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.36 | Local incident map | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.37 | Bag and luggage protection | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.38 | Multiple protected assets | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.39 | Unified dashboard | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.40 | Android home-screen widget | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.41 | Android Quick Settings tile | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.42 | Watch interface refinement | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.43 | Localization | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.44 | Local reliability analytics | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.45 | Power optimization | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.46 | Self-diagnostics and repair guidance | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.47 | Encrypted configuration backup | APPROVED / ENGINEERING-COMPLETE (hardware UNVERIFIED) |
| 0.1.0.48 | Cloud contact alert sharing | REJECTED / DO NOT IMPLEMENT |
| 0.1.0.49 | Consent-based family protection | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.50 | iOS and Apple Watch | REJECTED / DO NOT IMPLEMENT |
| 0.1.0.51 | Production readiness and distribution | REMOVED / DO NOT IMPLEMENT |

## Detailed version specifications

**Independent engineering specifications:** [Open the full per-version specification index](../02-specifications/forward/README.md). Each approved entry below links directly to a separate, expanded implementation specification. The overview and approved scope remain unchanged; the linked specifications provide detailed requirements, contracts, tests and acceptance criteria.

### Signal intelligence and adaptive policies

#### 0.1.0.2 — Bluetooth signal-based proximity

**[Open full implementation specification for 0.1.0.2](../02-specifications/forward/v0.1.0.2.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.1.
- **Objective and deliverables:** Introduce optional timestamped RSSI observations with source, age, quality and unavailable state; calibrate per supported adapter; expose filtered signal trend rather than claiming measured distance.
- **Constraints and failure modes:** Use capability discovery; retain disconnect-only fallback and existing alarm deadline. No assumption that Connect IQ exposes RSSI.
- **Verification and acceptance:** Replay noisy, stale, absent and reordered samples; test calibration at known separations on actual supported hardware. Accept only if signal degradation is observable and baseline disconnect detection is unchanged. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.3 — False-alarm reduction

**[Open full implementation specification for 0.1.0.3](../02-specifications/forward/v0.1.0.3.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.2.
- **Objective and deliverables:** Introduce bounded transient-loss hysteresis and observation confidence, with explicit reasons and tuning parameters; distinguish short dropouts from confirmed separation.
- **Constraints and failure modes:** Build on V2 signal quality; hard cap delays using existing security policy. Do not suppress confirmed disconnect indefinitely.
- **Verification and acceptance:** Replay intermittent radio interference, reconnect races, sustained loss and long silence. Compare false-positive rate and worst-case alarm latency against baseline on a labeled trace set; require no regression in mandatory deadline. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.4 — Abrupt versus gradual separation

**[Open full implementation specification for 0.1.0.4](../02-specifications/forward/v0.1.0.4.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.3.
- **Objective and deliverables:** Classify abrupt link loss, gradual weakening and unknown evidence using time windows, quality and trends; expose classification in diagnostics.
- **Constraints and failure modes:** Classification is advisory unless validated; unknown or missing RSSI cannot prevent confirmed alarm.
- **Verification and acceptance:** Replay abrupt exits, slow walking, elevator/obstruction and missing samples; field-test both exit types. Accept with documented confusion matrix and preserved hard alarm deadline. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.5 — Adaptive sensitivity

**[Open full implementation specification for 0.1.0.5](../02-specifications/forward/v0.1.0.5.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.4.
- **Objective and deliverables:** Implement opt-in bounded sensitivity adjustment using local signal variability and recent validated context; persist versioned calibration with reset and explainability.
- **Constraints and failure modes:** Do not learn from active alarms as normal behavior or allow unbounded adaptation. Default to conservative configured policy when context is missing.
- **Verification and acceptance:** Test noisy/stable environments, corrupt calibration, cold start, drift and resets; compare baseline latency and false positives across environments. Accept only with reproducible bounds and user override. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.6 — Motion sensor fusion

**[Open full implementation specification for 0.1.0.6](../02-specifications/forward/v0.1.0.6.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.5.
- **Objective and deliverables:** Add capability-gated phone and watch motion observations with timestamps and quality; use low-power sampling and distinguish stationary/moving/unknown.
- **Constraints and failure modes:** Sensor availability and background delivery vary; no motion reading may override confirmed separation. Minimize retention and permissions.
- **Verification and acceptance:** Test absent sensors, stale data, clock offset, stationary phone and moving watch, both moving, and process restart. Measure real device energy cost and document unsupported combinations. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.7 — Real-time risk scoring

**[Open full implementation specification for 0.1.0.7](../02-specifications/forward/v0.1.0.7.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.6.
- **Objective and deliverables:** Create deterministic explainable risk score from validated link, motion, classification and profile inputs; provide reason codes, weights, bounds and unknown handling.
- **Constraints and failure modes:** No opaque model or score may extend critical deadlines or treat unknown health as protected; version the scoring policy.
- **Verification and acceptance:** Golden vectors for boundaries, missing data, monotonicity and conflicting inputs; replay labeled incidents. Accept with reproducible decisions and no bypass of existing alarm/authentication invariants. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.8 — Configurable protection parameters

**[Open full implementation specification for 0.1.0.8](../02-specifications/forward/v0.1.0.8.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.7.
- **Objective and deliverables:** Expose bounded grace, sensitivity and supported alarm intensity settings; validate ranges in native enforcement, persist atomically, show effective configuration.
- **Constraints and failure modes:** Reject invalid combinations; security-sensitive changes follow approved authentication policy. OS volume restrictions must be surfaced.
- **Verification and acceptance:** Test migration, invalid values, concurrent edits, reboot and settings during active alarm. Verify actual phone/watch effects and default behavior on supported devices. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.9 — Protection profiles

**[Open full implementation specification for 0.1.0.9](../02-specifications/forward/v0.1.0.9.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.8.
- **Objective and deliverables:** Define named local profiles for home, office, gym, street and travel; support custom presets and explicit active profile with safe defaults.
- **Constraints and failure modes:** Profiles cannot weaken mandatory authentication or silently disarm. Resolve concurrent edits and preserve current alarm policy for in-flight events.
- **Verification and acceptance:** Test CRUD, duplicates, profile switch during GRACE/ALARM, restart and corrupted storage; verify UI/native consistency and deterministic effective parameters. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.10 — Automatic profile selection

**[Open full implementation specification for 0.1.0.10](../02-specifications/forward/v0.1.0.10.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.9.
- **Objective and deliverables:** Introduce opt-in rule evaluation for user-defined location/context triggers, precedence, debounce, cooldown and manual override; show why a profile was selected.
- **Constraints and failure modes:** Request minimal location permissions; no continuous tracking by default or remote upload. On unavailable location use safe configured fallback; never auto-disarm.
- **Verification and acceptance:** Test overlapping rules, stale locations, revoked permissions, geofence oscillation, reboot and offline operation. Verify supported background behavior physically; accept with explicit effective profile and no unexpected disarm. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.11 — Watch early warning

**[Open full implementation specification for 0.1.0.11](../02-specifications/forward/v0.1.0.11.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.10.
- **Objective and deliverables:** Send a rate-limited advisory warning before full disconnect where link evidence is available; show warning reason, age and expiry; clear obsolete warnings on resync.
- **Constraints and failure modes:** Do not claim pre-disconnect warnings are guaranteed; unavailable RSSI/transport must be transparent and cannot delay normal alarm.
- **Verification and acceptance:** Test delayed, duplicate, expired and dropped warnings, reconnect and watch foreground/background; prove normal separation alarm still works if warning delivery fails. Apply the common acceptance contract above; record actual results in the version record.

### Alarm lifecycle and security

#### 0.1.0.12 — Multi-stage alarm lifecycle

**[Open full implementation specification for 0.1.0.12](../02-specifications/forward/v0.1.0.12.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.11.
- **Objective and deliverables:** Define warning, elevated alert and full alarm transitions, per-device effects, cancellation and idempotence. Model timing in the native state machine and shared contract.
- **Constraints and failure modes:** Existing confirmed-loss deadline and secure dismissal remain hard constraints; escalation cannot be restarted by duplicate events.
- **Verification and acceptance:** Test every transition, simultaneous timers, sleep, duplicate messages and recovery; physical E2E verifies sound/vibration and stage consistency. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.13 — Independent alarm effects

**[Open full implementation specification for 0.1.0.13](../02-specifications/forward/v0.1.0.13.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.12.
- **Objective and deliverables:** Expose supported phone/watch sound and vibration presets, preview and effective capability. Keep phone and watch selections separate; preserve previous audio state safely.
- **Constraints and failure modes:** Respect OS audio policy, accessibility and watch APIs; do not promise DND bypass. Preview must never disarm or mutate real alarm state.
- **Verification and acceptance:** Test unsupported presets, interrupted preview, rapid changes, audio restoration, muted watch and phone alarm; verify actual effects and failure diagnostics. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.14 — Watch-only silent mode

**[Open full implementation specification for 0.1.0.14](../02-specifications/forward/v0.1.0.14.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.13.
- **Objective and deliverables:** Add explicit opt-in silent-phone policy with visible active mode and independent watch alert; define delivery/health fallback if watch cannot alert.
- **Constraints and failure modes:** Owner must approve fallback semantics if they change alarm behavior. Never silently claim full protection when the only alert channel is unreachable.
- **Verification and acceptance:** Test watch unreachable, notification denial, reconnect, mode change in ALARM and restart. Verify watch effects physically and ensure fallback/degraded behavior is explicit. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.15 — Maximum protection mode

**[Open full implementation specification for 0.1.0.15](../02-specifications/forward/v0.1.0.15.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.14.
- **Objective and deliverables:** Provide one explicit high-risk preset with short permitted grace, conservative sensitivity, visible status and supported escalation; allow authenticated exit.
- **Constraints and failure modes:** No unsupported override of device controls, DND or OS restrictions; use existing safe policy bounds and avoid adaptive weakening.
- **Verification and acceptance:** Replay confirmed loss, transient outages, conflicting profiles and restart; measure time-to-alert and false alarms on actual hardware; verify mode cannot silently downgrade. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.16 — Protection tamper detection

**[Open full implementation specification for 0.1.0.16](../02-specifications/forward/v0.1.0.16.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.15.
- **Objective and deliverables:** Observe supported radio, permission, service, notification and configuration changes; record event reasons and surface DEGRADED/ALARM according to approved policy.
- **Constraints and failure modes:** Cannot prevent power-off, force-stop, factory reset or OS restrictions. Distinguish deliberate user changes from observable loss, and avoid deceptive guarantees.
- **Verification and acceptance:** Inject Bluetooth off, permission revoke, process kill, battery restrictions and missing watch; verify recovery, visible degradation and evidence on supported Android variants. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.17 — Expanded biometric authorization

**[Open full implementation specification for 0.1.0.17](../02-specifications/forward/v0.1.0.17.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.16.
- **Objective and deliverables:** Define an action-to-authorization matrix for settings, anchor removal, disarm and dismissal; centralize challenge lifecycle, cancellation and error handling.
- **Constraints and failure modes:** No raw biometrics; use supported OS credentials; protect against stale authorizations and provide explicit no-credential onboarding/recovery policy.
- **Verification and acceptance:** Test API compatibility, cancellation, lockout, lifecycle recreation, stale result, replay and no enrollment; physical checks with supported credential configurations. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.18 — Optional phone lock on theft event

**[Open full implementation specification for 0.1.0.18](../02-specifications/forward/v0.1.0.18.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.17.
- **Objective and deliverables:** Investigate supported Android lock mechanisms, permissions and policy eligibility; implement opt-in capability-gated locking only if feasible, with clear enrollment and revocation.
- **Constraints and failure modes:** No device-admin or accessibility abuse; no remote wipe or promise of unconditional lock. Require owner approval of security policy and store-policy review before enabling.
- **Verification and acceptance:** Test denied/revoked permission, screen already locked, alarm/dismissal, reboot and unsupported devices. Accept only with real supported lock evidence or an explicit blocked feasibility outcome. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.19 — Authenticated transport

**[Open full implementation specification for 0.1.0.19](../02-specifications/forward/v0.1.0.19.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.18.
- **Objective and deliverables:** Threat-model phone/watch messages; define authenticated session/key lifecycle and version negotiation using supported APIs; bind commands to enrolled identity.
- **Constraints and failure modes:** Use vetted cryptographic primitives where available; never invent security guarantees, log keys, or silently downgrade. Existing protocol sequencing is baseline, not proof of cryptographic authentication.
- **Verification and acceptance:** Test forged/tampered messages, wrong key, re-enrollment, rotation, old peer and key loss; verify interoperability physically. Block strong-auth claims if Garmin capability is insufficient. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.20 — Impersonation and replay resistance

**[Open full implementation specification for 0.1.0.20](../02-specifications/forward/v0.1.0.20.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.19.
- **Objective and deliverables:** Extend V19 identity binding and existing ordering/replay admission with per-session freshness, bounded replay state, explicit trust reset and downgrade policy.
- **Constraints and failure modes:** Distinguish V0.0.3.1 existing sequence checks from new adversarial proof. No trust-on-name or automatic trust of unknown replacement devices.
- **Verification and acceptance:** Test copied identity, replay after reboot, duplicates, reordering, stale epoch, pairing change and state rollback; require rejected unauthorized control and recovery without bypass. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.21 — Protected security event journal

**[Open full implementation specification for 0.1.0.21](../02-specifications/forward/v0.1.0.21.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.20.
- **Objective and deliverables:** Define structured reason-coded local events, bounded retention, protected storage and user-controlled redacted export; include event IDs and chronology across devices where possible.
- **Constraints and failure modes:** Do not promise tamper-proof logs on compromised OS; no secrets, biometrics or unsolicited location export. Encryption/integrity claims require evidence.
- **Verification and acceptance:** Test capacity, restart, clock change, corruption, export redaction and unauthorized access; verify diagnostics reconstruct representative alarm incidents. Apply the common acceptance contract above; record actual results in the version record.

### Wearable and BLE compatibility

#### 0.1.0.22 — REMOVED

Removed by the owner on 2026-12-05 (other Garmin models are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Garmin Fenix expansion.

#### 0.1.0.23 — REMOVED

Removed by the owner on 2026-12-05 (other Garmin models are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Garmin Epix and Enduro expansion.

#### 0.1.0.24 — REMOVED

Removed by the owner on 2026-12-05 (other Garmin models are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Garmin Forerunner and Venu expansion.

#### 0.1.0.25 — REMOVED

Removed by the owner on 2026-12-05 (other Garmin models are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Additional Garmin models.

#### 0.1.0.26 — REMOVED

Removed by the owner on 2026-12-05 (other wearable platforms are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Wear OS integration.

#### 0.1.0.27 — REMOVED

Removed by the owner on 2026-12-05 (other wearable platforms are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Samsung Galaxy Watch qualification.

#### 0.1.0.28 — REMOVED

Removed by the owner on 2026-12-05 (other wearable platforms are not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Google Pixel Watch qualification.

#### 0.1.0.29 — REMOVED

Removed by the owner on 2026-12-05 (additional BLE hardware is not the owner's device; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: BLE tags and proximity devices.

### Multi-anchor and asset protection

#### 0.1.0.30 — REMOVED

Removed by the owner on 2026-12-05 (additional anchors are additional hardware; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Multiple trusted anchors.

#### 0.1.0.31 — REMOVED

Removed by the owner on 2026-12-05 (composite policies only make sense with multiple anchors; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Composite protection policies.

#### 0.1.0.32 — Bidirectional device protection

**[Open full implementation specification for 0.1.0.32](../02-specifications/forward/v0.1.0.32.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.21.
- **Objective and deliverables:** Support explicit protection direction for lost/forgotten phone or watch; correlate incidents and prevent alarm feedback loops; show source and destination.
- **Constraints and failure modes:** Reuse existing bidirectional functionality where present. Each direction depends on supported capabilities; loss of link may prevent remote alert commands.
- **Verification and acceptance:** Test independent loss, simultaneous detection, duplicate incidents, asymmetric connectivity, recovery and secure dismissal; prove real bidirectional alerts where supported. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.33 — Find phone from watch

**[Open full implementation specification for 0.1.0.33](../02-specifications/forward/v0.1.0.33.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.32.
- **Objective and deliverables:** Add user-triggered authenticated/enrolled find-phone command while connected, with timeout, acknowledgement, cancellation and distinct effect from theft alarm.
- **Constraints and failure modes:** Do not allow find commands to dismiss or mutate real alarm; rate-limit nuisance requests and show unavailable transport.
- **Verification and acceptance:** Test lost ACK, duplicate request, cancellation, concurrent real alarm and disconnected watch; physical confirmation of phone sound and correct timeout. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.34 — Find watch from phone

**[Open full implementation specification for 0.1.0.34](../02-specifications/forward/v0.1.0.34.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.33.
- **Objective and deliverables:** Add capability-gated find-watch request with visible delivery/ACK state and cancel/timeout; use supported watch vibration/tone APIs.
- **Constraints and failure modes:** No promise of remote ringing while disconnected or in unsupported background mode; distinguish command accepted from effect confirmed.
- **Verification and acceptance:** Test unsupported models, stale ACK, reconnect, rate limit and active alarm priority; confirm effect physically on each supported adapter class. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.35 — Last known phone location

**[Open full implementation specification for 0.1.0.35](../02-specifications/forward/v0.1.0.35.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.34.
- **Objective and deliverables:** Capture timestamped last known phone location for an incident where permission and OS availability allow; store accuracy, age and provenance locally.
- **Constraints and failure modes:** Explicit opt-in; no remote tracking, background guarantee or exact location claim. Location denial must not disable core protection.
- **Verification and acceptance:** Test missing/stale location, revoke permission, low accuracy, offline and retention deletion; physical field validation of last-known display and uncertainty. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.36 — Local incident map

**[Open full implementation specification for 0.1.0.36](../02-specifications/forward/v0.1.0.36.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.35.
- **Objective and deliverables:** Display locally stored separation incidents with timestamps, accuracy and filters; provide accessible list/offline fallback and deletion controls.
- **Constraints and failure modes:** Avoid sending coordinates to external map providers without explicit separate approval; investigate offline rendering and licensing. No implied live tracking.
- **Verification and acceptance:** Test empty history, poor accuracy, offline, large history, deletion, RTL and accessibility; verify no unexpected location network transmission. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.37 — REMOVED

Removed by the owner on 2026-12-05 (depends on additional BLE hardware; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Bag and luggage protection.

#### 0.1.0.38 — REMOVED

Removed by the owner on 2026-12-05 (depends on additional protected hardware; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Multiple protected assets.

### UX, localization and operational reliability

#### 0.1.0.39 — Unified dashboard

**[Open full implementation specification for 0.1.0.39](../02-specifications/forward/v0.1.0.39.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.36.
- **Objective and deliverables:** Design phone dashboard for protected assets, anchors, active incidents, degradation and effective policies; make last-observation freshness and unavailable states obvious.
- **Constraints and failure modes:** UI must project native truth; never infer healthy from stale cache or simulation. Maintain accessibility and existing critical controls.
- **Verification and acceptance:** Widget/state tests for partial data, stale status, empty lists, active alarms and lifecycle; E2E against native runtime and representative watch adapters. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.40 — Android home-screen widget

**[Open full implementation specification for 0.1.0.40](../02-specifications/forward/v0.1.0.40.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.39.
- **Objective and deliverables:** Add native-backed widget with concise status, freshness, safe navigation and explicit unavailable/degraded display; minimize update cost.
- **Constraints and failure modes:** Widget refresh is OS-controlled, not a guaranteed real-time stream. No unauthenticated sensitive action from widget.
- **Verification and acceptance:** Test restart, process death, stale data, multiple widget instances, launcher differences and lock state; physical verification and battery measurement. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.41 — Android Quick Settings tile

**[Open full implementation specification for 0.1.0.41](../02-specifications/forward/v0.1.0.41.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.40.
- **Objective and deliverables:** Provide supported Quick Settings entry for viewing state and authorized protection controls; synchronize tile with native state and lock-screen policy.
- **Constraints and failure modes:** No bypass of alarm dismissal or security-sensitive authentication; tile shows unknown/stale state accurately.
- **Verification and acceptance:** Test tile lifecycle, locked device, active alarm, process death, unsupported API and rapid taps; verify actual Android tile behavior. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.42 — Watch interface refinement

**[Open full implementation specification for 0.1.0.42](../02-specifications/forward/v0.1.0.42.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.41.
- **Objective and deliverables:** Improve readable watch status, connection freshness, alarm controls, diagnostics and shortcuts across qualified display/input types; use shared semantics.
- **Constraints and failure modes:** Keep critical controls accessible and authorization unchanged; no overlap/truncation, or misleading foreground/background status.
- **Verification and acceptance:** Render/test supported screen classes and input methods; physically exercise touch/buttons, accessibility where available, alarm, reconnect and stale transport. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.43 — Localization

**[Open full implementation specification for 0.1.0.43](../02-specifications/forward/v0.1.0.43.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.42.
- **Objective and deliverables:** Implement English, Hebrew, Russian, Spanish, French and German resources across phone and supported watch UI; include RTL, plurals, locale formats and fallback.
- **Constraints and failure modes:** Security prompts must retain meaning; no Arabic or additional languages are required by this approval. Document watch font/locale constraints rather than silently dropping strings.
- **Verification and acceptance:** Test missing keys, locale switching, RTL, text overflow, pluralization and fallback; review translations and validate critical flows on phone/watch. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.44 — Local reliability analytics

**[Open full implementation specification for 0.1.0.44](../02-specifications/forward/v0.1.0.44.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.43.
- **Objective and deliverables:** Derive local counts and distributions for disconnects, alarm latency, acknowledged false alarms, degraded time and recovery; show sample size and unknown outcomes.
- **Constraints and failure modes:** No inferred theft/false-positive ground truth without user evidence; no remote analytics. Bound storage and allow deletion.
- **Verification and acceptance:** Test duplicate incidents, clock changes, missing data, aggregation correctness and deletion; reconcile analytics against event journal and representative traces. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.45 — Power optimization

**[Open full implementation specification for 0.1.0.45](../02-specifications/forward/v0.1.0.45.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.44.
- **Objective and deliverables:** Profile phone/watch energy and runtime costs; optimize sampling, wake locks, scheduling and transport within documented protection latency bounds.
- **Constraints and failure modes:** No weakening of security deadlines or hiding degraded status to save battery; measure actual hardware, not only emulator.
- **Verification and acceptance:** Compare baseline and optimized idle/armed/alarm/overnight scenarios with device and firmware documented; require no critical detection regression and report measured consumption. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.46 — Self-diagnostics and repair guidance

**[Open full implementation specification for 0.1.0.46](../02-specifications/forward/v0.1.0.46.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.45.
- **Objective and deliverables:** Add health checks for permissions, enrollment, transport, timers, storage, notifications and power constraints; produce actionable explanations and safe repair flow.
- **Constraints and failure modes:** Never silently auto-enable permissions, bypass authentication or claim repairs without revalidation; protect sensitive diagnostic content.
- **Verification and acceptance:** Inject each observable failure, verify detection and recovery guidance, test repeated failures and export redaction; real-device validation of representative conditions. Apply the common acceptance contract above; record actual results in the version record.

### Privacy, family and production readiness

#### 0.1.0.47 — Encrypted configuration backup

**[Open full implementation specification for 0.1.0.47](../02-specifications/forward/v0.1.0.47.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.46.
- **Objective and deliverables:** Define user-initiated local encrypted export/import for supported settings and profiles with schema version, integrity checks and restore preview.
- **Constraints and failure modes:** Do not export secrets, session keys or trusted identity credentials by default; require re-enrollment when needed; no cloud dependency. Use vetted encryption and safe key handling.
- **Verification and acceptance:** Test incorrect password/key, tampering, truncation, old schema, duplicate import and interrupted restore; verify atomic rollback and no unapproved armed-state restoration. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.48 — REJECTED

Cloud alert sharing with trusted contacts was explicitly rejected by the owner. No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap.

#### 0.1.0.49 — REMOVED

Removed by the owner on 2026-12-05 (family protection removed by the owner; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Consent-based family protection.

#### 0.1.0.50 — REJECTED

iOS / Apple Watch feasibility and implementation was explicitly rejected by the owner. No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap.

#### 0.1.0.51 — REMOVED

Removed by the owner on 2026-12-05 (production readiness and distribution removed by the owner; only the owner's Garmin Fenix 7X and Samsung phone are in scope). No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap. Original title: Production readiness and distribution.

Any unlisted product capability requires a new owner decision. This plan does not authorize changes to the baseline RC's historical evidence. The final approved target is 0.1.0.47.
