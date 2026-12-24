using Toybox.Application.Storage as Storage;
using Toybox.Test;

// Run with the Connect IQ simulator: see watch/garmin/README.md ("Unit tests").
// Vectors mirror docs/02-specifications/WATCH_PROTOCOL.md and WatchProtocolTest.kt.

(:test)
function protocolOrderingVectors(logger) {
    Test.assertEqual(NearSentryProtocol.isNewer(5, 1, -1, -1), true);
    Test.assertEqual(NearSentryProtocol.isNewer(5, 1, 5, 1), false);
    Test.assertEqual(NearSentryProtocol.isNewer(5, 2, 5, 3), false);
    Test.assertEqual(NearSentryProtocol.isNewer(5, 4, 5, 3), true);
    Test.assertEqual(NearSentryProtocol.isNewer(6, 1, 5, 9), true);
    Test.assertEqual(NearSentryProtocol.isNewer(5, 99, 6, 1), false);
    return true;
}

(:test)
function protocolAdmitSequence(logger) {
    Storage.deleteValue(NearSentryProtocol.KEY_LAST_EPOCH);
    Storage.deleteValue(NearSentryProtocol.KEY_LAST_SEQ);

    var first = { "command" => "ARMED", "epoch" => 5, "seq" => 1 };
    Test.assertEqual(NearSentryProtocol.admit(first), NearSentryProtocol.ADMIT_APPLIED);
    // duplicate
    Test.assertEqual(NearSentryProtocol.admit(first), NearSentryProtocol.ADMIT_STALE);

    var alarm = { "command" => "ALARM", "epoch" => 5, "seq" => 3 };
    Test.assertEqual(NearSentryProtocol.admit(alarm), NearSentryProtocol.ADMIT_APPLIED);
    // a delayed ARMED (seq 2) must not override the newer ALARM
    var delayed = { "command" => "ARMED", "epoch" => 5, "seq" => 2 };
    Test.assertEqual(NearSentryProtocol.admit(delayed), NearSentryProtocol.ADMIT_STALE);

    // a restarted phone runtime uses a higher epoch
    var restarted = { "command" => "ARMED", "epoch" => 6, "seq" => 1 };
    Test.assertEqual(NearSentryProtocol.admit(restarted), NearSentryProtocol.ADMIT_APPLIED);
    Test.assertEqual(NearSentryProtocol.knownEpoch(), 6);
    return true;
}

(:test)
function protocolLegacyMessagesAreApplied(logger) {
    var legacy = { "command" => "ARMED", "protocol" => 1 };
    Test.assertEqual(NearSentryProtocol.admit(legacy), NearSentryProtocol.ADMIT_LEGACY);
    Test.assertEqual(NearSentryProtocol.admit(null), NearSentryProtocol.ADMIT_LEGACY);
    return true;
}

(:test)
function protocolControlSequenceIncreases(logger) {
    NearSentryProtocol.startWatchEpoch();
    var a = NearSentryProtocol.nextControlSeq();
    var b = NearSentryProtocol.nextControlSeq();
    Test.assertEqual(b > a, true);
    return true;
}

(:test)
function flightWindowIsBoundedAndClearable(logger) {
    NearSentryState.clearFlight();
    Test.assertEqual(NearSentryState.isFlightActive(), false);

    // A missing or zero duration must never create an open-ended flight window.
    NearSentryState.setFlightFor(null);
    NearSentryState.setFlightFor(0);
    Test.assertEqual(NearSentryState.isFlightActive(), false);

    NearSentryState.setFlightFor(60000);
    Test.assertEqual(NearSentryState.isFlightActive(), true);

    NearSentryState.clearFlight();
    Test.assertEqual(NearSentryState.isFlightActive(), false);
    return true;
}

(:test)
function alarmClearPolicyDefaultsToAuthenticationRequired(logger) {
    Storage.deleteValue(NearSentryState.KEY_AUTO_CLEAR);
    Test.assertEqual(NearSentryState.isAutoClear(), false);

    Test.assertEqual(NearSentryState.autoClearFrom({ "autoClear" => true }), true);
    Test.assertEqual(NearSentryState.autoClearFrom({ "autoClear" => false }), false);
    // Absent or malformed values must not change the stored policy.
    Test.assertEqual(NearSentryState.autoClearFrom({ "command" => "ARMED" }), null);
    Test.assertEqual(NearSentryState.autoClearFrom({ "autoClear" => "yes" }), null);

    NearSentryState.setAutoClear(true);
    Test.assertEqual(NearSentryState.isAutoClear(), true);
    NearSentryState.setAutoClear(false);
    Test.assertEqual(NearSentryState.isAutoClear(), false);
    return true;
}

// ---- authenticated link; the vectors come from an independent implementation (WATCH_PROTOCOL.md)

function linkVectorBytes(from) {
    var bytes = new [16]b;
    for (var i = 0; i < 16; i++) { bytes[i] = from + i; }
    return bytes;
}

