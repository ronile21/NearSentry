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

    /** D-2 opt-in: the 0.0.0.1 behaviour is still available as a setting. */
    @Test
    fun optInAutoClearLetsTheReturningAnchorStopTheAlarm() {
        rig.coordinator.updateSettings(mapOf("alarmClearPolicy" to AlarmClearPolicy.AUTO_CLEAR))
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        assertTrue(rig.alarm.active)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        assertFalse(rig.alarm.active)
        assertFalse(rig.wake.held)
        assertTrue(rig.store.armedIntended())
        assertEquals(true, rig.watch.sent.last { it["command"] == "ARMED" }["autoClear"])
    }

    /** D-2 default: only authentication ends a real alarm, even when the watch is back. */
    @Test
    fun byDefaultAReturningAnchorDoesNotStopTheAlarm() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        assertTrue(rig.alarm.active)
        val alarmsSentToWatch = rig.watch.commands().count { it == "ALARM" }

        rig.emit(AnchorStatus.PRESENT)
        rig.emit(AnchorStatus.PRESENT)
        rig.time.runPending()

        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertTrue(rig.alarm.active)
        assertTrue(rig.store.armedIntended())
        assertEquals(
            "the watch is told once that the alarm persists",
            alarmsSentToWatch + 1,
            rig.watch.commands().count { it == "ALARM" },
        )
        assertEquals(
            1,
            rig.store.records.count { it.trigger == "alarm_persists_anchor_returned" },
        )

        rig.coordinator.authenticatedDismissal()
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse(rig.alarm.active)
        assertEquals("ALARM_STOP", rig.watch.commands().last())
    }

    @Test
    fun alarmPersistenceIsReportedAgainForALaterReturn() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.time.advance(3_000)
        rig.emit(AnchorStatus.PRESENT)
        rig.emit(AnchorStatus.ABSENT)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(
            2,
            rig.store.records.count { it.trigger == "alarm_persists_anchor_returned" },
        )
    }

    @Test
    fun alarmClearPolicyIsPersistedAndNormalized() {
        assertEquals("require_auth", rig.coordinator.settings()["alarmClearPolicy"])
        rig.coordinator.updateSettings(mapOf("alarmClearPolicy" to "auto_clear"))
        assertEquals("auto_clear", rig.coordinator.settings()["alarmClearPolicy"])
        // 0.1.0.8: unknown values are rejected by the native validator; the last valid value stays.
        assertTrue(
            runCatching { rig.coordinator.updateSettings(mapOf("alarmClearPolicy" to "something-unknown")) }
                .exceptionOrNull() is ConfigRejectedException,
        )
        assertEquals("auto_clear", rig.coordinator.settings()["alarmClearPolicy"])
        rig.coordinator.updateSettings(mapOf("alarmClearPolicy" to "require_auth"))
        assertEquals("require_auth", rig.coordinator.settings()["alarmClearPolicy"])
        assertEquals(false, rig.coordinator.snapshot().let { rig.watch.sent.lastOrNull()?.get("autoClear") } ?: false)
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
    fun lostPermissionDegradesAndRestorationRecovers() {
        rig.armAndProtect()
        rig.prerequisites.failing = listOf("notificationPermission")
        rig.coordinator.onPrerequisitesChanged()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        assertEquals(
            listOf("required_prerequisite_lost:notificationPermission"),
            rig.notifier.degradedReasons,
        )

        rig.prerequisites.failing = emptyList()
        rig.coordinator.onPrerequisitesChanged()
        rig.time.runPending()
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun permissionRevocationInGraceEscalatesToAlarm() {
        // D-1: monitoring lost while the anchor is already absent must not drop the pending alarm.
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.prerequisites.failing = listOf("bluetoothPermission")
        rig.coordinator.onPrerequisitesChanged()
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertTrue(rig.alarm.active)
        assertTrue(rig.store.records.last().detail.startsWith("degraded_while_anchor_absent:"))
    }

    @Test
    fun serviceStopDuringGraceEscalatesToAlarm() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.coordinator.onServiceStopped()
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun monitorWedgedDuringGraceEscalatesToAlarm() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.monitor.respondToRefresh = false
        rig.ticker.fire()
        rig.time.advance(ProtectionCoordinator.REFRESH_RESPONSE_TIMEOUT_MS)
        assertEquals(NativeProtectionState.ALARM, rig.state)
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
        rig.prerequisites.failing = listOf("notificationPermission")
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
        val wiped = Rig(startEpochSeconds = first.toLong() + 10)
        assertTrue((wiped.coordinator.snapshot()["watchEpoch"] as Int) > first)
    }

    // ------------------------------------------------ radio loss / flight mode (ADR-0016)

    private fun Rig.bluetoothOff(airplane: Boolean = false) {
        prerequisites.airplane = airplane
        prerequisites.failing = listOf("bluetoothEnabled")
        coordinator.onPrerequisitesChanged()
    }

    private fun Rig.bluetoothOn() {
        prerequisites.airplane = false
        prerequisites.failing = emptyList()
        coordinator.onPrerequisitesChanged()
    }

    @Test
    fun bluetoothOffWhileProtectedRaisesAChallengeInsteadOfSilentDegradation() {
        rig.armAndProtect()
        rig.bluetoothOff()
        assertEquals(NativeProtectionState.CHALLENGE, rig.state)
        assertEquals(listOf(ProtectionCoordinator.CHALLENGE_MS), rig.notifier.challenges)
        assertTrue(rig.notifier.degradedReasons.isEmpty())
        assertTrue("wake lock must be held through the challenge", rig.wake.held)
        assertEquals(0, rig.alarm.startCount)
        assertEquals(
            ProtectionCoordinator.CHALLENGE_MS,
            rig.coordinator.snapshot()["challengeRemainingMs"],
        )
    }

    @Test
    fun theChallengeNamesAirplaneModeWhenItIsTheCause() {
        rig.armAndProtect()
        rig.bluetoothOff(airplane = true)
        assertEquals("radio_off:airplane_mode", rig.store.records.last().detail)
        assertEquals(true, rig.coordinator.snapshot()["airplaneMode"])
    }

    @Test
    fun anUnansweredChallengeSoundsTheAlarmExactlyAtTheDeadline() {
        rig.armAndProtect()
        rig.bluetoothOff()
        rig.time.advance(ProtectionCoordinator.CHALLENGE_MS - 1)
        assertEquals(NativeProtectionState.CHALLENGE, rig.state)
        assertEquals(0, rig.alarm.startCount)
        rig.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertEquals(1, rig.alarm.startCount)
        assertEquals("challenge_not_confirmed", rig.store.records.last().detail)
        assertTrue(rig.notifier.challengeClearCount >= 1)
        assertNull(rig.coordinator.snapshot()["challengeRemainingMs"])
    }

    @Test
    fun radioLossDuringGraceIsAlsoChallengedAndNeverExtendsThroughNothing() {
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        rig.bluetoothOff()
        assertEquals(NativeProtectionState.CHALLENGE, rig.state)
        rig.time.advance(ProtectionCoordinator.CHALLENGE_MS)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun repeatedRadioNoiseDuringAChallengeDoesNotRestartTheDeadline() {
        rig.armAndProtect()
        rig.bluetoothOff()
        rig.time.advance(20_000)
        rig.bluetoothOff()
        rig.bluetoothOff()
        rig.ticker.fire()
        rig.time.advance(10_000)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun theOwnerCanNotDisarmAChallengeWithoutAuthenticating() {
        rig.armAndProtect()
        rig.bluetoothOff()
        assertThrows(IllegalStateException::class.java) { rig.coordinator.disarm("user") }
        assertEquals(NativeProtectionState.CHALLENGE, rig.state)
        assertTrue(rig.store.armedIntended())
    }

    @Test
    fun aConfirmedChallengeEntersFlightModeAndTellsTheWatch() {
        rig.armAndProtect()
        rig.bluetoothOff(airplane = true)
        rig.coordinator.confirmChallenge()
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        assertTrue(rig.store.flightStarted > 0)
        assertTrue(rig.notifier.challengeClearCount >= 1)
        val flight = rig.watch.sent.last { it["command"] == "FLIGHT" }
        assertEquals((ProtectionCoordinator.FLIGHT_MAX_SECONDS * 1000).toInt(), flight["flightMs"])
        rig.time.advance(10 * 60 * 1000L)
        assertEquals("no alarm after a confirmed challenge", 0, rig.alarm.startCount)
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
    }

    @Test
    fun confirmingWithoutAChallengeDoesNothing() {
        rig.armAndProtect()
        rig.coordinator.confirmChallenge()
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun flightModeCanBeDeclaredOnlyWhileProtected() {
        assertThrows(IllegalStateException::class.java) { rig.coordinator.declareFlightMode() }
        rig.armAndProtect()
        rig.emit(AnchorStatus.ABSENT)
        assertThrows(IllegalStateException::class.java) { rig.coordinator.declareFlightMode() }
        assertEquals(NativeProtectionState.GRACE, rig.state)
    }

    @Test
    fun aDeclaredFlightModeToleratesPlannedRadioLossWithoutChallengeOrAlarm() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        assertTrue(rig.watch.commands().contains("FLIGHT"))

        rig.bluetoothOff(airplane = true)
        rig.emit(AnchorStatus.ABSENT)
        rig.emit(AnchorStatus.UNKNOWN, "bluetooth_off")
        rig.time.advance(3_000_000)
        rig.ticker.fire()

        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        assertEquals(0, rig.alarm.startCount)
        assertTrue(rig.notifier.challenges.isEmpty())
        assertTrue(rig.notifier.degradedReasons.isEmpty())
        assertTrue(rig.coordinator.snapshot()["message"].toString().contains("NOT monitored"))
        assertNotNull(rig.coordinator.snapshot()["flightStartedEpochSeconds"])
    }

    @Test
    fun aPresentAnchorDoesNotEndDeclaredFlightModeEarly() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
    }

    @Test
    fun leavingFlightModeRevalidatesAndAlarmsWhenTheWatchNeverReturns() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.bluetoothOff(airplane = true)

        rig.bluetoothOn() // airplane off + Bluetooth on
        assertEquals(NativeProtectionState.ARMING, rig.state)
        assertTrue(rig.store.flightStarted == 0L)
        rig.time.runPending()
        rig.emit(AnchorStatus.ABSENT)
        // Awaited, never a silent disarm.
        assertEquals(NativeProtectionState.ARMING, rig.state)
        assertTrue(rig.store.armedIntended())
        rig.time.advance(ProtectionCoordinator.REVALIDATION_MS - 1)
        assertEquals(NativeProtectionState.ARMING, rig.state)
        rig.time.advance(1)
        assertEquals(NativeProtectionState.ALARM, rig.state)
        assertEquals("revalidation_expired_anchor_absent", rig.store.records.last().detail)
    }

    @Test
    fun aDeclarationMadeWhileStillConnectedIsNotEndedByTheHealthTick() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        repeat(5) {
            rig.time.advance(60_000)
            rig.ticker.fire()
        }
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        assertFalse(rig.store.flightSeenOff)
    }

    @Test
    fun theObservationThatTheRadioWentOffSurvivesProcessDeath() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.bluetoothOff(airplane = true)
        assertTrue(rig.store.flightSeenOff)
        rig.restartProcess()
        rig.bluetoothOn()
        assertEquals("landing is recognised after a restart", NativeProtectionState.ARMING, rig.state)
    }

    @Test
    fun aMissedBroadcastAfterLandingIsCaughtByTheHealthTick() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.bluetoothOff(airplane = true)
        rig.prerequisites.airplane = false
        rig.prerequisites.failing = emptyList()
        rig.ticker.fire() // no broadcast was delivered
        assertEquals(NativeProtectionState.ARMING, rig.state)
    }

    @Test
    fun aChallengeConfirmedWhileTheRadioIsOffStartsWithTheRadioSeenOff() {
        rig.armAndProtect()
        rig.bluetoothOff()
        rig.coordinator.confirmChallenge()
        assertTrue(rig.store.flightSeenOff)
    }

    @Test
    fun leavingFlightModeWithTheWatchBackResumesProtection() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.bluetoothOff(airplane = true)
        rig.bluetoothOn()
        rig.time.runPending()
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        rig.time.advance(10 * 60 * 1000L)
        assertEquals(0, rig.alarm.startCount)
    }

    @Test
    fun bluetoothSwitchedOnInsideAirplaneModeDoesNotEndTheDeclaration() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.bluetoothOff(airplane = true)
        rig.prerequisites.failing = emptyList() // earbuds: Bluetooth on, airplane mode still on
        rig.coordinator.onPrerequisitesChanged()
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
    }

    @Test
    fun theOwnerCanEndFlightModeAtAnyTime() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.coordinator.endFlightMode()
        assertEquals(NativeProtectionState.ARMING, rig.state)
        rig.emit(AnchorStatus.PRESENT)
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
    }

    @Test
    fun flightModeIsBoundedAndChallengesAgainAfterTheMaximumDuration() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.wallSeconds += ProtectionCoordinator.FLIGHT_MAX_SECONDS - 1
        rig.ticker.fire()
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        rig.wallSeconds += 1
        rig.ticker.fire()
        assertEquals(NativeProtectionState.CHALLENGE, rig.state)
        assertEquals(0L, rig.store.flightStarted)
    }

    @Test
    fun declaredFlightModeSurvivesProcessDeathAndStaysVisible() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.restartProcess()
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        assertTrue(rig.coordinator.snapshot()["message"].toString().contains("NOT monitored"))
        rig.startService()
        assertEquals("monitoring stays suspended, nothing alarms", NativeProtectionState.FLIGHT, rig.state)
    }

    @Test
    fun rebootDuringFlightModeKeepsFlightModeInsteadOfAlarming() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.restartProcess()
        rig.coordinator.onBootCompleted()
        assertEquals(NativeProtectionState.FLIGHT, rig.state)
        assertTrue(rig.notifier.degradedReasons.isEmpty())
    }

    @Test
    fun disarmingEndsFlightModeAndClearsItsRecord() {
        rig.armAndProtect()
        rig.coordinator.declareFlightMode()
        rig.coordinator.disarm("user")
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertEquals(0L, rig.store.flightStarted)
        assertFalse(rig.store.armedIntended())
    }

    @Test
    fun recoveryFromDegradationWithTheAnchorAbsentNowAlarmsInsteadOfSilentlyDisarming() {
        rig.armAndProtect()
        rig.coordinator.onServiceStopped()
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
        rig.startService()
        assertEquals(NativeProtectionState.ARMING, rig.state)
        rig.emit(AnchorStatus.ABSENT)
        assertEquals(NativeProtectionState.ARMING, rig.state)
        assertTrue("protection intent must be kept", rig.store.armedIntended())
        rig.time.advance(ProtectionCoordinator.REVALIDATION_MS)
        assertEquals(NativeProtectionState.ALARM, rig.state)
    }

    @Test
    fun aFreshArmWithTheAnchorAbsentStillRefusesToArm() {
        rig.coordinator.arm()
        rig.startService()
        rig.emit(AnchorStatus.ABSENT)
        assertEquals(NativeProtectionState.DISARMED, rig.state)
        assertFalse(rig.store.armedIntended())
    }

    @Test
    fun anArmingThatHearsNothingStillDegradesAfterTheArmingTimeout() {
        rig.coordinator.arm()
        rig.time.advance(ProtectionCoordinator.ARMING_TIMEOUT_MS)
        assertEquals(NativeProtectionState.DEGRADED, rig.state)
    }

    @Test
    fun theWatchReceivesTheAlarmClearPolicyWithEveryStateCommand() {
        rig.armAndProtect()
        assertEquals(false, rig.watch.sent.last { it["command"] == "ARMED" }["autoClear"])
        rig.coordinator.updateSettings(mapOf("alarmClearPolicy" to "auto_clear"))
        assertEquals(true, rig.watch.sent.last { it["command"] == "ARMED" }["autoClear"])
    }

    @Test
    fun simulatorCanDriveRadioLossAndRecovery() {
        rig.coordinator.updateSettings(mapOf("simulationMode" to true))
        rig.coordinator.arm()
        rig.startService()
        assertEquals(NativeProtectionState.PROTECTED, rig.state)
        rig.coordinator.simulate("radioOff")
        assertEquals(NativeProtectionState.CHALLENGE, rig.state)
    }

    private fun Rig.rigState() = this.coordinator.state()
}
