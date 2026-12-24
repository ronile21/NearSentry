package com.nearsentry.sentry

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 0.1.0.12 - one identity per separation incident, an immutable original grace deadline and a monotonic,
 * forward-only stage. Persisted so a process restart can close (never silently continue) an unfinished incident.
 */
data class Incident(
    val id: String,
    val trigger: String,
    val startedEpochSeconds: Long,
    val graceMs: Long,
    val policyRevision: Long,
    val stage: AlarmStage,
    val outcome: String? = null,
    val endedEpochSeconds: Long = 0,
    /** Last known phone location at the moment of loss (0.1.0.35), only when the owner enabled recording. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyM: Float? = null,
    /** When Android obtained that fix and from which provider: a last-known position is never a live one. */
    val fixEpochSeconds: Long? = null,
    val fixProvider: String? = null,
    /** 0.1.0.44: the owner's own verdict ([LABELS]); null = never judged, which is NOT counted as a false alarm. */
    val label: String? = null,
    /** 0.1.0.44: monotonic duration from loss to the end of the incident; null when the process restarted meanwhile. */
    val durationMs: Long? = null,
) {
    val open: Boolean get() = outcome == null

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("trigger", trigger).put("started", startedEpochSeconds)
        .put("graceMs", graceMs).put("rev", policyRevision).put("stage", stage.name)
        .put("outcome", outcome ?: JSONObject.NULL).put("ended", endedEpochSeconds)
        .put("lat", latitude ?: JSONObject.NULL).put("lon", longitude ?: JSONObject.NULL)
        .put("acc", accuracyM?.toDouble() ?: JSONObject.NULL)
        .put("fixAt", fixEpochSeconds ?: JSONObject.NULL).put("fixBy", fixProvider ?: JSONObject.NULL)
        .put("label", label ?: JSONObject.NULL).put("dur", durationMs ?: JSONObject.NULL)

    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id, "trigger" to trigger, "startedEpochSeconds" to startedEpochSeconds, "graceMs" to graceMs,
        "stage" to stage.name.lowercase(), "outcome" to outcome, "endedEpochSeconds" to endedEpochSeconds,
        "latitude" to latitude, "longitude" to longitude, "accuracyM" to accuracyM,
        "fixAgeSeconds" to fixEpochSeconds?.let { (startedEpochSeconds - it).coerceAtLeast(0) },
        "fixProvider" to fixProvider, "label" to label, "durationMs" to durationMs,
    )

    companion object {
        val LABELS = setOf("false_alarm", "real")

        fun fromJson(json: JSONObject) = Incident(
            id = json.getString("id"), trigger = json.optString("trigger"),
            startedEpochSeconds = json.optLong("started"), graceMs = json.optLong("graceMs"),
            policyRevision = json.optLong("rev"),
            stage = runCatching { AlarmStage.valueOf(json.optString("stage", "NONE")) }.getOrDefault(AlarmStage.NONE),
            outcome = if (json.isNull("outcome")) null else json.optString("outcome"),
            endedEpochSeconds = json.optLong("ended"),
            latitude = if (json.isNull("lat")) null else json.optDouble("lat"),
            longitude = if (json.isNull("lon")) null else json.optDouble("lon"),
            accuracyM = if (json.isNull("acc")) null else json.optDouble("acc").toFloat(),
            fixEpochSeconds = if (json.isNull("fixAt")) null else json.optLong("fixAt"),
            fixProvider = if (json.isNull("fixBy")) null else json.optString("fixBy"),
            label = if (json.isNull("label")) null else json.optString("label").takeIf { it in LABELS },
            durationMs = if (json.isNull("dur")) null else json.optLong("dur"),
        )
    }
}

/** Bounded, durable list of incidents (also the source of the local incident map, 0.1.0.36). */
class IncidentLog(private val store: SentryStore, private val maxEntries: Int = MAX_ENTRIES) {
    private var items: MutableList<Incident> = load()

