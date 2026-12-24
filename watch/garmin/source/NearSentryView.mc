using Toybox.Graphics as Graphics;
using Toybox.Lang as Lang;
using Toybox.Math as Math;
using Toybox.System as System;
using Toybox.Time as Time;
using Toybox.Time.Gregorian as Gregorian;
using Toybox.WatchUi as WatchUi;

// One screen. Lines are placed from the real font heights, so no two texts can share a place on any font size.
class NearSentryView extends WatchUi.View {
    const VERSION_LABEL = "v0.1.0.47";

    var _armed = false;
    var _flight = false;
    var _alarm = false;
    var _alarmMuted = false;
    var _phoneConnected;
    var _lossPending = false;
    var _find = null;
    var _pairing = null;
    var _texts = {};

    // [left, top, right, bottom]; null while not on the screen, so an invisible button can not be tapped.
    var _switchArea = null;
    var _muteArea = null;

    function initialize() {
        WatchUi.View.initialize();
        _phoneConnected = System.getDeviceSettings().phoneConnected;
    }

    function setArmed(value) { _armed = value == true; }
    function setFlight(value) { _flight = value == true; }
    function setAlarm(value) { _alarm = value == true; }
    function setAlarmMuted(value) { _alarmMuted = value == true; }
    function setPhoneConnected(value) { _phoneConnected = value == true; }
    function setLossPending(value) { _lossPending = value == true; }
    function setFind(value) { _find = value; }
    function setPairing(value) { _pairing = value; }

    function actionAt(x, y) {
        if (inside(x, y, _switchArea)) { return "SYSTEM_TOGGLE"; }
        if (_alarm && inside(x, y, _muteArea)) { return "MUTE_TOGGLE"; }
        return null;
    }

    function inside(x, y, area) {
        return area != null && x >= area[0] && x <= area[2] && y >= area[1] && y <= area[3];
    }

    // Loading a resource reads flash, and this view is drawn every second.
    function text(id) {
        var value = _texts[id];
        if (value == null) {
            value = WatchUi.loadResource(id);
            _texts[id] = value;
        }
        return value;
    }

    // Draws one centred line in the largest given font that fits the round screen there; returns the next y.
    function line(dc, y, fonts, color, value) {
        var font = fonts[0];
        for (var i = 0; i < fonts.size(); i++) {
            font = fonts[i];
            if (dc.getTextWidthInPixels(value, font) <= chord(dc, y, dc.getFontHeight(font))) { break; }
        }
        dc.setColor(color, Graphics.COLOR_TRANSPARENT);
        dc.drawText(dc.getWidth() / 2, y, font, value, Graphics.TEXT_JUSTIFY_CENTER);
        return y + dc.getFontHeight(font);
    }

    // Usable width of a round screen for a line that covers y .. y + height.
    function chord(dc, y, height) {
        var radius = dc.getHeight() / 2;
        var top = radius - y;
        var bottom = y + height - radius;
        var distance = top > bottom ? top : bottom;
        if (distance < 0) { distance = 0; }
        if (distance >= radius) { return 0; }
        return 2 * Math.sqrt(radius * radius - distance * distance) - 8;
    }

    function button(dc, y, halfWidth, fonts, color, label) {
        var cx = dc.getWidth() / 2;
        var bottom = y + dc.getFontHeight(fonts[0]) + 4;
        dc.setColor(color, Graphics.COLOR_TRANSPARENT);
        dc.fillRectangle(cx - halfWidth, y, halfWidth * 2, bottom - y);
        line(dc, y + 2, fonts, Graphics.COLOR_BLACK, label);
        return [cx - halfWidth, y, cx + halfWidth, bottom];
    }

    // The single most important thing to know now: [text, color].
    function notice() {
        if (_alarm) {
            return [text(_phoneConnected ? Rez.Strings.NeedAuth : Rez.Strings.LinkDown), Graphics.COLOR_YELLOW];
        }
        if (_armed && _lossPending && !_flight) { return [text(Rez.Strings.WarnSoon), Graphics.COLOR_RED]; }

        var id = null;
        if (_find != null) {
            if (_find.equals("asked")) { id = Rez.Strings.FindAsked; }
            else if (_find.equals("ringing")) { id = Rez.Strings.FindRinging; }
            else if (_find.equals("refused")) { id = Rez.Strings.FindRefused; }
            else if (_find.equals("no_answer")) { id = Rez.Strings.FindNoAnswer; }
            else if (_find.equals("no_phone")) { id = Rez.Strings.NeedPhone; }
            else { id = Rez.Strings.FindStopped; }
            return [text(id), Graphics.COLOR_YELLOW];
        }

        var warning = NearSentryState.warningReason();
        if (warning != null) {
            warning = warning.toString();
            if (warning.equals("find_watch")) { id = Rez.Strings.FindWatch; }
            else if (warning.equals("auth_rejected")) { id = Rez.Strings.AuthBad; }
            else if (warning.equals("need_auth")) { id = Rez.Strings.NeedAuth; }
            else if (warning.equals("need_phone")) { id = Rez.Strings.NeedPhone; }
            else { id = Rez.Strings.WarnLink; }
            return [text(id), Graphics.COLOR_YELLOW];
        }

        // The switch on this screen shows the wish of the watch; protection runs on the phone.
        if (NearSentryState.isUnconfirmed()) { return [text(Rez.Strings.NotConfirmed), Graphics.COLOR_YELLOW]; }

        return [Lang.format(text(Rez.Strings.LastPhone), [lastPhoneTime()]), Graphics.COLOR_LT_GRAY];
    }

