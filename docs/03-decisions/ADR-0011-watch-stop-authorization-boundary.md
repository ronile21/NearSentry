# ADR-0011: Watch STOP Authorization Boundary

- Status: Accepted
- Date: 2026-11-26
- Version: 0.0.0.2 (documented), 0.0.3.1 (replay protection)

## Context

Audit finding F-05. The watch can send `CONTROL/STOP`. Without a stated boundary a stolen watch or a replayed message could be read as authority to disarm.

## Decision

- Watch `STOP` may disarm only when the phone is **not** in ALARM. It is a convenience control for the legitimate user who is wearing the trusted device, equivalent to a phone-side disarm without alarm.
- In ALARM the phone answers `ALARM` again (re-asserting alarm state on the watch). Dismissal requires Android authentication (ADR-0012). Watch MUTE only silences watch output.
- Watch control messages carry `wepoch`/`cseq`; the phone ignores any message that is not strictly newer than the last accepted one, so replays and re-deliveries cannot re-apply an old START/STOP.
- A thief holding **both** the phone and the unlocked, worn watch can disarm before an alarm; this is inherent to a trusted-anchor model and listed in `SECURITY_DESIGN.md`.

## Alternatives considered

Require phone authentication for watch STOP always: breaks the "walk away from your phone deliberately" use case and was not approved.

## Verification

`watchStopCannotDismissAnActiveAlarm`, `watchStopDisarmsWhenNoAlarmIsActive`, `duplicatedWatchControlIsAppliedOnce`, `staleWatchStopReplayCannotDisarmALaterSession`; hardware HV-WATCH-05.
