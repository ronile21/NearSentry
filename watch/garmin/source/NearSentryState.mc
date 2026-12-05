using Toybox.Application.Storage as Storage;
using Toybox.Lang as Lang;
using Toybox.Time as Time;

(:background)
module NearSentryState {
    const KEY_ARMED = "armed";
    const KEY_ALARM_PENDING = "alarmPending";
    const KEY_ALARM_MUTED = "alarmMuted";
    const KEY_ALARM_RECOVERABLE = "alarmRecoverable";
    const KEY_LAST_COMMAND = "lastCommand";
    const KEY_LAST_REASON = "lastReason";
    const KEY_GRACE_MS = "graceMs";
    const KEY_AUTO_CLEAR = "autoClear";
    const KEY_FLIGHT_UNTIL = "flightUntil";
    const KEY_WARN_UNTIL = "warnUntil";
    const KEY_BIDI = "bidirectional";
    const KEY_WARN_REASON = "warnReason";

    function isArmed() { return Storage.getValue(KEY_ARMED) == true; }
    function setArmed(value) { Storage.setValue(KEY_ARMED, value == true); }

    function isAlarmPending() { return Storage.getValue(KEY_ALARM_PENDING) == true; }
    function setAlarmPending(value) { Storage.setValue(KEY_ALARM_PENDING, value == true); }

    function isAlarmMuted() { return Storage.getValue(KEY_ALARM_MUTED) == true; }
    function setAlarmMuted(value) { Storage.setValue(KEY_ALARM_MUTED, value == true); }

    function isAlarmRecoverable() {
        return Storage.getValue(KEY_ALARM_RECOVERABLE) == true;
    }

    function setAlarmRecoverable(value) {
        Storage.setValue(KEY_ALARM_RECOVERABLE, value == true);
    }

    // D-2: whether a returning phone clears a real watch alarm. Default (unknown) = false: only
    // the phone's authenticated dismissal (ALARM_STOP / DISARMED) ends a real alarm.
    function isAutoClear() { return Storage.getValue(KEY_AUTO_CLEAR) == true; }
    function setAutoClear(value) { Storage.setValue(KEY_AUTO_CLEAR, value == true); }

    function autoClearFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return null; }
        var value = data["autoClear"];
        return value instanceof Lang.Boolean ? value : null;
    }

    // Owner-declared flight/sleep mode (ADR-0016). The phone sends FLIGHT with a bounded
    // duration; until then planned link loss must not alarm. Only a phone command
    // (ARMED, DISARMED, ALARM_STOP, ALARM) or expiry ends it, so it can never be silent forever.
    function isFlightActive() {
        var until = Storage.getValue(KEY_FLIGHT_UNTIL);
        if (until == null || !(until instanceof Lang.Number)) { return false; }
        return Time.now().value() < until;
    }

    function setFlightFor(durationMs) {
        var seconds = 0;
        if (durationMs != null && durationMs instanceof Lang.Number) {
            seconds = durationMs / 1000;
        }
        if (seconds > 0) {
            Storage.setValue(KEY_FLIGHT_UNTIL, Time.now().value() + seconds);
        }
    }

    function clearFlight() { Storage.setValue(KEY_FLIGHT_UNTIL, 0); }

    // 0.1.0.32 bidirectional protection: the watch alarms when it loses the phone. The phone sends
    // bidi=false only when the owner switched this off (authenticated); absent means ON.
    function isBidirectional() { return Storage.getValue(KEY_BIDI) != false; }

    function setBidirectionalFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return; }
        var value = data["bidi"];
        if (value instanceof Lang.Boolean) { Storage.setValue(KEY_BIDI, value); }
        else { Storage.setValue(KEY_BIDI, true); }
    }

    // 0.1.0.11 advisory early warning: expires by itself and is cleared by any state command.
    function setWarningFor(durationMs, reason) {
        var seconds = 0;
        if (durationMs != null && durationMs instanceof Lang.Number) {
            seconds = durationMs / 1000;
        }
        if (seconds > 0 && seconds <= 60) {
            Storage.setValue(KEY_WARN_UNTIL, Time.now().value() + seconds);
            Storage.setValue(KEY_WARN_REASON, reason);
        }
    }

    function clearWarning() { Storage.setValue(KEY_WARN_UNTIL, 0); }

    function warningReason() {
        var until = Storage.getValue(KEY_WARN_UNTIL);
        if (until == null || !(until instanceof Lang.Number)) { return null; }
        if (Time.now().value() >= until) { return null; }
        return Storage.getValue(KEY_WARN_REASON);
    }

    function warnMsFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return null; }
        return data["warnMs"];
    }

    function flightMsFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return null; }
        return data["flightMs"];
    }

    function setLastCommand(command) { Storage.setValue(KEY_LAST_COMMAND, command); }

    function getLastCommand() {
        var value = Storage.getValue(KEY_LAST_COMMAND);
        return value == null ? "NONE" : value.toString();
    }

    function setLastReason(reason) { Storage.setValue(KEY_LAST_REASON, reason); }

    function getLastReason() {
        var value = Storage.getValue(KEY_LAST_REASON);
        return value == null ? "" : value.toString();
    }

    function setGraceMs(value) {
        if (value != null && value instanceof Lang.Number) {
            var bounded = value;
            if (bounded < 1000) { bounded = 1000; }
            if (bounded > 15000) { bounded = 15000; }
            Storage.setValue(KEY_GRACE_MS, bounded);
        }
    }

    function getGraceMs() {
        var value = Storage.getValue(KEY_GRACE_MS);
        if (value != null && value instanceof Lang.Number) { return value; }
        return 3000;
    }

    function commandFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return null; }
        var command = data["command"];
        return command == null ? null : command.toString();
    }

    function graceFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return null; }
        return data["graceMs"];
    }

    function reasonFrom(data) {
        if (!(data instanceof Lang.Dictionary)) { return ""; }
        var reason = data["reason"];
        return reason == null ? "" : reason.toString();
    }
}
