# Phone ↔ Watch Protocol (version 2)

Normative. Implemented by `native/android/.../WatchProtocol.kt` + `ProtectionCoordinator.kt` (phone) and `watch/garmin/source/NearSentryProtocol.mc`, `NearSentryWatchApp.mc`, `NearSentryServiceDelegate.mc` (watch). Rationale: ADR-0013.

Transport: Connect IQ application messages over Garmin Connect Mobile. Delivery is best-effort; messages may be delayed, duplicated, lost or reordered. No security property depends on message secrecy beyond Garmin's pairing; ordering and idempotence are what this protocol adds.

## Phone → watch

Dictionary with:

| Key | Type | Meaning |
|---|---|---|
| `protocol` | Number | `2` |
| `command` | String | `ARMED`, `DISARMED`, `ALARM`, `ALARM_STOP`, `FLIGHT` (state commands, tracked), `PING`, `TEST_ALARM` (diagnostic, not tracked) |
| `graceMs` | Number | grace period, watch clamps to 1000–15000 |
| `reason` | String | diagnostic reason |
| `autoClear` | Boolean | phone's `alarmClearPolicy == auto_clear`; the watch may treat a returning phone as recovery only when true (ADR-0016) |
| `flightMs` | Number | only with `FLIGHT`: bounded window (ms) during which the watch suppresses its own disconnect alarm |
| `epoch` | Number | persisted per-runtime counter, `max(previous + 1, wall-clock seconds)` |
| `seq` | Number | counter inside the epoch, starts at 1 |

### Admission on the watch

`isNewer(e, s, le, ls) = e > le || (e == le && s > ls)`.

1. Message without numeric `epoch` and `seq` ⇒ protocol-1 peer, **applied** (legacy).
2. `isNewer(epoch, seq, lastEpoch, lastSeq)` ⇒ record `(epoch, seq)` and **apply**.
3. Otherwise **do not apply**; reply `ACK` with `status = "stale"` and `knownEpoch = lastEpoch`.

Exactly one component admits a given message: the foreground message handler, or the background service delegate. Data handed from background to foreground through `Background.exit` is *not* admitted again.

Vectors (last applied `(lastEpoch, lastSeq)` → message → result):

| last | message | result |
|---|---|---|
| (-1,-1) | (5,1) | apply |
| (5,1) | (5,1) | stale |
| (5,3) | (5,2) | stale |
| (5,3) | (5,4) | apply |
| (5,9) | (6,1) | apply |
| (6,1) | (5,99) | stale |

## Watch → phone

`ACK`: `{type:"ACK", protocol:2, command, status, armed, knownEpoch, epoch?, seq?}` echoing the message's `epoch`/`seq`. `status` is `foreground_received`, `background_received` or `stale`.

`CONTROL`: `{type:"CONTROL", protocol:2, action:"START"|"STOP", armed, wepoch, cseq}`. `wepoch` increments on every watch-app start; `cseq` counts controls inside it.

### Admission on the phone

Control messages: `wepoch`/`cseq` must be strictly newer than the last accepted pair, else ignored (`watch:control_duplicate_ignored`). Missing fields (protocol-1 watch) ⇒ accepted.

ACK matching: confirmed when `epoch == phone epoch` and `seq` lies in `[firstSeq, lastSeq]` of the pending command (retries use new sequence numbers; a late ACK of an earlier attempt still confirms). Protocol-1 ACKs (no `seq`) confirm by command name. `status == "stale"` never confirms; if `knownEpoch > phone epoch` the phone takes `epoch = max(previous+1, knownEpoch+1)`, restarts `seq` at 1 and resends the pending command; otherwise it is a delayed duplicate and ignored.

## Delivery tracking (phone)

- Tracked: `ARMED`, `DISARMED`, `ALARM`, `ALARM_STOP`, `FLIGHT`. A newer tracked command replaces the pending one.
- ACK timeout 4 s; 3 attempts; then `watchSync = unconfirmed` and one fresh attempt per 30 s health tick.
- `watchSync`: `idle` (nothing tracked) → `pending` → `confirmed` | `unconfirmed`; shown in Diagnostics.
- While the phone is DISARMED the health tick is stopped, so an unconfirmed `DISARMED` is retried only until attempts are exhausted. Known limitation (documented in the version record); the watch resynchronises on the next phone command or watch START/STOP.

## Safety properties (tested)

1. A delayed or duplicated message never overrides a newer one on the watch (`isNewer` vectors above, `WatchProtocolTest`).
2. Replayed watch controls never re-arm/disarm the phone (`duplicatedWatchControlIsAppliedOnce`, `staleWatchStopReplayCannotDisarmALaterSession`).
3. Epoch never decreases across app-data clearing (`epochNeverDecreasesAfterAppDataIsCleared`) and a watch that remembers a higher epoch cannot lock the pair (`staleAckWithAHigherWatchEpochTriggersResynchronization`).
4. Loss is visible: `watchSync` leaves `confirmed` and the retry is bounded (`unacknowledgedCommandIsRetriedThenReportedUnconfirmed`).

## Not guaranteed

Delivery while the watch app is closed and the phone app is unreachable; Garmin may drop background messages. The watch's own foreground phone-disconnect detection and the five-minute background watchdog (`GARMIN_WATCH_RUNTIME.md`) remain independent of this protocol.
