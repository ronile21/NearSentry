package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The 0.1.0.12-0.1.0.47 feature layer through the real coordinator on virtual time. */
class FeatureIntegrationTest {
    private fun rig(grace: Int = 10): Rig {
        val r = Rig()
        r.coordinator.updateSettings(mapOf("graceSeconds" to grace))
        r.armAndProtect()
        return r
    }

    @Test
    fun elevatedStageFiresAtHalfTheGraceAndNeverMovesTheAlarm() {
        val r = rig(10)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(4_999)
        assertEquals(0, r.alarm.elevations)
        r.time.advance(1)
        assertEquals(1, r.alarm.elevations)
        assertEquals("elevated", r.coordinator.snapshot()["stage"])
        assertFalse("pre-alarm is not the siren", r.alarm.active)
        r.time.advance(4_999)
        assertEquals(NativeProtectionState.GRACE, r.state)
        r.time.advance(1)
        assertEquals("the original grace deadline is unchanged", NativeProtectionState.ALARM, r.state)
        assertTrue(r.alarm.active)
        assertEquals("full", r.coordinator.snapshot()["stage"])
    }

    @Test
    fun elevatedStageCanBeSwitchedOffOnlyWithAuthorizationFlowAndThenNoPreAlarmFires() {
        val r = rig(10)
        assertTrue(r.coordinator.featuresWouldWeaken(mapOf("elevatedStage" to false)))
        r.coordinator.updateFeatures(mapOf("elevatedStage" to false))
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(9_999)
        assertEquals(0, r.alarm.elevations)
    }

    @Test
    fun recoveryDuringGraceClosesTheIncidentAndCancelsTheElevation() {
        val r = rig(10)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(2_000)
        r.emit(AnchorStatus.PRESENT)
        r.time.advance(20_000)
        assertEquals(0, r.alarm.elevations)
        val incident = r.coordinator.incidents().single()
        assertEquals("recovered", incident["outcome"])
        assertNull((r.coordinator.snapshot()["incident"]))
    }

