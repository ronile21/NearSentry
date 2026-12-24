# Project Context

## Product

NearSentry detects separation between a protected Samsung Android phone and a trusted Garmin Fenix 7X, and raises an alarm that only the owner can stop. These two devices are the only supported hardware.

## Architecture

- `app/`: Flutter. Presentation, settings and requests; never the owner of protection state.
- `native/android/`: Kotlin. `ProtectionCoordinator` owns state, deadlines, monitoring and alarm effects. It talks to Android and Garmin through ports.
- `packages/domain/`: Dart reference state machine; shares its test vectors with the Kotlin engine.
- `watch/garmin/`: Connect IQ app with its own alarm, background service and optional authenticated link (ADR-0019).
- Local only: no account, no server, no internet permission.

## Status

The version is in `VERSION`. What is implemented and what is unverified is in the matching record in `docs/05-versions/`. No version has evidence from the real phone and watch yet, unless `docs/06-operations/HARDWARE_VALIDATION.md` says otherwise.

## Unknown until measured on the devices

1. Time from real separation to the Garmin link change, and its behaviour at the edge of the range.
2. Survival of the service on Samsung over days, and battery use.
3. Delivery of messages while the watch app is closed.
4. Byte order of the shared secret in Connect IQ (the phone accepts both during pairing).
5. Layout, Hebrew and Russian letters on the watch.
6. Rate of false alarms in daily use.

Treat these as `HYPOTHESIS` in the sense of `GUARDRAILS.md`.
