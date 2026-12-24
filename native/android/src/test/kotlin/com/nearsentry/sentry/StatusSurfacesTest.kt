package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class StatusSurfacesTest {
    @Test
    fun protectedIsShownOnlyForTheProtectedStateWithoutFindings() {
        for (state in NativeProtectionState.values()) {
            val p = StatusPresentation.of(state, attention = false)
            assertEquals(state.name, state == NativeProtectionState.PROTECTED, p.trusted)
            if (state != NativeProtectionState.PROTECTED) assertNotEquals(R.string.ns_state_protected, p.label)
        }
        val warned = StatusPresentation.of(NativeProtectionState.PROTECTED, attention = true)
        assertFalse("a tamper finding must not look reassuring", warned.trusted)
        assertEquals(R.string.ns_state_check, warned.label)
    }

    @Test
    fun flightDegradedAndAlarmAreNeverPresentedAsHealthy() {
        assertEquals(R.string.ns_state_flight_about, StatusPresentation.of(NativeProtectionState.FLIGHT, false).detail)
        assertEquals(R.string.ns_state_degraded, StatusPresentation.of(NativeProtectionState.DEGRADED, false).label)
        assertEquals(R.string.ns_state_alarm, StatusPresentation.of(NativeProtectionState.ALARM, false).label)
    }

    @Test
    fun coordinatorPublishesOnlyChangesToTheSurfaces() {
        val r = Rig()
        val seen = mutableListOf<StatusPresentation>()
        r.coordinator.setSurfaceListener { seen += it }
        assertEquals("immediately reports the current state", R.string.ns_state_off, seen.single().label)
        r.armAndProtect()
        assertEquals(R.string.ns_state_protected, seen.last().label)
        val countBefore = seen.size
        r.coordinator.publishSnapshot()
        assertEquals("identical presentation is not re-published", countBefore, seen.size)
        r.emit(AnchorStatus.ABSENT)
        assertEquals(R.string.ns_state_lost, seen.last().label)
        r.time.advance(3_000)
        assertEquals(R.string.ns_state_alarm, seen.last().label)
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
        assertNotNull(seen.lastOrNull { it.label == R.string.ns_state_check })
    }
}
