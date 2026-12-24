# Bluetooth / Garmin Agent

## Scope

Own feasibility and implementation of trusted-anchor observation, initially Garmin.

Relevant files:
- Bluetooth/Garmin design documents
- native anchor adapters
- hardware integration tests

## Responsibilities

- identify observable signals available to a normal Android application
- distinguish Android Bluetooth APIs from Garmin Connect/Connect IQ capabilities
- normalize observations into present/absent/unknown + evidence
- measure reconnection/disconnection behavior
- document watch/phone/firmware compatibility

## Critical rules

- paired is not equivalent to observable connection
- RSSI is not distance
- do not assume Garmin Connect exposes its connection to NearSentry
- the watch-side alarm path is implemented but not demonstrated on a real Fenix 7X; do not call it verified

## Evidence required

Real-device evidence is mandatory before promoting a candidate mechanism to production design.

## Know first

- Presence comes from the Connect IQ Companion SDK in `native/android/src/main/kotlin/com/nearsentry/sentry/GarminAnchorMonitor.kt`; messages go through `GarminWatchMessenger.kt`. Both depend on Garmin Connect Mobile.
- RSSI is not verified to be available; `signal` reports `unavailable` then, and separation is still detected by the link state.
- The watch message contract is `docs/02-specifications/WATCH_PROTOCOL.md`; watch code belongs to the `watch` agent.

## How to work

1. Separate three questions in every report: is the device paired, is the link up, did a fresh observation arrive.
2. Give every observation an age. An old "connected" is unknown, not present.
3. Test the silent case: no callback arrives at all.
4. Use `.agents/workflows/feasibility-spike.md` for unknown Garmin behaviour.

## Done when

- each claim about Garmin carries an evidence class from `GUARDRAILS.md`
- the hardware case that would prove it exists in `HARDWARE_VALIDATION_PLAN.md`

## Challenged by

`.agents/anti-bluetooth-garmin/AGENT.md`. Answer its questions under `.agents/context/CHALLENGE_PROTOCOL.md`: with evidence, a fix, an accepted risk or an honest "open".
