package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom

/** Values computed by an independent Python implementation; the Monkey C tests use the same ones (WATCH_PROTOCOL.md). */
class LinkCryptoVectorTest {
    private fun hex(value: String) = LinkCrypto.unhex(value, value.length / 2)!!
    private val phonePub = hex(
        "b7c83a792f38e1930abff7cdb97b9aec398fc1f9f13964cf0a22c4ee9c796eac" +
            "5d2711e13e3aa1c640ca063d821bfe6082cbb4a1bc66559564a8335e0d7988c2",
    )
    private val watchPub = hex(
        "b60870ca8a89b5ac4cfa27af25eaf75909c904a86f5f0882824c3cf0decc17e5" +
            "7e6d8a0c6b54f87724498b7aba3d223db86fb4338fbaf6761d7afed1a9fa6252",
    )
    private val secret = hex("4ac0655cf35dbbccbd4aa7b86f0f87148dd07657a8332e2e695ab575b967322b")
    private val n1 = ByteArray(16) { it.toByte() }
    private val n2 = ByteArray(16) { (it + 16).toByte() }
    private val key = hex("44d0a1dbdf3123b967bab0e277680b8e98496612abeb5eaac1a26188a85e5834")

    @Test
    fun pairingDerivationsMatchTheIndependentVectors() {
        assertEquals("23ccf4570a8a0cfe0d01b8c51394752e725969fb8d673ea3cea0101cbe3c2038", LinkCrypto.commitment(phonePub, n1))
        assertEquals("528354", LinkCrypto.code(phonePub, watchPub, n1, n2))
        assertEquals(LinkCrypto.hex(key), LinkCrypto.hex(LinkCrypto.linkKey(secret, phonePub, watchPub, n1, n2)))
        assertEquals("f66e23c70585aa19badf6ce90fddb55a", LinkCrypto.proof(key, LinkCrypto.WATCH_TO_PHONE, "accept"))
        assertEquals("97d1b802b0159be455a4e9a9b66c4a37", LinkCrypto.proof(key, LinkCrypto.PHONE_TO_WATCH, "commit"))
    }

    @Test
    fun messageMacsMatchTheIndependentVectors() {
        val phone = mapOf(
            "seq" to 7, "epoch" to 5, "command" to "ARMED", "protocol" to 2, "graceMs" to 3000, "reason" to "test",
            "autoClear" to false, "bidi" to false,
        )
        assertEquals(
            "b274f481baaf00ee63181f781d6b3126",
            LinkCrypto.mac(key, LinkCrypto.canonical(LinkCrypto.PHONE_TO_WATCH, LinkCrypto.PHONE_FIELDS, phone)),
        )
        val watch = mapOf(
            "type" to "CONTROL", "protocol" to 2, "action" to "STOP", "armed" to true, "wepoch" to 3, "cseq" to 4L,
            "transportStatus" to "success",
        )
        assertEquals(
            "a field added by the transport layer is not covered, and Integer/Long print the same",
            "dc900ddbf9a517d51c1c3e38b1269866",
            LinkCrypto.mac(key, LinkCrypto.canonical(LinkCrypto.WATCH_TO_PHONE, LinkCrypto.WATCH_FIELDS, watch)),
        )
    }

    @Test
    fun everyPhoneFieldThatIsSentIsCoveredByTheMac() {
        val everything = WatchProtocol.outbound(
            "FLIGHT", 3000, "r", 1, 2, true, flightMs = 9, warnMs = 9, bidirectional = false, watchAlert = false, watchSound = false,
        )
        assertEquals(emptySet<String>(), everything.keys - LinkCrypto.PHONE_FIELDS.toSet())
    }

    @Test
    fun keyAgreementWorksInGarminByteOrderAndRejectsPointsOffTheCurve() {
        val a = PairingKeys(SecureRandom())
        val b = PairingKeys(SecureRandom())
        assertEquals(LinkCrypto.hex(a.secretWith(b.publicBytes)!!), LinkCrypto.hex(b.secretWith(a.publicBytes)!!))
        assertNotNull("the published vector key is a valid point", a.secretWith(watchPub))
        assertNull(a.secretWith(ByteArray(64)))
        assertNull(a.secretWith(watchPub.copyOf().also { it[0] = (it[0] + 1).toByte() }))
        assertNull(a.secretWith(ByteArray(63)))
    }
}

