package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProfilesConfigTest {
    private fun rejects(values: Map<String, Any?>, field: String) {
        val errors = ConfigValidator.validate(values)
        assertTrue("expected $field in $errors", errors.any { it.field == field })
    }

    // ---- 0.1.0.8 validation

    @Test
    fun boundsAreEnforcedAtBothEnds() {
        for (g in listOf(0, 16, -1, 1000)) rejects(mapOf("graceSeconds" to g), "graceSeconds")
        for (g in listOf(1, 15)) assertTrue(ConfigValidator.validate(mapOf("graceSeconds" to g)).isEmpty())
        rejects(mapOf("alarmVolumePercent" to 29), "alarmVolumePercent")
        rejects(mapOf("alarmVolumePercent" to 101), "alarmVolumePercent")
        rejects(mapOf("extensionMaxMs" to 5_001), "extensionMaxMs")
        rejects(mapOf("telemetryRetention" to 49), "telemetryRetention")
    }

    @Test
    fun nanInfinityFractionsAndWrongTypesAreRejected() {
        rejects(mapOf("graceSeconds" to Double.NaN), "graceSeconds")
        rejects(mapOf("graceSeconds" to Double.POSITIVE_INFINITY), "graceSeconds")
        rejects(mapOf("graceSeconds" to 3.5), "graceSeconds")
        rejects(mapOf("graceSeconds" to "3"), "graceSeconds")
        rejects(mapOf("soundEnabled" to "yes"), "soundEnabled")
        rejects(mapOf("sensitivity" to "extreme"), "sensitivity")
        rejects(mapOf("sensitivity" to null), "sensitivity")
        rejects(mapOf("alarmClearPolicy" to "whatever"), "alarmClearPolicy")
    }

    @Test
    fun highSensitivityConflictsWithFalseAlarmReduction() {
        rejects(mapOf("sensitivity" to "high", "falseAlarmReduction" to true), "falseAlarmReduction")
        assertTrue(ConfigValidator.validate(mapOf("sensitivity" to "high", "falseAlarmReduction" to false)).isEmpty())
    }

    @Test
    fun unknownKeysAreIgnoredAndRequireValidThrowsStructuredErrors() {
        assertTrue(ConfigValidator.validate(mapOf("somethingNew" to 1)).isEmpty())
        try {
            ConfigValidator.requireValid(mapOf("graceSeconds" to 99, "sensitivity" to "x"))
            fail("expected rejection")
        } catch (e: ConfigRejectedException) {
            assertEquals(setOf("graceSeconds", "sensitivity"), e.errors.map { it.field }.toSet())
        }
    }

    private val base = SentrySettings(true, 3, true, true, 250, false)

    @Test
    fun onlyWeakeningChangesAreClassifiedAsWeakening() {
        assertFalse(ConfigValidator.weakens(base, base))
        assertFalse(ConfigValidator.weakens(base, base.copy(graceSeconds = 2)))
        assertFalse(ConfigValidator.weakens(base, base.copy(sensitivity = Sensitivity.HIGH)))
        assertFalse(ConfigValidator.weakens(base, base.copy(alarmVolumePercent = 100)))
        assertTrue(ConfigValidator.weakens(base, base.copy(graceSeconds = 4)))
        assertTrue(ConfigValidator.weakens(base, base.copy(sensitivity = Sensitivity.LOW)))
        assertTrue(ConfigValidator.weakens(base, base.copy(falseAlarmReduction = true)))
        assertTrue(ConfigValidator.weakens(base, base.copy(adaptiveSensitivity = true)))
        assertTrue(ConfigValidator.weakens(base, base.copy(alarmClearPolicy = AlarmClearPolicy.AUTO_CLEAR)))
        assertTrue(ConfigValidator.weakens(base, base.copy(soundEnabled = false)))
        assertTrue(ConfigValidator.weakens(base, base.copy(vibrationEnabled = false)))
        assertTrue(ConfigValidator.weakens(base, base.copy(alarmVolumePercent = 60)))
    }

    // ---- 0.1.0.9 profiles

    @Test
    fun builtInsAreFixedAndMaximumIsLocked() {
        assertEquals(
            listOf("home", "office", "gym", "street", "travel", "maximum"),
            BuiltInProfiles.all.map { it.id },
        )
        val max = BuiltInProfiles.byId("maximum")!!
        assertTrue(max.locked)
        assertEquals(1, max.graceSeconds)
        assertEquals(Sensitivity.HIGH, max.sensitivity)
        assertFalse(max.falseAlarmReduction)
        // No built-in profile may carry an invalid value.
        for (p in BuiltInProfiles.all) {
            assertTrue(p.id, ConfigValidator.validate(mapOf("graceSeconds" to p.graceSeconds, "sensitivity" to p.sensitivity.name)).isEmpty())
            if (p.sensitivity == Sensitivity.HIGH) assertFalse(p.id, p.falseAlarmReduction)
        }
    }

    @Test
    fun crudWithUniquenessAndLimits() {
        var book = ProfileBook()
        book = book.create("Cafe", 5, Sensitivity.NORMAL, false, 3000, id = "c1")
        assertEquals("Cafe", book.find("c1")!!.name)
        try {
            book.create("cafe", 4, Sensitivity.NORMAL, false, 3000)
            fail("duplicate name")
        } catch (e: ProfileException) {
            assertEquals("duplicate", e.code)
        }
        try {
            book.create("Home", 4, Sensitivity.NORMAL, false, 3000)
            fail("duplicate of built-in")
        } catch (e: ProfileException) {
            assertEquals("duplicate", e.code)
        }
        for (bad in listOf("", "   ", "x".repeat(25))) {
            try {
                book.create(bad, 4, Sensitivity.NORMAL, false, 3000)
                fail("name")
            } catch (e: ProfileException) {
                assertEquals("name", e.code)
            }
        }
        try {
            book.create("Bad", 99, Sensitivity.NORMAL, false, 3000)
            fail("range")
        } catch (e: ConfigRejectedException) {
            assertEquals("graceSeconds", e.errors.single().field)
        }
        book = book.update("c1", "Cafe 2", 6, Sensitivity.LOW, true, 2000)
        assertEquals(6, book.find("c1")!!.graceSeconds)
        // The same name is allowed when editing the profile itself.
        book = book.update("c1", "Cafe 2", 7, Sensitivity.LOW, true, 2000)
        assertEquals(7, book.find("c1")!!.graceSeconds)
        try {
            book.update("home", "X", 3, Sensitivity.NORMAL, false, 0)
            fail("built-in edit")
        } catch (e: ProfileException) {
            assertEquals("not_found", e.code)
        }
        var many = ProfileBook()
        repeat(ProfileBook.MAX_CUSTOM) { many = many.create("p$it", 3, Sensitivity.NORMAL, false, 0) }
        try {
            many.create("one more", 3, Sensitivity.NORMAL, false, 0)
            fail("limit")
        } catch (e: ProfileException) {
            assertEquals("limit", e.code)
        }
    }

    @Test
    fun deletingTheActiveProfileFallsBackToPlainSettings() {
        val book = ProfileBook().create("A", 5, Sensitivity.NORMAL, false, 0, "a").select("a")
        assertEquals("a", book.active()?.id)
        val after = book.delete("a")
        assertNull(after.activeId)
        assertNull(after.active())
    }

    @Test
    fun selectingAnUnknownProfileIsRejected() {
        try {
            ProfileBook().select("nope")
            fail()
        } catch (e: ProfileException) {
            assertEquals("not_found", e.code)
        }
    }

    @Test
    fun jsonRoundTripAndCorruptionAreSafe() {
        val book = ProfileBook().create("Cafe", 5, Sensitivity.LOW, true, 2000, "c1").select("c1")
        val back = ProfileBook.fromJson(book.toJson())
        assertEquals(book.custom, back.custom)
        assertEquals("c1", back.activeId)

        for (bad in listOf(null, "", "{", "[]", """{"version":9}""")) {
            assertEquals(ProfileBook(), ProfileBook.fromJson(bad))
        }
        // Out-of-range values are clamped, ids colliding with built-ins and dangling active ids are dropped.
        val raw = """{"version":1,"activeId":"ghost","custom":[
            {"id":"x","name":"X","graceSeconds":999,"sensitivity":"nonsense","extensionMaxMs":99999},
            {"id":"home","name":"Fake","graceSeconds":1,"sensitivity":"low"}]}"""
        val loaded = ProfileBook.fromJson(raw)
        assertEquals(1, loaded.custom.size)
        assertEquals(15, loaded.custom[0].graceSeconds)
        assertEquals(Sensitivity.NORMAL, loaded.custom[0].sensitivity)
        assertEquals(5_000, loaded.custom[0].extensionMaxMs)
        assertNull(loaded.activeId)
    }

    @Test
    fun effectiveConfigUsesTheProfileButKeepsGlobalPolicies() {
        val settings = base.copy(
            alarmClearPolicy = AlarmClearPolicy.REQUIRE_AUTH,
            adaptiveSensitivity = true,
        )
        val plain = EffectiveConfig.resolve(settings, null)
        assertEquals(3, plain.graceSeconds)
        assertNull(plain.profileId)

        val home = EffectiveConfig.resolve(settings, BuiltInProfiles.byId("home"))
        assertEquals(6, home.graceSeconds)
        assertEquals("home", home.profileId)
        assertTrue(home.adaptiveSensitivity)

        val max = EffectiveConfig.resolve(settings, BuiltInProfiles.byId("maximum"))
        assertFalse("locked profiles never adapt", max.adaptiveSensitivity)
        assertEquals(1, max.graceSeconds)
    }
}