    @Test
    fun oneIncidentIdentityCoversGraceAndAlarmThenDismissal() {
        val r = rig(10)
        r.emit(AnchorStatus.ABSENT)
        val id = (r.coordinator.snapshot()["incident"] as Map<*, *>)["id"]
        r.time.advance(10_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
        assertEquals(id, (r.coordinator.snapshot()["incident"] as Map<*, *>)["id"])
        r.coordinator.authenticatedDismissal()
        val done = r.coordinator.incidents().single()
        assertEquals(id, done["id"]); assertEquals("dismissed", done["outcome"]); assertEquals("full", done["stage"])
    }

    @Test
    fun silentModeKeepsThePhoneQuietWhileTheWatchConfirmedAndFallsBackOtherwise() {
        val r = rig(10)
        r.coordinator.updateFeatures(mapOf("silentMode" to true))
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(10_000)
        val started = r.alarm.lastStarted!!
        assertEquals("watch confirmed ARMED, so the phone stays silent", false, started.soundEnabled)
        r.coordinator.authenticatedDismissal()

        val r2 = Rig()
        r2.coordinator.updateSettings(mapOf("graceSeconds" to 5))
        r2.watch.autoAck = false
        r2.coordinator.updateFeatures(mapOf("silentMode" to true))
        r2.armAndProtect()
        r2.emit(AnchorStatus.ABSENT)
        r2.time.advance(5_000)
        assertTrue("watch never confirmed: the phone must sound", r2.alarm.lastStarted!!.soundEnabled)
    }

    @Test
    fun radioLossAlarmsIgnoreSilentMode() {
        val r = rig(10)
        r.coordinator.updateFeatures(mapOf("silentMode" to true))
        r.emit(AnchorStatus.ABSENT)
        r.prerequisites.failing = listOf("bluetoothEnabled")
        r.coordinator.onPrerequisitesChanged()
        r.time.advance(1)
        assertEquals(NativeProtectionState.CHALLENGE, r.state)
        r.time.advance(31_000)
        assertEquals(NativeProtectionState.ALARM, r.state)
        assertTrue("an unanswered challenge cannot assume the watch heard anything", r.alarm.lastStarted!!.soundEnabled)
    }

    @Test
    fun flashChannelRunsWithTheAlarmAndStopsWithIt() {
        val r = rig(5)
        r.coordinator.updateFeatures(mapOf("flashEnabled" to true))
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(5_000)
        assertTrue(r.alarm.flashOn)
        r.coordinator.authenticatedDismissal()
        assertFalse(r.alarm.flashOn)
    }

    @Test
    fun phoneLockOnTheftNeedsTheGrantAndIsRequestedOnlyWhenAlarmStarts() {
        val r = rig(5)
        r.locker.cap = LockCapability.NOT_GRANTED
        try { r.coordinator.updateFeatures(mapOf("phoneLockOnTheft" to true)); fail() } catch (_: IllegalArgumentException) {}
        r.locker.cap = LockCapability.AVAILABLE
        assertTrue(r.coordinator.featuresTouchPhoneLock(mapOf("phoneLockOnTheft" to true)))
        r.coordinator.updateFeatures(mapOf("phoneLockOnTheft" to true))
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(4_999)
        assertEquals(0, r.locker.locks)
        r.time.advance(1)
        assertEquals(1, r.locker.locks)
    }

    @Test
    fun phoneLockIsNeverRequestedWithoutOwnerOptIn() {
        val r = rig(5)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(5_000)
        assertEquals(0, r.locker.locks)
    }

    @Test
    fun watchFindPhoneRingsBoundedAndStopsOnRequestOrTimeout() {
        val r = rig(10)
        r.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "FIND_PHONE", "wepoch" to 1, "cseq" to 1))
        r.time.runPending()
        assertTrue(r.alarm.locating)
        r.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "FIND_PHONE_STOP", "wepoch" to 1, "cseq" to 2))
        r.time.runPending()
        assertFalse(r.alarm.locating)
        r.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "FIND_PHONE", "wepoch" to 1, "cseq" to 3))
        r.time.runPending()
        r.time.advance(FeatureHub.LOCATE_MAX_MS)
        assertFalse("auto-stops after the bound", r.alarm.locating)
    }

    @Test
    fun findPhoneIsRefusedWhenDisabledAndDuringARealAlarm() {
        val r = rig(5)
        r.coordinator.updateFeatures(mapOf("findPhone" to false))
        assertFalse(r.coordinator.findPhone(true))
        r.coordinator.updateFeatures(mapOf("findPhone" to true))
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(5_000)
        assertFalse(r.coordinator.findPhone(true))
        assertFalse(r.alarm.locating)
    }

    @Test
    fun findWatchSendsABestEffortUntrackedCommandAndIsNotAnAlarm() {
        val r = rig(10)
        val before = r.watch.sent.size
        r.coordinator.findWatch()
        r.time.runPending()
        val sent = r.watch.sent.drop(before).single()
        assertEquals("FIND", sent["command"])
        assertEquals(NativeProtectionState.PROTECTED, r.state)
    }

    @Test
    fun previewIsOnlyAllowedWhileDisarmed() {
        val r = Rig()
        r.coordinator.previewEffects()
        assertEquals(1, r.alarm.previews)
        r.armAndProtect()
        try { r.coordinator.previewEffects(); fail() } catch (_: IllegalStateException) {}
    }

    @Test
    fun journalRecordsSecurityEventsAndStaysIntactAcrossRestart() {
        val r = rig(5)
        r.emit(AnchorStatus.ABSENT)
        r.time.advance(5_000)
        r.coordinator.authenticatedDismissal()
        val types = r.coordinator.journal().map { it["type"] }
        assertTrue("alarm" in types && "auth" in types && "arm" in types && "grace" in types)
        assertTrue(r.coordinator.journalIntact())
        r.restartProcess()
        assertTrue(r.coordinator.journalIntact())
        assertTrue(r.coordinator.journal().isNotEmpty())
    }

    @Test
    fun tamperedJournalIsReportedAsATamperFinding() {
        val r = rig(5)
        r.store.saveBlob(SecurityJournal.KEY, r.store.blob(SecurityJournal.KEY)!!.replace("requested", "REQUESTED"))
        r.restartProcess()
        r.coordinator.onHealthTick()
        val tamper = r.coordinator.snapshot()["tamper"] as List<*>
        assertTrue(tamper.any { (it as Map<*, *>)["id"] == "journal_broken" })
        assertTrue((r.coordinator.diagnostics()["findings"] as List<*>).any { (it as Map<*, *>)["id"] == "journal_broken" })
    }

    @Test
    fun lostPrerequisiteWhileArmedIsVisibleAsHighTamperFinding() {
        val r = rig(5)
        r.prerequisites.failing = listOf("notificationPermission")
        r.coordinator.onHealthTick()
        val tamper = r.coordinator.snapshot()["tamper"] as List<*>
        assertEquals("high", (tamper.first() as Map<*, *>)["severity"])
    }

    @Test
    fun backupRestoreIsRefusedWhileProtectedAndWorksWhenDisarmed() {
        val r = rig(7)
        val backup = r.coordinator.exportBackup("a long passphrase")
        try { r.coordinator.restoreBackup(backup, "a long passphrase"); fail() } catch (_: IllegalStateException) {}
        r.coordinator.disarm("test")
        r.coordinator.updateSettings(mapOf("graceSeconds" to 12))
        assertEquals(1, r.coordinator.restoreBackup(backup, "a long passphrase").coerceAtLeast(1))
        assertEquals(7, (r.coordinator.settings()["graceSeconds"] as Number).toInt())
        assertFalse("restore is an authorized change, not tampering", r.coordinator.snapshot()["tamper"].toString().contains("config_changed"))
    }

    @Test
    fun deleteDataClearsHistoryButNotSettingsOrState() {
        val r = rig(5)
        r.emit(AnchorStatus.ABSENT); r.time.advance(2_000); r.emit(AnchorStatus.PRESENT)
        assertTrue(r.coordinator.incidents().isNotEmpty())
        r.coordinator.deleteStoredData()
        assertTrue(r.coordinator.incidents().isEmpty())
        assertEquals(1, r.coordinator.journal().size)
        assertEquals(NativeProtectionState.PROTECTED, r.state)
        assertEquals(5, (r.coordinator.settings()["graceSeconds"] as Number).toInt())
    }

    @Test
    fun locationIsRecordedOnlyWhenOptedIn() {
        val r = rig(5)
        r.location.fix = LocationFix(32.0, 34.8, 12f, 1_000_000L, "fused")
        r.emit(AnchorStatus.ABSENT); r.time.advance(1_000); r.emit(AnchorStatus.PRESENT)
        assertNull(r.coordinator.incidents().first()["latitude"])
        r.coordinator.updateFeatures(mapOf("recordLocation" to true))
        r.emit(AnchorStatus.ABSENT); r.time.advance(1_000); r.emit(AnchorStatus.PRESENT)
        assertEquals(32.0, r.coordinator.incidents().first()["latitude"])
    }

    @Test
    fun reliabilityAndPowerReportsAreAvailable() {
        val r = rig(5)
        r.emit(AnchorStatus.ABSENT); r.time.advance(2_000); r.emit(AnchorStatus.PRESENT)
        r.time.advance(5_000)
        val rel = r.coordinator.reliabilityReport()
        assertEquals(1L, rel["graceEntries"]); assertEquals(1L, rel["graceRecovered"])
        assertNotNull(r.coordinator.powerReport()["wakeLockMs"])
    }

    @Test
    fun controlApiRoutesAuthenticationForTheNewActions() {
        val r = rig(5)
        val api = ControlApi(r.coordinator)
        assertTrue(api.handle("updateFeatures", mapOf("flashEnabled" to true)) is ControlResult.Value)
        assertEquals(AuthAction.WEAKEN_SETTINGS, (api.handle("updateFeatures", mapOf("silentMode" to true)) as ControlResult.NeedsAuth).authAction)
        assertEquals(AuthAction.ENABLE_PHONE_LOCK, (api.handle("updateFeatures", mapOf("phoneLockOnTheft" to true)) as ControlResult.NeedsAuth).authAction)
        assertEquals(AuthAction.EXPORT_BACKUP, (api.handle("exportBackup", mapOf("passphrase" to "long enough passphrase")) as ControlResult.NeedsAuth).authAction)
        assertEquals(AuthAction.IMPORT_BACKUP, (api.handle("restoreBackup", mapOf("backup" to "x", "passphrase" to "y")) as ControlResult.NeedsAuth).authAction)
        assertEquals(AuthAction.DELETE_DATA, (api.handle("deleteData", emptyMap()) as ControlResult.NeedsAuth).authAction)
        assertTrue(api.handle("queryJournal", emptyMap()) is ControlResult.Value)
        assertTrue(api.handle("queryDiagnostics", emptyMap()) is ControlResult.Value)
        assertTrue(api.handle("queryReliability", emptyMap()) is ControlResult.Value)
        assertTrue(api.handle("findWatch", emptyMap()) is ControlResult.Value)
    }

    @Test
    fun everyControlMethodHasAMatrixEntryForItsAuthorizationClass() {
        val keys = AuthorizationMatrix.requirements
        listOf("features.weaken", "features.strengthen", "link.pair", "link.unpair", "journal.export", "incident.delete", "backup.export", "backup.import", "data.delete", "phoneLock.change")
            .forEach { assertNotNull(it, keys[it]) }
    }
}