/** Plays the watch side of the pairing and of the signed protocol. */
private class PairedWatch(private val rig: Rig, private val reverseSecret: Boolean = false) {
    val own = PairingKeys(SecureRandom())
    private val nonce = ByteArray(16) { 7 }
    var phonePub = ByteArray(0)
    var key: ByteArray? = null
    var code = ""
    var cseq = 0

    fun last(command: String) = rig.watch.sent.last { it["command"] == command }
    fun hears(vararg fields: Pair<String, Any?>) {
        rig.watch.inbound!!.invoke(mapOf(*fields))
        rig.time.runPending()
    }

    fun reply() {
        phonePub = LinkCrypto.unhex(last("PAIR_BEGIN")["pub"].toString(), 64)!!
        hears("type" to "PAIR", "step" to "REPLY", "pub" to LinkCrypto.hex(own.publicBytes), "nonce" to LinkCrypto.hex(nonce))
        val phoneNonce = LinkCrypto.unhex(last("PAIR_NONCE")["nonce"].toString(), 16)!!
        assertEquals(last("PAIR_BEGIN")["commit"], LinkCrypto.commitment(phonePub, phoneNonce))
        var secret = own.secretWith(phonePub)!!
        if (reverseSecret) secret = secret.reversedArray()
        key = LinkCrypto.linkKey(secret, phonePub, own.publicBytes, phoneNonce, nonce)
        code = LinkCrypto.code(phonePub, own.publicBytes, phoneNonce, nonce)
    }

    fun accept(proof: String = LinkCrypto.proof(key!!, LinkCrypto.WATCH_TO_PHONE, "accept")) =
        hears("type" to "PAIR", "step" to "ACCEPT", "proof" to proof)

    fun signed(fields: Map<String, Any?>): Map<String, Any?> = fields +
        ("mac" to LinkCrypto.mac(key!!, LinkCrypto.canonical(LinkCrypto.WATCH_TO_PHONE, LinkCrypto.WATCH_FIELDS, fields)))

    fun control(action: String, epoch: Int = 1, seq: Int = ++cseq) = signed(
        mapOf("type" to "CONTROL", "protocol" to 2, "action" to action, "armed" to true, "wepoch" to epoch, "cseq" to seq),
    )

    fun phoneMacIsValid(payload: Map<String, Any>) = payload["mac"] ==
        LinkCrypto.mac(key!!, LinkCrypto.canonical(LinkCrypto.PHONE_TO_WATCH, LinkCrypto.PHONE_FIELDS, payload))
}

class SecureLinkTest {
    private fun link(r: Rig) = r.coordinator.snapshot()["link"] as Map<*, *>
    private fun phase(r: Rig) = (link(r)["pairing"] as Map<*, *>)["phase"]
    private fun reason(r: Rig) = (link(r)["pairing"] as Map<*, *>)["reason"]
    private fun say(r: Rig, payload: Map<String, Any?>) {
        r.watch.inbound!!.invoke(payload)
        r.time.runPending()
    }

    private fun paired(r: Rig = Rig()): Pair<Rig, PairedWatch> {
        val w = PairedWatch(r)
        r.coordinator.beginPairing()
        w.reply()
        w.accept()
        assertTrue(r.coordinator.confirmPairing())
        assertEquals("done", phase(r))
        // From here on the healthy watch signs its ACKs.
        r.watch.autoAck = false
        return r to w
    }

    private fun PairedWatch.ackLast(r: Rig, status: String = "ok") = say(r, signed(r.watch.ack(r.watch.sent.last(), status)))

    @Test
    fun bothOwnersStepsAndBothProofsAreNeededForAKey() {
        val r = Rig()
        val w = PairedWatch(r)
        r.coordinator.beginPairing()
        assertFalse("nothing to confirm before the codes exist", r.coordinator.confirmPairing())
        w.reply()
        assertEquals("both screens show the same digits", w.code, (link(r)["pairing"] as Map<*, *>)["code"])
        assertTrue(r.coordinator.confirmPairing())
        assertEquals("the phone alone is not enough", false, link(r)["paired"])
        w.accept()
        assertEquals(true, link(r)["paired"])
        assertEquals(LinkCrypto.proof(w.key!!, LinkCrypto.PHONE_TO_WATCH, "commit"), w.last("PAIR_COMMIT")["proof"])
    }

