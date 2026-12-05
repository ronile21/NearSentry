# ADR-0016: Fail-secure degradation, radio-loss challenge, flight mode and alarm-clear policy

- Status: Accepted (owner decisions of 2026-12-05; details delegated to engineering by the owner)
- Date: 2026-12-05
- Version: 0.1.0.1 (release candidate; folded into the baseline before closure)
- Resolves: owner decisions D-1 and D-2 from ADR-0014 and `RELEASE_PLAN.md`
- Partly supersedes: ADR-0014 (its "preserve current behaviour" decision for `GRACE + degraded` and `ALARM + anchor present`)

## Context

The owner carries the phone and the watch around the clock. The watch is off the wrist only while charging, and then it is next to the owner. The only supported hardware is one Samsung Android phone and one Garmin Fenix 7X. The owner flies abroad and sleeps with both devices on airplane mode, so a switched-off radio is a normal situation for them. A thief can switch the same radio off.

Owner statements (paraphrased from the 2026-12-05 conversation):

1. If the link to the watch disappears there must be an immediate alarm on the watch and on the phone.
2. Airplane mode is a separate, external case. Either detect the transition into it, or ask "is it OK?". A stolen or forgotten device never answers, so a missing answer must alarm.
3. Whether the returning watch clears an alarm must be a **setting**, because the owner's phone and watch are both on them.
4. The "is it you?" question requires a fingerprint or PIN.
5. Engineering decides every remaining detail.

## Decision

### D-1 — Fail-secure when monitoring degrades while the anchor is absent

Any degradation (runtime degraded, permission lost, Bluetooth disabled, service restarted) that arrives while the state is `GRACE` goes straight to `ALARM`, with the reason `degraded_while_anchor_absent:<cause>`. It is no longer turned into `DEGRADED`, which silently dropped the pending alarm.

With the anchor present, degradation still produces `DEGRADED` with a loud notification, as before.

### Radio loss while protected → CHALLENGE ("is it you?")

Bluetooth switched off (`bluetoothEnabled` prerequisite) or airplane mode switched on while the state is `PROTECTED` or `GRACE` raises `RADIO_OFF` and moves to the new state `CHALLENGE`:

- A full-screen notification and `ChallengeActivity` ask "Is it you?". A fingerprint or device PIN (`BiometricPrompt`, same authenticator policy as ADR-0012) confirms.
- Confirmation (`CHALLENGE_CONFIRMED`) enters `FLIGHT` without an alarm.
- No answer within `CHALLENGE_MS` = 30 s raises `CHALLENGE_EXPIRED` and the alarm sounds on the phone. The watch is told `ALARM` as soon as it is reachable.
- While in `CHALLENGE`, disarm, a link flap and unrelated events cannot take the state away. Only confirmation, expiry and the owner's alarm dismissal move it.

### FLIGHT — owner-declared, bounded radio-off mode

- The owner can also declare flight mode in advance from `PROTECTED` after authenticating (`declareFlightMode`). `FLIGHT` is never entered unauthenticated.
- In `FLIGHT` an absent anchor and a missing radio are expected and do not alarm. The watch is told `FLIGHT` with `flightMs`, so it suppresses its own disconnect alarm for that bounded window only.
- A present anchor does **not** end `FLIGHT`. Otherwise one early reconnect in the airport would drop the protection the owner chose.
- `FLIGHT` is bounded by `FLIGHT_MAX_SECONDS` = 24 h (persisted start time, checked by the health tick). Expiry raises a new challenge.
- Landing is recognised only after the radio was **seen off** at least once (persisted `flightRadioSeenOff`). A declaration made while connected therefore persists until the radio really goes off and comes back. Bluetooth switched on inside airplane mode (earbuds) is not landing.
- When the radio is back (or the owner ends flight mode explicitly), the system re-validates (`ARMING` with the `revalidating` flag): a present anchor returns to `PROTECTED`. An absent anchor gets `REVALIDATION_MS` = 60 s, then `REVALIDATION_EXPIRED` raises the alarm. It never silently disarms.
- Flight state and its start time survive process death and reboot (`restoreAsFlight`).

### D-2 — `alarmClearPolicy` setting

| Value | Behaviour after a real separation alarm when the anchor returns |
|---|---|
| `require_auth` (default) | The alarm persists. Only fingerprint/PIN on the phone dismisses it. The anchor returning is recorded (`alarm_persists_authentication_required`). |
| `auto_clear` | The alarm ends automatically and the state returns to `PROTECTED` (the 0.1.0.1 baseline behaviour). |

The default is the safer one. The owner can choose `auto_clear` in Settings, where the screen states plainly that anyone who brings the watch near the phone silences the alarm. The policy is sent to the watch (`autoClear`) so the watch's own recovery logic follows the same rule. A repeated `ALARM` command never un-mutes a muted watch.

### Scope reduction

The owner removed all other hardware and distribution from the plan: other Garmin models, Wear OS, Galaxy Watch, Pixel Watch, BLE tags, multiple anchors/assets, composite policies, bag protection, consent-based family protection and production distribution. Versions 0.1.0.22–0.1.0.31, 0.1.0.37, 0.1.0.38, 0.1.0.49 and 0.1.0.51 are marked REMOVED and their identifiers stay reserved. The owner also wants only two long-lived branches, `develop` and `master`. Consolidation is the owner's action and is not performed by this change.

## Consequences

- More false alarms are possible: Bluetooth switched off by mistake raises a 30 s challenge. This is intended. The owner's own radio-off actions cost one fingerprint.
- Airplane mode is detected through the platform setting and the Bluetooth state. Whether Android keeps Bluetooth and the Garmin link alive in airplane mode varies by device and settings, and **has not been verified on the owner's hardware** (see `HARDWARE_VALIDATION_PLAN.md`, HV-RADIO-*).
- Nothing here prevents power-off, radio disablement, OS termination or factory reset. It only makes the effect visible and, when the owner does not answer, loud.
- The watch's behaviour for `FLIGHT` and `autoClear` is implemented in Monkey C that has **not been compiled or run**.
- The state machine grew from 6 states / 10 events to 8 states / 17 events. The conformance vectors are generated by `scripts/generate-state-machine-vectors.py` from an explicit table (155 vectors) and both engines are tested against them.

## Alternatives considered

- Alarm immediately when the radio turns off (no challenge): rejected, it makes airplane mode unusable for a travelling owner.
- Detect airplane mode only and ignore Bluetooth off: rejected, the thief can switch Bluetooth off alone.
- A fixed, timed flight mode without authentication: rejected, a thief could declare it.
- Authenticate to end flight mode: rejected, ending flight mode only adds protection.
- Keep `auto_clear` as default: rejected, it lets anyone with the watch silence a real alarm. The owner can still opt in.

## Verification

- `packages/domain` conformance and unit tests, `NativeProtectionEngineTest`, `StateMachineConformanceTest` and `ProtectionCoordinatorTest` (challenge expiry/confirmation, flight bounded duration, landing recognition, revalidation timeout, D-1 grace escalation, D-2 both policies, restart during flight).
- Not verified: Monkey C compilation, any physical behaviour, `MainActivity` compilation in the app module (see the version record).
