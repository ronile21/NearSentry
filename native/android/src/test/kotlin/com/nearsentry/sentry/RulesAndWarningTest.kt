package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RulesAndWarningTest {
    private val profiles = ProfileBook()
    private val home = ProfileRule("r-home", "home", RuleKind.GEOFENCE, 32.0853, 34.7818, 200, priority = 10)
    private val night = ProfileRule("r-night", "travel", RuleKind.TIME_WINDOW, startMinute = 22 * 60, endMinute = 6 * 60, priority = 5)

    private fun fix(lat: Double, lon: Double, acc: Float = 20f, ageMs: Long = 0, now: Long = 1_000_000) =
        LocationFix(lat, lon, acc, now - ageMs, "network")

    private fun eval(
        e: RuleEvaluator, nowMs: Long, fix: LocationFix?, book: RuleBook, current: String? = null,
        minute: Int = 12 * 60, locked: Boolean = false, manual: Boolean = false,
    ) = e.evaluate(nowMs, 1_000_000, fix, minute, 0, book, current, locked, manual)

    private val book = RuleBook(true, null, listOf(home, night))

    @Test
    fun automationIsOffByDefaultAndOffMeansNoChange() {
        val e = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        val s = eval(e, 0, fix(32.0853, 34.7818), RuleBook(false, null, listOf(home)))
        assertFalse(s.change)
        assertEquals("automation_off", s.reason)
    }

    @Test
    fun geofenceMatchSelectsItsProfileAfterTheDebounce() {
        val e = RuleEvaluator(debounceMs = 60_000, cooldownMs = 0)
        val inside = fix(32.0853, 34.7818)
        assertFalse(eval(e, 0, inside, book).change)
        assertFalse(eval(e, 59_999, inside, book).change)
        val s = eval(e, 60_000, inside, book)
        assertTrue(s.change)
        assertEquals("home", s.target)
        assertEquals("rule:r-home", s.reason)
    }

    @Test
    fun oscillatingAcrossTheEdgeNeverSwitches() {
        val e = RuleEvaluator(debounceMs = 60_000, cooldownMs = 0)
        val inside = fix(32.0853, 34.7818)
        val outside = fix(32.2, 34.9)
        var t = 0L
        repeat(20) {
            assertFalse(eval(e, t, if (it % 2 == 0) inside else outside, RuleBook(true, null, listOf(home))).change)
            t += 30_000
        }
    }

    @Test
    fun cooldownBlocksARapidSecondSwitch() {
        val e = RuleEvaluator(debounceMs = 0, cooldownMs = 600_000)
        assertTrue(eval(e, 0, fix(32.0853, 34.7818), book).change)
        // Left home immediately: candidate is the fallback (null), but the cooldown holds.
        val s = eval(e, 1_000, fix(10.0, 10.0), book, current = "home")
        assertFalse(s.change)
        assertTrue(s.reason.startsWith("cooldown"))
        assertTrue(eval(e, 700_000, fix(10.0, 10.0), book, current = "home").change)
    }

    @Test
    fun priorityDecidesOverlappingRules() {
        val e = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        // Night time AND at home: home (priority 10) beats night (5).
        val s = eval(e, 0, fix(32.0853, 34.7818), book, minute = 23 * 60)
        assertEquals("home", s.target)
        // Night time elsewhere: the time window applies (wraps midnight).
        val e2 = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        assertEquals("travel", eval(e2, 0, fix(10.0, 10.0), book, minute = 2 * 60).target)
    }

    @Test
    fun staleOrInaccurateLocationUsesTheFallbackNotAGuess() {
        val withFallback = book.copy(fallbackProfileId = "street")
        val e = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        val stale = eval(e, 0, fix(32.0853, 34.7818, ageMs = 16 * 60_000), withFallback)
        assertEquals("street", stale.target)
        assertEquals("location_unavailable_fallback", stale.reason)
        val e2 = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        val inaccurate = eval(e2, 0, fix(32.0853, 34.7818, acc = 900f), withFallback)
        assertEquals("street", inaccurate.target)
        val e3 = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        assertEquals("street", eval(e3, 0, null, withFallback).target)
    }

    @Test
    fun manualOverrideAndLockedProfileAreNeverOverruled() {
        val e = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        assertEquals("manual_override", eval(e, 0, fix(32.0853, 34.7818), book, manual = true).reason)
        val s = eval(e, 0, fix(32.0853, 34.7818), book, current = "maximum", locked = true)
        assertFalse(s.change)
        assertEquals("locked_profile_stays", s.reason)
    }

    @Test
    fun daysMaskRestrictsTimeWindows() {
        val weekdaysOnly = night.copy(daysMask = 0b0011111)
        val e = RuleEvaluator(debounceMs = 0, cooldownMs = 0)
        val saturday = e.evaluate(0, 1_000_000, null, 23 * 60, 5, RuleBook(true, null, listOf(weekdaysOnly)), null, false, false)
        assertFalse(saturday.change)
    }

    @Test
    fun distanceIsAccurateEnoughForGeofences() {
        // 0.001 deg latitude is ~111 m.
        val d = RuleEvaluator.distanceM(32.0, 34.0, 32.001, 34.0)
        assertTrue(d in 105.0..117.0)
    }

    @Test
    fun ruleValidationAndPersistence() {
        for (bad in listOf(
            home.copy(profileId = "ghost"), home.copy(priority = 101), home.copy(daysMask = 0),
            home.copy(latitude = 91.0), home.copy(longitude = Double.NaN), home.copy(radiusM = 10),
            home.copy(radiusM = 9_000), night.copy(startMinute = 10, endMinute = 10), night.copy(endMinute = 2000),
        )) {
            try {
                RuleBook().upsert(bad, profiles)
                fail(bad.toString())
            } catch (_: RuleException) {
            }
        }
        val saved = RuleBook(true, "street").upsert(home, profiles).upsert(night, profiles)
        assertEquals(saved, RuleBook.fromJson(saved.toJson()))
        for (corrupt in listOf(null, "", "{", """{"version":7}""")) assertEquals(RuleBook(), RuleBook.fromJson(corrupt))
        var many = RuleBook()
        repeat(RuleBook.MAX_RULES) { many = many.upsert(home.copy(id = "r$it"), profiles) }
        try {
            many.upsert(home.copy(id = "x"), profiles)
            fail()
        } catch (e: RuleException) {
            assertEquals("limit", e.code)
        }
    }

    // ---- 0.1.0.11 early warning policy

    private val stable = SignalState.UNAVAILABLE

    @Test
    fun noWarningWithoutEvidenceOrOutsideProtected() {
        val p = EarlyWarningPolicy()
        assertNull(p.evaluate(0, true, stable, 0))
        assertNull(p.evaluate(0, false, stable, 5))
    }

    @Test
    fun flappingTriggersAWarningAndIsRateLimited() {
        val p = EarlyWarningPolicy(minIntervalMs = 30_000)
        val w = p.evaluate(1_000, true, stable, 2)
        assertEquals("link_unstable", w!!.reason)
        assertEquals(10_000, w.remainingMs(1_000))
        assertEquals(0, w.remainingMs(11_000))
        assertNull(p.evaluate(20_000, true, stable, 3))
        assertNotNull(p.evaluate(31_001, true, stable, 3))
    }

    @Test
    fun weakeningOrPoorSignalWarnsWhenSignalExists() {
        val weak = SignalState(SignalCapability.AVAILABLE, SignalQuality.FAIR, SignalTrend.WEAKENING, -80.0, 100, 9, 0)
        assertEquals("signal_weakening", EarlyWarningPolicy().evaluate(0, true, weak, 0)!!.reason)
        val poor = weak.copy(quality = SignalQuality.POOR, trend = SignalTrend.STABLE)
        assertEquals("signal_poor", EarlyWarningPolicy().evaluate(0, true, poor, 0)!!.reason)
    }
}