    @Test
    fun watchAcceptanceAloneIsNotEnough() {
        val r = Rig()
        val w = PairedWatch(r)
        r.coordinator.beginPairing()
        w.reply()
        w.accept()
        assertEquals(false, link(r)["paired"])
        assertFalse(r.watch.commands().contains("PAIR_COMMIT"))
    }

    @Test
    fun bothByteOrdersOfTheSharedSecretAreUnderstood() {
        val r = Rig()
        val w = PairedWatch(r, reverseSecret = true)
        r.coordinator.beginPairing()
        w.reply()
        w.accept()
        r.coordinator.confirmPairing()
        assertEquals(true, link(r)["paired"])
        r.coordinator.pingWatch()
        assertTrue(w.phoneMacIsValid(r.watch.sent.last()))
    }

    @Test
    fun aWrongProofABadKeyARefusalAndATimeoutAllFailWithoutAKey() {
        fun run(expected: String, step: (Rig, PairedWatch) -> Unit) {
            val r = Rig()
            val w = PairedWatch(r)
            r.coordinator.beginPairing()
            step(r, w)
            assertEquals("failed", phase(r))
            assertEquals(expected, reason(r))
            assertFalse(r.coordinator.confirmPairing())
            assertEquals(false, link(r)["paired"])
        }
        run("bad_proof") { _, w -> w.reply(); w.accept("00".repeat(16)) }
        run("bad_reply") { _, w -> w.hears("type" to "PAIR", "step" to "REPLY", "pub" to "00".repeat(64), "nonce" to "00".repeat(16)) }
        run("watch_refused") { _, w -> w.hears("type" to "PAIR", "step" to "REFUSED", "reason" to "refused") }
        run("timeout") { r, _ -> r.time.advance(LinkPairing.TIMEOUT_MS) }
        run("cancelled") { r, _ -> r.coordinator.cancelPairing() }
        run("secure_storage") { r, w -> r.vault.refuseSeal = true; w.reply(); w.accept(); r.coordinator.confirmPairing() }
    }

    @Test
    fun pairingIsOnlyPossibleWhileProtectionIsOffAndArmingEndsIt() {
        val r = Rig()
        r.coordinator.beginPairing()
        r.armAndProtect()
        assertEquals("protection_started", reason(r))
        try { r.coordinator.beginPairing(); fail() } catch (_: IllegalStateException) {}
        try { r.coordinator.unpairWatch(); fail() } catch (_: IllegalStateException) {}
    }

    @Test
    fun unsolicitedPairingMessagesAreIgnored() {
        val r = Rig()
        say(r, mapOf("type" to "PAIR", "step" to "REPLY", "pub" to "00", "nonce" to "00"))
        assertEquals("idle", phase(r))
        assertTrue(r.watch.sent.none { it["command"].toString().startsWith("PAIR") })
    }

    @Test
    fun unpairedLinkLooksExactlyLikeBefore() {
        val r = Rig()
        r.armAndProtect()
        assertTrue(r.watch.sent.none { it.containsKey("mac") })
        say(r, mapOf("type" to "CONTROL", "action" to "STOP", "wepoch" to 1, "cseq" to 1))
        assertEquals(NativeProtectionState.DISARMED, r.state)
    }

    @Test
    fun pairedPhoneSignsEverythingAndAcceptsOnlySignedMessages() {
        val (r, w) = paired()
        r.armAndProtect()
        assertTrue(w.phoneMacIsValid(r.watch.sent.last()))
        assertEquals("ARMED", r.watch.sent.last()["command"])

        say(r, r.watch.ack(r.watch.sent.last()))
        assertEquals("an unsigned ACK confirms nothing", "pending", r.coordinator.snapshot()["watchSync"])
        w.ackLast(r)
        assertEquals("confirmed", r.coordinator.snapshot()["watchSync"])

        say(r, mapOf("type" to "CONTROL", "action" to "STOP", "wepoch" to 9, "cseq" to 9))
        assertEquals("missing", link(r)["lastVerdict"])
        say(r, w.control("STOP") + ("action" to "START"))
        assertEquals("bad", link(r)["lastVerdict"])
        assertEquals("forged STOP must not disarm", NativeProtectionState.PROTECTED, r.state)
        say(r, w.control("STOP"))
        assertEquals(NativeProtectionState.DISARMED, r.state)
    }

