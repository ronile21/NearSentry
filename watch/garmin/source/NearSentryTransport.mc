using Toybox.Background as Background;
using Toybox.Communications as Communications;
using Toybox.System as System;

class NearSentryTransmitListener extends Communications.ConnectionListener {
    var _label;

    function initialize(label) {
        Communications.ConnectionListener.initialize();
        _label = label;
    }

    function onComplete() as Void {
        System.println("NearSentry transmit complete: " + _label);
    }

    function onError() as Void {
        System.println("NearSentry transmit error: " + _label);
    }
}

(:background)
class NearSentryBackgroundTransmitListener extends Communications.ConnectionListener {
    var _exitData;
    var _label;

    function initialize(exitData, label) {
        Communications.ConnectionListener.initialize();
        _exitData = exitData;
        _label = label;
    }

    function onComplete() as Void {
        System.println("NearSentry background transmit complete: " + _label);
        Background.exit(_exitData);
    }

    function onError() as Void {
        System.println("NearSentry background transmit error: " + _label);
        Background.exit(_exitData);
    }
}

module NearSentryTransport {
    function ackPayload(command, status, data) {
        var payload = {
            "type" => "ACK",
            "protocol" => 2,
            "command" => command,
            "status" => status,
            "armed" => NearSentryState.isArmed(),
            "knownEpoch" => NearSentryProtocol.knownEpoch()
        };
        var epoch = NearSentryProtocol.echo(data, "epoch");
        var seq = NearSentryProtocol.echo(data, "seq");
        if (epoch != null) { payload["epoch"] = epoch; }
        if (seq != null) { payload["seq"] = seq; }
        return payload;
    }

    function controlPayload(action) {
        return {
            "type" => "CONTROL",
            "protocol" => 2,
            "action" => action,
            "armed" => NearSentryState.isArmed(),
            "wepoch" => NearSentryProtocol.watchEpoch(),
            "cseq" => NearSentryProtocol.nextControlSeq()
        };
    }

    function sendControl(action) as Void {
        try {
            Communications.transmit(
                controlPayload(action),
                {},
                new NearSentryTransmitListener("CONTROL_" + action)
            );
        } catch (error) {
            System.println("NearSentry CONTROL transmit failed: " + error);
        }
    }

    function sendAck(command, status, data) as Void {
        try {
            Communications.transmit(
                ackPayload(command, status, data),
                {},
                new NearSentryTransmitListener(command)
            );
        } catch (error) {
            System.println("NearSentry ACK transmit failed: " + error);
        }
    }

    (:background)
    function sendBackgroundAck(command, status, data, exitData) as Void {
        try {
            Communications.transmit(
                ackPayload(command, status, data),
                {},
                new NearSentryBackgroundTransmitListener(exitData, command)
            );
        } catch (error) {
            System.println("NearSentry background ACK transmit failed: " + error);
            Background.exit(exitData);
        }
    }
}
