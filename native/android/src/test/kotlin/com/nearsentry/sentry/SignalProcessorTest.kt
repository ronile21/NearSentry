package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalProcessorTest {
    private fun feed(p: SignalProcessor, start: Long, vararg dbm: Int): Long {
        var t = start
        for (v in dbm) {
            p.add(SignalSample(t, v, "test"))
            t += 1_000
        }
        return t
    }

    @Test
    fun noSamplesMeansUnavailableNotGood() {
        val state = SignalProcessor().state(1_000)
        assertEquals(SignalCapability.UNAVAILABLE, state.capability)
        assertEquals(SignalQuality.UNKNOWN, state.quality)
        assertEquals(SignalTrend.UNKNOWN, state.trend)
        assertNull(state.filteredDbm)
    }

    @Test
    fun medianFilterSuppressesASingleOutlier() {
        val p = SignalProcessor()
        feed(p, 1_000, -60, -61, -20, -60, -59)
        val state = p.state(6_000)
        assertEquals(-60.0, state.filteredDbm!!, 0.001)
        assertEquals(SignalQuality.GOOD, state.quality)
    }

    @Test
    fun staleSamplesAreReportedStaleAndLoseTheirTrend() {
        val p = SignalProcessor(staleAfterMs = 5_000)
        feed(p, 1_000, -60, -60, -60, -60, -60, -60)
        val state = p.state(6_000 + 5_001)
        assertEquals(SignalQuality.STALE, state.quality)
        assertEquals(SignalTrend.UNKNOWN, state.trend)
        assertTrue(state.ageMs!! > 5_000)
    }

    @Test
    fun reorderedDuplicateAndImplausibleSamplesAreRejectedAndCounted() {
        val p = SignalProcessor()
        assertTrue(p.add(SignalSample(2_000, -60, "t")))
        assertFalse(p.add(SignalSample(2_000, -60, "t")))
        assertFalse(p.add(SignalSample(1_000, -60, "t")))
        assertFalse(p.add(SignalSample(3_000, 5, "t")))
        assertFalse(p.add(SignalSample(4_000, -200, "t")))
        val state = p.state(4_000)
        assertEquals(1, state.sampleCount)
        assertEquals(4, state.rejectedSamples)
    }

    @Test
    fun weakeningAndStrengtheningTrendsAreDetected() {
        val weak = SignalProcessor()
        feed(weak, 1_000, -50, -52, -51, -75, -76, -77)
        assertEquals(SignalTrend.WEAKENING, weak.state(7_000).trend)

        val strong = SignalProcessor()
        feed(strong, 1_000, -80, -79, -81, -60, -61, -59)
        assertEquals(SignalTrend.STRENGTHENING, strong.state(7_000).trend)

        val flat = SignalProcessor()
        feed(flat, 1_000, -60, -61, -59, -60, -61, -60)
        assertEquals(SignalTrend.STABLE, flat.state(7_000).trend)
    }

    @Test
    fun tooFewSamplesGiveUnknownTrend() {
        val p = SignalProcessor()
        feed(p, 1_000, -50, -90)
        assertEquals(SignalTrend.UNKNOWN, p.state(3_000).trend)
    }

    @Test
    fun qualityBandsFollowCalibratedLevel() {
        val p = SignalProcessor(calibrationOffsetDb = -10)
        feed(p, 1_000, -65, -65, -65)
        // -65 raw is -75 calibrated: FAIR, not GOOD.
        assertEquals(SignalQuality.FAIR, p.state(4_000).quality)
        val poor = SignalProcessor()
        feed(poor, 1_000, -95, -95, -95)
        assertEquals(SignalQuality.POOR, poor.state(4_000).quality)
    }

    @Test
    fun clearForgetsEverythingButTheRejectCounter() {
        val p = SignalProcessor()
        feed(p, 1_000, -60, -60, -60)
        p.clear()
        assertEquals(0, p.state(5_000).sampleCount)
        // A restarted monitor may legitimately restart its timestamps.
        assertTrue(p.add(SignalSample(10, -60, "t")))
    }
}
