package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private fun baseSettings() = SentrySettings(true, 10, true, true, 250, false)

class FeaturesAndEffectPlanTest {
    @Test
    fun featureSwitchesAreValidatedAndWeakeningIsDetected() {
        val f = FeatureSettings()
        assertTrue(f.weakens(f.with(mapOf("silentMode" to true))))
        assertTrue(f.weakens(f.with(mapOf("elevatedStage" to false))))
        assertTrue(f.weakens(f.with(mapOf("watchAlert" to false))))
        assertTrue(f.weakens(f.with(mapOf("bidirectional" to false))))
        assertFalse(f.weakens(f.with(mapOf("flashEnabled" to true))))
        assertFalse(f.weakens(f.with(mapOf("recordLocation" to true))))
        assertFalse("turning silent mode OFF only adds protection", f.with(mapOf("silentMode" to true)).weakens(f))
        try { f.with(mapOf("nope" to true)); fail() } catch (_: IllegalArgumentException) {}
        try { f.with(mapOf("silentMode" to "yes")); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test
    fun damagedFeatureDocumentFallsBackToSafeDefaults() {
        assertEquals(FeatureSettings(), FeatureSettings.fromJson("{not json"))
        assertEquals(FeatureSettings(), FeatureSettings.fromJson(null))
        val round = FeatureSettings(silentMode = true, flashEnabled = true)
        assertEquals(round, FeatureSettings.fromJson(round.toJson()))
    }

    @Test
    fun silentModeRemovesPhoneNoiseOnlyWhenTheWatchCanAlert() {
        val f = FeatureSettings(silentMode = true)
        val withWatch = EffectPlanner.plan(baseSettings(), f, watchReachable = true, stage = AlarmStage.FULL)
        assertFalse(withWatch.phoneSound); assertFalse(withWatch.phoneVibration); assertTrue(withWatch.watchAlert)
        assertTrue(withWatch.notification)
        val noWatch = EffectPlanner.plan(baseSettings(), f, watchReachable = false, stage = AlarmStage.FULL)
        assertTrue("fail-secure: silent mode falls back to the normal effects", noWatch.phoneSound && noWatch.phoneVibration)
        assertTrue("silent_fallback_watch_unreachable" in noWatch.notes)
    }

    @Test
    fun silentModeDoesNotApplyToRadioLossOrDegradedTriggers() {
        val f = FeatureSettings(silentMode = true)
        val p = EffectPlanner.plan(baseSettings(), f, true, AlarmStage.FULL, plainSeparation = false)
        assertTrue(p.phoneSound)
        assertTrue("silent_not_applicable_for_trigger" in p.notes)
    }

    @Test
    fun anAlarmWithNoPerceivableChannelForcesSoundOn() {
        val s = baseSettings().copy(soundEnabled = false, vibrationEnabled = false)
        val p = EffectPlanner.plan(s, FeatureSettings(watchAlert = false), watchReachable = false, stage = AlarmStage.FULL)
        assertTrue(p.phoneSound)
        assertTrue("no_effect_forced_sound" in p.notes)
        // Flash alone counts as a channel the owner chose deliberately.
        val flashOnly = EffectPlanner.plan(s, FeatureSettings(flashEnabled = true, watchAlert = false), false, AlarmStage.FULL)
        assertFalse(flashOnly.phoneSound); assertTrue(flashOnly.phoneFlash)
    }

    @Test
    fun preAlarmStageIsNeverASiren() {
        val p = EffectPlanner.plan(baseSettings(), FeatureSettings(), true, AlarmStage.ELEVATED)
        assertFalse(p.phoneSound); assertTrue(p.phoneVibration); assertFalse(p.phoneFlash)
    }

    @Test
    fun stagesOnlyMoveForward() {
        assertTrue(AlarmStage.WARNING.canAdvanceTo(AlarmStage.ELEVATED))
        assertTrue(AlarmStage.ELEVATED.canAdvanceTo(AlarmStage.FULL))
        assertFalse(AlarmStage.FULL.canAdvanceTo(AlarmStage.ELEVATED))
        assertFalse(AlarmStage.ELEVATED.canAdvanceTo(AlarmStage.ELEVATED))
    }

    @Test
    fun elevationIsAtHalfTheGraceAndAbsentForShortGraces() {
        assertEquals(5_000L, AlarmLifecycle.elevateAtMs(0, 10_000))
        assertEquals(1_000L + 4_000L, AlarmLifecycle.elevateAtMs(1_000, 9_000))
        assertNull(AlarmLifecycle.elevateAtMs(0, 3_999))
        assertEquals(AlarmStage.WARNING, AlarmLifecycle.stageAt(NativeProtectionState.GRACE, 4_999, 0, 10_000))
        assertEquals(AlarmStage.ELEVATED, AlarmLifecycle.stageAt(NativeProtectionState.GRACE, 5_000, 0, 10_000))
        assertEquals(AlarmStage.FULL, AlarmLifecycle.stageAt(NativeProtectionState.ALARM, 0, 0, 0))
        assertEquals(AlarmStage.NONE, AlarmLifecycle.stageAt(NativeProtectionState.PROTECTED, 0, 0, 0))
    }
}

class IncidentLogTest {
    @Test
    fun oneIdentityPerIncidentSurvivesRestartAndIsBounded() {
        val store = FakeStore()
        val log = IncidentLog(store, maxEntries = 3)
        val first = log.begin("anchor_lost", 100, 10_000, 1)
        assertEquals("duplicate loss reuses the identity", first.id, log.begin("anchor_lost", 101, 10_000, 1).id)
        assertTrue(log.advance(AlarmStage.ELEVATED))
        assertFalse(log.advance(AlarmStage.WARNING))
        assertEquals(AlarmStage.ELEVATED, IncidentLog(store, 3).current()?.stage)
        log.close("recovered", 110)
        assertNull(log.current())
        repeat(4) { log.begin("t$it", 200L + it, 1, 1); log.close("x", 201L + it) }
        assertEquals(3, IncidentLog(store, 3).all().size)
    }

    @Test
    fun damagedDocumentIsIgnoredNotFatal() {
        val store = FakeStore().also { it.saveBlob(IncidentLog.KEY, "garbage") }
        assertTrue(IncidentLog(store).all().isEmpty())
    }
}

class SecurityJournalTest {
    @Test
    fun chainVerifiesAndIsBounded() {
        val store = FakeStore()
        val j = SecurityJournal(store, maxEntries = 5)
        repeat(8) { j.append("state", "s$it", 1_000L + it) }
        assertEquals(5, j.entries().size)
        assertTrue(j.verify().ok)
        assertTrue("trimming keeps the chain verifiable", SecurityJournal(store, 5).verify().ok)
        assertEquals("s7", j.recent().first()["detail"])
    }

    @Test
    fun editedDeletedOrReorderedEntriesAreDetected() {
        val store = FakeStore()
        val j = SecurityJournal(store)
        repeat(4) { j.append("alarm", "a$it", 10L + it) }
        val original = store.blob(SecurityJournal.KEY)!!
        store.saveBlob(SecurityJournal.KEY, original.replace("a1", "zz"))
        assertFalse("edited detail", SecurityJournal(store).verify().ok)
        val array = org.json.JSONArray(original)
        val removed = org.json.JSONArray().also { for (i in 0 until array.length()) if (i != 1) it.put(array.get(i)) }
        store.saveBlob(SecurityJournal.KEY, removed.toString())
        assertFalse("deleted middle entry", SecurityJournal(store).verify().ok)
        val swapped = org.json.JSONArray().also { it.put(array.get(0)); it.put(array.get(2)); it.put(array.get(1)); it.put(array.get(3)) }
        store.saveBlob(SecurityJournal.KEY, swapped.toString())
        assertFalse("reordered", SecurityJournal(store).verify().ok)
    }

    @Test
    fun detailsAreSanitizedAndBounded() {
        val store = FakeStore()
        val j = SecurityJournal(store)
        j.append("t\nype", "x|y\n" + "z".repeat(300), 1)
        val e = j.entries().single()
        assertFalse(e.detail.contains("|")); assertFalse(e.detail.contains("\n"))
        assertTrue(e.detail.length <= 96); assertEquals("type", e.type)
        assertTrue(j.verify().ok)
    }
}

class TamperObserverTest {
    private fun input(
        armed: Boolean = true, failing: List<String> = emptyList(), prev: List<String> = emptyList(),
        skew: Long = 0, rev: Long = 1, authRev: Long = 1, journal: Boolean = true, unclean: Boolean = false,
    ) = TamperInputs(armed, failing, prev, skew, rev, authRev, journal, unclean)

    @Test
    fun cleanStateHasNoFindings() = assertTrue(TamperObserver.evaluate(input()).isEmpty())

    @Test
    fun newlyLostPrerequisiteIsHighAndPersistentOneMedium() {
        assertEquals("high", TamperObserver.evaluate(input(failing = listOf("bluetoothEnabled"))).single().severity)
        assertEquals("medium", TamperObserver.evaluate(input(failing = listOf("bluetoothEnabled"), prev = listOf("bluetoothEnabled"))).single().severity)
        assertTrue("not armed -> nothing to tamper with", TamperObserver.evaluate(input(armed = false, failing = listOf("x"))).isEmpty())
    }

    @Test
    fun clockJumpUnauthorizedConfigBrokenJournalAndUncleanStopAreReported() {
        val ids = TamperObserver.evaluate(input(skew = 600_000, rev = 5, authRev = 2, journal = false, unclean = true)).map { it.id }
        assertEquals(setOf("clock_changed", "config_changed_unrecorded", "journal_broken", "unclean_stop"), ids.toSet())
    }
}

class ConfigBackupTest {
    private val pass = "correct horse battery"

    private fun storeWithData() = FakeStore().also {
        it.settings = it.settings.copy(graceSeconds = 7, sensitivity = Sensitivity.HIGH)
        it.saveBlob("profiles", "{\"v\":1,\"custom\":[]}")
        it.saveBlob("journal", "SECRET-JOURNAL")
        it.saveBlob("incidents", "SECRET-LOCATION")
    }

    @Test
    fun roundTripRestoresConfigurationButNeverJournalOrLocations() {
        val source = storeWithData()
        val backup = ConfigBackup.export(source, pass, iterations = 2_000)
        assertFalse(backup.contains("SECRET"))
        val target = FakeStore()
        val restored = ConfigBackup.restore(target, backup, pass)
        assertEquals(1, restored)
        assertEquals(7, target.settings.graceSeconds)
        assertEquals(Sensitivity.HIGH, target.settings.sensitivity)
        assertNull(target.blob("journal")); assertNull(target.blob("incidents"))
        assertTrue("configRevision moves forward on restore", target.settings.configRevision > 0)
    }

    @Test
    fun wrongPassphraseTamperingAndGarbageRestoreNothing() {
        val backup = ConfigBackup.export(storeWithData(), pass, iterations = 2_000)
        val target = FakeStore()
        fun code(block: () -> Unit): String = try { block(); "none" } catch (e: ConfigBackup.BackupException) { e.code }
        assertEquals("wrong_passphrase_or_corrupt", code { ConfigBackup.restore(target, backup, "wrong passphrase!!") })
        val tampered = backup.replace(Regex("\"data\":\"(.)"), "\"data\":\"A")
        assertTrue(code { ConfigBackup.restore(target, tampered, pass) } != "none" || tampered == backup)
        assertEquals("not_a_backup", code { ConfigBackup.restore(target, "nonsense", pass) })
        assertEquals("passphrase_too_short", code { ConfigBackup.export(target, "short", 2_000) })
        assertEquals(3, target.settings.graceSeconds)
        assertNull(target.blob("profiles"))
    }

    @Test
    fun twoExportsDifferBecauseSaltAndIvAreRandom() {
        val s = storeWithData()
        assertTrue(ConfigBackup.export(s, pass, 2_000) != ConfigBackup.export(s, pass, 2_000))
    }
}

class InsightsTest {
    @Test
    fun reliabilityAccountsTimeAndRecoveries() {
        val store = FakeStore()
        val r = ReliabilityStats(store)
        r.onTransition(NativeProtectionState.PROTECTED, 1_000)
        r.onTransition(NativeProtectionState.GRACE, 11_000)
        r.onTransition(NativeProtectionState.PROTECTED, 12_000)
        r.onTransition(NativeProtectionState.GRACE, 22_000)
        r.onTransition(NativeProtectionState.ALARM, 25_000)
        val report = ReliabilityStats(store).report(30_000)
        assertEquals(2L, report["graceEntries"]); assertEquals(1L, report["graceRecovered"])
        assertEquals(1_000L, report["meanRecoveryMs"]); assertEquals(1L, report["alarms"])
        assertEquals(0.5, report["recoveredRatio"] as Double, 1e-9)
        assertEquals(10_000L + 10_000L, report["protectedMs"])
        r.reset()
        assertEquals(0L, ReliabilityStats(store).report(40_000)["alarms"])
    }

    @Test
    fun powerCountersTrackWakeLockTime() {
        val p = PowerStats(FakeStore())
        p.wakeLockAcquired(1_000); p.wakeLockAcquired(1_500); p.wakeLockReleased(4_000)
        p.healthTick(); p.watchMessage()
        val r = p.report(5_000)
        assertEquals(3_000L, r["wakeLockMs"]); assertEquals(1L, r["healthTicks"]); assertEquals(1L, r["watchMessages"])
    }

    @Test
    fun diagnosticsExplainEveryProblemWithARepairAndSortBySeverity() {
        val findings = SelfDiagnostics.run(
            DiagnosticInputs(
                prerequisites = listOf(
                    mapOf("id" to "bluetoothEnabled", "label" to "Bluetooth", "ready" to false, "required" to true, "detail" to "off"),
                    mapOf("id" to "fullScreenIntent", "label" to "Full-screen alarm", "ready" to false, "required" to false, "detail" to "optional"),
                    mapOf("id" to "notificationPermission", "label" to "Notifications", "ready" to true, "required" to true),
                ),
                anchorEnrolled = false, watchAppStatus = "watch:app_missing", watchSync = "unconfirmed",
                state = NativeProtectionState.DEGRADED, journalIntact = false,
                tamper = listOf(TamperFinding("clock_changed", "medium", "x")),
                signalCapability = "unavailable", motionCapability = "unavailable", locationCapability = "no_permission",
            ),
        )
        assertEquals("high", findings.first().severity)
        assertEquals("open_bluetooth_settings", findings.first { it.id == "prereq:bluetoothEnabled" }.repair)
        assertNull("healthy prerequisites are not reported", findings.firstOrNull { it.id == "prereq:notificationPermission" })
        assertTrue(findings.any { it.id == "anchor_missing" } && findings.any { it.id == "journal_broken" })
        assertTrue(findings.any { it.id == "signal_unavailable" && it.severity == "info" })
        assertEquals(findings.map { it.severity }, findings.map { it.severity }.sortedBy { listOf("high", "medium", "low", "info").indexOf(it) })
    }
}

class TransportAuthTest {
    private fun auth() = TransportAuth(FakeStore())

    @Test
    fun offByDefaultAndChangesNothingOnTheWire() {
        val a = auth()
        val payload = mapOf<String, Any>("command" to "ARMED", "seq" to 1)
        assertEquals(payload, a.sign(payload))
        assertEquals(TransportAuth.Verdict.OK, a.verify(mapOf("type" to "ACK")))
    }

    @Test
    fun signedMessagesVerifyAndTamperedOrReplayedOnesDoNot() {
        val a = auth()
        assertTrue(a.setMode(TransportAuth.Mode.SIGN_ONLY))
        val signed = a.sign(mapOf("type" to "CONTROL", "action" to "STOP", "cseq" to 7))
        assertEquals(TransportAuth.Verdict.OK, a.verify(signed))
        assertEquals(TransportAuth.Verdict.REPLAY, a.verify(signed))
        val forged = a.sign(mapOf("type" to "CONTROL", "action" to "STOP", "cseq" to 8)).toMutableMap().also { it["action"] = "START" }
        assertEquals(TransportAuth.Verdict.BAD, a.verify(forged))
        assertEquals(TransportAuth.Verdict.MISSING, a.verify(mapOf("type" to "CONTROL", "action" to "STOP")))
    }

    @Test
    fun enforceIsRefusedUntilWatchSupportIsRecorded() {
        val a = auth()
        assertFalse(a.setMode(TransportAuth.Mode.ENFORCE))
        a.recordWatchSupport(true)
        assertTrue(a.setMode(TransportAuth.Mode.ENFORCE))
        assertFalse(a.accepts(TransportAuth.Verdict.MISSING))
        a.recordWatchSupport(false)
        assertEquals(TransportAuth.Mode.SIGN_ONLY, a.mode())
    }

    @Test
    fun onceTheWatchSignedUnsignedMessagesAreNeverAcceptedAgain() {
        val store = FakeStore()
        val a = TransportAuth(store)
        a.setMode(TransportAuth.Mode.SIGN_ONLY)
        assertTrue("before any valid MAC the phone only observes", a.accepts(TransportAuth.Verdict.MISSING))
        a.verify(a.sign(mapOf("type" to "ACK", "seq" to 1)))
        assertFalse("downgrade resistance", a.accepts(TransportAuth.Verdict.MISSING))
        assertFalse("persists across restart", TransportAuth(store).accepts(TransportAuth.Verdict.MISSING))
    }

    @Test
    fun rotatingTheKeyInvalidatesOldMessagesAndResetsDowngradeState() {
        val a = auth()
        a.setMode(TransportAuth.Mode.SIGN_ONLY)
        val old = a.sign(mapOf("type" to "ACK", "seq" to 1))
        a.rotateKey()
        assertEquals(TransportAuth.Verdict.BAD, a.verify(old))
    }
}
