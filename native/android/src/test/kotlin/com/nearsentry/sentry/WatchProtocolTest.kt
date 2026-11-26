package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vectors mirrored in docs/02-specifications/WATCH_PROTOCOL.md and watch/garmin tests. */
class WatchProtocolTest {
    @Test
    fun outboundCarriesOrderingFields() {
        val payload = WatchProtocol.outbound("ALARM", 3_000, "grace_expired", epoch = 7, seq = 12)
        assertEquals(2, payload["protocol"])
        assertEquals("ALARM", payload["command"])
        assertEquals(3_000, payload["graceMs"])
        assertEquals(7, payload["epoch"])
        assertEquals(12, payload["seq"])
    }

    @Test
    fun newerMeansHigherEpochOrSameEpochHigherSeq() {
        assertTrue(WatchProtocol.isNewer(1, 2, 1, 1))
        assertTrue(WatchProtocol.isNewer(2, 1, 1, 99))
        assertFalse(WatchProtocol.isNewer(1, 1, 1, 1))
        assertFalse(WatchProtocol.isNewer(1, 5, 1, 9))
        assertFalse(WatchProtocol.isNewer(1, 99, 2, 1))
    }

    @Test
    fun ackParsingToleratesLegacyAndMalformedPayloads() {
        val legacy = WatchProtocol.parseAck(mapOf("command" to "ARMED", "status" to "ok", "armed" to true))
        assertNull(legacy.seq)
        assertEquals(true, legacy.armed)

        val full = WatchProtocol.parseAck(
            mapOf("command" to "ALARM", "status" to "ok", "armed" to "false", "epoch" to 3, "seq" to 4L),
        )
        assertEquals(3, full.epoch)
        assertEquals(4, full.seq)
        assertEquals(false, full.armed)

        val junk = WatchProtocol.parseAck(mapOf("armed" to "maybe"))
        assertEquals("unknown", junk.command)
        assertNull(junk.armed)
    }

    @Test
    fun controlDeduplicatorRejectsReplaysAndStaleMessages() {
        val dedupe = WatchProtocol.ControlDeduplicator()
        fun msg(e: Int, c: Int) = mapOf<String, Any?>("wepoch" to e, "cseq" to c)
        assertTrue(dedupe.accept(msg(5, 1)))
        assertFalse(dedupe.accept(msg(5, 1)))
        assertFalse(dedupe.accept(msg(4, 9)))
        assertTrue(dedupe.accept(msg(5, 2)))
        assertTrue(dedupe.accept(msg(6, 1)))
    }

    @Test
    fun legacyControlWithoutOrderingIsAccepted() {
        val dedupe = WatchProtocol.ControlDeduplicator()
        assertTrue(dedupe.accept(mapOf("action" to "START")))
        assertTrue(dedupe.accept(mapOf("action" to "START")))
    }
}
