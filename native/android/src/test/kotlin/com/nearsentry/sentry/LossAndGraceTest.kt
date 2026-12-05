package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LossAndGraceTest {
    private fun signal(vararg dbm: Int): SignalState {
        val p = SignalProcessor()
        var t = 1_000L
        for (v in dbm) {
            p.add(SignalSample(t, v, "t"))
            t += 1_000
        }
        return p.state(t)
    }

    /** Presence timeline: present for [stableMs], then flaps [flaps] extra times. */
    private fun evidence(stableMs: Long, extraLosses: Int): Pair<LinkEvidence, Long> {
        val link = LinkEvidence()
        var now = 0L
        link.onPresence(true, now)
        repeat(extraLosses) {
            now += 2_000
            link.onPresence(false, now)
            now += 500
            link.onPresence(true, now)
        }
        now += stableMs
        link.onPresence(false, now)
        return link to now
    }

    // ---- 0.1.0.3 transient assessment

    @Test
    fun isolatedLossIsNeverCalledTransient() {
        val (link, now) = evidence(stableMs = 120_000, extraLosses = 0)
        val a = LossClassifier.assess(link, SignalState.UNAVAILABLE, now)
        assertFalse(a.transientSuspected)
        assertEquals(1, a.recentLossCount)
    }

    @Test
    fun flappingAfterAStablePeriodIsTransient() {
        val (link, now) = evidence(stableMs = 5_000, extraLosses = 1)
        val a = LossClassifier.assess(link, SignalState.UNAVAILABLE, now)
        assertTrue(a.transientSuspected)
        assertTrue("link_flapping_after_stable_period" in a.reasons)
    }

    @Test
    fun oldLossesFallOutOfTheFlapWindow() {
        val (link, now) = evidence(stableMs = 70_000, extraLosses = 1)
        assertFalse(LossClassifier.assess(link, SignalState.UNAVAILABLE, now).transientSuspected)
    }

    // ---- 0.1.0.4 abrupt / gradual / unknown

    @Test
    fun withoutSignalEvidenceTheClassIsUnknownAndSaysWhy() {
        val (link, now) = evidence(60_000, 0)
        val a = LossClassifier.assess(link, SignalState.UNAVAILABLE, now)
        assertEquals(LossClass.UNKNOWN, a.lossClass)
        assertTrue("no_fresh_signal_evidence" in a.reasons)
    }

    @Test
    fun weakeningSignalBeforeLossIsGradual() {
        val (link, now) = evidence(60_000, 0)
        val a = LossClassifier.assess(link, signal(-50, -52, -51, -75, -76, -77), now)
        assertEquals(LossClass.GRADUAL, a.lossClass)
    }

    @Test
    fun stableGoodSignalThenLossIsAbrupt() {
        val (link, now) = evidence(60_000, 0)
        val a = LossClassifier.assess(link, signal(-55, -56, -55, -54, -55, -56), now)
        assertEquals(LossClass.ABRUPT, a.lossClass)
    }

    @Test
    fun staleSignalIsUnknownNotAbrupt() {
        val (link, _) = evidence(60_000, 0)
        val p = SignalProcessor(staleAfterMs = 1_000)
        repeat(6) { p.add(SignalSample(1_000L + it * 100, -55, "t")) }
        val a = LossClassifier.assess(link, p.state(60_000), 60_000)
        assertEquals(LossClass.UNKNOWN, a.lossClass)
    }

    // ---- grace policy: bounds, shortening only by risk, opt-in extension

    private fun risk(level: RiskLevel) = RiskResult(0, level, emptyList())
    private val transient = LossAssessment.NONE.copy(transientSuspected = true)
    private val plain = LossAssessment.NONE

    @Test
    fun defaultsNeverChangeTheConfiguredGrace() {
        val d = GracePolicy.decide(GraceParams(3_000), transient, risk(RiskLevel.LOW))
        assertEquals(3_000, d.graceMs)
        assertEquals(0, d.extensionMs)
    }

    @Test
    fun optInExtensionIsBoundedByTheUserMaximum() {
        val params = GraceParams(3_000, Sensitivity.NORMAL, falseAlarmReduction = true, extensionMaxMs = 2_000)
        val d = GracePolicy.decide(params, transient, risk(RiskLevel.LOW))
        assertEquals(5_000, d.graceMs)
        assertEquals(2_000, d.extensionMs)
    }

    @Test
    fun extensionNeverExceedsTheHardCap() {
        val params = GraceParams(14_000, Sensitivity.LOW, true, extensionMaxMs = 5_000)
        assertEquals(15_000, GracePolicy.decide(params, transient, risk(RiskLevel.LOW)).graceMs)
    }

    @Test
    fun learnedBoundCapsTheExtension() {
        val params = GraceParams(3_000, Sensitivity.NORMAL, true, 5_000, learnedExtensionMs = 700)
        assertEquals(3_700, GracePolicy.decide(params, transient, risk(RiskLevel.LOW)).graceMs)
    }

    @Test
    fun nonTransientLossGetsNoExtensionEvenWhenOptedIn() {
        val params = GraceParams(3_000, Sensitivity.NORMAL, true)
        assertEquals(3_000, GracePolicy.decide(params, plain, risk(RiskLevel.LOW)).graceMs)
    }

    @Test
    fun elevatedRiskRefusesTheExtension() {
        val params = GraceParams(3_000, Sensitivity.NORMAL, true)
        val d = GracePolicy.decide(params, transient, risk(RiskLevel.MEDIUM))
        assertEquals(3_000, d.graceMs)
        assertTrue("extension_refused_risk_or_sensitivity" in d.reasons)
    }

    @Test
    fun highRiskShortensAndNeverBelowOneSecond() {
        val normal = GraceParams(4_000, Sensitivity.NORMAL)
        assertEquals(2_000, GracePolicy.decide(normal, plain, risk(RiskLevel.HIGH)).graceMs)
        assertEquals(1_000, GracePolicy.decide(normal, plain, risk(RiskLevel.CRITICAL)).graceMs)
        assertEquals(1_000, GracePolicy.decide(GraceParams(1_000), plain, risk(RiskLevel.CRITICAL)).graceMs)
    }

    @Test
    fun highSensitivityShortensAlreadyAtMediumAndForbidsExtension() {
        val high = GraceParams(4_000, Sensitivity.HIGH, falseAlarmReduction = true)
        assertEquals(3_000, GracePolicy.decide(high, transient, risk(RiskLevel.MEDIUM)).graceMs)
        assertEquals(4_000, GracePolicy.decide(high, transient, risk(RiskLevel.LOW)).graceMs)
    }

    @Test
    fun lowSensitivityNeverShortens() {
        val low = GraceParams(4_000, Sensitivity.LOW)
        assertEquals(4_000, GracePolicy.decide(low, plain, risk(RiskLevel.CRITICAL)).graceMs)
    }

    @Test
    fun resultIsAlwaysInsideThePolicyRange() {
        for (base in listOf(-5L, 0L, 1L, 999L, 15_000L, 99_999L)) {
            for (s in Sensitivity.entries) for (level in RiskLevel.entries) for (far in listOf(true, false)) {
                val d = GracePolicy.decide(GraceParams(base, s, far, 99_999), transient, risk(level))
                assertTrue("$base $s $level", d.graceMs in GracePolicy.MIN_GRACE_MS..GracePolicy.MAX_GRACE_MS)
            }
        }
    }

    /** Core safety property: risk may shorten but never extend the configured grace. */
    @Test
    fun riskAlone_neverLengthensTheGrace() {
        for (s in Sensitivity.entries) for (level in RiskLevel.entries) {
            val d = GracePolicy.decide(GraceParams(5_000, s, falseAlarmReduction = false), plain, risk(level))
            assertTrue(d.graceMs <= 5_000)
        }
    }
}
