package com.nearsentry.sentry

import org.json.JSONObject

/**
 * 0.1.0.12-0.1.0.14, 0.1.0.18, 0.1.0.32-0.1.0.35: feature switches kept in one durable document, separate
 * from the core protection settings. Every switch that REDUCES protection (see [weakens]) requires
 * authentication through the [AuthorizationMatrix]; switches that only add protection do not.
 */
data class FeatureSettings(
    /** 0.1.0.12 - an elevated alert half-way through the grace, before the full alarm. */
    val elevatedStage: Boolean = true,
    /** 0.1.0.13 - alarm effects are independent channels. */
    val watchAlert: Boolean = true,
    /** 0.1.0.13 - the watch may beep; when off it only vibrates (independent of the phone's sound). */
    val watchSound: Boolean = true,
    val flashEnabled: Boolean = false,
    /** 0.1.0.14 - phone stays silent while the watch alerts; falls back to sound when the watch is unreachable. */
    val silentMode: Boolean = false,
    /** 0.1.0.18 - optional phone lock on a theft alarm (needs device-admin; OFF by default). */
    val phoneLockOnTheft: Boolean = false,
    /** 0.1.0.32 - the watch also protects against losing the phone. */
    val bidirectional: Boolean = true,
    /** 0.1.0.33 - the watch may ask the phone to ring. */
    val findPhone: Boolean = true,
    /** 0.1.0.35/36 - keep the last known location and a local incident list. */
    val recordLocation: Boolean = false,
) {
    fun toJson(): String = JSONObject()
        .put("v", 1)
        .put("elevatedStage", elevatedStage).put("watchAlert", watchAlert).put("watchSound", watchSound)
        .put("flashEnabled", flashEnabled).put("silentMode", silentMode)
        .put("phoneLockOnTheft", phoneLockOnTheft).put("bidirectional", bidirectional)
        .put("findPhone", findPhone).put("recordLocation", recordLocation)
        .toString()

    fun toMap(): Map<String, Any?> = mapOf(
        "elevatedStage" to elevatedStage, "watchAlert" to watchAlert, "watchSound" to watchSound,
        "flashEnabled" to flashEnabled, "silentMode" to silentMode, "phoneLockOnTheft" to phoneLockOnTheft,
        "bidirectional" to bidirectional, "findPhone" to findPhone, "recordLocation" to recordLocation,
    )

    /** Applies [values]; unknown keys and non-boolean values are rejected. */
    fun with(values: Map<String, Any?>): FeatureSettings {
        for ((key, value) in values) {
            require(key in KEYS) { "unknown feature switch: $key" }
            require(value is Boolean) { "feature switch $key must be a boolean" }
        }
        return copy(
            elevatedStage = values["elevatedStage"] as? Boolean ?: elevatedStage,
            watchAlert = values["watchAlert"] as? Boolean ?: watchAlert,
            watchSound = values["watchSound"] as? Boolean ?: watchSound,
            flashEnabled = values["flashEnabled"] as? Boolean ?: flashEnabled,
            silentMode = values["silentMode"] as? Boolean ?: silentMode,
            phoneLockOnTheft = values["phoneLockOnTheft"] as? Boolean ?: phoneLockOnTheft,
            bidirectional = values["bidirectional"] as? Boolean ?: bidirectional,
            findPhone = values["findPhone"] as? Boolean ?: findPhone,
            recordLocation = values["recordLocation"] as? Boolean ?: recordLocation,
        )
    }

    /** True when [next] gives an attacker an easier time than this. */
    fun weakens(next: FeatureSettings): Boolean =
        (this.elevatedStage && !next.elevatedStage) ||
            (this.watchAlert && !next.watchAlert) ||
            (this.watchSound && !next.watchSound) ||
            (!this.silentMode && next.silentMode) ||
            (this.bidirectional && !next.bidirectional)

    /** Switches that change what the phone lock or location recording may do need their own authorization. */
    fun touchesPhoneLock(next: FeatureSettings): Boolean = phoneLockOnTheft != next.phoneLockOnTheft

    companion object {
        val KEYS = setOf(
            "elevatedStage", "watchAlert", "watchSound", "flashEnabled", "silentMode",
            "phoneLockOnTheft", "bidirectional", "findPhone", "recordLocation",
        )
        const val KEY = "features"

        fun fromJson(raw: String?): FeatureSettings {
            if (raw.isNullOrBlank()) return FeatureSettings()
            return try {
                val json = JSONObject(raw)
                val defaults = FeatureSettings()
                FeatureSettings(
                    elevatedStage = json.optBoolean("elevatedStage", defaults.elevatedStage),
                    watchAlert = json.optBoolean("watchAlert", defaults.watchAlert),
                    watchSound = json.optBoolean("watchSound", defaults.watchSound),
                    flashEnabled = json.optBoolean("flashEnabled", defaults.flashEnabled),
                    silentMode = json.optBoolean("silentMode", defaults.silentMode),
                    phoneLockOnTheft = json.optBoolean("phoneLockOnTheft", defaults.phoneLockOnTheft),
                    bidirectional = json.optBoolean("bidirectional", defaults.bidirectional),
                    findPhone = json.optBoolean("findPhone", defaults.findPhone),
                    recordLocation = json.optBoolean("recordLocation", defaults.recordLocation),
                )
            } catch (_: Exception) {
                // A damaged document must never disable protection: fall back to the safe defaults.
                FeatureSettings()
            }
        }
    }
}

