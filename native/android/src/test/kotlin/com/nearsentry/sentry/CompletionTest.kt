package com.nearsentry.sentry

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Find outcomes, incident feedback, journal search/export, diagnostics runs, restore preview and rollback. */
class CompletionTest {
    private fun protectedRig(grace: Int = 5) = Rig().also {
        it.store.settings = it.store.settings.copy(graceSeconds = grace)
        it.restartProcess()
        it.armAndProtect()
        it.time.advance(100)
    }

    private fun find(r: Rig) = r.coordinator.snapshot()["findWatch"] as Map<*, *>
    private fun control(r: Rig, action: String, seq: Int) {
        r.watch.inbound!!.invoke(mapOf("type" to "CONTROL", "action" to action, "wepoch" to 1, "cseq" to seq))
        r.time.runPending()
    }

    private fun ackFind(r: Rig, status: String) {
        r.watch.inbound!!.invoke(r.watch.ack(r.watch.sent.last { it["command"] == "FIND" }, status))
        r.time.runPending()
    }

    // ---------------------------------------------------------------- find

    @Test
    fun findWatchReportsWhatIsKnownAndNothingMore() {
        val r = protectedRig()
        r.coordinator.findWatch()
        r.time.runPending()
        assertEquals("a transport success is not an answer", "requesting", find(r)["phase"])
        ackFind(r, "foreground_received")
        assertEquals("acknowledged", find(r)["phase"])
        r.time.advance(ProtectionCoordinator.FIND_WATCH_MS)
        assertEquals("finished", find(r)["phase"])
    }

    @Test
    fun findWatchWithoutAnswerIsUnconfirmedAndATransportErrorIsUnavailable() {
        val r = protectedRig()
        r.coordinator.findWatch()
        r.time.advance(FindWatchTracker.ACK_TIMEOUT_MS)
        assertEquals("unconfirmed", find(r)["phase"])
        r.watch.sendStatus = "watch:device_not_connected"
        r.coordinator.findWatch()
        r.time.runPending()
        assertEquals("unavailable", find(r)["phase"])
        assertEquals("device_not_connected", find(r)["detail"])
    }

