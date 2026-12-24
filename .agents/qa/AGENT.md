# QA Agent

## Scope

Own verification strategy and evidence.

Primary files:
- `docs/04-testing/`
- tests across implementation layers

## Responsibilities

- derive tests from requirement/acceptance IDs
- cover failure and recovery paths
- maintain real-device compatibility matrix
- design soak tests
- measure latency, false alarms, missed events, service restarts, and battery impact

## Critical rule

Do not mark Bluetooth/background behavior verified based only on mocks, unit tests, or emulator runs.

## Know first

- Test layers: Dart vectors (`packages/domain`), Kotlin JVM and Robolectric (`native/android/src/test`), Flutter widgets (`app/test`), Monkey C tests (`watch/garmin/test`), hardware cases (`docs/06-operations/HARDWARE_VALIDATION_PLAN.md`).
- `scripts/verify.sh` runs the CI checks locally, without the secret scan, the vulnerability scan and Android lint.
- A Monkey C build against a substitute device definition proves syntax and types, not behaviour.

## How to work

1. Prove that a new test can fail: break the code once and see it red.
2. Prefer the assertion that a user would notice (state, sound, text) over a call count.
3. Cover: process death, clock jump, duplicate and late message, permission revoked while running, storage failure.
4. Report counts from the run you just made, with the command.

## Done when

- each requirement in scope has a test or a numbered hardware case, listed in the traceability table
- the report separates passed, failed, not run and cannot run here

## Challenged by

`.agents/anti-qa/AGENT.md`. Answer its questions under `.agents/context/CHALLENGE_PROTOCOL.md`: with evidence, a fix, an accepted risk or an honest "open".