    function lastPhoneTime() {
        var at = NearSentryState.lastPhoneAt();
        if (at == null) { return text(Rez.Strings.Never); }
        var info = Gregorian.info(new Time.Moment(at), Time.FORMAT_SHORT);
        return info.hour.format("%02d") + ":" + info.min.format("%02d");
    }

    function onUpdate(dc) {
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();
        _switchArea = null;
        _muteArea = null;
        if (_pairing != null && _pairing.isVisible()) { drawPairing(dc); }
        else { drawStatus(dc); }
    }

    function drawStatus(dc) as Void {
        var small = [Graphics.FONT_XTINY];
        var large = [Graphics.FONT_MEDIUM, Graphics.FONT_SMALL, Graphics.FONT_XTINY];

        var status = Rez.Strings.Disarmed;
        var color = Graphics.COLOR_WHITE;
        if (_alarm) { status = Rez.Strings.Alarm; color = Graphics.COLOR_RED; }
        // Never shown as protected: separation is not monitored in flight mode.
        else if (_armed && _flight) { status = Rez.Strings.Flight; color = Graphics.COLOR_YELLOW; }
        else if (_armed) { status = Rez.Strings.Armed; color = Graphics.COLOR_GREEN; }

        var y = line(dc, 6, small, Graphics.COLOR_WHITE, "NearSentry");
        y = line(dc, y, large, color, text(status));
        y = line(dc, y, small, _phoneConnected ? Graphics.COLOR_GREEN : Graphics.COLOR_RED,
            text(_phoneConnected ? Rez.Strings.LinkUp : Rez.Strings.LinkDown));
        var message = notice();
        y = line(dc, y, small, message[1], message[0]);

        if (_armed && !_alarm && !NearSentryState.isBidirectional()) {
            // 0.1.0.32: the owner switched the watch-side phone-loss alarm off. Never hide that.
            y = line(dc, y, small, Graphics.COLOR_YELLOW, text(Rez.Strings.LossOff));
        } else if (NearSentryAuth.isPaired()) {
            y = line(dc, y, small, Graphics.COLOR_LT_GRAY, text(Rez.Strings.AuthOn));
        }

        _switchArea = button(dc, y + 4, 90, [Graphics.FONT_XTINY],
            _armed ? Graphics.COLOR_GREEN : Graphics.COLOR_RED,
            text(_armed ? Rez.Strings.SwitchOn : Rez.Strings.SwitchOff));
        y = _switchArea[3] + 6;

        if (_alarm) {
            _muteArea = button(dc, y, 65, small, Graphics.COLOR_YELLOW,
                text(_alarmMuted ? Rez.Strings.Unmute : Rez.Strings.Mute));
        } else {
            y = line(dc, y, small, Graphics.COLOR_WHITE, text(Rez.Strings.HintFind));
            line(dc, y, small, Graphics.COLOR_DK_GRAY, VERSION_LABEL);
        }
    }

    function drawPairing(dc) as Void {
        var body = [Graphics.FONT_SMALL, Graphics.FONT_TINY, Graphics.FONT_XTINY];
        var phase = _pairing.phase;
        var y = line(dc, 40, body, Graphics.COLOR_WHITE, text(Rez.Strings.PairTitle));
        if (_alarm) { y = line(dc, y, body, Graphics.COLOR_RED, text(Rez.Strings.Alarm)); }

        if (phase == NearSentryPairing.COMPARE) {
            y = line(dc, y, body, Graphics.COLOR_WHITE, text(Rez.Strings.PairSame));
            y = line(dc, y, [Graphics.FONT_NUMBER_MILD], Graphics.COLOR_YELLOW, _pairing.code);
            line(dc, y, body, Graphics.COLOR_WHITE, text(Rez.Strings.PairKeys));
        } else if (phase == NearSentryPairing.DONE) {
            line(dc, y + 20, body, Graphics.COLOR_GREEN, text(Rez.Strings.PairDone));
        } else if (phase == NearSentryPairing.FAILED) {
            line(dc, y + 20, body, Graphics.COLOR_RED, text(Rez.Strings.PairFailed));
        } else {
            line(dc, y + 20, body, Graphics.COLOR_WHITE, text(Rez.Strings.PairWait));
        }
    }
}
