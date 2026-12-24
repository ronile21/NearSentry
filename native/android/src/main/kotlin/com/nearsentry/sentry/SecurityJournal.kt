package com.nearsentry.sentry

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * 0.1.0.21 - protected security event journal.
 *
 * A bounded, append-only, hash-chained record of security-relevant events (state changes to GRACE/ALARM,
 * authentication outcomes, weakening changes, tamper findings). Each entry commits to its predecessor, so an
 * edit, deletion or reordering of a retained entry is DETECTED by [verify]. This is tamper-evidence against
 * casual or partial modification only: an attacker with full control of the app's private storage can rewrite
 * the whole chain (see ADR-0018, residual risk). Details are short reason codes; no secrets, no location,
 * no biometric data and no free-form user content are ever written.
 */
class SecurityJournal(private val store: SentryStore, private val maxEntries: Int = MAX_ENTRIES) {
    data class Entry(
        val seq: Long,
        val epochSeconds: Long,
        val type: String,
        val detail: String,
        val prev: String,
        val hash: String,
    ) {
        fun toJson(): JSONObject = JSONObject().put("s", seq).put("t", epochSeconds).put("y", type)
            .put("d", detail).put("p", prev).put("h", hash)

        fun toMap(): Map<String, Any?> =
            mapOf("seq" to seq, "epochSeconds" to epochSeconds, "type" to type, "detail" to detail)
    }

    data class Verification(val ok: Boolean, val checked: Int, val brokenAtSeq: Long?)

    private var entries: MutableList<Entry> = load()

    private fun load(): MutableList<Entry> = try {
        val array = JSONArray(store.blob(KEY) ?: "[]")
        (0 until array.length()).mapNotNull {
            runCatching {
                val j = array.getJSONObject(it)
                Entry(j.getLong("s"), j.getLong("t"), j.getString("y"), j.getString("d"), j.getString("p"), j.getString("h"))
            }.getOrNull()
        }.toMutableList()
    } catch (_: Exception) {
        mutableListOf()
    }

    fun append(type: String, detail: String, epochSeconds: Long) {
        val safeType = sanitize(type, 32)
        val safeDetail = sanitize(detail, 96)
        val prev = entries.lastOrNull()?.hash ?: GENESIS
        val seq = (entries.lastOrNull()?.seq ?: 0L) + 1
        entries.add(Entry(seq, epochSeconds, safeType, safeDetail, prev, hash(seq, epochSeconds, safeType, safeDetail, prev)))
        while (entries.size > maxEntries) entries.removeAt(0)
        store.saveBlob(KEY, JSONArray(entries.map { it.toJson() }).toString())
    }

    fun entries(): List<Entry> = entries.toList()

    /** Newest first, for display. */
    fun recent(limit: Int = 50): List<Map<String, Any?>> = entries.asReversed().take(limit).map { it.toMap() }

    /** 0.1.0.21: newest first; [type] is an exact match, [text] a case-insensitive search in type and detail. */
    fun query(type: String?, text: String?, sinceEpochSeconds: Long, limit: Int): List<Map<String, Any?>> =
        entries.asReversed().asSequence()
            .filter { type.isNullOrEmpty() || it.type == type }
            .filter { it.epochSeconds >= sinceEpochSeconds }
            .filter { text.isNullOrBlank() || "${it.type} ${it.detail}".contains(text.trim(), ignoreCase = true) }
            .take(limit.coerceIn(1, MAX_ENTRIES)).map { it.toMap() }.toList()

    fun types(): List<String> = entries.map { it.type }.distinct().sorted()

    /**
     * Owner-authorized export. Redacted: a detail keeps its reason code only, everything after the first ':' or ';'
     * and every run of four or more digits is removed. The result says whether the source chain was intact.
     */
    fun exportRedacted(appVersion: String): String {
        val check = verify()
        val rows = JSONArray(
            entries.map {
                JSONObject().put("seq", it.seq).put("time", it.epochSeconds).put("type", it.type)
                    .put("detail", it.detail.substringBefore(':').substringBefore(';').replace(Regex("[0-9]{4,}"), "#"))
            },
        )
        return JSONObject().put("schema", 1).put("app", appVersion).put("redacted", true)
            .put("chainIntact", check.ok).put("clock", "wall clock of the phone; it can be changed by its user")
            .put("entries", rows).toString()
    }

