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
    const KEY_VIBRATE = "effectVibrate";
    const KEY_TONE = "effectTone";
    const KEY_LAST_PHONE_AT = "lastPhoneAt";
    const KEY_UNCONFIRMED = "unconfirmed";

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

    // 0.1.0.12 effect switches of the owner; absent means on. The alarm is always shown on the screen.
    function mayVibrate() { return Storage.getValue(KEY_VIBRATE) != false; }
    function mayPlayTone() { return Storage.getValue(KEY_TONE) != false; }

    // Last message that really came from the phone (Unix seconds), or null.
    function lastPhoneAt() {
        var value = Storage.getValue(KEY_LAST_PHONE_AT);
        return value instanceof Lang.Number ? value : null;
    }

    // The watch changed something and the phone has not answered yet.
    function isUnconfirmed() { return Storage.getValue(KEY_UNCONFIRMED) == true; }
    function setUnconfirmed(value) { Storage.setValue(KEY_UNCONFIRMED, value == true); }

    // The lasting effect of one accepted command. The app and the background delegate both use this function, so the
    // two can not drift apart. A message made on the watch itself has no "protocol" and changes no phone setting.
    function apply(command, data) as Void {
        setLastCommand(command);
        clearWarning();
        if (data["protocol"] != null) {
            Storage.setValue(KEY_LAST_PHONE_AT, Time.now().value());
            setUnconfirmed(false);
            setGraceMs(graceFrom(data));
            setBidirectionalFrom(data);
            Storage.setValue(KEY_VIBRATE, data["alert"] != false);
            Storage.setValue(KEY_TONE, data["tone"] != false);
            var autoClear = autoClearFrom(data);
            if (autoClear != null) { setAutoClear(autoClear); }
        }

        if (command.equals("FLIGHT")) {
            // Planned link loss: stay armed, no alarm until ARMED/ALARM/DISARMED or expiry.
            quiet(true);
            setFlightFor(flightMsFrom(data));
        } else if (command.equals("ARMED")) {
            clearFlight();
            quiet(true);
        } else if (command.equals("DISARMED") || command.equals("ALARM_STOP")) {
            clearFlight();
            quiet(false);
        } else if (command.equals("ALARM") || command.equals("TEST_ALARM")) {
            clearFlight();
            // A repeated ALARM ("authenticate on the phone") must not undo the owner's MUTE on the watch.
            if (!isAlarmPending()) { setAlarmMuted(false); }
            setAlarmPending(true);
            setAlarmRecoverable(command.equals("ALARM") && isAutoClear());
            var reason = reasonFrom(data);
            setLastReason(reason.length() > 0 ? reason : "phone_alarm");
        } else {
            return;
        }
        NearSentryBackgroundPolicy.sync(isArmed());
    }

    function quiet(armed) as Void {
        setArmed(armed);
        setAlarmPending(false);
        setAlarmMuted(false);
        setAlarmRecoverable(false);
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
