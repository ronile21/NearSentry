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
| FR-013 visible degradation | `unknownSignalDegradesVisibly`, `degradedNeverRaisesAFalseHealthyStatus`, `lostPermissionDegradesAndRestorationRecovers`, `bluetoothOffWhileProtectedRaisesAChallengeInsteadOfSilentDegradation`, `permissionRevocationInGraceEscalatesToAlarm`, `serviceStopWhileArmedDegrades`, `armingThatNeverCompletesTimesOutVisibly`, `healthTickDegradesWhenTheMonitorStopsAnswering`, `AndroidAdaptersTest.degradedNotificationIsPostedAndCleared`, `monitoringNotificationNeverClaimsProtectionWhenDegraded` | HV-DEGRADE-01..04 |
| FR-015 ordered watch sync | `WatchProtocolTest`, `WatchSynchronizationTest` (12 cases) | HV-WATCH-01..04 |
| FR-016 watch authority | `watchStopCannotDismissAnActiveAlarm`, `watchStartIsRejectedWhileAlarmIsActive`, `duplicatedWatchControlIsAppliedOnce`, `staleWatchStopReplayCannotDisarmALaterSession` | HV-WATCH-05 |
| FR-017 monotonic enforcement | `DeadlineTimerTest`, `alarmIsNotDelayedByEarlierDeepSleep` | HV-DOZE-01 |
| NFR-005 privacy | no network permission in either manifest (`scripts/check-no-network.py`), `telemetryNeverContainsAnythingBeyondTheDeclaredSchema` | — |
| NFR-006 no biometric storage | `DismissalAuthenticator` only forwards AndroidX results; no persistence API used | — |
| NFR-007 testability | JVM-only coordinator tests with fakes | — |
| NFR-003 battery | none possible without hardware | HV-BATT-01 |
| NFR-008 compatibility | none possible without hardware | compatibility matrix in `HARDWARE_VALIDATION.md` |

## Forward requirements (0.1.0.2–0.1.0.47)

| Requirement | Automated tests | HW |
|---|---|---|
| FR-022 advisory evidence only shortens | `LossAndGraceTest`, `RiskAdaptiveMotionTest`, `SignalProcessorTest`, `PolicyIntegrationTest` | HV-INT-02a..07a |
| FR-023 validated config, profiles, auth on weakening | `ProfilesConfigTest`, `RulesAndWarningTest`, `ControlApiTest`, `AuthorizationMatrixDocTest` | HV-INT-08a..10a, 15a, 17a |
| FR-024 incident identity and stages | `IncidentLogTest`, `FeaturesAndEffectPlanTest.elevationIsAtHalfTheGraceAndAbsentForShortGraces`, `FeatureIntegrationTest.elevatedStageFiresAtHalfTheGraceAndNeverMovesTheAlarm`, `oneIncidentIdentityCoversGraceAndAlarmThenDismissal` | HV-INT-12a |
| FR-025 effect plan, silent mode, flash, preview | `FeaturesAndEffectPlanTest`, `FeatureIntegrationTest.silentMode*`, `radioLossAlarmsIgnoreSilentMode`, `flashChannelRunsWithTheAlarmAndStopsWithIt` | HV-INT-13a, 14a |
| FR-026 journal and tamper | `SecurityJournalTest`, `TamperObserverTest`, `FeatureIntegrationTest.tamperedJournalIsReportedAsATamperFinding` | HV-INT-16a, 21a |
| FR-027 find/location/map | `FeatureIntegrationTest.watchFindPhone*`, `findWatch*`, `locationIsRecordedOnlyWhenOptedIn`, `BidirectionalAndProtocolTest`, `feature_screens_test` | HV-INT-33a..36a |
| FR-028 surfaces never overstate | `StatusSurfacesTest`, `dashboard_screen_test` | HV-UI-02..04 |
| FR-029 backup | `ConfigBackupTest`, `FeatureIntegrationTest.backupRestoreIsRefusedWhileProtectedAndWorksWhenDisarmed` | HV-INT-47a |
| FR-030 localization | `l10n_test`, `layout_test` | HV-UI-05, HV-WATCH-10 |
| 0.1.0.18 phone lock | `FeatureIntegrationTest.phoneLock*` | HV-INT-18a |
| FR-031 authenticated link (0.1.0.19/20) | `LinkCryptoVectorTest`, `SecureLinkTest`, watch `NearSentryProtocolTest.mc` (compiled, not executed), `feature_screens_test` | HV-AUTH-T1..T4 |
| 0.1.0.44–46 analytics, power, self check | `InsightsTest`, `feature_screens_test` | HV-INT-44a, 46a, HV-BATT-01 |
