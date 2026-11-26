package com.nearsentry.sentry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionCoordinatorTest {
    private val rig = Rig()

    // ------------------------------------------------------------- happy path

    @Test
    fun armValidatesAnchorBeforeReportingProtected() {
        rig.coordinator.arm()
        assertEquals(NativeProtectionState.ARMING, rig.state)
        assertTrue(rig.store.armedIntended())
        assertEquals(1, rig.host.startCount)
        rig.startService()
        assertEquals(NativeProtectionState.ARMING, rig.state)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        assertTrue(rig.watch.commands().contains("ARMED"))
        assertTrue(rig.ticker.running)
    }

    @Test
    fun separationEscalatesToAlarmAtTheGraceDeadline() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        assertEquals(NativeProtectionState.GRACE, rig.state)
        assertTrue("wake lock must be held through grace", rig.wake.held)
        rig.time.advance(2_999)
        assertEquals(NativeProtectionState.GRACE, rig.state)
        assertEquals(0, rig.alarm.startCount)
        rig.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertEquals(1, rig.alarm.startCount)
        assertTrue(rig.watch.commands().last() == "ALARM")
        assertTrue("alarm must ask the watch app to open", rig.watch.openRequests.last())
    }

    @Test
    fun recoveryDuringGraceNeverAlarms() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(1_500)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        rig.time.advance(10_000)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        assertEquals(0, rig.alarm.startCount)
        assertFalse(rig.wake.held)
    }

    @Test
    fun duplicateAbsentObservationsDoNotExtendTheDeadline() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(2_000)
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(1_000)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    /** Regression F-01: deep sleep earlier in the session must not delay the alarm. */
    @Test
    fun alarmIsNotDelayedByEarlierDeepSleep() {
        rig.armAndProtect()
        rig.time.deepSleep(8 * 60 * 60 * 1000L)
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun alarmRecoveryReturnsToProtectedAndStopsEffects() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        assertTrue(rig.alarm.active)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        assertFalse(rig.alarm.active)
        assertFalse(rig.wake.held)
        assertTrue(rig.store.armedIntended())
    }

    @Test
    fun authenticatedDismissalDisarmsAndStopsEverything() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        rig.coordinator.authenticatedDismissal()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse(rig.store.armedIntended())
        assertFalse(rig.alarm.active)
        assertFalse(rig.ticker.running)
        assertEquals(1, rig.host.stopCount)
        assertEquals("ALARM_STOP", rig.watch.commands().last())
    }

    @Test
    fun dismissalOutsideAlarmIsIgnored() {
        rig.armAndProtect()
        rig.coordinator.authenticatedDismissal()
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        assertTrue(rig.store.armedIntended())
    }

    // -------------------------------------------------------- security: negatives

    @Test
    fun ordinaryDisarmCannotDismissAnActiveAlarm() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        assertThrows(IllegalStateException::class.java) { rig.coordinator.disarm("user") }
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertTrue(rig.alarm.active)
    }

    @Test
    fun armIsRejectedWhileAlarmIsActive() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        assertThrows(IllegalStateException::class.java) { rig.coordinator.arm() }
    }

    @Test
    fun armIsRejectedWhenRequiredPrerequisitesAreMissing() {
        rig.prerequisites.failing = listOf("bluetoothEnabled")
        val error = assertThrows(IllegalStateException::class.java) { rig.coordinator.arm() }
        assertTrue(error.message!!.contains("bluetoothEnabled"))
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse(rig.store.armedIntended())
    }

    @Test
    fun armIsRejectedWithoutAnEnrolledAnchor() {
        rig.store.clearAnchor()
        assertThrows(IllegalStateException::class.java) { rig.coordinator.arm() }
        assertFalse(rig.store.armedIntended())
    }

    @Test
    fun armRollsBackWhenAndroidRefusesToStartTheService() {
        rig.host.failStart = IllegalStateException("background start not allowed")
        val error = assertThrows(IllegalStateException::class.java) { rig.coordinator.arm() }
        assertTrue(error.message!!.contains("could not be started"))
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse("intent must not remain armed", rig.store.armedIntended())
    }

    @Test
    fun anchorAbsentAtArmDisarmsAndStopsTheService() {
        rig.coordinator.arm()
        rig.startService()
        rig.emit(AnchorStatus.ABSENT)
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse(rig.store.armedIntended())
        assertEquals(1, rig.host.stopCount)
    }

    // ------------------------------------------------------- degradation / health

    @Test
    fun unknownSignalDegradesVisibly() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.UNKNOWN, "connectiq_service_unavailable")
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals(listOf("connectiq_service_unavailable"), rig.notifier.degradedReasons)
        assertEquals("connectiq_service_unavailable", rig.coordinator.snapshot()["degradedReason"])
        assertEquals(NativeProtectionState.DEGRADED, rig.notifier.statuses.last().first)
    }

    @Test
    fun degradedNeverRaisesAFalseHealthyStatus() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.UNKNOWN, "x")
        assertTrue(rig.notifier.statuses.last().second.contains("trustworthy"))
        assertTrue(rig.coordinator.snapshot()["message"].toString().contains("(x)"))
    }

    @Test
    fun recoveryFromDegradedRequiresFreshAnchorValidation() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.UNKNOWN, "x")
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        assertEquals(1, rig.notifier.clearCount)
        assertNull(rig.coordinator.snapshot()["degradedReason"])
    }

    @Test
    fun bluetoothDisabledDegradesAndRestorationRecovers() {
        rig.armAndProtect()
        rig.prerequisites.failing = listOf("bluetoothEnabled")
        rig.coordinator.onPrerequisitesChanged()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals(
            listOf("required_prerequisite_lost:bluetoothEnabled"),
            rig.notifier.degradedReasons,
        )

        rig.prerequisites.failing = emptyList()
        rig.coordinator.onPrerequisitesChanged()
        rig.time.runPending()
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun permissionRevocationInGraceDegrades() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.prerequisites.failing = listOf("bluetoothPermission")
        rig.coordinator.onPrerequisitesChanged()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
    }

    @Test
    fun serviceStopWhileArmedDegrades() {
        rig.armAndProtect()
        rig.coordinator.onServiceStopped()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals("foreground_service_stopped", rig.coordinator.snapshot()["degradedReason"])
    }

    @Test
    fun serviceStopWhileDisarmedIsNotADegradation() {
        rig.coordinator.onServiceStopped()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertTrue(rig.notifier.degradedReasons.isEmpty())
    }

    @Test
    fun armingThatNeverCompletesTimesOutVisibly() {
        rig.coordinator.arm()
        rig.startService()
        rig.time.advance(ProtectionCoordinator.ARMING_TIMEOUT_MS - 1)
        assertEquals(NativeProtectionState.ARMING, rig.state)
        rig.time.advance(1)
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals(listOf("arming_validation_timeout"), rig.notifier.degradedReasons)
    }

    @Test
    fun armingTimeoutIsCancelledOnceProtected() {
        rig.armAndProtect()
        rig.time.advance(ProtectionCoordinator.ARMING_TIMEOUT_MS * 2)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun healthTickRefreshesTheMonitorAndStaysProtectedWhenItAnswers() {
        rig.armAndProtect()
        rig.time.deepSleep(10 * 60 * 1000L)
        rig.ticker.fire()
        rig.time.advance(ProtectionCoordinator.REFRESH_RESPONSE_TIMEOUT_MS + 1)
        assertEquals(1, rig.monitor.refreshCount)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun healthTickDegradesWhenTheMonitorStopsAnswering() {
        rig.armAndProtect()
        rig.monitor.respondToRefresh = false
        rig.time.advance(60_000)
        rig.ticker.fire()
        rig.time.advance(ProtectionCoordinator.REFRESH_RESPONSE_TIMEOUT_MS + 1)
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals(listOf("monitor_not_responding"), rig.notifier.degradedReasons)
    }

    @Test
    fun healthTickDegradesWhenPrerequisitesDisappearSilently() {
        rig.armAndProtect()
        rig.prerequisites.failing = listOf("notificationPermission")
        rig.ticker.fire()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
    }

    @Test
    fun healthTickSelfHealsDegradedStateOnceTheCauseIsGone() {
        rig.armAndProtect()
        rig.prerequisites.failing = listOf("bluetoothEnabled")
        rig.ticker.fire()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        rig.prerequisites.failing = emptyList()
        val startsBefore = rig.monitor.startCount
        rig.ticker.fire()
        rig.time.runPending()
        assertEquals(startsBefore + 1, rig.monitor.startCount)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun healthTickIsInertWhenDisarmed() {
        rig.ticker.fire()
        rig.coordinator.onHealthTick()
        assertEquals(0, rig.monitor.refreshCount)
        assertEquals(NativeProtectionState.DISARMED, rig.state)
    }

    @Test
    fun healthTickDuringAlarmRefreshesTheWakeLock() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        val before = rig.wake.acquireCount
        rig.coordinator.onHealthTick()
        assertEquals(before + 1, rig.wake.acquireCount)
        assertEquals(ProtectionCoordinator.ALARM_WAKE_HOLD_MS, rig.wake.lastMaxHoldMs)
    }

    // ------------------------------------------------------- process / boot

    @Test
    fun processRestartNeverRestoresAFalseProtectedState() {
        rig.armAndProtect()
        rig.restartProcess()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals(
            "process_restarted_revalidation_required",
            rig.coordinator.snapshot()["degradedReason"],
        )
    }

    @Test
    fun serviceRestartRevalidatesAndReturnsToProtected() {
        rig.armAndProtect()
        rig.restartProcess()
        rig.startService()
        assertEquals(NativeProtectionState.ARMING, rig.state)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun runtimeGenerationIncrementsOnEachServiceStart() {
        rig.armAndProtect()
        val first = rig.coordinator.snapshot()["runtimeGeneration"] as Int
        rig.restartProcess()
        rig.startService()
        assertEquals(first + 1, rig.coordinator.snapshot()["runtimeGeneration"])
    }

    @Test
    fun bootWhileArmedRevalidatesAndNotifies() {
        rig.armAndProtect()
        rig.restartProcess()
        rig.coordinator.onBootCompleted()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertTrue(rig.notifier.degradedReasons.contains("device_restarted_revalidation_required"))
        assertEquals(2, rig.host.startCount)
    }

    @Test
    fun bootWhileDisarmedDoesNothing() {
        rig.coordinator.onBootCompleted()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertEquals(0, rig.host.startCount)
        assertTrue(rig.notifier.degradedReasons.isEmpty())
    }

    @Test
    fun bootThatCannotStartTheServiceStaysVisiblyDegraded() {
        rig.armAndProtect()
        rig.restartProcess()
        rig.host.failStart = IllegalStateException("blocked")
        rig.coordinator.onBootCompleted()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertTrue(rig.notifier.degradedReasons.contains("service_start_blocked_after_restart"))
    }

    @Test
    fun resumeStartsTheServiceWhenIntentIsArmedButNothingRuns() {
        rig.armAndProtect()
        rig.restartProcess()
        val before = rig.host.startCount
        rig.coordinator.resumeIfIntendedArmed()
        assertEquals(before + 1, rig.host.startCount)
    }

    // -------------------------------------------------------- watch control

    @Test
    fun watchStartArmsRealProtection() {
        rig.coordinator.pingWatch()
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "START"))
        rig.time.runPending()
        assertEquals(NativeProtectionState.ARMING, rig.state)
        assertTrue(rig.store.armedIntended())
    }

    @Test
    fun watchStartLeavesSimulationAndRecordsIt() {
        rig.store.settings = rig.store.settings.copy(simulationMode = true)
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "START"))
        rig.time.runPending()
        assertFalse(rig.store.settings.simulationMode)
        assertTrue(
            rig.store.records.any {
                it.trigger == "watch_control_start" &&
                    it.detail == "simulation_mode_disabled_by_watch_start"
            },
        )
    }

    @Test
    fun watchStartIsRejectedWhileAlarmIsActive() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "START"))
        rig.time.runPending()
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertEquals("ALARM", rig.watch.commands().last())
    }

    @Test
    fun watchStartFailureTellsTheWatchItIsDisarmed() {
        rig.prerequisites.failing = listOf("bluetoothEnabled")
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "START"))
        rig.time.runPending()
        assertEquals("DISARMED", rig.watch.commands().last())
        assertEquals(NativeProtectionState.DISARMED, rig.state)
    }

    @Test
    fun watchStopDisarmsWhenNoAlarmIsActive() {
        rig.armAndProtect()
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "STOP"))
        rig.time.runPending()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse(rig.store.armedIntended())
    }

    /** Authorization boundary: the watch can never dismiss a real alarm. */
    @Test
    fun watchStopCannotDismissAnActiveAlarm() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "STOP"))
        rig.time.runPending()
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertTrue(rig.alarm.active)
        assertTrue(rig.store.armedIntended())
        assertEquals("ALARM", rig.watch.commands().last())
    }

    @Test
    fun watchStopWhileAlreadyDisarmedIsAcknowledged() {
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "STOP"))
        rig.time.runPending()
        assertEquals("DISARMED", rig.watch.commands().last())
    }

    @Test
    fun unknownWatchControlIsIgnoredAndReported() {
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "FORMAT_DISK"))
        rig.time.runPending()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertEquals("watch:control_unknown", rig.coordinator.snapshot()["watchAppStatus"])
    }

    @Test
    fun watchAckIsRecordedForDiagnostics() {
        rig.watch.inbound!!(
            mapOf("type" to "ACK", "command" to "ARMED", "status" to "ok", "armed" to true),
        )
        rig.time.runPending()
        assertEquals("ARMED / ok / armed=true", rig.coordinator.snapshot()["watchLastAck"])
    }

    // ------------------------------------------------------------- settings

    @Test
    fun graceSettingChangeDoesNotAlterARunningGracePeriod() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.coordinator.updateSettings(mapOf("graceSeconds" to 15))
        rig.time.advance(3_000)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun graceSettingAppliesToTheNextSeparation() {
        rig.armAndProtect()
        rig.coordinator.updateSettings(mapOf("graceSeconds" to 6))
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(5_999)
        assertEquals(NativeProtectionState.GRACE, rig.state)
        rig.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun switchingMonitorModeWhileArmedForcesRearm() {
        rig.armAndProtect()
        rig.coordinator.updateSettings(mapOf("simulationMode" to true))
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
    }

    @Test
    fun settingsRoundTripExposesAllFields() {
        rig.coordinator.updateSettings(mapOf("soundEnabled" to false, "telemetryRetention" to 100))
        val settings = rig.coordinator.settings()
        assertEquals(false, settings["soundEnabled"])
        assertEquals(100, settings["telemetryRetention"])
    }

    // ------------------------------------------------------------ simulation

    @Test
    fun simulationIsRefusedUnlessEnabled() {
        assertThrows(IllegalStateException::class.java) { rig.coordinator.simulate("alarm") }
    }

    @Test
    fun simulatedAlarmWalksTheRealStateMachine() {
        rig.store.settings = rig.store.settings.copy(simulationMode = true)
        rig.coordinator.arm()
        rig.startService()
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        rig.coordinator.simulate("alarm")
        rig.time.runPending()
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertTrue(rig.watch.sent.isEmpty() || rig.watch.commands().none { it == "ARMED" })
    }

    @Test
    fun simulatedTransientDisconnectRecovers() {
        rig.store.settings = rig.store.settings.copy(simulationMode = true)
        rig.coordinator.arm()
        rig.startService()
        rig.coordinator.simulate("transientDisconnect")
        assertEquals(NativeProtectionState.GRACE, rig.state)
        rig.time.advance(1_000)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun simulatedServiceRestartEndsProtected() {
        rig.store.settings = rig.store.settings.copy(simulationMode = true)
        rig.coordinator.arm()
        rig.startService()
        rig.coordinator.simulate("serviceRestart")
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun unknownSimulationActionIsRejected() {
        rig.store.settings = rig.store.settings.copy(simulationMode = true)
        assertThrows(IllegalArgumentException::class.java) { rig.coordinator.simulate("nope") }
    }

    // ------------------------------------------------------------ telemetry

    @Test
    fun everyAcceptedTransitionIsRecordedWithCause() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        val states = rig.store.records.map { it.previousState to it.nextState }
        assertTrue(states.contains("disarmed" to "arming"))
        assertTrue(states.contains("arming" to "protected"))
        assertTrue(states.contains("protected" to "grace"))
        assertTrue(states.contains("grace" to "alarm"))
        val alarm = rig.store.records.last()
        assertEquals("grace_expired", alarm.trigger)
        assertEquals("test", alarm.appVersion)
        assertNotNull(alarm.anchorId)
    }

    @Test
    fun rejectedEventsAreNotRecordedAsTransitions() {
        rig.coordinator.disarm("user")
        assertEquals(1, rig.store.records.size)
        rig.coordinator.authenticatedDismissal()
        assertEquals(1, rig.store.records.size)
    }

    // ------------------------------------------------------------ snapshot

    @Test
    fun snapshotReportsRemainingGraceTime() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(1_000)
        assertEquals(2_000L, rig.coordinator.snapshot()["graceRemainingMs"])
    }

    @Test
    fun snapshotIsPublishedToTheEventSink() {
        val events = mutableListOf<Map<String, Any?>>()
        rig.coordinator.setEventSink { events += it }
        rig.armAndProtect()
        assertTrue(events.any { it["type"] == "snapshot" })
        assertTrue(events.any { it["type"] == "telemetry" })
    }

    @Test
    fun enrollRequiresAnAvailableAnchor() {
        assertThrows(IllegalStateException::class.java) { rig.coordinator.enrollAnchor("unknown") }
        assertThrows(IllegalArgumentException::class.java) { rig.coordinator.enrollAnchor(" ") }
        rig.coordinator.enrollAnchor("garmin-1")
        assertEquals("Fenix 7X", rig.coordinator.snapshot()["anchorName"])
    }

    @Test
    fun countdownStopsWhenGraceEnds() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.emit(AnchorStatus.PRESENT)
        val pending = rig.time.pendingCount()
        rig.time.advance(1_000)
        assertTrue(rig.time.pendingCount() <= pending)
    }
}

