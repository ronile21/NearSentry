# Product Requirements

## Functional requirements

- **FR-001** The user can enroll exactly one trusted anchor in the first MVP.
- **FR-002** The user can arm and disarm protection.
- **FR-003** Arming is rejected when mandatory permissions or runtime prerequisites are missing.
- **FR-004** While armed, the native sentry continuously derives anchor presence.
- **FR-005** Loss of anchor presence moves the protection engine into a grace state.
- **FR-006** Anchor recovery during grace returns the system to protected without alarm.
- **FR-007** Grace expiry without recovery escalates to alarm.
- **FR-008** Every transition records timestamp, previous state, next state, cause, and relevant signal metadata.
- **FR-009** Alarm dismissal requires strong local user verification when available and permitted by Android.
- **FR-010** App UI can display current state and recent decision history.
- **FR-011** Process/UI recreation must not silently disarm an armed native sentry.
- **FR-012** Device reboot behavior must be explicit and observable; auto-rearm, if implemented, requires a documented policy.

- **FR-013** Whenever the runtime cannot trust its monitoring signal while armed (service stopped, Bluetooth off, permission lost, monitor not answering, arming not completing, process/device restart) the state is DEGRADED and the user is told through a high-priority notification, the status notification and the app. It is never presented as protected.
- **FR-014** Alarm dismissal outcomes (success, cancelled, failed, unavailable) are explicit and an unavailable authenticator never dismisses the alarm.
- **FR-015** Phone→watch state delivery is ordered and acknowledged (ADR-0013); a delayed or duplicated message never overrides a newer one, and an unconfirmed state is visible (`watchSync`).
- **FR-016** Watch-originated controls cannot dismiss an active alarm and cannot be replayed (ADR-0011).
- **FR-017** Grace deadlines and alarm effects are enforced in the monotonic clock domain while the CPU is held awake (ADR-0009).
- **FR-018** (D-1) Loss of monitoring while the anchor is already absent raises ALARM at once; degradation never discards a pending separation alarm (ADR-0016).
- **FR-019** (D-2) Whether a returning anchor clears a real alarm is an owner setting (`alarmClearPolicy`); the default requires fingerprint/PIN (ADR-0016).
- **FR-020** Bluetooth off or airplane mode while protected raises an authenticated "is it you?" challenge (30 s); no answer raises the alarm (ADR-0016).
- **FR-021** The owner can declare a bounded (24 h), authenticated flight mode; it ends by radio return or explicit action, re-validates the anchor and never silently disarms (ADR-0016).

## Non-functional requirements

- **NFR-001 Reliability:** detection must survive Flutter UI process recreation.
- **NFR-002 Latency:** the engine must not add avoidable polling latency to a confirmed disconnect.
- **NFR-003 Battery:** monitoring must have measurable and bounded power cost.
- **NFR-004 Explainability:** an alarm decision must be reconstructable from local telemetry.
- **NFR-005 Privacy:** MVP data remains local unless a later version explicitly introduces backend services.
- **NFR-006 Security:** no secret or biometric material is stored by NearSentry.
- **NFR-007 Testability:** state transitions are pure/deterministic outside platform adapters.
- **NFR-008 Compatibility:** supported Android/Garmin combinations are defined by a tested compatibility matrix, not assumed universal.