    private fun load(): MutableList<Incident> = try {
        val array = JSONArray(store.blob(KEY) ?: "[]")
        (0 until array.length()).mapNotNull { runCatching { Incident.fromJson(array.getJSONObject(it)) }.getOrNull() }
            .toMutableList()
    } catch (_: Exception) {
        mutableListOf()
    }

    private fun persist() {
        while (items.size > maxEntries) items.removeAt(0)
        store.saveBlob(KEY, JSONArray(items.map { it.toJson() }).toString())
    }

    fun all(): List<Incident> = items.toList()

    fun current(): Incident? = items.lastOrNull()?.takeIf { it.open }

    /** Starts an incident unless one is already open (duplicate loss callbacks reuse the same identity). */
    fun begin(
        trigger: String,
        nowEpochSeconds: Long,
        graceMs: Long,
        policyRevision: Long,
        fix: LocationFix? = null,
    ): Incident {
        current()?.let { return it }
        val incident = Incident(
            id = UUID.randomUUID().toString(), trigger = trigger.take(60), startedEpochSeconds = nowEpochSeconds,
            graceMs = graceMs, policyRevision = policyRevision, stage = AlarmStage.WARNING,
            latitude = fix?.latitude, longitude = fix?.longitude, accuracyM = fix?.accuracyM,
            fixEpochSeconds = fix?.let { it.timeEpochMs / 1000 }, fixProvider = fix?.provider?.take(20),
        )
        items.add(incident)
        persist()
        return incident
    }

    /** Returns false (and changes nothing) for a backwards or repeated stage. */
    fun advance(next: AlarmStage): Boolean {
        val incident = current() ?: return false
        if (!incident.stage.canAdvanceTo(next)) return false
        items[items.lastIndex] = incident.copy(stage = next)
        persist()
        return true
    }

    fun close(outcome: String, nowEpochSeconds: Long, durationMs: Long? = null) {
        val incident = current() ?: return
        items[items.lastIndex] = incident.copy(
            outcome = outcome.take(60), endedEpochSeconds = nowEpochSeconds, durationMs = durationMs,
        )
        persist()
    }

    /** Owner feedback on a CLOSED incident; null removes it. False when the incident is unknown or still open. */
    fun label(id: String, label: String?): Boolean {
        require(label == null || label in Incident.LABELS) { "unknown incident label" }
        val index = items.indexOfFirst { it.id == id && !it.open }
        if (index < 0) return false
        items[index] = items[index].copy(label = label)
        persist()
        return true
    }

    /** Removes one closed incident with its location. A running incident cannot be deleted. */
    fun delete(id: String): Boolean {
        val removed = items.removeAll { it.id == id && !it.open }
        if (removed) persist()
        return removed
    }

    fun clear() {
        items = mutableListOf()
        persist()
    }

    companion object {
        const val KEY = "incidents"
        const val MAX_ENTRIES = 50
    }
}

object AlarmLifecycle {
    const val MIN_GRACE_FOR_ELEVATION_MS = 4_000L

    /** The elevated alert fires at half of the ORIGINAL grace; it never moves the alarm deadline. */
    fun elevateAtMs(graceStartMs: Long, graceDeadlineMs: Long): Long? {
        val span = graceDeadlineMs - graceStartMs
        if (span < MIN_GRACE_FOR_ELEVATION_MS) return null
        return graceStartMs + span / 2
    }

    fun stageAt(state: NativeProtectionState, nowMs: Long, graceStartMs: Long, graceDeadlineMs: Long): AlarmStage = when (state) {
        NativeProtectionState.ALARM -> AlarmStage.FULL
        NativeProtectionState.GRACE -> {
            val elevate = elevateAtMs(graceStartMs, graceDeadlineMs)
            if (elevate != null && nowMs >= elevate) AlarmStage.ELEVATED else AlarmStage.WARNING
        }
        else -> AlarmStage.NONE
    }
}