    @Test
    fun findWatchIsRateLimitedAndRefusedDuringAnAlarm() {
        val r = protectedRig(grace = 1)
        r.coordinator.findWatch()
        try { r.coordinator.findWatch(); fail() } catch (_: IllegalStateException) {}
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(6_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
        try { r.coordinator.findWatch(); fail() } catch (_: IllegalStateException) {}
        r.coordinator.stopFindWatch()
        assertEquals("cancelling a find request never stops an alarm", NativeProtectionState.ALARM, r.state)
        assertTrue(r.alarm.active)
        assertEquals("FIND_STOP", r.watch.commands().last())
    }

    @Test
    fun theWatchIsToldWhatThePhoneReallyDoesWhenAskedToRing() {
        val r = protectedRig(grace = 1)
        control(r, "FIND_PHONE", 1)
        assertEquals("RINGING", r.watch.commands().last())
        r.time.advance(30_000)
        control(r, "FIND_PHONE", 2)
        r.time.advance(30_000)
        assertFalse("a repeated request does not extend the bounded sound", r.alarm.locating)
        assertEquals("RING_STOP", r.watch.commands().last())

        r.coordinator.updateFeatures(mapOf("findPhone" to false))
        control(r, "FIND_PHONE", 3)
        assertEquals("refused_disabled", r.watch.sent.last()["reason"])
        r.coordinator.updateFeatures(mapOf("findPhone" to true))
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(1_000)
        control(r, "FIND_PHONE", 4)
        assertEquals("refused_alarm", r.watch.sent.last()["reason"])
        assertTrue(r.alarm.active)
    }

    @Test
    fun anAlarmEndsTheFindSound() {
        val r = protectedRig(grace = 1)
        control(r, "FIND_PHONE", 1)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(1_000)
        assertEquals(false, r.coordinator.snapshot()["locatingPhone"])
        assertTrue(r.alarm.active)
        assertEquals("ALARM", r.watch.commands().last())
    }

    // ----------------------------------------------------- watch channel

    @Test
    fun watchEffectSwitchesReachTheWatchAndSwitchingThemOffNeedsTheOwner() {
        val r = protectedRig()
        val api = ControlApi(r.coordinator)
        for ((switch, field) in listOf("watchAlert" to "alert", "watchSound" to "tone")) {
            val off = api.handle("updateFeatures", mapOf(switch to false)) as ControlResult.NeedsAuth
            assertEquals(AuthAction.WEAKEN_SETTINGS, off.authAction)
            off.action()
            assertEquals("ARMED", r.watch.sent.last()["command"])
            assertEquals(false, r.watch.sent.last()[field])
            assertTrue(api.handle("updateFeatures", mapOf(switch to true)) is ControlResult.Value)
            assertFalse(r.watch.sent.last().containsKey(field))
        }
    }

    @Test
    fun durationsTravelAsIntBecauseALongIsNotANumberOnTheWatch() {
        val flight = WatchProtocol.outbound("FLIGHT", 3000, "r", 1, 1, flightMs = 86_400_000L, warnMs = 60_000L)
        assertEquals(86_400_000, flight["flightMs"])
        assertEquals(60_000, flight["warnMs"])
        assertTrue(flight.values.none { it is Long })
    }

    @Test
    fun theTestStopButtonCanNeverSilenceOrDisarmRealProtection() {
        val r = protectedRig(grace = 1)
        r.coordinator.stopWatchAlarm()
        assertEquals("ends a test alarm but keeps the watch armed", "ARMED", r.watch.commands().last())
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(1_000)
        val sent = r.watch.sent.size
        try { r.coordinator.stopWatchAlarm(); fail() } catch (_: IllegalStateException) {}
        try { r.coordinator.testWatchAlarm(); fail() } catch (_: IllegalStateException) {}
        assertEquals(sent, r.watch.sent.size)
    }

    // --------------------------------------------------------- incidents

    @Test
    fun ownerFeedbackIsKeptSeparateFromUnknownOutcomes() {
        val r = protectedRig()
        repeat(2) {
            r.emit(AnchorStatus.ABSENT); r.time.advance(2_000); r.emit(AnchorStatus.PRESENT); r.time.advance(1_000)
        }
        val ids = r.coordinator.incidents().map { it["id"].toString() }
        assertTrue(r.coordinator.labelIncident(ids[0], "false_alarm"))
        assertFalse(r.coordinator.labelIncident("nope", "real"))
        try { r.coordinator.labelIncident(ids[0], "whatever"); fail() } catch (_: IllegalArgumentException) {}
        val m = r.coordinator.incidentMetrics(0)
        assertEquals(2, m["incidents"]); assertEquals(1, m["labelledFalse"]); assertEquals(1, m["unlabelled"])
        assertEquals(2_000L, m["recoveryMedianMs"]); assertEquals(2, m["recoverySamples"])
        r.wallSeconds += 8 * 86_400
        assertEquals("outside the chosen window", 0, r.coordinator.incidentMetrics(7)["incidents"])
        assertEquals(2, r.coordinator.incidentMetrics(30)["incidents"])
    }

    @Test
    fun deletingAnIncidentNeedsTheOwnerAndNeverRemovesARunningOne() {
        val r = protectedRig()
        r.emit(AnchorStatus.ABSENT)
        val open = r.coordinator.incidents().single()["id"].toString()
        assertFalse(r.coordinator.deleteIncident(open))
        r.emit(AnchorStatus.PRESENT)
        val call = ControlApi(r.coordinator).handle("deleteIncident", mapOf("id" to open)) as ControlResult.NeedsAuth
        assertEquals(AuthAction.DELETE_DATA, call.authAction)
        assertEquals(true, call.action())
        assertTrue(r.coordinator.incidents().isEmpty())
    }

    @Test
    fun anOldFixIsStoredAsUnknownAndAFreshOneCarriesItsAge() {
        val r = Rig(startEpochSeconds = 100_000L)
        r.armAndProtect()
        r.coordinator.updateFeatures(mapOf("recordLocation" to true))
        r.location.fix = LocationFix(1.0, 2.0, 10f, (100_000L - 3_600) * 1000, "gps")
        r.emit(AnchorStatus.ABSENT); r.emit(AnchorStatus.PRESENT)
        assertNull(r.coordinator.incidents().first()["latitude"])
        r.location.fix = LocationFix(1.0, 2.0, 10f, (100_000L - 60) * 1000, "gps")
        r.emit(AnchorStatus.ABSENT); r.emit(AnchorStatus.PRESENT)
        assertEquals(60L, r.coordinator.incidents().first()["fixAgeSeconds"])
        assertEquals("gps", r.coordinator.incidents().first()["fixProvider"])
    }

    @Test
    fun anIncidentCutOffByARestartIsNeverCountedAsRecovered() {
        val r = Rig()
        r.armAndProtect()
        r.emit(AnchorStatus.ABSENT)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.restartProcess()
        val incident = r.coordinator.incidents().single()
        assertEquals("interrupted_by_restart", incident["outcome"])
        assertEquals(null, incident["durationMs"])
        assertEquals(0, r.coordinator.incidentMetrics(0)["recovered"])
    }

    @Test
    fun aPlaceRuleUsesTheCurrentPlaceOnlyWhenItIsKnown() {
        val r = Rig(startEpochSeconds = 100_000L)
        val rule = mapOf("kind" to "geofence", "profileId" to "home", "radiusM" to 200, "useCurrentLocation" to true)
        try { r.coordinator.saveRule(rule); fail() } catch (_: RuleException) {}
        r.location.fix = LocationFix(32.1, 34.8, 10f, (100_000L - 60) * 1000, "gps")
        r.coordinator.saveRule(rule)
        assertTrue(r.coordinator.snapshot().toString().contains("latitude=32.1"))
        assertFalse(r.coordinator.journal().toString().contains("32.1"))
    }

    // ----------------------------------------------------------- journal

    @Test
    fun journalCanBeFilteredAndTheExportIsRedacted() {
        val r = protectedRig()
        r.coordinator.deleteRule("x")
        val onlyArm = r.coordinator.queryJournal("arm", null, 0)["entries"] as List<*>
        assertEquals(1, onlyArm.size)
        assertEquals(1, (r.coordinator.queryJournal(null, "REQUEST", 0)["entries"] as List<*>).size)
        val journal = SecurityJournal(r.store)
        journal.append("profile", "edited:3f2b-secret-id", 1_000)
        journal.append("note", "device 123456789 seen", 1_000)
        val export = journal.exportRedacted("test")
        assertFalse(export.contains("secret-id")); assertFalse(export.contains("123456789"))
        assertEquals(true, JSONObject(export).getBoolean("chainIntact"))
        val call = ControlApi(r.coordinator).handle("exportJournal", emptyMap()) as ControlResult.NeedsAuth
        assertEquals(AuthAction.EXPORT_JOURNAL, call.authAction)
    }

    @Test
    fun securityRelevantChangesAreJournaled() {
        val r = protectedRig()
        r.coordinator.saveProfile(null, "Mine", 5, "normal", false, 0)
        r.coordinator.selectProfile(null)
        r.coordinator.declareFlightMode()
        val details = r.coordinator.journal().map { "${it["type"]}/${it["detail"]}" }
        assertTrue(details.toString(), details.containsAll(listOf("profile/created", "profile/selected:none", "auth/flight_declared")))
    }

    // ------------------------------------------------------- diagnostics

    @Test
    fun aHealthyWatchIsNotAProblemAndRecurringFailuresAreCounted() {
        val r = protectedRig()
        r.coordinator.startDiagnostics()
        r.time.advance(200)
        val first = r.coordinator.diagnostics()
        assertTrue((first["findings"] as List<*>).none { (it as Map<*, *>)["id"] == "watch_app" })
        fun check(d: Map<String, Any?>, id: String) = (d["checks"] as List<*>).map { it as Map<*, *> }.single { it["id"] == id }
        assertEquals("healthy", check(first, "watch_app")["status"])
        assertEquals("healthy", check(first, "monitor")["status"])
        assertEquals("healthy", check(first, "storage")["status"])
        assertEquals(1, check(first, "link_auth")["failedRuns"])
        assertEquals(2, check(r.coordinator.diagnostics(), "link_auth")["failedRuns"])
        r.watch.sendStatus = "watch:not_installed"
        r.watch.autoAck = false
        r.coordinator.startDiagnostics()
        r.time.runPending()
        assertEquals("degraded", check(r.coordinator.diagnostics(), "watch_app")["status"])
    }

    // ------------------------------------------------------------ backup

    @Test
    fun aRestoreIsPreviewedFirstAndTakesEffectImmediately() {
        val r = Rig()
        r.coordinator.updateSettings(mapOf("alarmClearPolicy" to "auto_clear", "graceSeconds" to 9))
        r.coordinator.updateFeatures(mapOf("bidirectional" to false, "phoneLockOnTheft" to true))
        val backup = r.coordinator.exportBackup("a long passphrase")
        r.coordinator.updateSettings(mapOf("alarmClearPolicy" to "require_auth", "graceSeconds" to 3))
        r.coordinator.updateFeatures(mapOf("bidirectional" to true))

        val rows = r.coordinator.previewRestore(backup, "a long passphrase").associateBy { it["field"] }
        assertEquals("9", rows["graceSeconds"]!!["to"])
        assertEquals("false", rows["bidirectional"]!!["to"])
        assertEquals("a preview writes nothing", 3, r.store.settings.graceSeconds)

        r.locker.cap = LockCapability.NOT_GRANTED
        r.coordinator.restoreBackup(backup, "a long passphrase")
        assertEquals(false, r.coordinator.features()["bidirectional"])
        assertEquals("never promise a lock this phone did not grant", false, r.coordinator.features()["phoneLockOnTheft"])
        r.armAndProtect()
        assertEquals("the restored grace is live", 9_000, r.watch.sent.last()["graceMs"])
        assertEquals(true, r.watch.sent.last()["autoClear"])
    }

    @Test
    fun aFailingRestoreIsRolledBackCompletely() {
        val source = FakeStore().also {
            it.settings = it.settings.copy(graceSeconds = 9)
            it.saveBlob("features", FeatureSettings(flashEnabled = true).toJson())
        }
        val backup = ConfigBackup.export(source, "a long passphrase", 2_000)
        val inner = FakeStore().also { it.saveBlob("features", FeatureSettings().toJson()) }
        val broken = object : SentryStore by inner {
            var fail = true
            override fun saveSettings(settings: SentrySettings) {
                if (fail) { fail = false; throw IllegalStateException("disk full") }
                inner.saveSettings(settings)
            }
        }
        try { ConfigBackup.restore(broken, backup, "a long passphrase"); fail() } catch (e: ConfigBackup.BackupException) {
            assertEquals("write_failed_rolled_back", e.code)
        }
        assertEquals(3, inner.settings.graceSeconds)
        assertFalse(FeatureSettings.fromJson(inner.blob("features")).flashEnabled)
    }

    @Test
    fun theBackupNamesNoTrustedDevice() {
        val backup = ConfigBackup.export(FakeStore(), "a long passphrase", 2_000)
        assertFalse(ConfigBackup.decrypt(backup, "a long passphrase").toString().contains("garmin-1"))
    }
}
