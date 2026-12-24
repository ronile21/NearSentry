package com.nearsentry.sentry

/**
 * Phone <-> watch message contract (protocol 2). Pure and shared by tests; the
 * Monkey C side implements the same rules (`NearSentryProtocol.mc`) and is checked
 * against the same vectors in `docs/02-specifications/WATCH_PROTOCOL.md`.
 *
 * Ordering model: every phone message carries `epoch` (a persisted counter that
 * increases every time the phone runtime is created) and `seq` (counter inside the
 * epoch). The watch applies a message only if `(epoch, seq)` is strictly greater
 * than the last one it applied, so a delayed or duplicated `ARMED` can never
 * silence a newer `ALARM`.
 */
object WatchProtocol {
    const val VERSION = 2

    const val MAX_REASON = 60

    val RELIABLE_COMMANDS = setOf("ARMED", "DISARMED", "ALARM", "ALARM_STOP", "FLIGHT")

    fun outbound(
        command: String,
        graceMs: Int,
        reason: String,
        epoch: Int,
        seq: Int,
        autoClear: Boolean = false,
        flightMs: Long = 0L,
        warnMs: Long = 0L,
        bidirectional: Boolean = true,
        watchAlert: Boolean = true,
        watchSound: Boolean = true,
    ): Map<String, Any> {
        val payload = mutableMapOf<String, Any>(
            "protocol" to VERSION,
            "command" to command,
            "graceMs" to graceMs,
            // Printable ASCII without the MAC separator, so both sides sign and display the same bytes.
            "reason" to SecurityJournal.sanitize(reason, MAX_REASON),
            "epoch" to epoch,
            "seq" to seq,
            // D-2: whether a returning phone clears a real watch alarm. Absent = require phone authentication.
            "autoClear" to autoClear,
        )
        // Durations travel as Int: Connect IQ turns a Java Long into Lang.Long, which is NOT a Lang.Number.
        // FLIGHT carries its bounded duration so the watch can never stay silent indefinitely.
        if (flightMs > 0L) payload["flightMs"] = flightMs.toInt()
        // 0.1.0.11 / 0.1.0.33 / 0.1.0.34: how long the watch shows an advisory notice before it expires by itself.
        if (warnMs > 0L) payload["warnMs"] = warnMs.toInt()
        // 0.1.0.32: sent only when the owner (authenticated) switched watch-side phone-loss alarms off.
        if (!bidirectional) payload["bidi"] = false
        // 0.1.0.13: the watch still shows the alarm; only its own vibration/tone (or tone alone) is switched off.
        if (!watchAlert) payload["alert"] = false
        if (!watchSound) payload["tone"] = false
        return payload
    }

    /** Strictly-newer test used identically by the watch. */
    fun isNewer(epoch: Int, seq: Int, lastEpoch: Int, lastSeq: Int): Boolean =
        epoch > lastEpoch || (epoch == lastEpoch && seq > lastSeq)

    data class Ack(
        val command: String,
        val status: String,
        val armed: Boolean?,
        val epoch: Int?,
        val seq: Int?,
    )

    fun parseAck(payload: Map<String, Any?>): Ack = Ack(
        command = payload["command"]?.toString() ?: "unknown",
        status = payload["status"]?.toString() ?: "unknown",
        armed = when (val value = payload["armed"]) {
            is Boolean -> value
            null -> null
            else -> value.toString().toBooleanStrictOrNull()
        },
        epoch = (payload["epoch"] as? Number)?.toInt(),
        seq = (payload["seq"] as? Number)?.toInt(),
    )

    /** Watch-originated control messages: `wepoch`/`cseq` give the phone idempotency. */
    class ControlDeduplicator {
        private var lastEpoch = Int.MIN_VALUE
        private var lastSeq = Int.MIN_VALUE

        /** Returns true when the control message must be applied. */
        fun accept(payload: Map<String, Any?>): Boolean {
            val epoch = (payload["wepoch"] as? Number)?.toInt()
            val seq = (payload["cseq"] as? Number)?.toInt()
            if (epoch == null || seq == null) return true // legacy watch: no ordering info
            if (!isNewer(epoch, seq, lastEpoch, lastSeq)) return false
            lastEpoch = epoch
            lastSeq = seq
            return true
        }
    }
}
