# ADR-0015: Reboot and Process-Death Policy (FR-012)

- Status: Accepted
- Date: 2026-11-26
- Version: 0.0.1.1

## Context

FR-012 required an explicit, observable reboot policy. 0.0.0.1 left armed intent persisted but did nothing after reboot, so a user could believe the phone was protected.

## Decision

- Armed intent is persisted synchronously.
- A process created while intent is armed starts in DEGRADED(`process_restarted_revalidation_required`); it never presents PROTECTED.
- `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` with armed intent: raise the DEGRADED notification (`device_restarted_revalidation_required`) and try to start the foreground service, which revalidates the anchor (ARMING → PROTECTED only on a fresh PRESENT observation). If Android refuses the service start, the notification changes to `service_start_blocked_after_restart` and asks the user to open the app.
- Opening the UI with armed intent but no running service restarts the service.
- The 120 s health alarm restarts a killed process and triggers self-heal.

## Alternatives considered

Disarm on reboot: safe but silently removes protection the user asked for. Auto-resume without revalidation: dishonest.

## Verification

`processRestartNeverRestoresAFalseProtectedState`, `bootWhileArmedRevalidatesAndNotifies`, `bootThatCannotStartTheServiceStaysVisiblyDegraded`; hardware HV-REBOOT-01.
