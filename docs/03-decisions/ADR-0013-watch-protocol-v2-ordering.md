# ADR-0013: Phone/Watch Protocol v2 — Ordering, Acknowledgement and Resynchronisation

- Status: Accepted
- Date: 2026-11-26
- Version: 0.0.3.1

## Context

Audit finding F-15. Connect IQ messages can be delayed, duplicated, lost or reordered. In protocol 1 a delayed `ARMED` arriving after `ALARM` silenced the watch alarm, and a lost message left the watch permanently out of sync.

## Decision

Specification: `docs/02-specifications/WATCH_PROTOCOL.md`.

- Every phone→watch message carries `epoch` (persisted counter, `max(previous+1, wall-clock seconds)` so it never decreases even after app-data clearing) and `seq`. The watch applies a message only if `(epoch, seq)` is strictly greater than the last applied pair; otherwise it replies `ACK status=stale` including `knownEpoch`.
- Exactly one watch component (foreground handler or background delegate) admits a message; the foreground never re-admits data handed over by the background service.
- State commands (`ARMED`, `DISARMED`, `ALARM`, `ALARM_STOP`) are tracked until an ACK with matching `(epoch, seq)` arrives; 4 s timeout, 3 attempts, then `watchSync=unconfirmed`, retried on every health tick. A newer state command supersedes an older pending one.
- A stale ACK whose `knownEpoch` exceeds the phone's epoch (watch clock regression) makes the phone jump above it and resend.
- Watch→phone `CONTROL` carries `wepoch`/`cseq`; the phone drops non-newer messages.
- Protocol-1 peers (no ordering fields) are still accepted; the diagnostics view shows `watchSync` so partial upgrades are visible.

## Alternatives considered

Timestamps instead of counters: phone and watch clocks are not synchronised. Full request/response RPC: Connect IQ does not offer reliable request/response semantics.

## Consequences

Safety property: a delayed or duplicated message can never override a newer one. Liveness is bounded retry + visible `watchSync`; guaranteed delivery is not claimed.

## Verification

`WatchProtocolTest`, `WatchSynchronizationTest`; watch-side rules in `watch/garmin/tests/NearSentryProtocolTest.mc` (not executed here); hardware HV-WATCH-01..04.