/** 0.1.0.10 / 0.1.0.11 through the real coordinator. */
class AutoProfileAndWarningIntegrationTest {
    private val homeFix = LocationFix(32.0853, 34.7818, 20f, 0, "network")

    private fun rig(): Rig {
        val r = Rig(startEpochSeconds = 1_000_000)
        r.armAndProtect()
        return r
    }

    private fun Rig.tick(times: Int, everyMs: Long = 30_000) = repeat(times) {
        time.advance(everyMs)
        wallSeconds += everyMs / 1000
        location.fix = location.fix?.copy(timeEpochMs = wallSeconds * 1000)
        coordinator.onHealthTick()
    }

    @Test
    fun enteringAGeofenceSelectsTheProfileOnTheHealthTick() {
        val r = rig()
        r.coordinator.saveRule(
            mapOf("id" to "h", "profileId" to "home", "kind" to "geofence", "latitude" to 32.0853, "longitude" to 34.7818, "radiusM" to 200),
        )
        r.coordinator.configureAutoProfiles(true, null)
        r.location.fix = homeFix.copy(timeEpochMs = r.wallSeconds * 1000)
        r.tick(6)
        assertEquals("home", r.coordinator.snapshot()["activeProfileId"])
        assertEquals(NativeProtectionState.PROTECTED, r.state)
    }

