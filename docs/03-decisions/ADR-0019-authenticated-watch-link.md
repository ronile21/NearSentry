# ADR-0019: Authenticated phone-watch link with owner-verified pairing

- Status: Accepted (owner delegated all design details on 2026-12-05)
- Date: 2026-12-24
- Versions: 0.1.0.19, 0.1.0.20
- Supersedes: decision 9 of ADR-0018 ("Authenticated transport, phone side only")
- Builds on: ADR-0011 (watch STOP boundary), ADR-0013 (epoch/seq ordering)

## Context

ADR-0018 delivered message authentication on the phone only, with modes `OFF`, `SIGN_ONLY` and `ENFORCE`, no way to give the watch a key, and no watch implementation. That did not meet the approved scope. Connect IQ provides ECDH, SHA-256 and HMAC (`Toybox.Cryptography`), so both sides can be implemented.

Threats considered: another phone app or a device that sends application messages in the name of the watch or the phone; a man in the middle during pairing; replay of old messages; loss of the key on one side.

## Decision

1. **Pairing** uses ECDH P-256 with a commitment and a six-digit numeric comparison. The owner starts it on the phone (fingerprint/PIN), compares the digits, confirms on the phone and presses START on the watch. Either side alone never creates a key. Pairing ends after 120 s and is only possible while protection is off.
2. **Every message is authenticated once paired**: HMAC-SHA256, first 16 bytes, over a canonical text with a direction prefix. The canonical form and test vectors are normative in `WATCH_PROTOCOL.md`. There is no "optional" mode to downgrade to.
3. **Replay**: the existing `epoch`/`seq` order protects phone messages; the phone additionally persists the last accepted `(wepoch, cseq)` of signed watch controls, so an old signed STOP stays invalid after a restart.
4. **Fail-secure exception:** a paired watch still shows and sounds an `ALARM` that has no valid MAC, but takes no settings from it and does not move its replay window. A lost key must never silence an alarm. The price is that an attacker who can already send messages to the watch can cause a false alarm, never silence.
5. **Key storage:** the phone seals the key with an Android Keystore AES-GCM key; if that fails, pairing fails. The watch keeps the key in the Connect IQ application storage, which has no hardware-backed alternative.
6. **Lost key:** shown on the dashboard, on the pairing screen and in the self check. The phone rejects watch messages until the owner pairs again. The watch accepts pairing during its own alarm, because that is how a lost key is recovered.
7. **Unpaired is the default** and behaves exactly as before; the loss alarm does not depend on pairing.

## Consequences

- Watch STOP and other controls cannot be forged or replayed on a paired link. A signed STOP still cannot dismiss an alarm (ADR-0011).
- Garmin documents the byte order of public keys but not of the shared secret. The phone tries both orders once, during pairing only; this is covered by tests, not by a real watch.
- Someone who can read the storage of the watch can read the key.

## Verification

`SecureLinkTest` and `LinkCryptoVectorTest` (vectors from an independent Python implementation). The Monkey C sources and tests compile with the real compiler against a substitute device definition; they were not executed. Physical cases HV-AUTH-T1 to T4 are **not executed**.
