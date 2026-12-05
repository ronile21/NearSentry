package com.nearsentry.sentry

/**
 * 0.1.0.7 - deterministic, explainable risk score (policy `risk-v1`).
 *
 * The score is the sum of the listed contributions, clamped to 0..100. Every contribution is
 * reported with its reason code. There is no model, randomness or hidden state.
 *
 * Safety rules (ADR-0017):
 *  - the score only ever SHORTENS the grace ([GracePolicy]); it never extends a deadline;
 *  - evidence that is missing or unknown NEVER lowers the score: negative contributions require
 *    positive, known evidence;
 *  - unknown health is not protection: the base score is MEDIUM-ish, not LOW.
 */
enum class RiskLevel { LOW, MEDIUM, HIGH, CRITICAL }

data class RiskContribution(val code: String, val points: Int)

data class RiskInputs(
    val lossClass: LossClass,
    val transientSuspected: Boolean,
    val phoneMotion: MotionState,
    val signalTrend: SignalTrend,
    val profileId: String?,
)

data class RiskResult(
    val score: Int,
    val level: RiskLevel,
    val contributions: List<RiskContribution>,
    val policyVersion: String = RiskScorer.POLICY_VERSION,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "score" to score,
        "level" to level.name.lowercase(),
        "policyVersion" to policyVersion,
        "contributions" to contributions.map { mapOf("code" to it.code, "points" to it.points) },
    )

    companion object {
        /** Used before any separation has been assessed. */
        val NONE = RiskResult(0, RiskLevel.LOW, emptyList())
    }
}

object RiskScorer {
    const val POLICY_VERSION = "risk-v1"
    const val BASE = 30

    fun levelFor(score: Int): RiskLevel = when {
        score < 35 -> RiskLevel.LOW
        score < 60 -> RiskLevel.MEDIUM
        score < 80 -> RiskLevel.HIGH
        else -> RiskLevel.CRITICAL
    }

    fun score(input: RiskInputs): RiskResult {
        val parts = ArrayList<RiskContribution>()
        parts += RiskContribution("base_unknown_context", BASE)

        parts += when (input.lossClass) {
            LossClass.ABRUPT -> RiskContribution("loss_abrupt", 30)
            LossClass.GRADUAL -> RiskContribution("loss_gradual", 5)
            // Unknown is not benign: it adds a little so unknown never scores LOW by itself.
            LossClass.UNKNOWN -> RiskContribution("loss_unclassified", 10)
        }

        if (input.transientSuspected) parts += RiskContribution("transient_loss_suspected", -15)

        parts += when (input.phoneMotion) {
            MotionState.MOVING -> RiskContribution("phone_moving_while_link_lost", 25)
            MotionState.STATIONARY -> RiskContribution("phone_stationary", -10)
            MotionState.UNKNOWN -> RiskContribution("phone_motion_unknown", 0)
        }

        if (input.signalTrend == SignalTrend.WEAKENING) {
            parts += RiskContribution("signal_weakening_owner_walking_away_likely", -10)
        }

        profileWeight(input.profileId)?.let { parts += it }

        val total = parts.sumOf { it.points }.coerceIn(0, 100)
        return RiskResult(total, levelFor(total), parts)
    }

    private fun profileWeight(profileId: String?): RiskContribution? = when (profileId) {
        BuiltInProfiles.MAXIMUM_ID -> RiskContribution("profile_maximum", 30)
        BuiltInProfiles.STREET_ID -> RiskContribution("profile_street", 10)
        BuiltInProfiles.TRAVEL_ID -> RiskContribution("profile_travel", 10)
        BuiltInProfiles.HOME_ID -> RiskContribution("profile_home", -10)
        BuiltInProfiles.OFFICE_ID -> RiskContribution("profile_office", -5)
        else -> null
    }
}
