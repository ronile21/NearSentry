package com.nearsentry.sentry

import android.annotation.SuppressLint
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SentrySettings(
    val onboardingComplete: Boolean,
    val graceSeconds: Int,
    val soundEnabled: Boolean,
    val vibrationEnabled: Boolean,
    val telemetryRetention: Int,
    val simulationMode: Boolean,
    /** D-2 (ADR-0016): see [AlarmClearPolicy]. */
    val alarmClearPolicy: String = AlarmClearPolicy.REQUIRE_AUTH,
    /** 0.1.0.8: sensitivity preset. */
    val sensitivity: Sensitivity = Sensitivity.NORMAL,
    /** 0.1.0.3: opt-in bounded extension for suspected transient losses. */
    val falseAlarmReduction: Boolean = false,
    val extensionMaxMs: Int = GracePolicy.DEFAULT_EXTENSION_MS.toInt(),
    /** 0.1.0.5: opt-in bounded learning of benign loss durations. */
    val adaptiveSensitivity: Boolean = false,
    /** 0.1.0.8: alarm stream volume (never below [ConfigLimits.VOLUME_MIN]). */
    val alarmVolumePercent: Int = 100,
    /** Increases on every accepted settings write (0.1.0.8). */
    val configRevision: Long = 0,
)

object AlarmClearPolicy {
    /** An alarm persists until authenticated dismissal, even if the trusted device returns. */
    const val REQUIRE_AUTH = "require_auth"

    /** The returning trusted device clears a real alarm (0.0.0.1 behaviour). */
    const val AUTO_CLEAR = "auto_clear"

    fun normalize(value: String?): String =
        if (value == AUTO_CLEAR) AUTO_CLEAR else REQUIRE_AUTH
}

data class TelemetryRecord(
    val eventId: String = UUID.randomUUID().toString(),
    val wallTimestamp: String,
    val monotonicMs: Long,
    val previousState: String,
    val nextState: String,
    val trigger: String,
    val source: String,
    val detail: String,
    val anchorId: String?,
    val rssi: Int?,
    val confidence: String?,
    val runtimeGeneration: Int,
    val appVersion: String,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "eventId" to eventId,
        "wallTimestamp" to wallTimestamp,
        "monotonicMs" to monotonicMs,
        "previousState" to previousState,
        "nextState" to nextState,
        "trigger" to trigger,
        "source" to source,
        "detail" to detail,
        "anchorId" to anchorId,
        "rssi" to rssi,
        "confidence" to confidence,
        "runtimeGeneration" to runtimeGeneration,
        "appVersion" to appVersion,
    )
}

/**
 * Durable store. Armed intent, anchor identity, settings and the runtime generation use
 * `commit()` (synchronous) on purpose: if the process dies right after the user arms, the
 * intent must already be on disk. Telemetry uses `apply()`.
 */
@SuppressLint("ApplySharedPref")
class SentryRepository(context: Context) : SentryStore {
    private val preferences =
        context.applicationContext.getSharedPreferences("nearsentry", Context.MODE_PRIVATE)

    override fun settings(): SentrySettings = SentrySettings(
        onboardingComplete = preferences.getBoolean("onboardingComplete", false),
        graceSeconds = preferences.getInt("graceSeconds", 3).coerceIn(1, 15),
        soundEnabled = preferences.getBoolean("soundEnabled", true),
        vibrationEnabled = preferences.getBoolean("vibrationEnabled", true),
        telemetryRetention =
            preferences.getInt("telemetryRetention", 250).coerceIn(50, 1000),
        simulationMode = preferences.getBoolean("simulationMode", false),
        alarmClearPolicy = AlarmClearPolicy.normalize(
            preferences.getString("alarmClearPolicy", null),
        ),
        sensitivity = Sensitivity.parse(preferences.getString("sensitivity", null)),
        falseAlarmReduction = preferences.getBoolean("falseAlarmReduction", false),
        extensionMaxMs = preferences.getInt("extensionMaxMs", GracePolicy.DEFAULT_EXTENSION_MS.toInt())
            .coerceIn(0, ConfigLimits.EXTENSION_MAX_MS),
        adaptiveSensitivity = preferences.getBoolean("adaptiveSensitivity", false),
        alarmVolumePercent = preferences.getInt("alarmVolumePercent", 100)
            .coerceIn(ConfigLimits.VOLUME_MIN, ConfigLimits.VOLUME_MAX),
        configRevision = preferences.getLong("configRevision", 0),
    )

