package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlApiTest {
    private val rig = Rig()
    private val api get() = ControlApi(rig.coordinator)

    private fun needsAuth(r: ControlResult, expected: AuthAction): ControlResult.NeedsAuth {
        assertTrue("expected NeedsAuth($expected) but $r", r is ControlResult.NeedsAuth)
        r as ControlResult.NeedsAuth
        assertEquals(expected, r.authAction)
        return r
    }

    @Test
    fun strengtheningSettingsNeedNoAuthentication() {
        val r = api.handle("updateSettings", mapOf("graceSeconds" to 2, "sensitivity" to "high"))
        assertTrue(r is ControlResult.Value)
        assertEquals(2, rig.store.settings.graceSeconds)
    }

    @Test
    fun weakeningSettingsNeedAuthenticationAndChangeNothingUntilItSucceeds() {
        val r = needsAuth(api.handle("updateSettings", mapOf("graceSeconds" to 9)), AuthAction.WEAKEN_SETTINGS)
        assertEquals(3, rig.store.settings.graceSeconds)
        r.action()
        assertEquals(9, rig.store.settings.graceSeconds)
    }

    @Test
    fun everyWeakeningSettingIsGated() {
        for (change in listOf(
            mapOf("sensitivity" to "low"), mapOf("falseAlarmReduction" to true), mapOf("adaptiveSensitivity" to true),
            mapOf("alarmClearPolicy" to "auto_clear"), mapOf("soundEnabled" to false), mapOf("vibrationEnabled" to false),
            mapOf("alarmVolumePercent" to 50),
        )) {
            needsAuth(api.handle("updateSettings", change), AuthAction.WEAKEN_SETTINGS)
        }
    }

    @Test
    fun invalidSettingsAreRejectedBeforeAnyAuthPrompt() {
        val e = runCatching { api.handle("updateSettings", mapOf("graceSeconds" to 99)) }.exceptionOrNull()
        assertTrue(e is ConfigRejectedException)
    }

    @Test
    fun disarmRequiresAuthenticationUnlessAlreadyOff() {
        assertTrue(api.handle("disarm", emptyMap()) is ControlResult.Value)
        rig.armAndProtect()
        val r = needsAuth(api.handle("disarm", emptyMap()), AuthAction.DISARM)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        r.action()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
    }

    @Test
    fun replacingTheTrustedDeviceNeedsAuthButTheFirstEnrollmentDoesNot() {
        rig.store.clearAnchor()
        assertTrue(api.handle("enrollAnchor", mapOf("id" to "garmin-1")) is ControlResult.Value)
        assertEquals("garmin-1", rig.store.anchorId())
        // Same device again: no prompt. A different one: prompt.
        assertTrue(api.handle("enrollAnchor", mapOf("id" to "garmin-1")) is ControlResult.Value)
        rig.store.saveAnchor("old", "Old")
        needsAuth(api.handle("enrollAnchor", mapOf("id" to "garmin-1")), AuthAction.CHANGE_ANCHOR)
    }

    @Test
    fun leavingMaximumProtectionNeedsAuth() {
        rig.coordinator.selectProfile("maximum")
        val r = needsAuth(api.handle("selectProfile", mapOf("id" to "home")), AuthAction.LEAVE_MAXIMUM)
        assertEquals("maximum", rig.coordinator.snapshot()["activeProfileId"])
        r.action()
        assertEquals("home", rig.coordinator.snapshot()["activeProfileId"])
        // Selecting any profile from a non-locked one is free.
        assertTrue(api.handle("selectProfile", mapOf("id" to "street")) is ControlResult.Value)
    }

    @Test
    fun weakeningTheActiveCustomProfileNeedsAuth() {
        api.handle("saveProfile", mapOf("name" to "Cafe", "graceSeconds" to 4, "sensitivity" to "normal", "falseAlarmReduction" to false, "extensionMaxMs" to 0))
        val id = (rig.coordinator.snapshot()["profiles"] as List<*>).map { it as Map<*, *> }.first { it["name"] == "Cafe" }["id"] as String
        rig.coordinator.selectProfile(id)
        needsAuth(
            api.handle("saveProfile", mapOf("id" to id, "name" to "Cafe", "graceSeconds" to 8, "sensitivity" to "normal", "falseAlarmReduction" to false, "extensionMaxMs" to 0)),
            AuthAction.WEAKEN_SETTINGS,
        )
        assertTrue(
            api.handle("saveProfile", mapOf("id" to id, "name" to "Cafe", "graceSeconds" to 2, "sensitivity" to "normal", "falseAlarmReduction" to false, "extensionMaxMs" to 0)) is ControlResult.Value,
        )
    }

    @Test
    fun automationChangesAreGatedOnceAutomationIsOn() {
        needsAuth(api.handle("configureAutoProfiles", mapOf("enabled" to true)), AuthAction.CHANGE_AUTOMATION).action()
        val rule = mapOf("id" to "r", "profileId" to "home", "kind" to "time_window", "startMinute" to 60, "endMinute" to 120)
        needsAuth(api.handle("saveRule", rule), AuthAction.CHANGE_AUTOMATION)
        needsAuth(api.handle("deleteRule", mapOf("id" to "r")), AuthAction.CHANGE_AUTOMATION)
        needsAuth(api.handle("configureAutoProfiles", mapOf("enabled" to false)), AuthAction.CHANGE_AUTOMATION).action()
        // Off again: editing rules is free (it cannot change enforcement).
        assertTrue(api.handle("saveRule", rule) is ControlResult.Value)
    }

    @Test
    fun unknownMethodsAreReportedNotIgnored() {
        assertEquals(ControlResult.Unknown("nope"), api.handle("nope", emptyMap()))
    }

    @Test
    fun theMatrixCoversEveryAuthActionExactlyWhereWeakeningIsPossible() {
        for ((name, req) in AuthorizationMatrix.requirements) {
            if (name.startsWith("settings.weaken") || name.startsWith("backup.") || name.startsWith("data.") ||
                name.startsWith("anchor.replace") || name == "disarm"
            ) assertEquals(name, AuthRequirement.STRONG, req)
        }
        assertEquals(AuthRequirement.NONE, AuthorizationMatrix.requirements["settings.strengthen"])
        assertEquals(AuthRequirement.NONE, AuthorizationMatrix.requirements["endFlightMode"])
    }

    // ---- AuthSession (stale / replay / cancellation)

    private val time = VirtualTime()

    @Test
    fun ticketIsSingleUse() {
        val s = AuthSession(time)
        val t = s.begin(AuthAction.DISARM)!!
        assertTrue(s.complete(t))
        assertFalse("replayed callback", s.complete(t))
    }

    @Test
    fun onlyOnePromptInFlightAndAbortFreesIt() {
        val s = AuthSession(time)
        val first = s.begin(AuthAction.DISARM)!!
        assertNull(s.begin(AuthAction.WEAKEN_SETTINGS))
        s.abort(first)
        assertNotNull(s.begin(AuthAction.WEAKEN_SETTINGS))
    }

    @Test
    fun expiredOrSupersededTicketsNeverComplete() {
        val s = AuthSession(time, ttlMs = 1_000)
        val old = s.begin(AuthAction.DISARM)!!
        time.advance(1_000)
        assertFalse("expired", s.complete(old))
        val fresh = s.begin(AuthAction.DISARM)!!
        assertFalse("stale ticket cannot complete a newer prompt", s.complete(old))
        assertTrue(s.complete(fresh))
    }
}
