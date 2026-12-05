package com.nearsentry.sentry

/**
 * 0.1.0.8 - validated protection configuration.
 *
 * The native layer is the only authority: every write (bridge, profile, import) is validated here and
 * a rejection leaves the previous effective configuration untouched.
 */
data class ConfigError(val field: String, val code: String, val message: String)

class ConfigRejectedException(val errors: List<ConfigError>) :
    IllegalArgumentException("Settings rejected: " + errors.joinToString("; ") { "${it.field}: ${it.message}" })

object ConfigLimits {
    const val GRACE_MIN = 1
    const val GRACE_MAX = 15
    const val VOLUME_MIN = 30
    const val VOLUME_MAX = 100
    const val EXTENSION_MAX_MS = GracePolicy.MAX_EXTENSION_MS.toInt()
    const val RETENTION_MIN = 50
    const val RETENTION_MAX = 1000
}

object ConfigValidator {
    /** Validates the raw values of a settings update. Unknown keys are ignored; wrong types rejected. */
    fun validate(values: Map<String, Any?>): List<ConfigError> {
        val errors = ArrayList<ConfigError>()
        fun intField(key: String, min: Int, max: Int) {
            if (!values.containsKey(key)) return
            val value = values[key]
            val number = value as? Number
            if (number == null) {
                errors += ConfigError(key, "type", "must be a number")
                return
            }
            val d = number.toDouble()
            if (d.isNaN() || d.isInfinite() || d != Math.floor(d)) {
                errors += ConfigError(key, "not_integer", "must be a whole number")
            } else if (d.toInt() < min || d.toInt() > max) {
                errors += ConfigError(key, "range", "must be between $min and $max")
            }
        }
        fun boolField(key: String) {
            if (values.containsKey(key) && values[key] !is Boolean) {
                errors += ConfigError(key, "type", "must be true or false")
            }
        }
        intField("graceSeconds", ConfigLimits.GRACE_MIN, ConfigLimits.GRACE_MAX)
        intField("telemetryRetention", ConfigLimits.RETENTION_MIN, ConfigLimits.RETENTION_MAX)
        intField("extensionMaxMs", 0, ConfigLimits.EXTENSION_MAX_MS)
        intField("alarmVolumePercent", ConfigLimits.VOLUME_MIN, ConfigLimits.VOLUME_MAX)
        boolField("soundEnabled")
        boolField("vibrationEnabled")
        boolField("simulationMode")
        boolField("onboardingComplete")
        boolField("falseAlarmReduction")
        boolField("adaptiveSensitivity")
        if (values.containsKey("sensitivity")) {
            val v = values["sensitivity"] as? String
            if (v == null || Sensitivity.entries.none { it.name.equals(v, ignoreCase = true) }) {
                errors += ConfigError("sensitivity", "enum", "must be low, normal or high")
            }
        }
        if (values.containsKey("alarmClearPolicy")) {
            val v = values["alarmClearPolicy"] as? String
            if (v != AlarmClearPolicy.REQUIRE_AUTH && v != AlarmClearPolicy.AUTO_CLEAR) {
                errors += ConfigError("alarmClearPolicy", "enum", "must be require_auth or auto_clear")
            }
        }
        // Combination rule: HIGH sensitivity forbids the false-alarm extension (it would contradict it).
        val sensitivity = (values["sensitivity"] as? String)?.let { Sensitivity.parse(it) }
        if (sensitivity == Sensitivity.HIGH && values["falseAlarmReduction"] == true) {
            errors += ConfigError(
                "falseAlarmReduction",
                "conflict",
                "cannot be combined with high sensitivity",
            )
        }
        return errors
    }

    fun requireValid(values: Map<String, Any?>) {
        val errors = validate(values)
        if (errors.isNotEmpty()) throw ConfigRejectedException(errors)
    }

    /**
     * True when [updated] gives a thief an easier time than [current]: a longer grace, lower
     * sensitivity, switching on the extension/auto-clear, or silencing alarm effects. These changes
     * need authentication (0.1.0.17); strengthening changes never do.
     */
    fun weakens(current: SentrySettings, updated: SentrySettings): Boolean =
        updated.graceSeconds > current.graceSeconds ||
            updated.sensitivity.ordinal < current.sensitivity.ordinal ||
            (updated.falseAlarmReduction && !current.falseAlarmReduction) ||
            updated.extensionMaxMs > current.extensionMaxMs && updated.falseAlarmReduction ||
            (updated.adaptiveSensitivity && !current.adaptiveSensitivity) ||
            (updated.alarmClearPolicy == AlarmClearPolicy.AUTO_CLEAR &&
                current.alarmClearPolicy != AlarmClearPolicy.AUTO_CLEAR) ||
            (!updated.soundEnabled && current.soundEnabled) ||
            (!updated.vibrationEnabled && current.vibrationEnabled) ||
            updated.alarmVolumePercent < current.alarmVolumePercent
}

/** The configuration that is actually enforced, after the active profile is applied. */
data class EffectiveConfig(
    val graceSeconds: Int,
    val sensitivity: Sensitivity,
    val falseAlarmReduction: Boolean,
    val extensionMaxMs: Int,
    val adaptiveSensitivity: Boolean,
    val profileId: String?,
    val profileName: String?,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "graceSeconds" to graceSeconds,
        "sensitivity" to sensitivity.name.lowercase(),
        "falseAlarmReduction" to falseAlarmReduction,
        "extensionMaxMs" to extensionMaxMs,
        "adaptiveSensitivity" to adaptiveSensitivity,
        "profileId" to profileId,
        "profileName" to profileName,
    )

    companion object {
        fun resolve(settings: SentrySettings, profile: ProtectionProfile?): EffectiveConfig =
            if (profile == null) {
                EffectiveConfig(
                    settings.graceSeconds,
                    settings.sensitivity,
                    settings.falseAlarmReduction,
                    settings.extensionMaxMs,
                    settings.adaptiveSensitivity,
                    null,
                    null,
                )
            } else {
                EffectiveConfig(
                    profile.graceSeconds,
                    profile.sensitivity,
                    profile.falseAlarmReduction,
                    profile.extensionMaxMs,
                    // Adaptation is a global, explicit opt-in; locked (maximum) profiles never adapt.
                    settings.adaptiveSensitivity && !profile.locked,
                    profile.id,
                    profile.name,
                )
            }
    }
}