    fun verify(): Verification {
        var expectedPrev: String? = null
        for ((index, entry) in entries.withIndex()) {
            // The oldest retained entry anchors the chain; every later one must link to its predecessor.
            if (index > 0 && entry.prev != expectedPrev) return Verification(false, index, entry.seq)
            if (entry.hash != hash(entry.seq, entry.epochSeconds, entry.type, entry.detail, entry.prev)) {
                return Verification(false, index, entry.seq)
            }
            if (index > 0 && entry.seq != entries[index - 1].seq + 1) return Verification(false, index, entry.seq)
            expectedPrev = entry.hash
        }
        return Verification(true, entries.size, null)
    }

    fun clear() {
        entries = mutableListOf()
        store.saveBlob(KEY, "[]")
    }

    private fun hash(seq: Long, epochSeconds: Long, type: String, detail: String, prev: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$seq|$epochSeconds|$type|$detail|$prev".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val KEY = "journal"
        const val MAX_ENTRIES = 300
        const val GENESIS = "genesis"

        /** Journal text is limited to short printable reason codes: no newlines, no delimiters, bounded length. */
        fun sanitize(value: String, max: Int): String =
            value.filter { it.code in 0x20..0x7e && it != '|' }.take(max)
    }
}

/**
 * 0.1.0.16 - tamper detection. Observes only what Android exposes honestly; it never claims to PREVENT tampering
 * (AGENTS.md). Findings are advisory/visible: they are journaled and shown in diagnostics; HIGH findings raise a
 * visible health notice while armed. They never silently change protection state.
 */
data class TamperFinding(val id: String, val severity: String, val detail: String) {
    fun toMap(): Map<String, Any?> = mapOf("id" to id, "severity" to severity, "detail" to detail)
}

data class TamperInputs(
    val armedIntended: Boolean,
    val failingRequired: List<String>,
    val previouslyFailing: List<String>,
    /** Wall clock minus monotonic clock since the previous sample, ms; large values mean the clock was set. */
    val clockSkewMs: Long,
    val configRevision: Long,
    val lastAuthorizedConfigRevision: Long,
    val journalIntact: Boolean,
    /** True when the previous run ended without a clean stop while protection was intended. */
    val uncleanPreviousStop: Boolean,
)

object TamperObserver {
    const val CLOCK_SKEW_LIMIT_MS = 120_000L

    fun evaluate(input: TamperInputs): List<TamperFinding> {
        val findings = mutableListOf<TamperFinding>()
        if (input.armedIntended) {
            for (id in input.failingRequired) {
                val isNew = id !in input.previouslyFailing
                findings += TamperFinding(
                    "prerequisite_lost:$id", if (isNew) "high" else "medium",
                    if (isNew) "A required protection setting was switched off while armed" else "A required setting is still off",
                )
            }
        }
        if (kotlin.math.abs(input.clockSkewMs) > CLOCK_SKEW_LIMIT_MS) {
            findings += TamperFinding("clock_changed", "medium", "The device clock jumped; wall-clock rules and journal times are unreliable")
        }
        if (input.configRevision > input.lastAuthorizedConfigRevision) {
            findings += TamperFinding("config_changed_unrecorded", "high", "Configuration changed outside the authorized control path")
        }
        if (!input.journalIntact) {
            findings += TamperFinding("journal_broken", "high", "The security journal failed its integrity check")
        }
        if (input.uncleanPreviousStop && input.armedIntended) {
            findings += TamperFinding("unclean_stop", "medium", "The monitoring process stopped unexpectedly while protection was on")
        }
        return findings
    }
}
