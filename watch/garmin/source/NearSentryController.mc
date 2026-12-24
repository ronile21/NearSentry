using Toybox.Attention as Attention;
using Toybox.Lang as Lang;
using Toybox.System as System;
using Toybox.Timer as Timer;
using Toybox.WatchUi as WatchUi;

class NearSentryController {
    var _view;
    var _connectionTimer;
    var _alarmTimer;
    var _disconnectedAt;
    var _alarmActive;
    var _alarmMuted;
    var _alarmPulseIndex;
    var _alarmAutoRecoverOnConnection;
    var pairing;

    function initialize(view) {
        _view = view;
        pairing = new NearSentryPairing();
        _view.setPairing(pairing);
        _connectionTimer = new Timer.Timer();
        _alarmTimer = new Timer.Timer();
        _disconnectedAt = null;
        _alarmActive = false;
        _alarmMuted = false;
        _alarmPulseIndex = 0;
        _alarmAutoRecoverOnConnection = false;

        _connectionTimer.start(method(:pollConnection), 1000, true);
        restoreState();
    }

    function shutdown() as Void {
        try { _connectionTimer.stop(); } catch (error) {}
        stopAlarmTimer();
    }

    function isAlarmActive() { return _alarmActive; }

    // 0.1.0.33 find phone. "asked" until the phone reports what it does; every step ends by itself.
    var _find = null;
    var _findUntil = 0;

    function setFind(state, ms) as Void {
        _find = state;
        _findUntil = System.getTimer() + ms;
        _view.setFind(state);
        WatchUi.requestUpdate();
    }

    function tickFind() as Void {
        if (_find == null || System.getTimer() - _findUntil < 0) { return; }
        if (_find.equals("asked")) { setFind("no_answer", 5000); }
        else if (_find.equals("ringing")) { setFind("stopped", 5000); }
        else { _find = null; _view.setFind(null); }
    }

    function toggleFindPhone() as Void {
        if (_alarmActive || pairing.isVisible()) { return; }
        buzz([new Attention.VibeProfile(50, 150)]);
        if (_find != null && (_find.equals("asked") || _find.equals("ringing"))) {
            NearSentryTransport.sendControl("FIND_PHONE_STOP");
            setFind("stopped", 5000);
        } else if (!System.getDeviceSettings().phoneConnected) {
            setFind("no_phone", 5000);
        } else {
            NearSentryTransport.sendControl("FIND_PHONE");
            setFind("asked", 10000);
        }
    }

    function onStartKey() as Void {
        if (pairing.phase == NearSentryPairing.COMPARE) { pairing.accept(); }
        else if (!pairing.isRunning()) { toggleProtection(); }
    }

    function buzz(pattern) as Void {
        if (!NearSentryState.mayVibrate()) { return; }
        try {
            if (Attention has :vibrate) { Attention.vibrate(pattern); }
        } catch (error) {
            System.println("NearSentry vibration failed: " + error);
        }
    }

    function handleTap(x, y) {
        if (pairing.isVisible()) { return true; }
        var action = _view.actionAt(x, y);

        if (action == "SYSTEM_TOGGLE") {
            toggleProtection();
            return true;
        }

        if (action == "MUTE_TOGGLE" && _alarmActive) {
            toggleAlarmMute();
            return true;
        }

        return false;
    }

    function restoreState() as Void {
        var connected = System.getDeviceSettings().phoneConnected;

        _view.setArmed(NearSentryState.isArmed());
        _view.setPhoneConnected(connected);

        if (NearSentryState.isAlarmPending()) {
            _alarmAutoRecoverOnConnection = NearSentryState.isAlarmRecoverable();

            if (connected && _alarmAutoRecoverOnConnection) {
                recoverAfterReconnect();
                return;
            }

            startAlarm(false, _alarmAutoRecoverOnConnection);
        } else if (NearSentryState.isArmed() && !connected) {
            _disconnectedAt = System.getTimer();
            stopAlarm(false);
        } else {
            _disconnectedAt = null;
            stopAlarm(false);
        }

        WatchUi.requestUpdate();
    }