    override fun saveSettings(settings: SentrySettings) {
        preferences.edit()
            .putBoolean("onboardingComplete", settings.onboardingComplete)
            .putInt("graceSeconds", settings.graceSeconds.coerceIn(1, 15))
            .putBoolean("soundEnabled", settings.soundEnabled)
            .putBoolean("vibrationEnabled", settings.vibrationEnabled)
            .putInt("telemetryRetention", settings.telemetryRetention.coerceIn(50, 1000))
            .putBoolean("simulationMode", settings.simulationMode)
            .putString("alarmClearPolicy", AlarmClearPolicy.normalize(settings.alarmClearPolicy))
            .putString("sensitivity", settings.sensitivity.name.lowercase())
            .putBoolean("falseAlarmReduction", settings.falseAlarmReduction)
            .putInt("extensionMaxMs", settings.extensionMaxMs.coerceIn(0, ConfigLimits.EXTENSION_MAX_MS))
            .putBoolean("adaptiveSensitivity", settings.adaptiveSensitivity)
            .putInt(
                "alarmVolumePercent",
                settings.alarmVolumePercent.coerceIn(ConfigLimits.VOLUME_MIN, ConfigLimits.VOLUME_MAX),
            )
            .putLong("configRevision", settings.configRevision)
            .putInt("schemaVersion", 2)
            .commit()
        trimTelemetry(settings.telemetryRetention)
    }

    override fun saveAnchor(id: String, name: String) {
        preferences.edit()
            .putString("anchorId", id)
            .putString("anchorName", name)
            .commit()
    }

    override fun anchorId(): String? = preferences.getString("anchorId", null)
    override fun anchorName(): String? = preferences.getString("anchorName", null)

    override fun setArmedIntended(value: Boolean) {
        preferences.edit().putBoolean("armedIntended", value).commit()
    }

    override fun armedIntended(): Boolean = preferences.getBoolean("armedIntended", false)

    override fun flightStartedEpochSeconds(): Long = preferences.getLong("flightStartedEpochSeconds", 0L)

    override fun setFlightStartedEpochSeconds(value: Long) {
        preferences.edit().putLong("flightStartedEpochSeconds", value).commit()
    }

    override fun flightRadioSeenOff(): Boolean = preferences.getBoolean("flightRadioSeenOff", false)

    override fun setFlightRadioSeenOff(value: Boolean) {
        preferences.edit().putBoolean("flightRadioSeenOff", value).commit()
    }

    override fun nextRuntimeGeneration(): Int {
        val next = preferences.getInt("runtimeGeneration", 0) + 1
        preferences.edit().putInt("runtimeGeneration", next).commit()
        return next
    }

    override fun nextWatchEpoch(floor: Int): Int {
        val next = maxOf(preferences.getInt("watchEpoch", 0) + 1, floor)
        preferences.edit().putInt("watchEpoch", next).commit()
        return next
    }

    override fun runtimeGeneration(): Int = preferences.getInt("runtimeGeneration", 0)

    override fun blob(key: String): String? = preferences.getString("blob.$key", null)

    override fun saveBlob(key: String, value: String) {
        preferences.edit().putString("blob.$key", value).commit()
    }

    override fun appendTelemetry(record: TelemetryRecord) {
        val array = readTelemetryArray()
        array.put(JSONObject(record.toMap()))
        val max = settings().telemetryRetention
        val trimmed = JSONArray()
        val start = (array.length() - max).coerceAtLeast(0)
        for (index in start until array.length()) {
            trimmed.put(array.get(index))
        }
        preferences.edit().putString("telemetry", trimmed.toString()).apply()
    }

    override fun telemetry(): List<Map<String, Any?>> {
        val array = readTelemetryArray()
        val result = ArrayList<Map<String, Any?>>(array.length())
        for (index in array.length() - 1 downTo 0) {
            val item = array.optJSONObject(index) ?: continue
            result += item.keys().asSequence().associateWith { key ->
                if (item.isNull(key)) null else item.opt(key)
            }
        }
        return result
    }

    private fun trimTelemetry(max: Int) {
        val array = readTelemetryArray()
        if (array.length() <= max) return
        val trimmed = JSONArray()
        for (index in array.length() - max until array.length()) {
            trimmed.put(array.get(index))
        }
        preferences.edit().putString("telemetry", trimmed.toString()).apply()
    }

    private fun readTelemetryArray(): JSONArray {
        val raw = preferences.getString("telemetry", null) ?: return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            preferences.edit().remove("telemetry").apply()
            JSONArray()
        }
    }
}
