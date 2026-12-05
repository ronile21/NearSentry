package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** End-to-end behaviour of 0.1.0.2-0.1.0.9 through the real coordinator on virtual time. */
class PolicyIntegrationTest {
    private fun rig(vararg settings: Pair<String, Any?>): Rig {
        val rig = Rig()
        if (settings.isNotEmpty()) rig.coordinator.updateSettings(mapOf(*settings))
        rig.armAndProtect()
        return rig
    }

    private fun Rig.flap(lossMs: Long, thenStableMs: Long) {
        emit(AnchorStatus.ABSENT)
        time.advance(lossMs)
        emit(AnchorStatus.PRESENT)
        time.advance(thenStableMs)
    }

    @Test
    fun defaultsKeepTheConfiguredGraceExactly() {
        val r = rig()
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(2_999)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun transientExtensionIsOptInAndBounded() {
        val r = rig("falseAlarmReduction" to true, "extensionMaxMs" to 2_000)
        r.flap(lossMs = 500, thenStableMs = 1_500)      // first loss: isolated, normal grace, recovers
        assertEquals(NativeProtectionState.PROTECTED, r.state)
        r.emit(AnchorStatus.ABSENT)                      // second loss: flapping after a stable period
        r.time.advance(4_999)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals("3 s grace + 2 s extension, then the alarm", NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun withoutOptInTheSameFlappingGetsNoExtension() {
        val r = rig()
        r.flap(500, 1_500)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun aSingleRealSeparationIsNeverExtended() {
        val r = rig("falseAlarmReduction" to true)
        r.time.advance(120_000)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun highSensitivityShortensTheGraceBecauseUnknownEvidenceIsNotLowRisk() {
        val r = rig("sensitivity" to "high", "graceSeconds" to 4)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(2_999)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals("4 s * 0.75 = 3 s", NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun theGraceDecisionIsExplainedInTelemetryAndSnapshot() {
        val r = rig("sensitivity" to "high", "graceSeconds" to 4)
        r.emit(AnchorStatus.ABSENT)
        val note = r.store.records.last { it.trigger == "grace_decision" }
        assertTrue(note.detail, note.detail.contains("graceMs=3000") && note.detail.contains("risk_medium_shortened_grace"))
        val snap = r.coordinator.snapshot()
        @Suppress("UNCHECKED_CAST")
        assertEquals(3_000L, (snap["graceDecision"] as Map<String, Any?>)["graceMs"])
        @Suppress("UNCHECKED_CAST")
        assertEquals("medium", (snap["risk"] as Map<String, Any?>)["level"])
    }

    @Test
    fun rssiIsOptionalAndFedThroughWhenPresent() {
        val r = rig()
        @Suppress("UNCHECKED_CAST")
        assertEquals("unavailable", (r.coordinator.snapshot()["signal"] as Map<String, Any?>)["capability"])
        for (i in 0 until 6) {
            r.emit(AnchorStatus.PRESENT, rssi = -60 - i * 6)
            r.time.advance(1_000)
        }
        @Suppress("UNCHECKED_CAST")
        val signal = r.coordinator.snapshot()["signal"] as Map<String, Any?>
        assertEquals("available", signal["capability"])
        assertEquals("weakening", signal["trend"])
    }

    @Test
    fun weakeningSignalIsClassifiedGradualAndStillAlarms() {
        val r = rig()
        for (v in listOf(-50, -52, -51, -75, -76, -77)) {
            r.emit(AnchorStatus.PRESENT, rssi = v)
            r.time.advance(1_000)
        }
        r.emit(AnchorStatus.ABSENT)
        @Suppress("UNCHECKED_CAST")
        val assessment = r.coordinator.snapshot()["assessment"] as Map<String, Any?>
        assertEquals("gradual", assessment["lossClass"])
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun invalidSettingsAreRejectedAndTheLastValidConfigurationStays() {
        val r = rig()
        try {
            r.coordinator.updateSettings(mapOf("graceSeconds" to 99, "sensitivity" to "x"))
            fail()
        } catch (e: ConfigRejectedException) {
            assertEquals(2, e.errors.size)
        }
        assertEquals(3, r.store.settings.graceSeconds)
        // HIGH + false-alarm reduction rejected by the final-value combination check too.
        r.coordinator.updateSettings(mapOf("falseAlarmReduction" to true))
        try {
            r.coordinator.updateSettings(mapOf("sensitivity" to "high"))
            fail()
        } catch (e: ConfigRejectedException) {
            assertEquals("falseAlarmReduction", e.errors.single().field)
        }
        assertEquals(Sensitivity.NORMAL, r.store.settings.sensitivity)
    }

    @Test
    fun configRevisionIncreasesWithEveryAcceptedWrite() {
        val r = rig()
        val before = r.store.settings.configRevision
        r.coordinator.updateSettings(mapOf("graceSeconds" to 4))
        r.coordinator.updateSettings(mapOf("graceSeconds" to 5))
        assertEquals(before + 2, r.store.settings.configRevision)
    }

    @Test
    fun changingGraceDuringAGraceOrAlarmNeverChangesTheRunningIncident() {
        val r = rig()
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(1_000)
        r.coordinator.updateSettings(mapOf("graceSeconds" to 15))
        r.time.advance(1_999)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, r.state)
        r.coordinator.updateSettings(mapOf("graceSeconds" to 1))
        assertEquals(NativeProtectionState.ALARM, r.state)
        assertTrue(r.alarm.active)
    }

    // ---- profiles

    @Test
    fun selectingAProfileChangesTheEffectiveGrace() {
        val r = rig()
        r.coordinator.selectProfile("home")        // 6 s
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(5_999)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun aProfileSwitchDuringGraceIsDeferredUntilTheIncidentEnds() {
        val r = rig()
        r.emit(AnchorStatus.ABSENT)
        r.coordinator.selectProfile("travel")
        assertEquals("not applied yet", null, r.coordinator.snapshot()["activeProfileId"])
        assertEquals("travel", r.coordinator.snapshot()["pendingProfileId"])
        r.emit(AnchorStatus.PRESENT)               // recovers inside the grace
        assertEquals(NativeProtectionState.PROTECTED, r.state)
        assertEquals("travel", r.coordinator.snapshot()["activeProfileId"])
        assertEquals(null, r.coordinator.snapshot()["pendingProfileId"])
    }

    @Test
    fun aProfileSwitchDuringAnAlarmNeverStopsOrChangesIt() {
        val r = rig()
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        r.coordinator.selectProfile("home")
        assertEquals(NativeProtectionState.ALARM, r.state)
        assertTrue(r.alarm.active)
        assertEquals(null, r.coordinator.snapshot()["activeProfileId"])
    }

    @Test
    fun leavingMaximumProtectionRequiresAuthentication() {
        val r = rig()
        r.coordinator.selectProfile("maximum")
        try {
            r.coordinator.selectProfile("home")
            fail()
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Authenticate"))
        }
        try {
            r.coordinator.selectProfile(null)
            fail()
        } catch (e: IllegalStateException) { }
        try {
            r.coordinator.deleteProfile("maximum")
            fail()
        } catch (e: Exception) { }
        r.coordinator.selectProfile("home", authenticated = true)
        assertEquals("home", r.coordinator.snapshot()["activeProfileId"])
    }

    @Test
    fun maximumProtectionUsesTheShortestGraceAndNoExtension() {
        val r = rig("falseAlarmReduction" to true)
        r.coordinator.selectProfile("maximum")
        r.flap(300, 1_500)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(1_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun customProfileCrudPersistsAcrossProcessRestart() {
        val r = rig()
        r.coordinator.saveProfile(null, "Cafe", 7, "low", true, 2_000)
        val id = (r.coordinator.snapshot()["profiles"] as List<*>).map { it as Map<*, *> }
            .first { it["name"] == "Cafe" }["id"] as String
        r.coordinator.selectProfile(id)
        r.restartProcess()
        assertEquals(id, r.coordinator.snapshot()["activeProfileId"])
        @Suppress("UNCHECKED_CAST")
        assertEquals(7, (r.coordinator.snapshot()["effectiveConfig"] as Map<String, Any?>)["graceSeconds"])
        r.coordinator.deleteProfile(id)
        assertEquals(null, r.coordinator.snapshot()["activeProfileId"])
    }

    @Test
    fun corruptedProfileStorageFallsBackToPlainSettings() {
        val r = Rig()
        r.store.saveBlob(ProtectionIntelligence.KEY_PROFILES, "{garbage")
        r.restartProcess()
        assertEquals(null, r.coordinator.snapshot()["activeProfileId"])
        @Suppress("UNCHECKED_CAST")
        assertEquals(3, (r.coordinator.snapshot()["effectiveConfig"] as Map<String, Any?>)["graceSeconds"])
    }

    // ---- adaptive

    @Test
    fun adaptiveLearningIsBoundedAndNeverLearnsFromAlarms() {
        val r = rig("falseAlarmReduction" to true, "adaptiveSensitivity" to true, "extensionMaxMs" to 2_000)
        // Five benign 2.8 s losses (recovered inside the 3 s grace) teach a 300 ms extension.
        repeat(5) { r.flap(2_800, 1_500) }
        assertEquals(5, r.coordinator.snapshot()["calibrationSamples"])
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_299)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, r.state)
        // The alarm itself was not learned from.
        assertEquals(5, r.coordinator.snapshot()["calibrationSamples"])
    }

    @Test
    fun adaptiveDoesNothingUntilEnoughEvidenceAndCanBeReset() {
        val r = rig("falseAlarmReduction" to true, "adaptiveSensitivity" to true)
        repeat(2) { r.flap(2_800, 1_500) }
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        assertEquals("no extension without >=5 samples", NativeProtectionState.ALARM, r.state)
        r.coordinator.resetAdaptiveCalibration()
        assertEquals(0, r.coordinator.snapshot()["calibrationSamples"])
    }

    @Test
    fun theWatchIsToldTheEffectiveBaseGrace() {
        val r = rig()
        r.coordinator.selectProfile("home")
        val armed = r.watch.sent.last { it["command"] == "ARMED" }
        assertEquals(6_000, armed["graceMs"])
        assertNotNull(armed["epoch"])
        assertFalse(r.watch.sent.isEmpty())
    }
}
