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

## Forward additions (0.1.0.11, 0.1.0.32–0.1.0.34)

Untracked, best-effort phone → watch messages (never in `RELIABLE_COMMANDS`, never awaited, never change armed/alarm state, cleared by any state command):

| Command | Fields | Watch behaviour |
|---|---|---|
| `WARN` | `warnMs` (≤ 60 000), `reason` | Stores a bounded warning, short vibration, shows "WARNING: reason". Used for the early warning (0.1.0.11) and the elevated stage (`reason=elevated`, 0.1.0.12). |
| `FIND` | `warnMs` (8 000) | Vibrates three pulses, beeps, shows "FIND WATCH" (0.1.0.34). Foreground app vibrates; with the app closed only a wake request is issued. |

State commands (`ARMED`, `DISARMED`, `ALARM`, `ALARM_STOP`, `FLIGHT`) may carry `bidi=false` (0.1.0.32) when the owner switched watch-side phone-loss alarms off; absent means ON. The watch stores the latest value and shows "Phone-loss alarm OFF" while armed.

Watch → phone `CONTROL` actions gain `FIND_PHONE` and `FIND_PHONE_STOP` (0.1.0.33). They use the same `wepoch`/`cseq` dedup; the phone rings a dedicated locate sound for ≤ 60 s, never during an ALARM.

### Fields added for effects and find (0.1.0.13, 0.1.0.33, 0.1.0.34)

| Key | Sent with | Meaning |
|---|---|---|
| `alert` | state commands | `false`: no alarm or pre-alarm vibration on the watch. The alarm is always displayed. |
| `tone` | state commands | `false`: no tone on the watch |

Untracked commands: `FIND_STOP` ends the watch search; `RINGING` (with `warnMs`) and `RING_STOP` tell the watch what the phone really does after `FIND_PHONE`, so the watch shows ringing only when the phone rings.

The phone treats an `ACK` of `FIND` as "the watch received it", never as "the owner heard it". No answer in 4 s is reported as unconfirmed.

## Authenticated link (0.1.0.19 / 0.1.0.20, ADR-0019)

Unpaired (default): the messages above, unchanged. Paired: every message except the pairing messages carries `mac`.

`mac = hex(first 16 bytes of HMAC-SHA256(key, canonical))` with `canonical = DIR|name=value|name=value...`. `DIR` is `P2W` (phone to watch) or `W2P`. Only fields that are present are listed, in this order; numbers are decimal without a fraction, booleans are `true`/`false`:

- `P2W`: `protocol, command, graceMs, reason, epoch, seq, autoClear, flightMs, warnMs, bidi, alert, tone`
- `W2P`: `type, protocol, command, status, armed, knownEpoch, epoch, seq, action, wepoch, cseq`

A paired receiver ignores every field that is not in its list.

| Received on a paired link | Watch | Phone |
|---|---|---|
| valid MAC, newer | apply | apply; a control also needs `(wepoch, cseq)` newer than the persisted pair |
| valid MAC, old | `ACK stale` | ignore |
| no or wrong MAC | `ACK auth_rejected`, not applied. **Exception `ALARM`:** shown and sounded as unverified, no settings taken, replay window not moved | ignore, journal once per period |
| key lost on the phone | - | ignore, show "key lost" |

### Pairing

Byte strings travel as lower-case hex. Public keys are 64 bytes: X then Y, each 32 bytes little-endian (the Connect IQ order). Nonces are 16 bytes. Time limit 120 s.

| Step | Direction | Message |
|---|---|---|
| 1 | phone → watch | `PAIR_BEGIN` `pub`, `commit = SHA256("NSP1\|commit\|" + phonePub + phoneNonce)` |
| 2 | watch → phone | `type=PAIR`, `step=REPLY`, `pub`, `nonce` |
| 3 | phone → watch | `PAIR_NONCE` `nonce`; the watch checks `commit` first |
| 4 | both | show the code: first 4 bytes (big-endian) of `SHA256("NSP1\|code\|" + phonePub + watchPub + phoneNonce + watchNonce)` modulo 1 000 000, six digits |
| 5 | watch → phone | after START: `step=ACCEPT`, `proof = MAC(key, "W2P\|pair-accept")` |
| 6 | phone → watch | after the owner confirmed on the phone and `proof` is valid: `PAIR_COMMIT`, `proof = MAC(key, "P2W\|pair-commit")` |

`key = HMAC-SHA256(secret, "NSP1|key|" + phonePub + watchPub + phoneNonce + watchNonce)`, `secret` = X coordinate of the ECDH result. `PAIR_CANCEL` (phone) and `step=REFUSED` with `reason` (watch) end the attempt. If `PAIR_COMMIT` is lost, the first message signed with the new key completes the pairing on the watch.

### Vectors (independent Python implementation; tested on the phone and in the watch test sources)

| Item | Value |
|---|---|
| phonePub | `b7c83a792f38e1930abff7cdb97b9aec398fc1f9f13964cf0a22c4ee9c796eac5d2711e13e3aa1c640ca063d821bfe6082cbb4a1bc66559564a8335e0d7988c2` |
| watchPub | `b60870ca8a89b5ac4cfa27af25eaf75909c904a86f5f0882824c3cf0decc17e57e6d8a0c6b54f87724498b7aba3d223db86fb4338fbaf6761d7afed1a9fa6252` |
| secret | `4ac0655cf35dbbccbd4aa7b86f0f87148dd07657a8332e2e695ab575b967322b` |
| phoneNonce / watchNonce | bytes `00..0f` / `10..1f` |
| commit | `23ccf4570a8a0cfe0d01b8c51394752e725969fb8d673ea3cea0101cbe3c2038` |
| code | `528354` |
| key | `44d0a1dbdf3123b967bab0e277680b8e98496612abeb5eaac1a26188a85e5834` |
| proof accept / commit | `f66e23c70585aa19badf6ce90fddb55a` / `97d1b802b0159be455a4e9a9b66c4a37` |
| `P2W\|protocol=2\|command=ARMED\|graceMs=3000\|reason=test\|epoch=5\|seq=7\|autoClear=false\|bidi=false` | `b274f481baaf00ee63181f781d6b3126` |
| `W2P\|type=CONTROL\|protocol=2\|armed=true\|action=STOP\|wepoch=3\|cseq=4` | `dc900ddbf9a517d51c1c3e38b1269866` |
