using Toybox.Application.Storage as Storage;
using Toybox.Cryptography as Cryptography;
using Toybox.Lang as Lang;
using Toybox.StringUtil as StringUtil;

// Authenticated phone link, watch side (ADR-0019). Mirrors LinkCrypto in TransportAuth.kt; the shared vectors are in
// docs/02-specifications/WATCH_PROTOCOL.md. Not paired: nothing is checked and nothing changes on the wire.
//
// The key is kept in the storage of this app. Connect IQ gives no hardware key store to a watch app.
(:background)
module NearSentryAuth {
    const KEY_LINK = "linkKey";

    function isPaired() {
        var value = Storage.getValue(KEY_LINK);
        return value instanceof Lang.String && value.length() == 64;
    }

    function setKey(hex) as Void {
        Storage.setValue(KEY_LINK, hex);
        // The new peer starts its own numbering.
        Storage.deleteValue(NearSentryProtocol.KEY_LAST_EPOCH);
        Storage.deleteValue(NearSentryProtocol.KEY_LAST_SEQ);
    }

    function forget() as Void { Storage.deleteValue(KEY_LINK); }

    function bytesOf(text) {
        return StringUtil.convertEncodedString(text, {
            :fromRepresentation => StringUtil.REPRESENTATION_STRING_PLAIN_TEXT,
            :toRepresentation => StringUtil.REPRESENTATION_BYTE_ARRAY,
            :encoding => StringUtil.CHAR_ENCODING_UTF8
        });
    }

    function hexOf(bytes) {
        return StringUtil.convertEncodedString(bytes, {
            :fromRepresentation => StringUtil.REPRESENTATION_BYTE_ARRAY,
            :toRepresentation => StringUtil.REPRESENTATION_STRING_HEX
        }).toLower();
    }

    // Null unless `text` is exactly `size` bytes of hexadecimal.
    function bytesFromHex(text, size) {
        if (!(text instanceof Lang.String) || text.length() != size * 2) { return null; }
        try {
            return StringUtil.convertEncodedString(text, {
                :fromRepresentation => StringUtil.REPRESENTATION_STRING_HEX,
                :toRepresentation => StringUtil.REPRESENTATION_BYTE_ARRAY
            });
        } catch (error) {
            return null;
        }
    }

    function hmac(key, message) {
        var code = new Cryptography.HashBasedMessageAuthenticationCode({
            :algorithm => Cryptography.HASH_SHA256,
            :key => key
        });
        code.update(message);
        return code.digest();
    }

    // First 16 bytes of HMAC-SHA256, lowercase hexadecimal.
    function mac(key, text) {
        return hexOf(hmac(key, bytesOf(text)).slice(0, 16));
    }

    // Compares every character, so the time does not depend on where the first difference is.
    function same(a, b) {
        if (!(a instanceof Lang.String) || !(b instanceof Lang.String)) { return false; }
        var x = a.toCharArray();
        var y = b.toCharArray();
        if (x.size() != y.size()) { return false; }
        var difference = 0;
        for (var i = 0; i < x.size(); i++) {
            difference = difference | (x[i].toNumber() ^ y[i].toNumber());
        }
        return difference == 0;
    }

    function canonical(direction, fields, data) {
        var text = direction + "|";
        var first = true;
        for (var i = 0; i < fields.size(); i++) {
            var value = data[fields[i]];
            if (value != null) {
                if (!first) { text += "|"; }
                text += fields[i] + "=" + value.toString();
                first = false;
            }
        }
        return text;
    }

    // Fields and order are part of the protocol; a field that is not listed must not be used by a receiver.
    function phoneText(data) {
        return canonical("P2W", [
            "protocol", "command", "graceMs", "reason", "epoch", "seq", "autoClear", "flightMs", "warnMs",
            "bidi", "alert", "tone"
        ], data);
    }

    function watchText(data) {
        return canonical("W2P", [
            "type", "protocol", "command", "status", "armed", "knownEpoch", "epoch", "seq", "action", "wepoch", "cseq"
        ], data);
    }

    function linkKey() { return bytesFromHex(Storage.getValue(KEY_LINK), 32); }

    function isSignedWith(key, data) {
        return key != null && same(data["mac"], mac(key, phoneText(data)));
    }

    // True when the message may be trusted: the link is not paired, or its MAC is valid.
    function accepts(data) {
        if (!isPaired()) { return true; }
        try {
            return isSignedWith(linkKey(), data);
        } catch (error) {
            return false;
        }
    }

    // An ACK or control that cannot be signed is still sent: the phone then rejects it visibly.
    function sign(payload) {
        if (!isPaired()) { return payload; }
        try {
            payload["mac"] = mac(linkKey(), watchText(payload));
        } catch (error) {}
        return payload;
    }
}
