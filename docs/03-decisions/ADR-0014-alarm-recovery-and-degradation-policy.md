# ADR-0014: Alarm Auto-Recovery and Degradation-During-Grace Policy

- Status: Accepted (behaviour preserved); decisions D-1/D-2 open for the owner. **D-1/D-2 are resolved and this decision is superseded in part by [ADR-0016](ADR-0016-fail-secure-radio-challenge-and-alarm-clear-policy.md).**
- Date: 2026-11-26
- Version: 0.0.2.1

## Context

Findings F-04 and R-01.

1. `ALARM + trusted anchor present → PROTECTED` stops alarm effects without authentication (approved in 0.0.0.1 because the anchor returning means the owner is back).
2. `GRACE + degraded → DEGRADED` discards the pending separation alarm.

## Decision

Preserve both behaviours; make them explicit, observable and tested.

Security analysis of (1): an attacker who obtains the owner's watch (or keeps it in range of the phone) can silence the alarm by bringing the anchor near the phone. Mitigations already present: alarm and recovery are recorded in telemetry; the watch shows RECOVERED. Optional mitigation (owner decision **D-2**): a setting that requires authentication to clear a real alarm; not implemented because it changes approved behaviour.

Security analysis of (2): an attacker who defeats monitoring *during* the grace window avoids the alarm. A loud, persistent DEGRADED notification is raised, but no alarm sounds. Recommended (owner decision **D-1**): treat degradation while the anchor is already absent as grace-expired (fail-secure). Not implemented because it trades missed alarms for false alarms and changes the state machine contract.

## Alternatives considered

Implement D-1/D-2 now: rejected; the task instruction is to preserve approved behaviour unless explicitly authorised.

## Verification

State-machine vectors (`grace + degraded → degraded`, `alarm + anchor_present → protected`), `alarmRecoveryReturnsToProtectedAndStopsEffects`, `permissionRevocationInGraceDegrades`.
