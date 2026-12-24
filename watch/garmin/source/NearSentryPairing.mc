using Toybox.Attention as Attention;
using Toybox.Cryptography as Cryptography;
using Toybox.Lang as Lang;
using Toybox.System as System;
using Toybox.WatchUi as WatchUi;

// Byte strings of the pairing, in wire order. Kept apart from the state below so the vectors can test them.
module NearSentryPairingMath {
    function digest(label, parts) {
        var hash = new Cryptography.Hash({ :algorithm => Cryptography.HASH_SHA256 });
        hash.update(NearSentryAuth.bytesOf(label));
        for (var i = 0; i < parts.size(); i++) { hash.update(parts[i]); }
        return hash.digest();
    }

    function commitment(phonePub, phoneNonce) {
        return NearSentryAuth.hexOf(digest("NSP1|commit|", [phonePub, phoneNonce]));
    }

    function code(phonePub, watchPub, phoneNonce, watchNonce) {
        var bytes = digest("NSP1|code|", [phonePub, watchPub, phoneNonce, watchNonce]);
        var value = 0;
        for (var i = 0; i < 4; i++) { value = (value * 256 + (bytes[i] & 0xFF)) % 1000000; }
        return value.format("%06d");
    }

    function linkKey(secret, phonePub, watchPub, phoneNonce, watchNonce) {
        var message = NearSentryAuth.bytesOf("NSP1|key|");
        message.addAll(phonePub);
        message.addAll(watchPub);
        message.addAll(phoneNonce);
        message.addAll(watchNonce);
        return NearSentryAuth.hmac(secret, message);
    }

    function secret(privateKey, phonePub) {
        var agreement = new Cryptography.KeyAgreement({
            :protocol => Cryptography.KEY_AGREEMENT_ECDH,
            :privateKey => privateKey
        });
        agreement.addKey(Cryptography.createPublicKey(
            // The SDK declares this parameter with the wrong enum type; its documentation asks for this constant.
            Cryptography.KEY_PAIR_ELLIPTIC_CURVE_SECP256R1 as Cryptography.HashAlgorithm, phonePub
        ));
        return agreement.generateSecret();
    }
}

// Pairing on the watch: the key is stored only after START was pressed here AND the phone proved that it has the same
// key after its own owner step. It may run during an alarm: that is the way back when the phone lost its key.
class NearSentryPairing {
    enum { IDLE, WAITING, COMPARE, ACCEPTED, DONE, FAILED }

    const TIMEOUT_MS = 120000;
    const RESULT_MS = 5000;

    var phase = IDLE;
    var code = "";
    var _since = 0;
    var _keys = null;
    var _phonePub = null;
    var _watchPub = null;
    var _nonce = null;
    var _commit = null;
    var _candidate = null;

    function initialize() {}

    function isVisible() { return phase != IDLE; }
    function isRunning() { return phase == WAITING || phase == COMPARE || phase == ACCEPTED; }

    function handle(command, data) as Void {
        try {
            if (command.equals("PAIR_BEGIN")) { begin(data); }
            else if (command.equals("PAIR_NONCE")) { onNonce(data); }
            else if (command.equals("PAIR_COMMIT")) { onCommit(data); }
            else if (command.equals("PAIR_CANCEL") && isRunning()) { finish(FAILED); }
        } catch (error) {
            System.println("NearSentry pairing failed: " + error);
            if (isRunning()) { refuse("watch_error"); }
        }
        WatchUi.requestUpdate();
    }

    function begin(data) as Void {
        var phonePub = NearSentryAuth.bytesFromHex(data["pub"], 64);
        if (phonePub == null || !(data["commit"] instanceof Lang.String)) { return; }
        enter(WAITING);
        _phonePub = phonePub;
        _commit = data["commit"];
        _keys = new Cryptography.KeyPair({ :algorithm => Cryptography.KEY_PAIR_ELLIPTIC_CURVE_SECP256R1 });
        _watchPub = _keys.getPublicKey().getBytes();
        _nonce = Cryptography.randomBytes(16);
        send({
            "step" => "REPLY",
            "pub" => NearSentryAuth.hexOf(_watchPub),
            "nonce" => NearSentryAuth.hexOf(_nonce)
        });
    }

    function onNonce(data) as Void {
        if (phase != WAITING) { return; }
        var phoneNonce = NearSentryAuth.bytesFromHex(data["nonce"], 16);
        if (phoneNonce == null ||
            !NearSentryAuth.same(_commit, NearSentryPairingMath.commitment(_phonePub, phoneNonce))) {
            refuse("bad_commitment");
            return;
        }
        _candidate = NearSentryPairingMath.linkKey(
            NearSentryPairingMath.secret(_keys.getPrivateKey(), _phonePub), _phonePub, _watchPub, phoneNonce, _nonce
        );
        code = NearSentryPairingMath.code(_phonePub, _watchPub, phoneNonce, _nonce);
        phase = COMPARE;
        if (Attention has :vibrate) { Attention.vibrate([new Attention.VibeProfile(75, 300)]); }
    }

    // The owner compared the digits and pressed START.
    function accept() as Void {
        if (phase != COMPARE) { return; }
        phase = ACCEPTED;
        send({ "step" => "ACCEPT", "proof" => NearSentryAuth.mac(_candidate, "W2P|pair-accept") });
        WatchUi.requestUpdate();
    }

    function onCommit(data) as Void {
        if (phase != ACCEPTED) { return; }
        if (NearSentryAuth.same(data["proof"], NearSentryAuth.mac(_candidate, "P2W|pair-commit"))) {
            store();
        } else {
            refuse("bad_proof");
        }
    }

    // PAIR_COMMIT can get lost after the phone stored the key. Its next signed message proves the same thing.
    function completeFrom(data) as Void {
        try {
            if (phase == ACCEPTED && NearSentryAuth.isSignedWith(_candidate, data)) { store(); }
        } catch (error) {}
    }

    function store() as Void {
        NearSentryAuth.setKey(NearSentryAuth.hexOf(_candidate));
        finish(DONE);
    }

    function refuse(reason) as Void {
        send({ "step" => "REFUSED", "reason" => reason });
        finish(FAILED);
        WatchUi.requestUpdate();
    }

    function tick() as Void {
        var age = System.getTimer() - _since;
        if (isRunning() && age > TIMEOUT_MS) { refuse("timeout"); }
        else if ((phase == DONE || phase == FAILED) && age > RESULT_MS) { phase = IDLE; }
    }

    function finish(result) as Void { enter(result); }

    function enter(next) as Void {
        phase = next;
        code = "";
        _since = System.getTimer();
        _keys = null;
        _phonePub = null;
        _watchPub = null;
        _nonce = null;
        _commit = null;
        _candidate = null;
    }

    function send(fields) as Void {
        fields["type"] = "PAIR";
        fields["protocol"] = 2;
        NearSentryTransport.transmit(fields, "PAIR");
    }
}
