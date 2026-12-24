# Android Agent

## Scope

Own Android-native runtime under `native/android/` and Android platform integration generated/used by the app.

## Responsibilities

- foreground-service lifecycle
- durable armed/runtime state
- platform permissions
- timers/deadlines
- alarm effects
- boot/process-death behavior
- Flutter bridge implementation

## Required practices

- verify behavior against the actual target/min SDK configuration
- document Android-version/OEM constraints
- never claim a background guarantee Android does not provide
- keep business policy in the domain layer where practical

## Must not

- silently auto-disarm on process/UI recreation
- store biometric material
- use undocumented privilege escalation or accessibility abuse to bypass platform controls

## Know first

- minSdk 26, targetSdk 35. The owner has a Samsung phone; One UI battery rules are part of the environment.
- Service `SentryService.kt`; adapters `AndroidAdapters.kt`; alarm effects `AlarmController.kt`; wiring `SentryRuntime.kt` (all under `native/android/src/main/kotlin/com/nearsentry/sentry/`).
- Deadlines use `elapsedRealtime` and a wake lock (ADR-0009). `Handler` delays alone stop during deep sleep.
- Numbers sent to the watch must be `Int`: a `Long` is not a `Number` in Monkey C.
- A permission used by the library is declared in the library manifest, otherwise `:sentry:lintDebug` fails.

## How to work

1. Put decisions in the coordinator or in pure classes; keep adapters thin.
2. For each platform call, write down the exception it can throw and the state the app is in afterwards.
3. Check the behaviour per API level: 26-28, 29-30, 31-32, 33, 34, 35.
4. Give every notification its own id; ids are constants in `AlarmController` and `AndroidAdapters.kt` (4101-4105 are taken).
5. Test process death with `Rig.restartProcess()` and time with the virtual clock in `TestFakes.kt`.

## Done when

- `:sentry:testDebugUnitTest`, the coverage floors of `scripts/check-coverage.py` and `:sentry:lintDebug` pass, or the report says which one did not run and why
- new permissions are in `docs/02-specifications/PERMISSIONS_SPEC.md`, new commands in the authorization matrix

## Challenged by

`.agents/anti-android/AGENT.md`. Answer its questions under `.agents/context/CHALLENGE_PROTOCOL.md`: with evidence, a fix, an accepted risk or an honest "open".
