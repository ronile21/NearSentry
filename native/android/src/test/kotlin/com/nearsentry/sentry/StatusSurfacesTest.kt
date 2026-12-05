package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusSurfacesTest {
    @Test
    fun protectedIsShownOnlyForTheProtectedStateWithoutFindings() {
        for (state in NativeProtectionState.values()) {
            val p = StatusPresentation.of(state, null, attention = false)
            assertEquals(state.name, state == NativeProtectionState.PROTECTED, p.trusted)
            if (state != NativeProtectionState.PROTECTED) assertFalse(p.label.equals("Protected", ignoreCase = true))
        }
        val warned = StatusPresentation.of(NativeProtectionState.PROTECTED, null, attention = true)
        assertFalse("a tamper finding must not look reassuring", warned.trusted)
        assertTrue(warned.label.contains("check"))
    }

    @Test
    fun flightDegradedAndAlarmAreNeverPresentedAsHealthy() {
        assertTrue(StatusPresentation.of(NativeProtectionState.FLIGHT, null, false).detail.contains("NOT monitored"))
        assertEquals("Not protected", StatusPresentation.of(NativeProtectionState.DEGRADED, "bluetooth_off", false).label)
        assertEquals("bluetooth_off", StatusPresentation.of(NativeProtectionState.DEGRADED, "bluetooth_off", false).detail)
        assertEquals("ALARM", StatusPresentation.of(NativeProtectionState.ALARM, null, false).label)
    }

    @Test
    fun coordinatorPublishesOnlyChangesToTheSurfaces() {
        val r = Rig()
        val seen = mutableListOf<StatusPresentation>()
        r.coordinator.setSurfaceListener { seen += it }
        assertEquals("immediately reports the current state", "Off", seen.single().label)
        r.armAndProtect()
        assertEquals("Protected", seen.last().label)
        val countBefore = seen.size
        r.coordinator.publishSnapshot()
        assertEquals("identical presentation is not re-published", countBefore, seen.size)
        r.emit(AnchorStatus.ABSENT)
        assertEquals("Watch lost", seen.last().label)
        r.time.advance(3_000)
        assertEquals("ALARM", seen.last().label)
    }

    @Test
    fun aTamperFindingTurnsTheSurfaceIntoAWarning() {
        val r = Rig()
        r.armAndProtect()
        val seen = mutableListOf<StatusPresentation>()
        r.coordinator.setSurfaceListener { seen += it }
        r.coordinator.onHealthTick()
        r.wallSeconds += 3_600 // the clock was set forward without real time passing: a tamper finding
        r.coordinator.onHealthTick()
        r.coordinator.publishSnapshot()
        assertNotNull(seen.lastOrNull { it.label.contains("check") })
    }
}
