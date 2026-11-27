# Owner-approved forward release plan (0.1.0.2–0.1.0.51)

Approval: 2026-11-27, project owner, ChatGPT NearSentry planning conversation. 48 versions approved; 2 explicitly rejected. This is a prospective scope specification, not implementation or release evidence. Baseline: 0.1.0.1 Closed Alpha RC; see [release record](v0.1.0.1.md) and [baseline release plan](RELEASE_PLAN.md). The current VERSION and historical release records are unchanged.

## Governance and dependencies

- Preserve the exact owner-approved four-part identifiers. Gaps 0.1.0.48 and 0.1.0.50 are intentional; never recycle them without explicit owner approval. No renumbering.
- All approved entries are PLANNED / NOT VERIFIED at approval. Approval authorizes scope, not merge, tagging, store publishing, new external dependencies or a claim of feature completion. Owner retains final release authority.
- Sequential engineering baseline: each version inherits accepted predecessors; skipped versions are not dependencies. Independent investigation can proceed, but release acceptance requires prerequisite evidence. For 0.1.0.49 the preceding approved version is 0.1.0.47; for 0.1.0.51 it is 0.1.0.49.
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
| 0.1.0.2 | Bluetooth signal-based proximity | APPROVED / PLANNED |
| 0.1.0.3 | False-alarm reduction | APPROVED / PLANNED |
| 0.1.0.4 | Abrupt versus gradual separation | APPROVED / PLANNED |
| 0.1.0.5 | Adaptive sensitivity | APPROVED / PLANNED |
| 0.1.0.6 | Motion sensor fusion | APPROVED / PLANNED |
| 0.1.0.7 | Real-time risk scoring | APPROVED / PLANNED |
| 0.1.0.8 | Configurable protection parameters | APPROVED / PLANNED |
| 0.1.0.9 | Protection profiles | APPROVED / PLANNED |
| 0.1.0.10 | Automatic profile selection | APPROVED / PLANNED |
| 0.1.0.11 | Watch early warning | APPROVED / PLANNED |
| 0.1.0.12 | Multi-stage alarm lifecycle | APPROVED / PLANNED |
| 0.1.0.13 | Independent alarm effects | APPROVED / PLANNED |
| 0.1.0.14 | Watch-only silent mode | APPROVED / PLANNED |
| 0.1.0.15 | Maximum protection mode | APPROVED / PLANNED |
| 0.1.0.16 | Protection tamper detection | APPROVED / PLANNED |
| 0.1.0.17 | Expanded biometric authorization | APPROVED / PLANNED |
| 0.1.0.18 | Optional phone lock on theft event | APPROVED / PLANNED |
| 0.1.0.19 | Authenticated transport | APPROVED / PLANNED |
| 0.1.0.20 | Impersonation and replay resistance | APPROVED / PLANNED |
| 0.1.0.21 | Protected security event journal | APPROVED / PLANNED |
| 0.1.0.22 | Garmin Fenix expansion | APPROVED / PLANNED |
| 0.1.0.23 | Garmin Epix and Enduro expansion | APPROVED / PLANNED |
| 0.1.0.24 | Garmin Forerunner and Venu expansion | APPROVED / PLANNED |
| 0.1.0.25 | Additional Garmin models | APPROVED / PLANNED |
| 0.1.0.26 | Wear OS integration | APPROVED / PLANNED |
| 0.1.0.27 | Samsung Galaxy Watch qualification | APPROVED / PLANNED |
| 0.1.0.28 | Google Pixel Watch qualification | APPROVED / PLANNED |
| 0.1.0.29 | BLE tags and proximity devices | APPROVED / PLANNED |
| 0.1.0.30 | Multiple trusted anchors | APPROVED / PLANNED |
| 0.1.0.31 | Composite protection policies | APPROVED / PLANNED |
| 0.1.0.32 | Bidirectional device protection | APPROVED / PLANNED |
| 0.1.0.33 | Find phone from watch | APPROVED / PLANNED |
| 0.1.0.34 | Find watch from phone | APPROVED / PLANNED |
| 0.1.0.35 | Last known phone location | APPROVED / PLANNED |
| 0.1.0.36 | Local incident map | APPROVED / PLANNED |
| 0.1.0.37 | Bag and luggage protection | APPROVED / PLANNED |
| 0.1.0.38 | Multiple protected assets | APPROVED / PLANNED |
| 0.1.0.39 | Unified dashboard | APPROVED / PLANNED |
| 0.1.0.40 | Android home-screen widget | APPROVED / PLANNED |
| 0.1.0.41 | Android Quick Settings tile | APPROVED / PLANNED |
| 0.1.0.42 | Watch interface refinement | APPROVED / PLANNED |
| 0.1.0.43 | Localization | APPROVED / PLANNED |
| 0.1.0.44 | Local reliability analytics | APPROVED / PLANNED |
| 0.1.0.45 | Power optimization | APPROVED / PLANNED |
| 0.1.0.46 | Self-diagnostics and repair guidance | APPROVED / PLANNED |
| 0.1.0.47 | Encrypted configuration backup | APPROVED / PLANNED |
| 0.1.0.48 | Cloud contact alert sharing | REJECTED / DO NOT IMPLEMENT |
| 0.1.0.49 | Consent-based family protection | APPROVED / PLANNED |
| 0.1.0.50 | iOS and Apple Watch | REJECTED / DO NOT IMPLEMENT |
| 0.1.0.51 | Production readiness and distribution | APPROVED / PLANNED |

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

