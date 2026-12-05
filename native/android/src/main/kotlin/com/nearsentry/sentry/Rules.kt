package com.nearsentry.sentry

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 0.1.0.10 - opt-in automatic profile selection.
 *
 * Rules pick one of the existing profiles from the phone's last known location and the local time.
 * Evaluated only on the health tick while protection is armed (no continuous tracking, nothing leaves
 * the phone). When location is unavailable the configured fallback applies. A rule can never disarm
 * and never take the owner out of a locked (maximum) profile.
 */
enum class LocationCapability { UNAVAILABLE, NO_PERMISSION, AVAILABLE }

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float,
    /** Wall-clock time of the fix, epoch milliseconds. */
    val timeEpochMs: Long,
    val provider: String,
) {
    fun ageMs(nowEpochMs: Long): Long = (nowEpochMs - timeEpochMs).coerceAtLeast(0)
}

interface LocationSource {
    fun capability(): LocationCapability

    /** Last known fix; never triggers a new location request. */
    fun lastFix(): LocationFix?
}

object NoLocationSource : LocationSource {
    override fun capability() = LocationCapability.UNAVAILABLE
    override fun lastFix(): LocationFix? = null
}

enum class RuleKind { GEOFENCE, TIME_WINDOW }

data class ProfileRule(
    val id: String,
    val profileId: String,
    val kind: RuleKind,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val radiusM: Int = 0,
    /** Minutes after local midnight, window is [start, end); start > end wraps midnight. */
    val startMinute: Int = 0,
    val endMinute: Int = 0,
    /** Bit 0 = Monday ... bit 6 = Sunday. */
    val daysMask: Int = 0x7F,
    val priority: Int = 0,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "profileId" to profileId,
        "kind" to kind.name.lowercase(),
        "latitude" to latitude,
        "longitude" to longitude,
        "radiusM" to radiusM,
        "startMinute" to startMinute,
        "endMinute" to endMinute,
        "daysMask" to daysMask,
        "priority" to priority,
    )
}

class RuleException(val code: String, message: String) : IllegalArgumentException(message)

data class RuleBook(
    /** Automation is opt-in and off by default. */
    val enabled: Boolean = false,
    val fallbackProfileId: String? = null,
    val rules: List<ProfileRule> = emptyList(),
) {
    fun validated(rule: ProfileRule, profiles: ProfileBook): ProfileRule {
        if (profiles.find(rule.profileId) == null) throw RuleException("profile", "Unknown profile")
        if (rule.priority !in 0..100) throw RuleException("priority", "Priority must be 0-100")
        if (rule.daysMask !in 1..0x7F) throw RuleException("days", "Select at least one day")
        when (rule.kind) {
            RuleKind.GEOFENCE -> {
                if (rule.latitude !in -90.0..90.0 || rule.longitude !in -180.0..180.0 ||
                    rule.latitude.isNaN() || rule.longitude.isNaN()
                ) {
                    throw RuleException("coordinates", "Latitude/longitude out of range")
                }
                if (rule.radiusM !in MIN_RADIUS_M..MAX_RADIUS_M) {
                    throw RuleException("radius", "Radius must be $MIN_RADIUS_M-$MAX_RADIUS_M m")
                }
            }
            RuleKind.TIME_WINDOW -> {
                if (rule.startMinute !in 0..1439 || rule.endMinute !in 0..1439 || rule.startMinute == rule.endMinute) {
                    throw RuleException("time", "Start and end must differ and be within 00:00-23:59")
                }
            }
        }
        return rule
    }

    fun upsert(rule: ProfileRule, profiles: ProfileBook): RuleBook {
        validated(rule, profiles)
        val exists = rules.any { it.id == rule.id }
        if (!exists && rules.size >= MAX_RULES) throw RuleException("limit", "At most $MAX_RULES rules")
        return copy(rules = if (exists) rules.map { if (it.id == rule.id) rule else it } else rules + rule)
    }

    fun remove(id: String): RuleBook = copy(rules = rules.filterNot { it.id == id })

    fun toJson(): String = JSONObject()
        .put("version", 1)
        .put("enabled", enabled)
        .put("fallbackProfileId", fallbackProfileId ?: JSONObject.NULL)
        .put("rules", JSONArray(rules.map { JSONObject(it.toMap()) }))
        .toString()

    companion object {
        const val MAX_RULES = 16
        const val MIN_RADIUS_M = 50
        const val MAX_RADIUS_M = 5_000

        /** Corrupt storage disables automation (the safe state). */
        fun fromJson(raw: String?): RuleBook {
            if (raw.isNullOrBlank()) return RuleBook()
            return try {
                val json = JSONObject(raw)
                if (json.optInt("version", -1) != 1) return RuleBook()
                val array = json.optJSONArray("rules") ?: JSONArray()
                val rules = (0 until array.length()).mapNotNull { i ->
                    val o = array.optJSONObject(i) ?: return@mapNotNull null
                    runCatching {
                        ProfileRule(
                            id = o.getString("id"),
                            profileId = o.getString("profileId"),
                            kind = RuleKind.valueOf(o.getString("kind").uppercase()),
                            latitude = o.optDouble("latitude", 0.0),
                            longitude = o.optDouble("longitude", 0.0),
                            radiusM = o.optInt("radiusM", 0),
                            startMinute = o.optInt("startMinute", 0),
                            endMinute = o.optInt("endMinute", 0),
                            daysMask = o.optInt("daysMask", 0x7F),
                            priority = o.optInt("priority", 0),
                        )
                    }.getOrNull()
                }.take(MAX_RULES)
                RuleBook(
                    enabled = json.optBoolean("enabled", false),
                    fallbackProfileId = json.optString("fallbackProfileId").takeIf { it.isNotEmpty() && it != "null" },
                    rules = rules,
                )
            } catch (_: Exception) {
                RuleBook()
            }
        }
    }
}

