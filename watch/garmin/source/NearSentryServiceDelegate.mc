using Toybox.Application as Application;
using Toybox.Background as Background;
using Toybox.Communications as Communications;
using Toybox.System as System;

(:background)
class NearSentryServiceDelegate extends System.ServiceDelegate {
    function initialize() {
        System.ServiceDelegate.initialize();
    }

    function onPhoneAppMessage(msg as Communications.PhoneAppMessage) as Void {
        var data = msg.data;
        var command = NearSentryState.commandFrom(data);

        if (command == null) {
            Background.exit(null);
            return;
        }

        if (NearSentryProtocol.isPairing(command)) {
            // The owner has to compare digits, so pairing only runs in the open app.
            if (command.equals("PAIR_BEGIN")) {
                requestWake(Rez.Strings.WakePair);
                Background.exit(data);
            } else {
                Background.exit(null);
            }
            return;
        }

        var decision = NearSentryProtocol.receive(command, data);
        var status = decision[0];
        data = decision[1];
        if (data == null) {
            if (status.equals("auth_rejected")) { NearSentryState.setWarningFor(60000, "auth_rejected"); }
            NearSentryTransport.sendBackgroundAck(command, status, msg.data, null);
            return;
        }

        if (command.equals("WARN")) {
            NearSentryState.setWarningFor(NearSentryState.warnMsFrom(data), NearSentryState.reasonFrom(data));
        } else if (command.equals("FIND")) {
            NearSentryState.setWarningFor(NearSentryState.warnMsFrom(data), "find_watch");
            requestWake(Rez.Strings.WakeFind);
        } else if (command.equals("FIND_STOP")) {
            NearSentryState.clearWarning();
        } else if (command.equals("UNPAIR")) {
            NearSentryAuth.forget();
        } else if (!command.equals("RINGING") && !command.equals("RING_STOP")) {
            NearSentryState.apply(command, data);
            if (command.equals("ALARM") || command.equals("TEST_ALARM")) { requestWake(Rez.Strings.WakeAlarm); }
        }

        // The app receives `data` through onBackgroundData and must not check it again: this delegate already
        // verified and recorded the message.
        NearSentryTransport.sendBackgroundAck(command, "background_received", msg.data, data);
    }

    function onTemporalEvent() as Void {
        if (!NearSentryState.isArmed()) {
            NearSentryBackgroundPolicy.sync(false);
            Background.exit(null);
            return;
        }

        // Declared flight/sleep mode: the link loss is planned and bounded.
        if (NearSentryState.isFlightActive()) {
            Background.exit(null);
            return;
        }

        var connected = System.getDeviceSettings().phoneConnected;
        if (!connected && NearSentryState.isBidirectional()) {
            NearSentryState.setAlarmPending(true);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(NearSentryState.isAutoClear());
            NearSentryState.setLastReason("background_phone_disconnected");
            requestWake(Rez.Strings.WakeLost);
            Background.exit({
                "command" => "ALARM",
                "reason" => "background_phone_disconnected"
            });
            return;
        }

        Background.exit(null);
    }

    function requestWake(message) as Void {
        try {
            Background.requestApplicationWake(Application.loadResource(message));
        } catch (error) {
            System.println("NearSentry wake request failed: " + error);
        }
    }
}