    function toggleProtection() as Void {
        if (_alarmActive) {
            NearSentryState.setLastCommand("STOP_BLOCKED");
            NearSentryState.setLastReason("authenticate_or_reconnect");
            NearSentryState.setWarningFor(5000, "need_auth");
            WatchUi.requestUpdate();
            return;
        }

        if (NearSentryState.isArmed()) {
            stopLocalProtection();
        } else {
            startLocalProtection();
        }
    }

    function startLocalProtection() as Void {
        var connected = System.getDeviceSettings().phoneConnected;
        _view.setPhoneConnected(connected);

        if (!connected) {
            NearSentryState.setLastCommand("START_BLOCKED");
            NearSentryState.setLastReason("phone_disconnected");
            NearSentryState.setWarningFor(5000, "need_phone");
            _view.setArmed(false);
            WatchUi.requestUpdate();
            return;
        }

        NearSentryState.setArmed(true);
        NearSentryState.setAlarmPending(false);
        NearSentryState.setAlarmMuted(false);
        NearSentryState.setAlarmRecoverable(false);
        NearSentryState.setLastCommand("START");
        NearSentryState.setLastReason("watch_started");

        _view.setArmed(true);
        _view.setPhoneConnected(true);
        _disconnectedAt = null;
        stopAlarm(false);

        NearSentryState.setUnconfirmed(true);
        NearSentryBackgroundPolicy.sync(true);
        NearSentryTransport.sendControl("START");
        WatchUi.requestUpdate();
    }

    function stopLocalProtection() as Void {
        NearSentryState.setArmed(false);
        NearSentryState.setAlarmPending(false);
        NearSentryState.setAlarmMuted(false);
        NearSentryState.setAlarmRecoverable(false);
        NearSentryState.setLastCommand("STOP");
        NearSentryState.setLastReason("watch_stopped");

        _view.setArmed(false);
        _disconnectedAt = null;
        stopAlarm(true);

        NearSentryState.setUnconfirmed(true);
        NearSentryBackgroundPolicy.sync(false);
        NearSentryTransport.sendControl("STOP");
        WatchUi.requestUpdate();
    }

    function toggleAlarmMute() as Void {
        if (!_alarmActive) { return; }

        _alarmMuted = !_alarmMuted;
        NearSentryState.setAlarmMuted(_alarmMuted);
        _view.setAlarmMuted(_alarmMuted);

        if (_alarmMuted) {
            NearSentryState.setLastCommand("MUTE");
            silenceAlarmOutput();
        } else {
            NearSentryState.setLastCommand("UNMUTE");
            resumeAlarmOutput();
        }

        WatchUi.requestUpdate();
    }

    // A message straight from the phone: verify, apply, answer.
    function receive(command, data) as Void {
        if (NearSentryProtocol.isPairing(command)) {
            pairing.handle(command, data);
            return;
        }
        pairing.completeFrom(data);

        var decision = NearSentryProtocol.receive(command, data);
        var status = decision[0];
        if (decision[1] == null) {
            if (status.equals("auth_rejected")) { NearSentryState.setWarningFor(60000, "auth_rejected"); }
            WatchUi.requestUpdate();
        } else {
            var refused = command.equals("FIND") && _alarmActive;
            if (refused) { status = "refused_alarm"; }
            else {
                handlePhoneMessage(decision[1]);
                status = "foreground_received";
            }
        }
        NearSentryTransport.sendAck(command, status, data);
    }

