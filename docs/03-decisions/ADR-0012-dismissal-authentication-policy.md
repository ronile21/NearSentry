# ADR-0012: Alarm Dismissal Authentication Policy per Android API Level

- Status: Accepted
- Date: 2026-11-26
- Version: 0.0.2.1

## Context

Audit finding F-03. FR-009 requires strong local verification when available. AndroidX Biometric rejects `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` on API 28 and 29, so on those devices `canAuthenticate` failed and `AlarmActivity` returned silently; there were no error callbacks.

## Decision

- API 26–27 and 30+: `BIOMETRIC_STRONG | DEVICE_CREDENTIAL`.
- API 28–29: `BIOMETRIC_WEAK | DEVICE_CREDENTIAL` (the only combination AndroidX supports there). This is a deliberate, documented downgrade confined to Android 9–10; the device credential path remains strong.
- All outcomes are explicit: `Success` (only value that may dismiss), `Cancelled`, `Failed(message)`, `Unavailable(message)`. `AlarmActivity` shows the reason (for example "no screen lock set") and keeps the alarm active.
- If the device has no secure lock, the alarm cannot be dismissed from the phone; it still ends when the trusted device returns. The Setup flow must warn about this (tracked in the hardware plan, HV-AUTH-03).
- No biometric material is stored (NFR-006).
- `AlarmActivity` finishes itself when the alarm ends by recovery.

## Alternatives considered

KeyguardManager confirm-credential intent on API 28–29 to keep strong-only: more code paths that cannot be unit tested; revisit if Android 9–10 devices are in the support matrix.

## Verification

`DismissalAuthPolicyTest`, `DismissalAuthenticatorTest`; hardware HV-AUTH-01..04.
