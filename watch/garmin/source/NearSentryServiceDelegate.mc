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

        if (command == "FIND") {
            // The foreground app vibrates and shows it; in the background only wake the user-visible app.
            NearSentryState.setWarningFor(NearSentryState.warnMsFrom(data), "FIND WATCH");
            requestWake("NearSentry: phone is looking for this watch");
            Background.exit(null);
            return;
        }

        if (command == "WARN") {
            // Advisory early warning: stored for the view, no state change, no ACK.
            NearSentryState.setWarningFor(
                NearSentryState.warnMsFrom(data),
                NearSentryState.reasonFrom(data)
            );
            Background.exit(null);
            return;
        }

        // Stale or duplicated messages are acknowledged but never applied.
        if (NearSentryProtocol.admit(data) == NearSentryProtocol.ADMIT_STALE) {
            NearSentryTransport.sendBackgroundAck(command, "stale", data, null);
            return;
        }

        NearSentryState.setLastCommand(command);
        NearSentryState.setGraceMs(NearSentryState.graceFrom(data));
        NearSentryState.setBidirectionalFrom(data);
        var autoClear = NearSentryState.autoClearFrom(data);
        if (autoClear != null) { NearSentryState.setAutoClear(autoClear); }

        if (command == "FLIGHT") {
            NearSentryState.setArmed(true);
            NearSentryState.setAlarmPending(false);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(false);
            NearSentryState.setFlightFor(NearSentryState.flightMsFrom(data));
            NearSentryState.setLastReason("phone_flight_mode");
            NearSentryBackgroundPolicy.sync(true);
        } else if (command == "ARMED") {
            NearSentryState.clearFlight();
            NearSentryState.setArmed(true);
            NearSentryState.setAlarmPending(false);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(false);
            NearSentryState.setLastReason("phone_armed");
            NearSentryBackgroundPolicy.sync(true);
        } else if (command == "DISARMED" || command == "ALARM_STOP") {
            NearSentryState.clearFlight();
            NearSentryState.setArmed(false);
            NearSentryState.setAlarmPending(false);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(false);
            NearSentryState.setLastReason("phone_disarmed");
            NearSentryBackgroundPolicy.sync(false);
        } else if (command == "ALARM" || command == "TEST_ALARM") {
            NearSentryState.clearFlight();
            NearSentryState.setAlarmPending(true);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(
                command == "ALARM" && NearSentryState.isAutoClear()
            );
            NearSentryState.setLastReason(
                NearSentryState.reasonFrom(data).length() > 0
                    ? NearSentryState.reasonFrom(data)
                    : "phone_alarm"
            );
            requestWake("NearSentry alarm - open app");
        }

        // The foreground receives `data` through onBackgroundData and must not
        // re-run admission: this delegate already recorded the message.
        NearSentryTransport.sendBackgroundAck(
            command, "background_received", data, data
        );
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
            requestWake("NearSentry: phone disconnected");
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
            Background.requestApplicationWake(message);
        } catch (error) {
            System.println("NearSentry wake request failed: " + error);
        }
    }
}