    @Test
    fun aManualChoiceSuspendsAutomationUntilResumed() {
        val r = rig()
        r.coordinator.saveRule(
            mapOf("id" to "h", "profileId" to "home", "kind" to "geofence", "latitude" to 32.0853, "longitude" to 34.7818, "radiusM" to 200),
        )
        r.coordinator.configureAutoProfiles(true, null)
        r.coordinator.selectProfile("street")
        r.location.fix = homeFix.copy(timeEpochMs = r.wallSeconds * 1000)
        r.tick(10)
        assertEquals("street", r.coordinator.snapshot()["activeProfileId"])
        r.coordinator.resumeAutomaticProfiles()
        r.tick(6)
        assertEquals("home", r.coordinator.snapshot()["activeProfileId"])
    }

    @Test
    fun automationNeverRunsDuringAnIncidentAndNeverTouchesArmedState() {
        val r = rig()
        r.coordinator.saveRule(
            mapOf("id" to "h", "profileId" to "home", "kind" to "geofence", "latitude" to 32.0853, "longitude" to 34.7818, "radiusM" to 200),
        )
        r.coordinator.configureAutoProfiles(true, null)
        r.location.fix = homeFix.copy(timeEpochMs = r.wallSeconds * 1000)
        r.emit(AnchorStatus.ABSENT)
        r.coordinator.onHealthTick()
        assertNull(r.coordinator.snapshot()["activeProfileId"])
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
        assertTrue(r.store.armedIntended())
    }

    @Test
    fun maximumProtectionIsNotLeftByAutomation() {
        val r = rig()
        r.coordinator.selectProfile("maximum")
        r.coordinator.saveRule(
            mapOf("id" to "h", "profileId" to "home", "kind" to "geofence", "latitude" to 32.0853, "longitude" to 34.7818, "radiusM" to 200),
        )
        r.coordinator.configureAutoProfiles(true, null)
        r.location.fix = homeFix.copy(timeEpochMs = r.wallSeconds * 1000)
        r.tick(12)
        assertEquals("maximum", r.coordinator.snapshot()["activeProfileId"])
    }

    @Test
    fun flappingSendsABestEffortWarningWithoutAffectingTheAlarmDeadline() {
        val r = rig()
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(500)
        r.emit(AnchorStatus.PRESENT)
        r.time.advance(1_500)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(500)
        r.emit(AnchorStatus.PRESENT)   // second loss recovered: link_unstable
        val warn = r.watch.sent.lastOrNull { it["command"] == "WARN" }
        assertNotNull(warn)
        assertEquals("link_unstable", warn!!["reason"])
        assertEquals(10_000L, warn["warnMs"])
        assertFalse("WARN is not a tracked/acknowledged command", "WARN" in WatchProtocol.RELIABLE_COMMANDS)
        @Suppress("UNCHECKED_CAST")
        assertEquals("link_unstable", (r.coordinator.snapshot()["earlyWarning"] as Map<String, Any?>)["reason"])
        // Warning delivery failure does not change the separation behaviour.
        r.watch.sendStatus = "watch:message_failure"
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
    }

    @Test
    fun warningsAreRateLimitedAndClearedWhenTheStateChanges() {
        val r = rig()
        repeat(3) {
            r.emit(AnchorStatus.ABSENT)
            r.time.advance(300)
            r.emit(AnchorStatus.PRESENT)
            r.time.advance(1_500)
        }
        assertEquals(1, r.watch.sent.count { it["command"] == "WARN" })
        r.emit(AnchorStatus.ABSENT)
        assertNull(r.coordinator.snapshot()["earlyWarning"])
    }
}