    // `data` is already verified, here or by the background delegate.
    function handlePhoneMessage(data) as Void {
        var command = NearSentryState.commandFrom(data);
        if (command == null) { return; }

        if (NearSentryProtocol.isPairing(command)) {
            pairing.handle(command, data);
            return;
        }

        if (command.equals("WARN")) {
            // Advisory only: never changes armed/alarm/grace state and is never required.
            NearSentryState.setWarningFor(NearSentryState.warnMsFrom(data), NearSentryState.reasonFrom(data));
            buzz([new Attention.VibeProfile(50, 200)]);
        } else if (command.equals("FIND")) {
            // 0.1.0.34: bounded, advisory. The owner asked for it, so the effect switches do not apply.
            NearSentryState.setWarningFor(NearSentryState.warnMsFrom(data), "find_watch");
            findSignal();
        } else if (command.equals("FIND_STOP")) {
            NearSentryState.clearWarning();
        } else if (command.equals("RINGING")) {
            var ms = NearSentryState.warnMsFrom(data);
            setFind("ringing", ms instanceof Lang.Number && ms > 0 && ms <= 120000 ? ms : 60000);
        } else if (command.equals("RING_STOP")) {
            if (_find != null) {
                setFind(NearSentryState.reasonFrom(data).find("refused") == 0 ? "refused" : "stopped", 5000);
            }
        } else if (command.equals("UNPAIR")) {
            NearSentryAuth.forget();
        } else {
            NearSentryState.apply(command, data);
            showState(command, data["protocol"] != null);
        }
        WatchUi.requestUpdate();
    }

    // Screen and sound for the state that NearSentryState.apply has just stored.
    function showState(command, fromPhone) as Void {
        if (fromPhone) {
            // A message from the phone proves that the link is there.
            _view.setPhoneConnected(true);
            _disconnectedAt = null;
        }
        _view.setArmed(NearSentryState.isArmed());
        _view.setFlight(NearSentryState.isFlightActive());

        if (command.equals("ALARM") || command.equals("TEST_ALARM")) {
            startAlarm(false, NearSentryState.isAlarmRecoverable());
        } else if (!NearSentryState.isAlarmPending()) {
            stopAlarm(true);
        } else if (fromPhone) {
            reconcileConnection(true);
        }
    }

    function findSignal() as Void {
        try {
            if (Attention has :vibrate) {
                Attention.vibrate([
                    new Attention.VibeProfile(100, 800),
                    new Attention.VibeProfile(0, 300),
                    new Attention.VibeProfile(100, 800),
                    new Attention.VibeProfile(0, 300),
                    new Attention.VibeProfile(100, 800)
                ]);
            }
            if (Attention has :playTone) { Attention.playTone(Attention.TONE_LOUD_BEEP); }
            if (Attention has :backlight) { Attention.backlight(true); }
        } catch (error) {
            System.println("NearSentry find-watch attention failed: " + error);
        }
    }

    function onPhoneConnectedChanged(connected) as Void {
        reconcileConnection(connected == true);
        WatchUi.requestUpdate();
    }

    function reconcileConnection(connected) as Void {
        _view.setPhoneConnected(connected);
        _view.setFlight(NearSentryState.isFlightActive());

        if (!NearSentryState.isArmed()) {
            _disconnectedAt = null;
            return;
        }

        if (NearSentryState.isFlightActive() && !_alarmActive) {
            // Declared flight/sleep mode: link loss is planned and bounded (see NearSentryState).
            _disconnectedAt = null;
            return;
        }

        if (connected) {
            _disconnectedAt = null;

            if (_alarmActive && _alarmAutoRecoverOnConnection) {
                recoverAfterReconnect();
            }
            return;
        }

        if (!_alarmActive && _disconnectedAt == null) {
            _disconnectedAt = System.getTimer();
        }
    }

    function pollConnection() as Void {
        var connected = System.getDeviceSettings().phoneConnected;
        reconcileConnection(connected);
        pairing.tick();
        tickFind();
        _view.setLossPending(_disconnectedAt != null && NearSentryState.isBidirectional() && !_alarmActive);

        if (!NearSentryState.isArmed() || _alarmActive || connected ||
            NearSentryState.isFlightActive() || !NearSentryState.isBidirectional()) {
            WatchUi.requestUpdate();
            return;
        }

        if (_disconnectedAt == null) {
            _disconnectedAt = System.getTimer();
            WatchUi.requestUpdate();
            return;
        }

        var elapsed = System.getTimer() - _disconnectedAt;
        if (elapsed >= NearSentryState.getGraceMs()) {
            NearSentryState.setAlarmPending(true);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(NearSentryState.isAutoClear());
            NearSentryState.setLastReason("foreground_phone_disconnected");
            startAlarm(true, NearSentryState.isAutoClear());
        }

        WatchUi.requestUpdate();
    }

