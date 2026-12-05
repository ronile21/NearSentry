package com.nearsentry.sentry

/**
 * Sensitivity preset (0.1.0.8). Higher sensitivity shortens the effective grace on elevated risk
 * and forbids extensions; lower sensitivity only permits the opt-in bounded extension.
 */
enum class Sensitivity {
    LOW, NORMAL, HIGH;

    companion object {
        fun parse(value: String?): Sensitivity =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NORMAL
    }
}

/** Inputs of the grace decision that come from settings/profile (already validated). */
data class GraceParams(
    val baseGraceMs: Long,
    val sensitivity: Sensitivity = Sensitivity.NORMAL,
    /** Opt-in "reduce false alarms" (0.1.0.3). Off by default. */
    val falseAlarmReduction: Boolean = false,
    val extensionMaxMs: Long = GracePolicy.DEFAULT_EXTENSION_MS,
    /** Learned bound from [AdaptiveCalibrator] (0.1.0.5), already <= extensionMaxMs. */
    val learnedExtensionMs: Long? = null,
)

data class GraceDecision(
    val graceMs: Long,
    val baseMs: Long,
    val extensionMs: Long,
    val shortenedByMs: Long,
    val reasons: List<String>,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "graceMs" to graceMs,
        "baseMs" to baseMs,
        "extensionMs" to extensionMs,
        "shortenedByMs" to shortenedByMs,
        "reasons" to reasons,
    )
}

/**
 * Computes the grace for ONE separation, at the moment the link is lost.
 *
 * Hard rules (ADR-0017):
 *  - result is always within [MIN_GRACE_MS, MAX_GRACE_MS] (the existing policy range 1-15 s);
 *  - an extension is possible only when opted in, the loss is suspected to be transient, the risk is
 *    LOW and the sensitivity is not HIGH; it is bounded by the user's maximum, by the learned bound
 *    and by the 15 s hard cap;
 *  - risk can only SHORTEN; unknown or conflicting evidence never lengthens anything.
 */
object GracePolicy {
    const val MIN_GRACE_MS = 1_000L
    const val MAX_GRACE_MS = 15_000L
    const val DEFAULT_EXTENSION_MS = 3_000L
    const val MAX_EXTENSION_MS = 5_000L

    fun decide(params: GraceParams, assessment: LossAssessment, risk: RiskResult): GraceDecision {
        val base = params.baseGraceMs.coerceIn(MIN_GRACE_MS, MAX_GRACE_MS)
        val reasons = ArrayList<String>()
        var grace = base

        // 1. Shorten on elevated risk. NORMAL reacts at HIGH+, HIGH sensitivity already at MEDIUM+.
        val shortenFrom = if (params.sensitivity == Sensitivity.HIGH) RiskLevel.MEDIUM else RiskLevel.HIGH
        var shortened = 0L
        if (risk.level.ordinal >= shortenFrom.ordinal && params.sensitivity != Sensitivity.LOW) {
            val factor = when (risk.level) {
                RiskLevel.CRITICAL -> 0.25
                RiskLevel.HIGH -> 0.5
                else -> 0.75
            }
            val target = maxOf(MIN_GRACE_MS, (base * factor).toLong())
            shortened = base - target
            grace = target
            reasons += "risk_${risk.level.name.lowercase()}_shortened_grace"
        }

        // 2. Bounded, opt-in extension for suspected transient losses at LOW risk only.
        var extension = 0L
        val extensionAllowed = params.falseAlarmReduction &&
            assessment.transientSuspected &&
            risk.level == RiskLevel.LOW &&
            params.sensitivity != Sensitivity.HIGH &&
            shortened == 0L
        if (extensionAllowed) {
            val bound = minOf(
                params.extensionMaxMs.coerceIn(0, MAX_EXTENSION_MS),
                params.learnedExtensionMs ?: Long.MAX_VALUE,
                MAX_GRACE_MS - base,
            ).coerceAtLeast(0)
            extension = bound
            if (extension > 0) reasons += "transient_loss_extension"
        } else if (params.falseAlarmReduction && assessment.transientSuspected) {
            reasons += "extension_refused_risk_or_sensitivity"
        }

        val total = (grace + extension).coerceIn(MIN_GRACE_MS, MAX_GRACE_MS)
        return GraceDecision(
            graceMs = total,
            baseMs = base,
            extensionMs = extension,
            shortenedByMs = shortened,
            reasons = reasons,
        )
    }
}
