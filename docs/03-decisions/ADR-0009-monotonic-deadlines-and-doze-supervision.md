# ADR-0009: Monotonic Deadline Timers, Wake Lock and Doze-Capable Health Supervision

- Status: Accepted
- Date: 2026-11-26
- Version: 0.0.1.1

## Context

Audit findings F-01/F-02. `Handler.postAtTime` takes `SystemClock.uptimeMillis()`, which stops during deep sleep; grace deadlines were `elapsedRealtime()` values. The mismatch delayed the alarm by the accumulated sleep time. Nothing kept the CPU running during a grace period, and nothing detected a monitor that silently stopped reporting.

## Decision

1. `DeadlineTimer` requests only *relative* delays. On every wake-up it re-reads `elapsedRealtime()`: early wake-up re-arms for the remainder, late wake-up fires immediately.
2. A partial wake lock is held while the state is GRACE (until deadline + 10 s) and ALARM (refreshed on health ticks, 2 min cap per acquisition).
3. A health tick runs every 30 s while the process is awake and through an inexact `setAndAllowWhileIdle` alarm (120 s) so a killed process or Doze maintenance window still runs a check. Each check verifies prerequisites, service liveness and asks the Garmin monitor to publish a fresh observation; no answer within 5 s ⇒ DEGRADED(`monitor_not_responding`).
4. DEGRADED self-heals (restart service/monitor) when the cause disappears; recovery always passes through ARMING and requires a fresh PRESENT observation.
5. `SCHEDULE_EXACT_ALARM` is **not** requested. Exact alarms are unnecessary because the grace deadline is enforced under a wake lock, and the permission is user-revocable on Android 14+.

## Alternatives considered

- `AlarmManager.setExactAndAllowWhileIdle` for the grace deadline: needs a special-access permission that can be revoked, and grace is seconds long; rejected.
- Foreground service alone: does not keep the CPU awake and does not fix the clock-domain bug.

## Consequences

- Detection latency of a *silently dead* monitor is bounded by Doze alarm throttling (documented, not guaranteed).
- Battery: one 30 s main-thread tick while awake, one inexact alarm per 2 min; to be measured in HV-BATT-01.
- The platform guarantee is unchanged: Android may still kill the process or block service starts; those cases surface as DEGRADED.

## Verification

`DeadlineTimerTest`, coordinator tests on a virtual two-clock platform (`VirtualTime`), `AndroidAdaptersTest`; hardware HV-DOZE-01..03.