    function startAlarm(resetMute, autoRecoverOnConnection) as Void {
        if (resetMute) { NearSentryState.setAlarmMuted(false); }

        _alarmAutoRecoverOnConnection = autoRecoverOnConnection == true;
        NearSentryState.setAlarmRecoverable(_alarmAutoRecoverOnConnection);
        _alarmMuted = NearSentryState.isAlarmMuted();

        if (_alarmActive) {
            _view.setAlarm(true);
            _view.setAlarmMuted(_alarmMuted);
            if (_alarmMuted) { silenceAlarmOutput(); }
            WatchUi.requestUpdate();
            return;
        }

        _alarmActive = true;
        _alarmPulseIndex = 0;
        _view.setAlarm(true);
        _view.setAlarmMuted(_alarmMuted);

        if (!_alarmMuted) { resumeAlarmOutput(); }
        WatchUi.requestUpdate();
    }

    function stopAlarm(clearPending) as Void {
        stopAlarmTimer();
        silenceVibration();

        _alarmActive = false;
        _alarmMuted = false;
        _alarmAutoRecoverOnConnection = false;
        NearSentryState.setAlarmMuted(false);

        if (clearPending) {
            NearSentryState.setAlarmPending(false);
            NearSentryState.setAlarmRecoverable(false);
        }

        _view.setAlarm(false);
        _view.setAlarmMuted(false);
        WatchUi.requestUpdate();
    }

    function recoverAfterReconnect() as Void {
        NearSentryState.setArmed(true);
        NearSentryState.setAlarmPending(false);
        NearSentryState.setAlarmMuted(false);
        NearSentryState.setAlarmRecoverable(false);
        NearSentryState.setLastReason("phone_reconnected");
        NearSentryState.setLastCommand("RECOVERED");

        _disconnectedAt = null;
        _view.setPhoneConnected(true);
        _view.setArmed(true);

        stopAlarm(true);
        NearSentryBackgroundPolicy.sync(true);
        WatchUi.requestUpdate();
    }

    function resumeAlarmOutput() as Void {
        if (!_alarmActive || _alarmMuted) { return; }
        pulseAlarm();
        startAlarmTimer();
    }

    function silenceAlarmOutput() as Void {
        stopAlarmTimer();
        silenceVibration();
    }

    function startAlarmTimer() as Void {
        stopAlarmTimer();
        try {
            _alarmTimer.start(method(:pulseAlarm), 2500, true);
        } catch (error) {
            System.println("NearSentry alarm timer failed: " + error);
        }
    }

    function stopAlarmTimer() as Void {
        try { _alarmTimer.stop(); } catch (error) {}
    }

    function silenceVibration() as Void {
        try {
            if (Attention has :vibrate) {
                Attention.vibrate([new Attention.VibeProfile(0, 1)]);
            }
        } catch (error) {
            System.println("NearSentry vibration silence failed: " + error);
        }
    }

    function pulseAlarm() as Void {
        if (!_alarmActive || _alarmMuted) { return; }

        try {
            if ((Attention has :vibrate) && NearSentryState.mayVibrate()) {
                Attention.vibrate([
                    new Attention.VibeProfile(100, 650),
                    new Attention.VibeProfile(0, 120),
                    new Attention.VibeProfile(100, 650)
                ]);
            }

            if ((Attention has :playTone) && NearSentryState.mayPlayTone()) {
                if ((_alarmPulseIndex % 2) == 0) {
                    Attention.playTone(Attention.TONE_LOUD_BEEP);
                } else {
                    Attention.playTone(Attention.TONE_CANARY);
                }
                _alarmPulseIndex += 1;
            }

            if (Attention has :backlight) { Attention.backlight(true); }
        } catch (error) {
            System.println("NearSentry attention failed: " + error);
        }
    }
}