enum class AlarmStage { NONE, WARNING, ELEVATED, FULL;

    /** Stages only ever move forward; FULL is terminal for an incident. */
    fun canAdvanceTo(next: AlarmStage): Boolean = next.ordinal > ordinal
}

/** What each alarm channel does right now. The notification channel can never be switched off. */
data class EffectPlan(
    val stage: AlarmStage,
    val phoneSound: Boolean,
    val phoneVibration: Boolean,
    val phoneFlash: Boolean,
    val watchAlert: Boolean,
    val notification: Boolean = true,
    /** Machine-readable explanations of any automatic adjustment ("silent_fallback_to_sound", ...). */
    val notes: List<String> = emptyList(),
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "stage" to stage.name.lowercase(), "phoneSound" to phoneSound, "phoneVibration" to phoneVibration,
        "phoneFlash" to phoneFlash, "watchAlert" to watchAlert, "notes" to notes,
    )
}

object EffectPlanner {
    /**
     * Fail-secure effect selection (ADR-0018): silent mode only ever removes the PHONE's own noise while
     * the watch demonstrably can alert; when it cannot, the phone sounds, and when the owner disabled every
     * channel the sound is forced back on. An alarm that nobody can perceive is not an alarm.
     */
    fun plan(
        settings: SentrySettings,
        features: FeatureSettings,
        watchReachable: Boolean,
        stage: AlarmStage,
        plainSeparation: Boolean = true,
    ): EffectPlan {
        val notes = mutableListOf<String>()
        val watchCan = features.watchAlert && watchReachable
        var sound = settings.soundEnabled
        var vibration = settings.vibrationEnabled
        val flash = features.flashEnabled

        if (stage == AlarmStage.ELEVATED || stage == AlarmStage.WARNING) {
            // The elevated stage is attention, never a siren: short vibration + heads-up notification.
            return EffectPlan(stage, phoneSound = false, phoneVibration = vibration, phoneFlash = false,
                watchAlert = watchCan, notes = listOf("pre_alarm_stage"))
        }

        if (features.silentMode) {
            if (!plainSeparation) {
                // Radio loss, degraded monitoring and challenge timeouts cannot be assumed to reach the watch.
                notes += "silent_not_applicable_for_trigger"
                if (!sound && !vibration) sound = true
            } else if (watchCan) {
                sound = false
                vibration = false
                notes += "silent_watch_only"
            } else {
                notes += "silent_fallback_watch_unreachable"
                if (!sound && !vibration) sound = true
            }
        }
        if (!sound && !vibration && !flash && !watchCan) {
            sound = true
            notes += "no_effect_forced_sound"
        }
        return EffectPlan(stage, sound, vibration, flash, watchCan, notes = notes)
    }

    /** The settings copy the platform effects consume; the plan is the only thing that decides channels. */
    fun apply(settings: SentrySettings, plan: EffectPlan): SentrySettings =
        settings.copy(soundEnabled = plan.phoneSound, vibrationEnabled = plan.phoneVibration)
}
