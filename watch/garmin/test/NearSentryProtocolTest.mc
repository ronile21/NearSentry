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
