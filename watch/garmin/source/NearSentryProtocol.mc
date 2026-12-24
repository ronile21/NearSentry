using Toybox.Application.Storage as Storage;
using Toybox.Lang as Lang;

// Phone <-> watch ordering rules (protocol 2). Mirrors WatchProtocol.kt and the
// vectors in docs/02-specifications/WATCH_PROTOCOL.md.
//
// A phone message carries "epoch" and "seq". It is applied only if (epoch, seq) is
// strictly greater than the last applied pair, so a delayed or duplicated message
// can never override a newer one (e.g. a late ARMED silencing a newer ALARM).
// Messages without ordering fields come from a protocol-1 phone and are applied.
(:background)
module NearSentryProtocol {
    const KEY_LAST_EPOCH = "pEpoch";
    const KEY_LAST_SEQ = "pSeq";
    const KEY_WATCH_EPOCH = "wEpoch";
    const KEY_CONTROL_SEQ = "cSeq";

    const ADMIT_LEGACY = 0;
    const ADMIT_APPLIED = 1;
    const ADMIT_STALE = 2;

    function isNewer(epoch, seq, lastEpoch, lastSeq) {
        return epoch > lastEpoch || (epoch == lastEpoch && seq > lastSeq);
    }

    // Decides whether a phone message may be applied and records it when it is.
    // Exactly one component (foreground handler or background delegate) may call
    // this per message, otherwise the second call would see its own record as stale.
    function admit(data) {
        if (!(data instanceof Lang.Dictionary)) { return ADMIT_LEGACY; }

        var epoch = data["epoch"];
        var seq = data["seq"];
        if (!(epoch instanceof Lang.Number) || !(seq instanceof Lang.Number)) {
            return ADMIT_LEGACY;
        }

        var lastEpoch = Storage.getValue(KEY_LAST_EPOCH);
        var lastSeq = Storage.getValue(KEY_LAST_SEQ);
        if (!(lastEpoch instanceof Lang.Number)) { lastEpoch = -1; }
        if (!(lastSeq instanceof Lang.Number)) { lastSeq = -1; }

        if (isNewer(epoch, seq, lastEpoch, lastSeq)) {
            Storage.setValue(KEY_LAST_EPOCH, epoch);
            Storage.setValue(KEY_LAST_SEQ, seq);
            return ADMIT_APPLIED;
        }
        return ADMIT_STALE;
    }

    // One decision for every phone message, in the app and in the background: [status, data to apply or null].
    //
    // An ALARM that fails verification still sounds (authentication must never be a way to silence an alarm), but
    // without its settings and without moving the replay window.
    function receive(command, data) {
        if (!NearSentryAuth.accepts(data)) {
            if (command.equals("ALARM")) {
                return ["unverified", { "command" => "ALARM", "reason" => "unverified_alarm" }];
            }
            return ["auth_rejected", null];
        }
        if (admit(data) == ADMIT_STALE) { return ["stale", null]; }
        return ["ok", data];
    }

    function isPairing(command) { return command.find("PAIR_") == 0; }

    function knownEpoch() {
        var value = Storage.getValue(KEY_LAST_EPOCH);
        return value instanceof Lang.Number ? value : -1;
    }

    function echo(data, key) {
        if (data instanceof Lang.Dictionary) {
            var value = data[key];
            if (value instanceof Lang.Number) { return value; }
        }
        return null;
    }

    // Watch-originated messages carry (wepoch, cseq) so the phone can drop replays.
    function watchEpoch() {
        var value = Storage.getValue(KEY_WATCH_EPOCH);
        return value instanceof Lang.Number ? value : 0;
    }

    function startWatchEpoch() as Void {
        Storage.setValue(KEY_WATCH_EPOCH, watchEpoch() + 1);
        Storage.setValue(KEY_CONTROL_SEQ, 0);
    }

    function nextControlSeq() {
        var value = Storage.getValue(KEY_CONTROL_SEQ);
        var next = (value instanceof Lang.Number ? value : 0) + 1;
        Storage.setValue(KEY_CONTROL_SEQ, next);
        return next;
    }
}
