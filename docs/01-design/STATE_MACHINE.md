# Protection State Machine

## States

- **DISARMED** — no protection active.
- **ARMING** — runtime is validating prerequisites and trusted-anchor presence.
- **PROTECTED** — monitoring healthy and anchor present.
- **GRACE** — anchor absent and a monotonic deadline is active.
- **ALARM** — deadline expired without recovery.
- **DEGRADED** — monitoring cannot produce a trustworthy signal.

## Core transitions

- DISARMED + arm -> ARMING
- ARMING + anchor present -> PROTECTED
- ARMING + anchor absent -> DISARMED
- PROTECTED + anchor absent -> GRACE
- GRACE + anchor present -> PROTECTED
- GRACE + grace deadline reached -> ALARM
- ALARM + authenticated dismissal -> DISARMED
- ALARM + anchor recovery -> PROTECTED
- any armed monitoring state + runtime failure -> DEGRADED
- DEGRADED + runtime recovery -> ARMING, then anchor must be revalidated
- any non-disarmed state + explicit disarm -> DISARMED

## Timing invariant

Grace deadlines use monotonic elapsed time:
- Dart reference: caller-provided monotonic microseconds
- Android enforcement: `SystemClock.elapsedRealtime()`

Wall-clock changes do not extend or shorten an active grace period.

## Duplicate events

Repeated absent observations while already in GRACE do not extend the original deadline. Repeated ALARM effects are idempotent. A real anchor recovery after ALARM stops alarm effects and returns protection to PROTECTED; it does not disarm the system.

## Process recovery

Persisted `armedIntended=true` does not restore a false PROTECTED state. A recreated native runtime starts DEGRADED/ARMING and requires fresh monitor validation.

## Conformance vectors

`docs/02-specifications/state_machine_vectors.json` lists the expected result of every one of the 10 events in every one of the 6 states (60 vectors). The Dart reference engine (`packages/domain`) and the Android engine (`native/android`) are both tested against that file; a divergence fails CI.

## Health-driven transitions (Android runtime)

The coordinator raises DEGRADED, with the reason stored in telemetry, the snapshot (`degradedReason`) and a high-priority notification, for:

- `required_prerequisite_lost:<ids>` (Bluetooth off, permission revoked, notifications disabled), from the Bluetooth state receiver or the health tick
- `foreground_service_stopped` / `foreground_service_not_running`
- `monitor_not_responding` (no observation within 5 s of a refresh request)
- `arming_validation_timeout` (ARMING longer than 20 s)
- `process_restarted_revalidation_required`, `device_restarted_revalidation_required`, `service_start_blocked_after_restart`
- Garmin SDK reasons (`connectiq_*`)

Leaving DEGRADED always goes through ARMING and a fresh PRESENT observation. See ADR-0009 and ADR-0015.

## Known policy gaps

`GRACE + degraded → DEGRADED` discards the pending alarm (ADR-0014, owner decision D-1).