class WatchSynchronizationTest {
    private val rig = Rig()

    private fun lastPayload() = rig.watch.sent.last()

    @Test
    fun everyStateCommandCarriesEpochAndIncreasingSequence() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        val seqs = rig.watch.sent.map { it["seq"] as Int }
        assertEquals(seqs.sorted(), seqs)
        assertEquals(seqs.size, seqs.toSet().size)
        assertTrue(rig.watch.sent.all { it["epoch"] == rig.coordinator.snapshot()["watchEpoch"] })
        assertTrue(rig.watch.sent.all { it["protocol"] == WatchProtocol.VERSION })
    }

    @Test
    fun acknowledgedCommandIsConfirmed() {
        rig.armAndProtect()
        rig.time.advance(100)
        assertEquals("confirmed", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun unacknowledgedCommandIsRetriedThenReportedUnconfirmed() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        val armedSends = { rig.watch.commands().count { it == "ARMED" } }
        assertEquals(1, armedSends())
        assertEquals("pending", rig.coordinator.snapshot()["watchSync"])
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS)
        assertEquals(2, armedSends())
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS)
        assertEquals(3, armedSends())
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS)
        assertEquals("unconfirmed", rig.coordinator.snapshot()["watchSync"])
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS * 3)
        assertEquals("no endless retry storm", 3, armedSends())
    }

    @Test
    fun lateAckOfAnEarlierAttemptStillConfirms() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        val first = rig.watch.sent.last { it["command"] == "ARMED" }
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS)
        rig.watch.inbound!!(rig.watch.ack(first))
        rig.time.runPending()
        assertEquals("confirmed", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun ackFromAnotherEpochDoesNotConfirm() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        val sent = rig.watch.sent.last { it["command"] == "ARMED" }
        rig.watch.inbound!!(rig.watch.ack(sent) + mapOf("epoch" to 9_999))
        rig.time.runPending()
        assertEquals("pending", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun legacyAckWithoutSequenceConfirmsByCommandName() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        rig.watch.inbound!!(mapOf("type" to "ACK", "command" to "ARMED", "status" to "ok", "armed" to true))
        rig.time.runPending()
        assertEquals("confirmed", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun newerStateCommandSupersedesAnOlderUnconfirmedOne() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        // ALARM is now the pending command; an ACK for the old ARMED must not confirm it.
        val armed = rig.watch.sent.first { it["command"] == "ARMED" }
        rig.watch.inbound!!(rig.watch.ack(armed))
        rig.time.runPending()
        assertEquals("pending", rig.coordinator.snapshot()["watchSync"])
        val alarm = rig.watch.sent.last { it["command"] == "ALARM" }
        rig.watch.inbound!!(rig.watch.ack(alarm))
        rig.time.runPending()
        assertEquals("confirmed", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun healthTickResendsAnUnconfirmedCommand() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS * 3)
        assertEquals("unconfirmed", rig.coordinator.snapshot()["watchSync"])
        val before = rig.watch.commands().count { it == "ARMED" }
        rig.ticker.fire()
        assertEquals(before + 1, rig.watch.commands().count { it == "ARMED" })
        assertEquals("pending", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun diagnosticCommandsAreNotRetried() {
        rig.watch.autoAck = false
        rig.coordinator.pingWatch()
        rig.time.advance(ProtectionCoordinator.WATCH_ACK_TIMEOUT_MS * 4)
        assertEquals(1, rig.watch.commands().count { it == "PING" })
        assertEquals("idle", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun duplicatedWatchControlIsAppliedOnce() {
        val start = mapOf<String, Any?>("type" to "CONTROL", "action" to "START", "wepoch" to 3, "cseq" to 1)
        rig.watch.inbound!!(start)
        rig.time.runPending()
        assertEquals(NativeProtectionState.ARMING, rig.rigState())
        val armsBefore = rig.host.startCount
        rig.watch.inbound!!(start)
        rig.time.runPending()
        assertEquals(armsBefore, rig.host.startCount)
        assertEquals("watch:control_duplicate_ignored", rig.coordinator.snapshot()["watchAppStatus"])
    }

    @Test
    fun staleWatchStopReplayCannotDisarmALaterSession() {
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "START", "wepoch" to 3, "cseq" to 2))
        rig.time.runPending()
        rig.startService()
        rig.emit(AnchorStatus.PRESENT)
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "STOP", "wepoch" to 3, "cseq" to 1))
        rig.time.runPending()
        assertEquals(NativeProtectionState.PROTECTED, rig.rigState())
    }

    @Test
    fun restartedRuntimeUsesAHigherEpoch() {
        rig.armAndProtect()
        val first = rig.coordinator.snapshot()["watchEpoch"] as Int
        rig.restartProcess()
        val second = rig.coordinator.snapshot()["watchEpoch"] as Int
        assertTrue(second > first)
    }

    @Test
    fun watchStartWhileAlreadyProtectedReassertsArmedState() {
        rig.armAndProtect()
        val before = rig.watch.commands().count { it == "ARMED" }
        rig.watch.inbound!!(mapOf("type" to "CONTROL", "action" to "START"))
        rig.time.runPending()
        assertEquals(before + 1, rig.watch.commands().count { it == "ARMED" })
    }

    @Test
    fun staleAckWithAHigherWatchEpochTriggersResynchronization() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        val sent = rig.watch.sent.last { it["command"] == "ARMED" }
        val epochBefore = rig.coordinator.snapshot()["watchEpoch"] as Int
        rig.watch.inbound!!(
            rig.watch.ack(sent, status = "stale") + mapOf("knownEpoch" to epochBefore + 500),
        )
        rig.time.runPending()
        val epochAfter = rig.coordinator.snapshot()["watchEpoch"] as Int
        assertEquals(epochBefore + 501, epochAfter)
        val resent = rig.watch.sent.last()
        assertEquals("ARMED", resent["command"])
        assertEquals(epochAfter, resent["epoch"])
        assertEquals(1, resent["seq"])
        rig.watch.inbound!!(rig.watch.ack(resent))
        rig.time.runPending()
        assertEquals("confirmed", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun staleAckForADuplicateOfAnAppliedMessageDoesNotResync() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        val sent = rig.watch.sent.last { it["command"] == "ARMED" }
        val epoch = rig.coordinator.snapshot()["watchEpoch"] as Int
        rig.watch.inbound!!(rig.watch.ack(sent, status = "stale") + mapOf("knownEpoch" to epoch))
        rig.time.runPending()
        assertEquals(epoch, rig.coordinator.snapshot()["watchEpoch"])
        assertEquals("pending", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun staleAckFromALowerEpochIsIgnored() {
        rig.watch.autoAck = false
        rig.armAndProtect()
        val sent = rig.watch.sent.last { it["command"] == "ARMED" }
        val epoch = rig.coordinator.snapshot()["watchEpoch"] as Int
        rig.watch.inbound!!(rig.watch.ack(sent, status = "stale") + mapOf("knownEpoch" to epoch - 1))
        rig.time.runPending()
        assertEquals(epoch, rig.coordinator.snapshot()["watchEpoch"])
        assertEquals("pending", rig.coordinator.snapshot()["watchSync"])
    }

    @Test
    fun epochNeverDecreasesAfterAppDataIsCleared() {
        val first = rig.coordinator.snapshot()["watchEpoch"] as Int
        val wiped = Rig(epochSeconds = first.toLong() + 10)
        assertTrue((wiped.coordinator.snapshot()["watchEpoch"] as Int) > first)
    }

    private fun Rig.rigState() = this.coordinator.state()
}
