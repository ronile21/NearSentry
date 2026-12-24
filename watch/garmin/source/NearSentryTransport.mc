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

(:background)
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
        return NearSentryAuth.sign(payload);
    }

    function controlPayload(action) {
        return NearSentryAuth.sign({
            "type" => "CONTROL",
            "protocol" => 2,
            "action" => action,
            "armed" => NearSentryState.isArmed(),
            "wepoch" => NearSentryProtocol.watchEpoch(),
            "cseq" => NearSentryProtocol.nextControlSeq()
        });
    }

    // Foreground only: the background process ends after its one transmission (see sendBackgroundAck).
    (:typecheck(disableBackgroundCheck))
    function transmit(payload, label) as Void {
        try {
            Communications.transmit(payload, {}, new NearSentryTransmitListener(label));
        } catch (error) {
            System.println("NearSentry transmit failed: " + label + " " + error);
        }
    }

    function sendControl(action) as Void { transmit(controlPayload(action), action); }

    function sendAck(command, status, data) as Void { transmit(ackPayload(command, status, data), command); }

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