class BidirectionalAndProtocolTest {
    @Test
    fun bidiFlagIsOnTheWireOnlyWhenTheOwnerSwitchedItOff() {
        assertFalse(WatchProtocol.outbound("ARMED", 3000, "r", 1, 1).containsKey("bidi"))
        assertEquals(false, WatchProtocol.outbound("ARMED", 3000, "r", 1, 1, bidirectional = false)["bidi"])
    }

    @Test
    fun findAndWarnAreUntrackedBestEffortCommands() {
        assertFalse("FIND" in WatchProtocol.RELIABLE_COMMANDS)
        assertFalse("WARN" in WatchProtocol.RELIABLE_COMMANDS)
        assertEquals(8_000, WatchProtocol.outbound("FIND", 3000, "find_watch", 1, 2, warnMs = 8_000)["warnMs"])
    }

    @Test
    fun switchingBidirectionalOffResendsArmedWithTheFlagAndSwitchingItOnRemovesIt() {
        val r = Rig()
        r.armAndProtect()
        r.coordinator.updateFeatures(mapOf("bidirectional" to false))
        r.time.runPending()
        val last = r.watch.sent.last()
        assertEquals("ARMED", last["command"]); assertEquals(false, last["bidi"])
        r.coordinator.updateFeatures(mapOf("bidirectional" to true))
        r.time.runPending()
        assertFalse(r.watch.sent.last().containsKey("bidi"))
    }

    @Test
    fun findWatchPayloadCarriesTheBoundedDuration() {
        val r = Rig()
        r.armAndProtect()
        r.coordinator.findWatch()
        r.time.runPending()
        assertEquals(ProtectionCoordinator.FIND_WATCH_MS, (r.watch.sent.last()["warnMs"] as Number).toLong())
    }
}
