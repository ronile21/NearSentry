# ADR-0017: Advisory protection intelligence, profiles, rules and authorization matrix

- Status: Accepted (owner delegated all design details on 2026-12-05)
- Date: 2026-12-05
- Versions: 0.1.0.2 – 0.1.0.11 (signal, loss model, grace policy, risk, adaptive sensitivity, motion, profiles, rules, config validation, early warning), 0.1.0.8/0.1.0.17 core (control API, authorization matrix)

## Context

The forward plan adds smarter proximity handling without weakening the invariants: RSSI is not distance, the Garmin API is not verified to expose RSSI, Android cannot guarantee prevention of tampering, and the security-critical runtime must not depend on Flutter.

## Decision

1. **Evidence is advisory.** `Signal`, `LossModel`, `Motion` and `Risk` only produce an *assessment* and a *risk level*. The deterministic `NativeProtectionEngine` (mirrored by the Dart `ProtectionEngine`, 155 shared vectors) stays the only authority on state transitions.
2. **Risk may only shorten the grace.** `GracePolicy.decide` never returns more than the configured grace unless the owner enabled "reduce false alarms"; that extension applies only to a suspected *transient* loss at LOW risk and non-HIGH sensitivity, capped by the owner maximum (≤ 5 s), the learned bound and a 15 s hard cap. Unknown evidence never lowers risk.
3. **No RSSI claims.** Signal-based features degrade to "unavailable" when the platform gives no RSSI; the UI and diagnostics say so. No distance is computed or shown.
4. **Configuration is validated natively.** `ConfigValidator` rejects out-of-range or unknown values; changes that weaken protection (`weakens`) require authentication. Flutter cannot bypass it.
5. **Profiles and rules** are stored as JSON blobs in `SentryStore`. A profile switch during GRACE/ALARM/CHALLENGE is deferred; leaving the locked (maximum) profile requires authentication. Rules (time/location/Wi-Fi-free, local only) may select profiles but never disarm.
6. **Early warning** (`WARN`) is a best-effort, untracked, non-state watch message with a bounded duration. The watch never changes armed state on it and never needs to acknowledge it.
7. **Authorization matrix.** `ControlApi` is the single native entry for Flutter control calls. The native `AuthorizationMatrix` decides which actions require a fingerprint/PIN; `MainActivity` only shows the prompt, and a single-use `AuthSession` ticket is consumed by the action.

## Consequences

- Protection can become stricter automatically but is never silently relaxed beyond the owner-approved bounds.
- All features are local-first; no network dependency is added.
- Everything here is verified by JVM tests only. Behaviour on the real Samsung phone/Fenix 7X, Garmin RSSI availability and the APK build remain unverified.
