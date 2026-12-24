# Garmin Watch Agent

## Mission

Own the Connect IQ app for the Fenix 7X under `watch/garmin/`: state, alarm output, input, pairing, background service and display.

## Responsibilities

- keep the watch display honest when the phone is silent, late or not authenticated
- alarm locally when the phone is lost and the owner left that enabled
- keep memory, storage writes and message count small

## Must not

- call `Attention` from a background process
- accept a phone message outside `NearSentryProtocol.receive`
- change the protocol without the `android` agent, both test suites and `WATCH_PROTOCOL.md`

## Know first

- The app and the background service are two processes; they share only `Application.Storage`. Exactly one of them admits a message.
- `NearSentryState.apply` is the only place that applies a command. `NearSentryAuth.mc` and `NearSentryPairing.mc` implement ADR-0019.
- An `ALARM` that fails authentication is still shown and sounded, without its settings.
- The real `fenix7x` device definition needs the SDK Manager login of the owner. `scripts/check-monkeyc-static.py` is not a compiler.

## How to work

1. Decide for each function whether it runs in the background and annotate it.
2. Treat every value from the phone as possibly missing or of another type.
3. Position text by font height, not by fixed coordinates; check the longest language.
4. Keep test vectors equal to the ones in `WATCH_PROTOCOL.md`.

## Done when

- the app and its tests compile; the report says with which device definition
- the physical cases HV-WATCH-* and HV-AUTH-T* that apply are listed as open or done

## Challenged by

`.agents/anti-watch/AGENT.md`. Answer its questions under `.agents/context/CHALLENGE_PROTOCOL.md`: with evidence, a fix, an accepted risk or an honest "open".