    @Test
    fun aPhoneMessageReflectedBackIsNotAWatchMessage() {
        val (r, _) = paired()
        r.coordinator.pingWatch()
        say(r, r.watch.sent.last() + mapOf("type" to "ACK"))
        assertEquals("bad", link(r)["lastVerdict"])
    }

    @Test
    fun anOldSignedStopStaysInvalidAfterTheProcessRestarts() {
        val (r, w) = paired()
        r.armAndProtect()
        val recorded = w.control("STOP", epoch = 3, seq = 1)
        say(r, recorded)
        assertEquals(NativeProtectionState.DISARMED, r.state)
        r.restartProcess()
        r.armAndProtect()
        say(r, recorded)
        assertEquals("replay after restart", NativeProtectionState.PROTECTED, r.state)
        say(r, w.control("STOP", epoch = 2, seq = 50))
        assertEquals("older watch epoch", NativeProtectionState.PROTECTED, r.state)
        say(r, w.control("STOP", epoch = 4, seq = 1))
        assertEquals(NativeProtectionState.DISARMED, r.state)
    }

    @Test
    fun aSignedStopStillCannotDismissAnAlarm() {
        val (r, w) = paired()
        r.armAndProtect()
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
        say(r, w.control("STOP"))
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun aLostKeyIsVisibleAndNeverStopsTheAlarm() {
        val (r, _) = paired()
        r.vault.lost = true
        r.restartProcess()
        assertEquals(true, link(r)["keyLost"])
        r.armAndProtect()
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
        assertTrue(r.alarm.active)
        assertTrue("sent unsigned: a paired watch still accepts an ALARM", r.watch.commands().contains("ALARM"))
        val findings = r.coordinator.diagnostics()["findings"] as List<*>
        assertTrue(findings.any { (it as Map<*, *>)["id"] == "link_key_lost" })
    }

    @Test
    fun aCommandTheWatchRefusedIsNotReportedAsConfirmed() {
        val (r, w) = paired()
        r.armAndProtect()
        w.ackLast(r, "auth_rejected")
        assertEquals("pending", r.coordinator.snapshot()["watchSync"])
        assertEquals("watch:auth_rejected", r.coordinator.snapshot()["watchAppStatus"])
        val findings = r.coordinator.diagnostics()["findings"] as List<*>
        assertTrue(findings.any { (it as Map<*, *>)["id"] == "link_rejected" })
    }

    @Test
    fun forgedMessagesCannotFloodTheJournal() {
        val (r, _) = paired()
        repeat(500) { say(r, mapOf("type" to "ACK", "command" to "ARMED", "seq" to it)) }
        assertEquals(1, r.coordinator.journal().count { it["detail"] == "rejected_missing" })
    }

    @Test
    fun unpairingTellsTheWatchWithAValidSignatureThenForgetsTheKey() {
        val (r, w) = paired()
        val api = ControlApi(r.coordinator)
        (api.handle("unpairWatch", emptyMap()) as ControlResult.NeedsAuth).also {
            assertEquals(AuthAction.UNPAIR_WATCH, it.authAction)
            it.action()
        }
        val message = w.last("UNPAIR")
        assertTrue(w.phoneMacIsValid(message))
        assertEquals(false, link(r)["paired"])
        assertFalse(r.store.blob(TransportAuth.KEY)!!.contains("sealed"))
    }

    @Test
    fun aDifferentWatchNeverInheritsTheKey() {
        val (r, _) = paired()
        val auth = TransportAuth(r.store, r.vault, { 1_000L })
        assertFalse(auth.belongsToOther("garmin-1"))
        assertTrue(auth.belongsToOther("garmin-2"))
    }

    @Test
    fun neitherTheKeyNorTheCodeReachesJournalTelemetryOrBackup() {
        val (r, w) = paired()
        val key = LinkCrypto.hex(w.key!!)
        val everything = r.coordinator.journal().toString() + r.store.records + r.coordinator.snapshot()
        assertFalse(everything.contains(key))
        assertFalse(r.coordinator.journal().toString().contains(w.code))
        assertFalse(TransportAuth.KEY in ConfigBackup.DOCUMENT_KEYS)
        assertNotEquals("the store holds the sealed form only", key, r.store.blob(TransportAuth.KEY))
        assertFalse(r.store.blob(TransportAuth.KEY)!!.contains(key))
    }
}