data class AutoSelection(
    /** Profile id to switch to, or null for "plain settings". Only meaningful when [change] is true. */
    val target: String?,
    val change: Boolean,
    val reason: String,
)

/**
 * Deterministic evaluator with debounce and cooldown so a position oscillating around a geofence
 * edge cannot flip profiles. All time is monotonic milliseconds supplied by the caller.
 */
class RuleEvaluator(
    private val debounceMs: Long = 120_000,
    private val cooldownMs: Long = 600_000,
    private val maxFixAgeMs: Long = 15 * 60_000L,
) {
    private var candidate: String? = null
    private var candidateSince = 0L
    private var candidateSet = false
    private var lastSwitchMs: Long? = null

    fun reset() {
        candidateSet = false
        candidate = null
        lastSwitchMs = null
    }

    fun evaluate(
        nowMs: Long,
        nowEpochMs: Long,
        fix: LocationFix?,
        localMinuteOfDay: Int,
        /** 0 = Monday ... 6 = Sunday. */
        dayOfWeek: Int,
        book: RuleBook,
        currentProfileId: String?,
        currentLocked: Boolean,
        manualOverrideActive: Boolean,
    ): AutoSelection {
        if (!book.enabled) return AutoSelection(null, false, "automation_off")
        if (manualOverrideActive) return AutoSelection(null, false, "manual_override")
        if (currentLocked) return AutoSelection(null, false, "locked_profile_stays")

        val freshFix = fix?.takeIf { it.ageMs(nowEpochMs) <= maxFixAgeMs }
        val matching = book.rules.filter { matches(it, freshFix, localMinuteOfDay, dayOfWeek) }
        val winner = matching.maxWithOrNull(compareBy<ProfileRule> { it.priority }.thenByDescending { it.id })
        val target = winner?.profileId ?: book.fallbackProfileId
        val why = when {
            winner != null -> "rule:${winner.id}"
            fix == null || freshFix == null -> "location_unavailable_fallback"
            else -> "no_rule_matches_fallback"
        }

        if (target == currentProfileId) {
            candidateSet = false
            return AutoSelection(null, false, "already_$why")
        }
        if (!candidateSet || candidate != target) {
            candidate = target
            candidateSince = nowMs
            candidateSet = true
        }
        if (nowMs - candidateSince < debounceMs) return AutoSelection(null, false, "debouncing_$why")
        lastSwitchMs?.let { if (nowMs - it < cooldownMs) return AutoSelection(null, false, "cooldown_$why") }
        lastSwitchMs = nowMs
        candidateSet = false
        return AutoSelection(target, true, why)
    }

    private fun matches(rule: ProfileRule, fix: LocationFix?, minute: Int, day: Int): Boolean {
        if ((rule.daysMask shr day) and 1 == 0) return false
        return when (rule.kind) {
            RuleKind.GEOFENCE -> {
                fix != null &&
                    fix.accuracyM <= maxOf(rule.radiusM, MIN_USABLE_ACCURACY_M) &&
                    distanceM(fix.latitude, fix.longitude, rule.latitude, rule.longitude) <= rule.radiusM
            }
            RuleKind.TIME_WINDOW ->
                if (rule.startMinute < rule.endMinute) minute in rule.startMinute until rule.endMinute
                else minute >= rule.startMinute || minute < rule.endMinute
        }
    }

    companion object {
        const val MIN_USABLE_ACCURACY_M = 200

        fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val p1 = Math.toRadians(lat1)
            val p2 = Math.toRadians(lat2)
            val dp = p2 - p1
            val dl = Math.toRadians(lon2 - lon1)
            val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
            return 2 * r * asin(sqrt(a))
        }
    }
}
