# ADR-0018: Alarm lifecycle, independent effects, tamper journal, find-device, transport authentication and status surfaces

- Status: Accepted (owner delegated all design details on 2026-12-05)
- Date: 2026-12-05
- Versions: 0.1.0.12–0.1.0.14, 0.1.0.16, 0.1.0.18–0.1.0.21, 0.1.0.32–0.1.0.36, 0.1.0.39–0.1.0.47
- Builds on: ADR-0016 (fail-secure), ADR-0017 (advisory intelligence, authorization matrix)

## Context

The remaining approved versions extend what happens around an incident (stages, effects, evidence, recovery tools) and around the app (widget, tile, language, backup). None of them may weaken the invariants: the native layer decides, a missing answer alarms, nothing here may delay or suppress an alarm, degraded protection is shown loudly, no network.

## Decisions

1. **One incident identity, a forward-only stage.** `IncidentLog` (durable, 50 entries) opens an incident when GRACE starts and closes it with an outcome. Stages are `WARNING → ELEVATED → FULL` and only move forward. `ELEVATED` fires at half of the *original* grace (graces shorter than 4 s skip it) and is attention-only. The alarm deadline is owned by the engine and is never touched by the stage logic.
2. **Effects are a plan, fail-secure.** `EffectPlanner` is the only place that chooses channels (sound, vibration, flash, watch alert; the alarm notification is always on). If every perceivable channel would be off, the sound is forced on. *Silent mode* (owner opt-in, authenticated) removes the phone's own sound and vibration only for a plain separation while the watch confirmed the armed state; radio loss, degraded monitoring, an unanswered challenge and an unconfirmed watch always sound.
3. **Weakening rule.** Any feature switch that gives an attacker an easier time (`elevatedStage` off, `watchAlert` off, `silentMode` on, `bidirectional` off) needs fingerprint/PIN; enabling the phone lock needs its own authorization and the device-admin grant.
4. **Phone lock.** Only `force-lock`, only on entering ALARM, only with owner opt-in and grant. It is documented as raising the bar, not as prevention.
5. **Security journal.** Append-only, bounded, SHA-256 hash chain of short sanitised reason codes. Edit/delete/reorder of retained entries is detected. It is tamper-evident, **not** tamper-proof: whoever controls app storage can rewrite the chain (residual risk, stated in the UI).
6. **Tamper observer.** Reports lost prerequisites while armed, clock jumps, configuration changes outside the authorized path, a broken journal and unclean stops. Findings are visible (dashboard, self check, widget/tile) and journaled once; they do not change the protection state.
7. **Find devices.** *Find phone* (watch → phone `CONTROL`) rings a dedicated locate sound for ≤ 60 s, never during an alarm; *find watch* (phone → watch `FIND`) is an untracked, bounded request. Both are conveniences, not alarms, and their delivery is not guaranteed.
8. **Bidirectional protection.** The watch alarms on phone loss by default. The owner may switch it off (authenticated); the phone then sends `bidi=false` and the watch shows that it is off.
9. **Authenticated transport (phone side only).** HMAC-SHA256 with nonce window and downgrade resistance is implemented and tested, **default OFF**, and `ENFORCE` is refused until hardware-verified watch support is recorded. The key is never sent to the watch by this code. Reason: a Monkey C verifier could not be compiled or tested here and a broken watch build would remove the anchor.
10. **Status surfaces.** Widget and Quick Settings tile render `StatusPresentation`, which shows "Protected" only for the native PROTECTED state without findings; the widget carries a launcher-counted age. The tile may arm (adds protection); everything else opens the app.
11. **Backup.** AES-256-GCM, PBKDF2-HMAC-SHA256 (210 000 iterations); configuration only; validated with `ConfigValidator` before any write; export and restore need authentication; restore only while disarmed.
12. **Localization.** English text is the key (`tr()`); six languages for the screens added from 0.1.0.9; the language preference is stored natively. Everything not covered stays English and is listed in the version record.
13. **Analytics and power.** Counters only, local, resettable (data deletion needs authentication). Protection cadence is never reduced to save power.

## Consequences

- All 34 remaining approved versions have engineering implementations with JVM/Flutter tests, but **no hardware evidence**. Every version record lists its HV cases as NOT EXECUTED.
- 0.1.0.19/0.1.0.20 are phone-side complete and watch-side blocked; they must not be described as delivering authenticated transport end to end.
- 0.1.0.43 covers a bounded part of the UI, as documented.
