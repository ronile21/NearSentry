# Requirement Traceability

Automated evidence only. "HW" means the requirement also needs real-device evidence from `docs/06-operations/HARDWARE_VALIDATION_PLAN.md`; until that evidence is recorded the requirement is **not** claimed verified end to end.

| Requirement | Automated tests | HW |
|---|---|---|
| FR-001 one anchor | `ProtectionCoordinatorTest.enrollRequiresAnAvailableAnchor` | HV-ENROLL-01 |
| FR-002 arm/disarm | `armValidatesAnchorBeforeReportingProtected`, `watchStopDisarmsWhenNoAlarmIsActive`, `StateMachineConformanceTest` | HV-LIFE-01 |
| FR-003 arming rejected without prerequisites | `armIsRejectedWhenRequiredPrerequisitesAreMissing`, `armRollsBackWhenAndroidRefusesToStartTheService`, `armIsRejectedWithoutAnEnrolledAnchor` | HV-PERM-01 |
| FR-004 continuous monitoring | `healthTickRefreshesTheMonitorAndStaysProtectedWhenItAnswers` | HV-DOZE-02 |
| FR-005/006/007 grace, recovery, alarm | `separationEscalatesToAlarmAtTheGraceDeadline`, `recoveryDuringGraceNeverAlarms`, `duplicateAbsentObservationsDoNotExtendTheDeadline`, Dart/Kotlin conformance | HV-LIFE-02..04 |
| FR-008 telemetry | `everyAcceptedTransitionIsRecordedWithCause`, `SentryRepositoryTest` | — |
| FR-009 / FR-014 dismissal | `DismissalAuthPolicyTest`, `DismissalAuthenticatorTest`, `ordinaryDisarmCannotDismissAnActiveAlarm`, `authenticatedDismissalDisarmsAndStopsEverything` | HV-AUTH-01..04 |
| FR-010 UI state/history | `sentry_models_test`, `protection_controller_test`, `protection_status_card_test` | HV-UI-01 |
| FR-011 UI recreation must not disarm | `processRestartNeverRestoresAFalseProtectedState` (state is never silently PROTECTED), `armedIntentAndAnchorSurviveANewRepositoryInstance` | HV-LIFE-05 |
| FR-012 reboot | `bootWhileArmedRevalidatesAndNotifies`, `bootThatCannotStartTheServiceStaysVisiblyDegraded`, `bootWhileDisarmedDoesNothing` | HV-REBOOT-01 |
| FR-013 visible degradation | `unknownSignalDegradesVisibly`, `degradedNeverRaisesAFalseHealthyStatus`, `bluetoothDisabledDegradesAndRestorationRecovers`, `permissionRevocationInGraceDegrades`, `serviceStopWhileArmedDegrades`, `armingThatNeverCompletesTimesOutVisibly`, `healthTickDegradesWhenTheMonitorStopsAnswering`, `AndroidAdaptersTest.degradedNotificationIsPostedAndCleared`, `monitoringNotificationNeverClaimsProtectionWhenDegraded` | HV-DEGRADE-01..04 |
| FR-015 ordered watch sync | `WatchProtocolTest`, `WatchSynchronizationTest` (12 cases) | HV-WATCH-01..04 |
| FR-016 watch authority | `watchStopCannotDismissAnActiveAlarm`, `watchStartIsRejectedWhileAlarmIsActive`, `duplicatedWatchControlIsAppliedOnce`, `staleWatchStopReplayCannotDisarmALaterSession` | HV-WATCH-05 |
| FR-017 monotonic enforcement | `DeadlineTimerTest`, `alarmIsNotDelayedByEarlierDeepSleep` | HV-DOZE-01 |
| NFR-005 privacy | no network permission in either manifest (`scripts/check-no-network.py`), `telemetryNeverContainsAnythingBeyondTheDeclaredSchema` | — |
| NFR-006 no biometric storage | `DismissalAuthenticator` only forwards AndroidX results; no persistence API used | — |
| NFR-007 testability | JVM-only coordinator tests with fakes | — |
| NFR-003 battery | none possible without hardware | HV-BATT-01 |
| NFR-008 compatibility | none possible without hardware | compatibility matrix in `HARDWARE_VALIDATION.md` |
