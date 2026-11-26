# ADR-0010: Watch START Always Arms Real Protection

- Status: Accepted
- Date: 2026-11-26
- Version: 0.0.1.1

## Context

Audit finding F-06: a watch `START` while developer simulation mode was on silently turned simulation off (introduced in 0.0.0.1, undocumented).

## Decision

The watch is a production control surface. `START` therefore never arms a simulated session: if simulation mode is on it is switched off first, the override is recorded in telemetry (`watch_control_start` / `simulation_mode_disabled_by_watch_start`), and arming proceeds with real prerequisites. Simulation can only be armed from the phone UI.

## Alternatives considered

Rejecting watch START while simulating: safer for developers, but a watch that appears to do nothing is a worse failure for real users.

## Consequences

Existing behaviour preserved and now explicit and observable.

## Verification

`watchStartLeavesSimulationAndRecordsIt`, `watchStartArmsRealProtection`.
