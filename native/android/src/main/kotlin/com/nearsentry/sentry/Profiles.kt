package com.nearsentry.sentry

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 0.1.0.9 - protection profiles (and 0.1.0.15 maximum protection).
 *
 * A profile only carries grace/sensitivity parameters. It cannot change authentication, the alarm
 * clear policy or the armed state, so selecting one can never weaken dismissal or silently disarm.
 */
data class ProtectionProfile(
    val id: String,
    val name: String,
    val builtIn: Boolean,
    val graceSeconds: Int,
    val sensitivity: Sensitivity,
    val falseAlarmReduction: Boolean = false,
    val extensionMaxMs: Int = GracePolicy.DEFAULT_EXTENSION_MS.toInt(),
    /** Locked profiles (maximum protection) are left only by an authenticated owner action. */
    val locked: Boolean = false,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "name" to name,
        "builtIn" to builtIn,
        "graceSeconds" to graceSeconds,
        "sensitivity" to sensitivity.name.lowercase(),
        "falseAlarmReduction" to falseAlarmReduction,
        "extensionMaxMs" to extensionMaxMs,
        "locked" to locked,
    )

    fun toJson(): JSONObject = JSONObject(toMap())
}

object BuiltInProfiles {
    const val HOME_ID = "home"
    const val OFFICE_ID = "office"
    const val GYM_ID = "gym"
    const val STREET_ID = "street"
    const val TRAVEL_ID = "travel"

    /** 0.1.0.15: shortest permitted grace, highest sensitivity, no extension, no adaptation. */
    const val MAXIMUM_ID = "maximum"

    val all: List<ProtectionProfile> = listOf(
        ProtectionProfile(HOME_ID, "Home", true, 6, Sensitivity.LOW, falseAlarmReduction = true),
        ProtectionProfile(OFFICE_ID, "Office", true, 5, Sensitivity.NORMAL, falseAlarmReduction = true),
        ProtectionProfile(GYM_ID, "Gym", true, 8, Sensitivity.LOW, falseAlarmReduction = true),
        ProtectionProfile(STREET_ID, "Street", true, 3, Sensitivity.NORMAL),
        ProtectionProfile(TRAVEL_ID, "Travel", true, 2, Sensitivity.HIGH),
        ProtectionProfile(MAXIMUM_ID, "Maximum protection", true, 1, Sensitivity.HIGH, locked = true),
    )

    fun byId(id: String?): ProtectionProfile? = all.firstOrNull { it.id == id }
}

class ProfileException(val code: String, message: String) : IllegalArgumentException(message)

/** Immutable collection of custom profiles plus the active selection. */
data class ProfileBook(
    val custom: List<ProtectionProfile> = emptyList(),
    val activeId: String? = null,
) {
    fun all(): List<ProtectionProfile> = BuiltInProfiles.all + custom

    fun find(id: String?): ProtectionProfile? = all().firstOrNull { it.id == id }

    fun active(): ProtectionProfile? = find(activeId)

    fun create(
        name: String,
        graceSeconds: Int,
        sensitivity: Sensitivity,
        falseAlarmReduction: Boolean,
        extensionMaxMs: Int,
        id: String = UUID.randomUUID().toString(),
    ): ProfileBook {
        if (custom.size >= MAX_CUSTOM) throw ProfileException("limit", "At most $MAX_CUSTOM custom profiles")
        val profile = build(id, name, graceSeconds, sensitivity, falseAlarmReduction, extensionMaxMs, null)
        return copy(custom = custom + profile)
    }

    fun update(
        id: String,
        name: String,
        graceSeconds: Int,
        sensitivity: Sensitivity,
        falseAlarmReduction: Boolean,
        extensionMaxMs: Int,
    ): ProfileBook {
        val existing = custom.firstOrNull { it.id == id }
            ?: throw ProfileException("not_found", "Only custom profiles can be edited")
        val updated = build(id, name, graceSeconds, sensitivity, falseAlarmReduction, extensionMaxMs, existing.id)
        return copy(custom = custom.map { if (it.id == id) updated else it })
    }

    fun delete(id: String): ProfileBook {
        if (custom.none { it.id == id }) throw ProfileException("not_found", "Only custom profiles can be deleted")
        return copy(custom = custom.filterNot { it.id == id }, activeId = if (activeId == id) null else activeId)
    }

    fun select(id: String?): ProfileBook {
        if (id != null && find(id) == null) throw ProfileException("not_found", "Unknown profile")
        return copy(activeId = id)
    }

    private fun build(
        id: String,
        name: String,
        graceSeconds: Int,
        sensitivity: Sensitivity,
        falseAlarmReduction: Boolean,
        extensionMaxMs: Int,
        editingId: String?,
    ): ProtectionProfile {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_NAME) {
            throw ProfileException("name", "Name must be 1-$MAX_NAME characters")
        }
        val duplicate = all().any { it.id != editingId && it.name.equals(trimmed, ignoreCase = true) }
        if (duplicate) throw ProfileException("duplicate", "A profile with this name already exists")
        val errors = ConfigValidator.validate(
            mapOf(
                "graceSeconds" to graceSeconds,
                "sensitivity" to sensitivity.name,
                "falseAlarmReduction" to falseAlarmReduction,
                "extensionMaxMs" to extensionMaxMs,
            ),
        )
        if (errors.isNotEmpty()) throw ConfigRejectedException(errors)
        return ProtectionProfile(id, trimmed, false, graceSeconds, sensitivity, falseAlarmReduction, extensionMaxMs)
    }

    fun toJson(): String = JSONObject()
        .put("version", VERSION)
        .put("activeId", activeId ?: JSONObject.NULL)
        .put("custom", JSONArray(custom.map { it.toJson() }))
        .toString()

    companion object {
        const val VERSION = 1
        const val MAX_CUSTOM = 12
        const val MAX_NAME = 24

        /** Corrupt storage yields an empty book (no active profile = the plain settings apply). */
        fun fromJson(raw: String?): ProfileBook {
            if (raw.isNullOrBlank()) return ProfileBook()
            return try {
                val json = JSONObject(raw)
                if (json.optInt("version", -1) != VERSION) return ProfileBook()
                val array = json.optJSONArray("custom") ?: JSONArray()
                val custom = ArrayList<ProtectionProfile>()
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val profile = ProtectionProfile(
                        id = item.getString("id"),
                        name = item.getString("name"),
                        builtIn = false,
                        graceSeconds = item.getInt("graceSeconds").coerceIn(ConfigLimits.GRACE_MIN, ConfigLimits.GRACE_MAX),
                        sensitivity = Sensitivity.parse(item.optString("sensitivity")),
                        falseAlarmReduction = item.optBoolean("falseAlarmReduction", false),
                        extensionMaxMs = item.optInt("extensionMaxMs", 3000).coerceIn(0, ConfigLimits.EXTENSION_MAX_MS),
                    )
                    if (custom.none { it.id == profile.id } && BuiltInProfiles.byId(profile.id) == null) custom += profile
                }
                val active = json.optString("activeId").takeIf { it.isNotEmpty() && it != "null" }
                val book = ProfileBook(custom.take(MAX_CUSTOM))
                book.copy(activeId = active?.takeIf { book.find(it) != null })
            } catch (_: Exception) {
                ProfileBook()
            }
        }
    }
}
