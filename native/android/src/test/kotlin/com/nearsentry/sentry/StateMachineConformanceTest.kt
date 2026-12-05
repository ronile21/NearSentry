package com.nearsentry.sentry

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Conformance against docs/02-specifications/state_machine_vectors.json, the same
 * table the Dart reference engine is verified against.
 */
class StateMachineConformanceTest {
    private val doc = JSONObject(
        File("../../docs/02-specifications/state_machine_vectors.json").readText(),
    )

    private fun type(name: String) = when (name) {
        "arm" -> NativeEventType.ARM
        "disarm" -> NativeEventType.DISARM
        "anchor_present" -> NativeEventType.ANCHOR_PRESENT
        "anchor_absent" -> NativeEventType.ANCHOR_ABSENT
        "grace_expired_early", "grace_expired_due" -> NativeEventType.GRACE_EXPIRED
        "degraded" -> NativeEventType.DEGRADED
        "runtime_recovered" -> NativeEventType.RUNTIME_RECOVERED
        "authenticated_dismissal" -> NativeEventType.AUTHENTICATED_DISMISSAL
        "service_restarted" -> NativeEventType.SERVICE_RESTARTED
        "radio_off" -> NativeEventType.RADIO_OFF
        "radio_on" -> NativeEventType.RADIO_ON
        "challenge_confirmed" -> NativeEventType.CHALLENGE_CONFIRMED
        "challenge_expired" -> NativeEventType.CHALLENGE_EXPIRED
        "declare_flight" -> NativeEventType.DECLARE_FLIGHT
        "revalidation_expired" -> NativeEventType.REVALIDATION_EXPIRED
        "flight_expired" -> NativeEventType.FLIGHT_EXPIRED
        else -> error("unknown event $name")
    }

    private fun setupTime(name: String) = when (name) {
        "arm" -> 0L
        "anchor_present" -> 1L
        "anchor_absent", "degraded", "radio_off", "declare_flight" -> 100L
        "runtime_recovered" -> 200L
        "grace_expired_due" -> 3_100L
        else -> error("unknown setup event $name")
    }

    private fun testTime(name: String) = when (name) {
        "grace_expired_early" -> 3_099L
        "grace_expired_due" -> 3_100L
        else -> 5_000L
    }

    @Test
    fun everyVectorHolds() {
        val vectors = doc.getJSONArray("vectors")
        assertEquals(9 * 17 + 2, vectors.length())
        val failures = mutableListOf<String>()
        for (index in 0 until vectors.length()) {
            val vector = vectors.getJSONObject(index)
            val engine = NativeProtectionEngine(
                doc.getLong("gracePeriodMs"),
                autoClearAlarm = vector.optString("policy") == "auto_clear",
            )
            val setup = vector.getJSONArray("setup")
            for (step in 0 until setup.length()) {
                val name = setup.getString(step)
                engine.apply(NativeEngineEvent(type(name), setupTime(name), "vector"))
            }
            val from = vector.getString("from")
            if (engine.state.name.lowercase() != from) {
                failures += "setup for $from reached ${engine.state}"
                continue
            }
            val name = vector.getString("event")
            val result = engine.apply(NativeEngineEvent(type(name), testTime(name), "vector"))
            val label = "$from${vector.optString("variant").let { if (it.isEmpty()) "" else "($it)" }}" +
                "${vector.optString("policy").let { if (it.isEmpty()) "" else "[$it]" }} + $name"
            if (engine.state.name.lowercase() != vector.getString("to")) {
                failures += "$label -> ${engine.state} expected ${vector.getString("to")}"
            }
            if (result.accepted != vector.getBoolean("accepted")) {
                failures += "$label accepted=${result.accepted} expected ${vector.getBoolean("accepted")}"
            }
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }
}
