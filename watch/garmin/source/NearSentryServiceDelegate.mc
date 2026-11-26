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

        // Stale or duplicated messages are acknowledged but never applied.
        if (NearSentryProtocol.admit(data) == NearSentryProtocol.ADMIT_STALE) {
            NearSentryTransport.sendBackgroundAck(command, "stale", data, null);
            return;
        }

        NearSentryState.setLastCommand(command);
        NearSentryState.setGraceMs(NearSentryState.graceFrom(data));

        if (command == "ARMED") {
            NearSentryState.setArmed(true);
            NearSentryState.setAlarmPending(false);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(false);
            NearSentryState.setLastReason("phone_armed");
            NearSentryBackgroundPolicy.sync(true);
        } else if (command == "DISARMED" || command == "ALARM_STOP") {
            NearSentryState.setArmed(false);
            NearSentryState.setAlarmPending(false);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(false);
            NearSentryState.setLastReason("phone_disarmed");
            NearSentryBackgroundPolicy.sync(false);
        } else if (command == "ALARM" || command == "TEST_ALARM") {
            NearSentryState.setAlarmPending(true);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(command == "ALARM");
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

        var connected = System.getDeviceSettings().phoneConnected;
        if (!connected) {
            NearSentryState.setAlarmPending(true);
            NearSentryState.setAlarmMuted(false);
            NearSentryState.setAlarmRecoverable(true);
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