#### 0.1.0.22 — Garmin Fenix expansion

**[Open full implementation specification for 0.1.0.22](../02-specifications/forward/v0.1.0.22.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.21.
- **Objective and deliverables:** Inventory Fenix model capabilities and SDK targets; adapt display, input, storage, transport and alert effects; publish per-model support matrix.
- **Constraints and failure modes:** Fenix 7X is baseline; avoid generic claims for all Fenix models. Require compatible signed builds and physical evidence per supported class.
- **Verification and acceptance:** Compile target matrix; test screen/touch/button interactions, foreground/background messaging, alarm and reconnect on representative models; mark untested models unverified. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.23 — Garmin Epix and Enduro expansion

**[Open full implementation specification for 0.1.0.23](../02-specifications/forward/v0.1.0.23.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.22.
- **Objective and deliverables:** Qualify specific Epix and Enduro targets; adapt screen geometry, power behavior and input capabilities through shared Garmin code.
- **Constraints and failure modes:** Do not duplicate security state machines by model. Validate model/firmware eligibility before advertising support.
- **Verification and acceptance:** Build eligible targets; run model-specific UI, alarm, controls, connection and soak scenarios; update compatibility matrix with device/firmware evidence. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.24 — Garmin Forerunner and Venu expansion

**[Open full implementation specification for 0.1.0.24](../02-specifications/forward/v0.1.0.24.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.23.
- **Objective and deliverables:** Qualify target families and model-specific APIs, memory and interaction constraints; adapt controls, rendering and supported alarm effects.
- **Constraints and failure modes:** Some models may lack required APIs or resources. Unsupported models remain explicitly unavailable; no simulated result as hardware evidence.
- **Verification and acceptance:** Compile and profile eligible targets; validate representative physical devices, touch/button UX, alerts, recovery and background limitations. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.25 — Additional Garmin models

**[Open full implementation specification for 0.1.0.25](../02-specifications/forward/v0.1.0.25.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.24.
- **Objective and deliverables:** Build repeatable device qualification and capability manifest for other supported Garmin models; document eligibility, build artifacts and known gaps.
- **Constraints and failure modes:** Do not equate SDK target existence with production compatibility; use minimum supported capabilities and explicit unsupported states.
- **Verification and acceptance:** Run automated target build matrix and representative hardware cases; ensure adding target cannot change baseline Fenix behavior; record each model's support status. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.26 — Wear OS integration

**[Open full implementation specification for 0.1.0.26](../02-specifications/forward/v0.1.0.26.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.25.
- **Objective and deliverables:** Introduce vendor-independent anchor adapter and Wear OS companion with enrollment, health, protocol, control and supported alarm effects; handle lifecycle and permissions.
- **Constraints and failure modes:** Investigate supported transport/background APIs; keep Android native enforcement authoritative and avoid Garmin-specific assumptions.
- **Verification and acceptance:** Test adapter contracts, permission failures, process death, version mismatch and real Android/Wear OS separation/reconnect; prove no regression in Garmin path. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.27 — Samsung Galaxy Watch qualification

**[Open full implementation specification for 0.1.0.27](../02-specifications/forward/v0.1.0.27.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.26.
- **Objective and deliverables:** Qualify supported Galaxy Watch models/OS versions using Wear OS adapter; address model-specific lifecycle, notification, battery and UX behavior.
- **Constraints and failure modes:** Do not claim compatibility with older non-Wear OS models without separate approved feasibility; no duplicate generic adapter.
- **Verification and acceptance:** Test representative Galaxy Watch hardware with Samsung phone, background modes, actual alerts, disarm authorization, recovery and soak; record model evidence. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.28 — Google Pixel Watch qualification

**[Open full implementation specification for 0.1.0.28](../02-specifications/forward/v0.1.0.28.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.27.
- **Objective and deliverables:** Qualify supported Pixel Watch models and OS combinations; adapt device-specific setup, UI and power policies through Wear OS integration.
- **Constraints and failure modes:** Do not infer compatibility from emulator or Samsung testing; preserve common protocol and fallback policies.
- **Verification and acceptance:** Run target builds and real Pixel Watch/Android pairing, alarms, transport interruption, reboot and battery cases; publish evidence per supported combination. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.29 — BLE tags and proximity devices

**[Open full implementation specification for 0.1.0.29](../02-specifications/forward/v0.1.0.29.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.28.
- **Objective and deliverables:** Add capability-based BLE anchor adapters for compatible tags/devices; define enrollment, identity, observation freshness, scanner lifecycle and disconnected semantics.
- **Constraints and failure modes:** Not all tags expose identity, RSSI, alert commands or usable background scans. No tracking of unenrolled devices; comply with permissions and privacy.
- **Verification and acceptance:** Test rotating identifiers, scan gaps, spoofed/unknown device, permission revocation and multiple nearby tags; physical validation of supported tag models. Apply the common acceptance contract above; record actual results in the version record.

### Multi-anchor and asset protection

#### 0.1.0.30 — Multiple trusted anchors

**[Open full implementation specification for 0.1.0.30](../02-specifications/forward/v0.1.0.30.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.29.
- **Objective and deliverables:** Introduce explicit anchor registry, lifecycle and per-anchor health/identity, enrollment/removal, persistent configuration and diagnostics.
- **Constraints and failure modes:** Do not implicitly change one-anchor alarm behavior; default policy remains explicit and safe. Authenticate sensitive membership changes.
- **Verification and acceptance:** Test concurrent updates, duplicate identities, partial outages, removal during alarm, storage migration and restart; verify two or more real anchors and isolated failures. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.31 — Composite protection policies

**[Open full implementation specification for 0.1.0.31](../02-specifications/forward/v0.1.0.31.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.30.
- **Objective and deliverables:** Add deterministic ANY/ALL or explicitly defined threshold policies over enrolled anchors; display effective policy and degraded/unknown inputs.
- **Constraints and failure modes:** Owner-facing policy choices must clearly explain security tradeoffs; avoid ambiguous aggregate healthy status and unsafe fallback.
- **Verification and acceptance:** Truth-table tests including UNKNOWN, concurrent reconnects and all missing anchors; physical mixed-anchor scenarios prove expected alarm and no accidental disarm. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.32 — Bidirectional device protection

**[Open full implementation specification for 0.1.0.32](../02-specifications/forward/v0.1.0.32.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.31.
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

#### 0.1.0.37 — Bag and luggage protection

**[Open full implementation specification for 0.1.0.37](../02-specifications/forward/v0.1.0.37.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.36.
- **Objective and deliverables:** Introduce user-labeled item profiles using qualified BLE anchors, distinct separation policies and explicit tag capability/health.
- **Constraints and failure modes:** Protect only user-owned or consented assets; no covert tracking. Battery/scan constraints and inability to alert the tag must be visible.
- **Verification and acceptance:** Test multiple items, duplicate labels, missing tag, tag battery/scan loss, travel transitions and recovery; validate representative physical tags. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.38 — Multiple protected assets

**[Open full implementation specification for 0.1.0.38](../02-specifications/forward/v0.1.0.38.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.37.
- **Objective and deliverables:** Create local asset registry with independent policy, anchor association, incident identity and health; resolve shared-anchor conflicts and resource bounds.
- **Constraints and failure modes:** Model assets without pretending disconnected devices are continuously remotely monitored; isolate policy and alarms between assets.
- **Verification and acceptance:** Test concurrent incidents, shared anchors, deletion, corrupted state, migration and limits; prove no cross-asset disarm or misattributed alarm. Apply the common acceptance contract above; record actual results in the version record.

### UX, localization and operational reliability

#### 0.1.0.39 — Unified dashboard

**[Open full implementation specification for 0.1.0.39](../02-specifications/forward/v0.1.0.39.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.38.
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

#### 0.1.0.49 — Consent-based family protection

**[Open full implementation specification for 0.1.0.49](../02-specifications/forward/v0.1.0.49.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.47.
- **Objective and deliverables:** Define consented family membership and locally shared protection configuration/devices using a feasible peer/local mechanism; support explicit invitation, revocation and ownership boundaries.
- **Constraints and failure modes:** V48 cloud alert sharing is rejected: no backend, remote tracking or cloud notifications by implication. If local transport cannot satisfy a requirement, document blocked scope and seek owner decision; never covertly monitor people.
- **Verification and acceptance:** Test consent refusal/revocation, unauthorized member, shared device conflict, offline operation and data deletion; demonstrate supported local end-to-end workflow with consenting test accounts/devices. Apply the common acceptance contract above; record actual results in the version record.

#### 0.1.0.50 — REJECTED

iOS / Apple Watch feasibility and implementation was explicitly rejected by the owner. No implementation, branch, release, substitute feature, or implied dependency is authorized. Preserve identifier as a reserved gap.

#### 0.1.0.51 — Production readiness and distribution

**[Open full implementation specification for 0.1.0.51](../02-specifications/forward/v0.1.0.51.md)**

- **Status / dependency:** APPROVED, PLANNED, not verified. Previous approved baseline: 0.1.0.49.
- **Objective and deliverables:** Consolidate release acceptance: threat model, security review, dependency/licensing review, migration, reproducible builds, crash/recovery, soak, performance and accessibility; prepare Android and supported watch store artifacts and listings.
- **Constraints and failure modes:** V48/V50 remain rejected. Do not claim store approval, universal compatibility, or physical verification without evidence; signing secrets remain outside repo; owner approves distribution.
- **Verification and acceptance:** Run full regression, fault injection, hardware matrix, measured long-duration reliability, battery and latency gates; verify signed release artifacts and store-policy checklist. Release only after all mandatory evidence and owner acceptance. Apply the common acceptance contract above; record actual results in the version record.

## Deferred or excluded scope

Any unlisted product capability requires a new owner decision. This plan does not authorize changes to the baseline RC's historical evidence. The final approved target is 0.1.0.51.
