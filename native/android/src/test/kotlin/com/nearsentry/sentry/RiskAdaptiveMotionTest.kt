package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskAdaptiveMotionTest {
    private fun inputs(
        loss: LossClass = LossClass.UNKNOWN,
        transient: Boolean = false,
        motion: MotionState = MotionState.UNKNOWN,
        trend: SignalTrend = SignalTrend.UNKNOWN,
        profile: String? = null,
    ) = RiskInputs(loss, transient, motion, trend, profile)

    // ---- 0.1.0.7 golden vectors (risk-v1)

    private data class Golden(val name: String, val input: RiskInputs, val score: Int, val level: RiskLevel)

    private val vectors = listOf(
        Golden("all unknown is medium, never low", inputs(), 40, RiskLevel.MEDIUM),
        Golden("abrupt loss, moving phone", inputs(LossClass.ABRUPT, motion = MotionState.MOVING), 85, RiskLevel.CRITICAL),
        Golden("abrupt only", inputs(LossClass.ABRUPT), 60, RiskLevel.HIGH),
        Golden("gradual weakening at home, still", inputs(LossClass.GRADUAL, trend = SignalTrend.WEAKENING, motion = MotionState.STATIONARY, profile = "home"), 5, RiskLevel.LOW),
        Golden("transient flap unknown", inputs(transient = true), 25, RiskLevel.LOW),
        Golden("street profile unknown", inputs(profile = "street"), 50, RiskLevel.MEDIUM),
        Golden("maximum profile abrupt", inputs(LossClass.ABRUPT, profile = "maximum"), 90, RiskLevel.CRITICAL),
        Golden("score is clamped at 100", inputs(LossClass.ABRUPT, motion = MotionState.MOVING, profile = "maximum"), 100, RiskLevel.CRITICAL),
        Golden("score is clamped at 0", inputs(LossClass.GRADUAL, true, MotionState.STATIONARY, SignalTrend.WEAKENING, "home"), 0, RiskLevel.LOW),
    )

    @Test
    fun goldenVectors() {
        for (v in vectors) {
            val r = RiskScorer.score(v.input)
            assertEquals(v.name, v.score, r.score)
            assertEquals(v.name, v.level, r.level)
            assertEquals("risk-v1", r.policyVersion)
        }
    }

    @Test
    fun everyContributionIsExplainedAndSumsToTheScoreBeforeClamping() {
        val r = RiskScorer.score(inputs(LossClass.ABRUPT, motion = MotionState.MOVING))
        assertEquals(r.score, r.contributions.sumOf { it.points }.coerceIn(0, 100))
        assertTrue(r.contributions.all { it.code.isNotBlank() })
    }

    @Test
    fun unknownEvidenceNeverLowersRiskBelowKnownEvidence() {
        // Monotonicity: replacing a known benign fact with "unknown" can only keep or raise the score.
        val known = RiskScorer.score(inputs(motion = MotionState.STATIONARY, trend = SignalTrend.WEAKENING, transient = true))
        val unknown = RiskScorer.score(inputs())
        assertTrue(unknown.score >= known.score)
    }

    @Test
    fun movingAlwaysScoresAboveStationaryAllElseEqual() {
        for (loss in LossClass.entries) for (profile in listOf(null, "home", "street")) {
            val moving = RiskScorer.score(inputs(loss, motion = MotionState.MOVING, profile = profile)).score
            val still = RiskScorer.score(inputs(loss, motion = MotionState.STATIONARY, profile = profile)).score
            assertTrue(moving >= still)
        }
    }

    @Test
    fun levelBoundaries() {
        assertEquals(RiskLevel.LOW, RiskScorer.levelFor(34))
        assertEquals(RiskLevel.MEDIUM, RiskScorer.levelFor(35))
        assertEquals(RiskLevel.MEDIUM, RiskScorer.levelFor(59))
        assertEquals(RiskLevel.HIGH, RiskScorer.levelFor(60))
        assertEquals(RiskLevel.HIGH, RiskScorer.levelFor(79))
        assertEquals(RiskLevel.CRITICAL, RiskScorer.levelFor(80))
    }

    // ---- 0.1.0.5 adaptive calibration

    @Test
    fun noAdaptationWithTooFewSamples() {
        val c = AdaptiveCalibrator()
        repeat(4) { c.observeLoss(2_500, false, 1) }
        assertEquals(0, c.learnedExtensionMs(2_000, 5_000))
    }

    @Test
    fun learnsABoundedExtensionFromBenignLosses() {
        val c = AdaptiveCalibrator()
        listOf(1_000L, 2_500L, 2_600L, 2_800L, 2_700L, 2_500L).forEach { c.observeLoss(it, false, 1) }
        // p90 (index 4 of 6 sorted) = 2700 + 500 margin - 2000 base = 1200
        assertEquals(1_200, c.learnedExtensionMs(2_000, 5_000))
        assertEquals(500, c.learnedExtensionMs(2_000, 500))
    }

    @Test
    fun neverLearnsFromALossThatEndedInAnAlarm() {
        val c = AdaptiveCalibrator()
        assertFalse(c.observeLoss(2_500, endedInAlarm = true, wallEpochSeconds = 1))
        assertTrue(c.calibration.benignLossMs.isEmpty())
    }

    @Test
    fun resetAndCorruptStorageFallBackToNothingLearned() {
        val c = AdaptiveCalibrator()
        repeat(6) { c.observeLoss(2_000, false, 1) }
        c.reset()
        assertTrue(c.calibration.benignLossMs.isEmpty())
        for (bad in listOf(null, "", "{", "[]", """{"version":99,"benignLossMs":[1000]}""", """{"version":1,"benignLossMs":"x"}""")) {
            assertTrue(bad.toString(), Calibration.fromJson(bad).benignLossMs.isEmpty())
        }
    }

    @Test
    fun calibrationRoundTripsAndIgnoresImplausibleValues() {
        val c = AdaptiveCalibrator()
        listOf(1_000L, 2_000L, 3_000L).forEach { c.observeLoss(it, false, 5) }
        val back = Calibration.fromJson(c.calibration.toJson())
        assertEquals(listOf(1_000L, 2_000L, 3_000L), back.benignLossMs)
        val tampered = Calibration.fromJson("""{"version":1,"benignLossMs":[-5,0,999999,2000]}""")
        assertEquals(listOf(2_000L), tampered.benignLossMs)
    }

    @Test
    fun sampleHistoryIsBounded() {
        val c = AdaptiveCalibrator()
        repeat(100) { c.observeLoss(1_000, false, 1) }
        assertEquals(Calibration.MAX_SAMPLES, c.calibration.benignLossMs.size)
    }

    // ---- 0.1.0.6 motion

    private fun feedMotion(c: MotionClassifier, values: List<Float>, startMs: Long = 0, stepMs: Long = 200) {
        values.forEachIndexed { i, v -> c.add(MotionSample(startMs + i * stepMs, v)) }
    }

    @Test
    fun noSamplesIsUnknown() {
        assertEquals(MotionState.UNKNOWN, MotionClassifier().phoneState(1_000))
    }

    @Test
    fun steadyMagnitudeIsStationaryAndShakingIsMoving() {
        val still = MotionClassifier()
        feedMotion(still, List(20) { 9.81f + (it % 2) * 0.01f })
        assertEquals(MotionState.STATIONARY, still.phoneState(4_000))

        val moving = MotionClassifier()
        feedMotion(moving, List(20) { if (it % 2 == 0) 9.0f else 12.5f })
        assertEquals(MotionState.MOVING, moving.phoneState(4_000))
    }

    @Test
    fun staleOrTooFewSamplesAreUnknown() {
        val c = MotionClassifier(minSamples = 10, staleAfterMs = 5_000)
        feedMotion(c, List(20) { 9.81f })
        assertEquals(MotionState.STATIONARY, c.phoneState(4_000))
        assertEquals(MotionState.UNKNOWN, c.phoneState(4_000 + 5_001))
        val few = MotionClassifier(minSamples = 10)
        feedMotion(few, List(3) { 9.81f })
        assertEquals(MotionState.UNKNOWN, few.phoneState(1_000))
    }

    @Test
    fun outOfOrderSamplesAreIgnored() {
        val c = MotionClassifier(minSamples = 2)
        c.add(MotionSample(1_000, 9.8f))
        c.add(MotionSample(500, 99f))
        assertEquals(0L, c.lastSampleAgeMs(1_000))
    }

    @Test
    fun hysteresisKeepsTheLastDefiniteStateBetweenThresholds() {
        val c = MotionClassifier()
        feedMotion(c, List(20) { if (it % 2 == 0) 9.0f else 12.5f })
        assertEquals(MotionState.MOVING, c.phoneState(4_000))
        // Variance now between thresholds: stays MOVING instead of flapping.
        val c2 = MotionClassifier(windowMs = 2_000)
        feedMotion(c2, List(20) { if (it % 2 == 0) 9.0f else 12.5f })
        c2.phoneState(4_000)
        feedMotion(c2, List(20) { if (it % 2 == 0) 9.6f else 10.2f }, startMs = 4_200)
        assertEquals(MotionState.MOVING, c2.phoneState(8_200))
    }
}