(:test)
function linkPairingVectors(logger) {
    var phonePub = NearSentryAuth.bytesFromHex("b7c83a792f38e1930abff7cdb97b9aec398fc1f9f13964cf0a22c4ee9c796eac" +
        "5d2711e13e3aa1c640ca063d821bfe6082cbb4a1bc66559564a8335e0d7988c2", 64);
    var watchPub = NearSentryAuth.bytesFromHex("b60870ca8a89b5ac4cfa27af25eaf75909c904a86f5f0882824c3cf0decc17e5" +
        "7e6d8a0c6b54f87724498b7aba3d223db86fb4338fbaf6761d7afed1a9fa6252", 64);
    var secret = NearSentryAuth.bytesFromHex("4ac0655cf35dbbccbd4aa7b86f0f87148dd07657a8332e2e695ab575b967322b", 32);
    var n1 = linkVectorBytes(0);
    var n2 = linkVectorBytes(16);

    Test.assertEqual(NearSentryPairingMath.commitment(phonePub, n1),
        "23ccf4570a8a0cfe0d01b8c51394752e725969fb8d673ea3cea0101cbe3c2038");
    Test.assertEqual(NearSentryPairingMath.code(phonePub, watchPub, n1, n2), "528354");
    var key = NearSentryPairingMath.linkKey(secret, phonePub, watchPub, n1, n2);
    Test.assertEqual(NearSentryAuth.hexOf(key), "44d0a1dbdf3123b967bab0e277680b8e98496612abeb5eaac1a26188a85e5834");
    Test.assertEqual(NearSentryAuth.mac(key, "W2P|pair-accept"), "f66e23c70585aa19badf6ce90fddb55a");
    Test.assertEqual(NearSentryAuth.mac(key, "P2W|pair-commit"), "97d1b802b0159be455a4e9a9b66c4a37");

    // The private key of the watch in the vectors. The phone accepts either byte order of the secret.
    var keys = new Toybox.Cryptography.KeyPair({
        :algorithm => Toybox.Cryptography.KEY_PAIR_ELLIPTIC_CURVE_SECP256R1,
        :privateKey => NearSentryAuth.bytesFromHex("0ea651bb8620e589e0c4af8d5a751f7ee4f470257a875fcff11dca118bc1765d", 32)
    });
    var agreed = NearSentryAuth.hexOf(NearSentryPairingMath.secret(keys.getPrivateKey(), phonePub));
    logger.debug("shared secret byte order: " + agreed);
    Test.assert(agreed.equals("4ac0655cf35dbbccbd4aa7b86f0f87148dd07657a8332e2e695ab575b967322b") ||
        agreed.equals("2b3267b975b55a692e2e33a85776d08d14870f6fb8a74abdccbb5df35c65c04a"));
    return true;
}

(:test)
function linkVerificationAndUnverifiedAlarm(logger) {
    NearSentryAuth.setKey("44d0a1dbdf3123b967bab0e277680b8e98496612abeb5eaac1a26188a85e5834");
    var signed = {
        "protocol" => 2, "command" => "ARMED", "graceMs" => 3000, "reason" => "test", "epoch" => 5, "seq" => 7,
        "autoClear" => false, "bidi" => false, "mac" => "b274f481baaf00ee63181f781d6b3126"
    };
    Test.assertEqual(NearSentryProtocol.receive("ARMED", signed)[0], "ok");
    Test.assertEqual(NearSentryProtocol.receive("ARMED", signed)[0], "stale");
    signed["seq"] = 8;
    Test.assertEqual(NearSentryProtocol.receive("ARMED", signed)[0], "auth_rejected");

    // An alarm is never silenced by authentication, but it brings no settings and moves no replay window.
    var alarm = { "protocol" => 2, "command" => "ALARM", "epoch" => 99, "seq" => 1, "autoClear" => true };
    var decision = NearSentryProtocol.receive("ALARM", alarm);
    Test.assertEqual(decision[0], "unverified");
    Test.assertEqual(decision[1]["autoClear"], null);
    Test.assertEqual(NearSentryProtocol.knownEpoch(), 5);

    var control = { "type" => "CONTROL", "protocol" => 2, "action" => "STOP", "armed" => true, "wepoch" => 3, "cseq" => 4 };
    Test.assertEqual(NearSentryAuth.sign(control)["mac"], "dc900ddbf9a517d51c1c3e38b1269866");

    NearSentryAuth.forget();
    Test.assertEqual(NearSentryAuth.isPaired(), false);
    Test.assertEqual(NearSentryAuth.sign({ "type" => "ACK" })["mac"], null);
    return true;
}

(:test)
function applyKeepsMuteAndSettings(logger) {
    NearSentryState.apply("ARMED", { "protocol" => 2, "command" => "ARMED", "tone" => false, "bidi" => false });
    Test.assertEqual(NearSentryState.mayPlayTone(), false);
    Test.assertEqual(NearSentryState.mayVibrate(), true);
    // An alarm that the watch raised itself changes no phone setting.
    NearSentryState.apply("ALARM", { "command" => "ALARM", "reason" => "background_phone_disconnected" });
    Test.assertEqual(NearSentryState.isBidirectional(), false);
    Test.assertEqual(NearSentryState.isAlarmPending(), true);
    NearSentryState.setAlarmMuted(true);
    NearSentryState.apply("ALARM", { "protocol" => 2, "command" => "ALARM" });
    Test.assertEqual(NearSentryState.isAlarmMuted(), true);
    NearSentryState.apply("DISARMED", { "protocol" => 2, "command" => "DISARMED" });
    Test.assertEqual(NearSentryState.isAlarmPending(), false);
    Test.assertEqual(NearSentryState.isArmed(), false);
    return true;
}
