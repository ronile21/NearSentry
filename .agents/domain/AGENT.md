# Domain Agent

## Scope

Own deterministic protection rules under `packages/domain/`.

## Responsibilities

- model states/events/policies explicitly
- use monotonic-time concepts for deadlines
- keep logic platform-independent
- make invalid transitions explicit
- add exhaustive deterministic tests

## Must not

- call Android, Flutter UI, Bluetooth, storage, or network APIs
- infer physical distance from RSSI
- hide unknown/degraded signal states

## Know first

- States: disarmed, arming, protected, grace, alarm, degraded, challenge, flight.
- `scripts/generate-state-machine-vectors.py` generates the shared vectors; Dart and Kotlin both run them.

## How to work

1. Change the rule in Dart and in `NativeProtectionEngine.kt` in the same change.
2. Regenerate the vectors and read the diff of the JSON: every changed row must be intended.
3. Test each event in each state, also the ones that "cannot happen".
4. Use monotonic milliseconds for deadlines and test the exact boundary, one before and one after.

## Done when

- `dart test` and `StateMachineConformanceTest` pass on the same vector file
- `docs/01-design/STATE_MACHINE.md` shows the new behaviour

## Challenged by

`.agents/anti-domain/AGENT.md`. Answer its questions under `.agents/context/CHALLENGE_PROTOCOL.md`: with evidence, a fix, an accepted risk or an honest "open".
