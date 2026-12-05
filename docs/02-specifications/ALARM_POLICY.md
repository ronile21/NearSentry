# Alarm Policy

## Defaults

- grace interval: 3 seconds
- allowed configurable range: 1–15 seconds
- phone-side alarm enabled by default
- sound enabled by default
- vibration enabled by default

## Escalation

On transition to ALARM:
- create/update high-importance alarm notification
- request full-screen alarm surface where Android permits
- play the system alarm ringtone in looping mode where supported
- start repeating vibration waveform
- keep alarm effects idempotent

## Wake behaviour

A partial wake lock is held through GRACE and ALARM so the grace deadline and alarm effects are enforced even when the screen is off (ADR-0009). The alarm notification is ongoing and cannot be swiped away.

## Recovery and dismissal

- `alarmClearPolicy` (Settings, ADR-0016): `require_auth` (default) keeps the alarm until fingerprint/PIN dismissal even if the anchor returns; `auto_clear` stops sound/vibration and returns the runtime to PROTECTED when the real trusted anchor returns
- recovery never DISARMs protection; monitoring continues
- degradation (Bluetooth off, permission lost, service restart, monitor failure) while the anchor is already absent raises ALARM immediately (D-1)
- Bluetooth off or airplane mode while protected raises an "is it you?" challenge (fingerprint/PIN, 30 s); no answer = ALARM. A confirmed answer enters bounded FLIGHT mode (24 h)
- manual dismissal requires `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` on API 26–27 and 30+, and `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` on API 28–29 (ADR-0012)
- every authentication outcome is explicit; the alarm screen shows why dismissal is unavailable (for example no screen lock) and the alarm stays active
- the alarm screen closes itself when the alarm ends by anchor recovery
- the watch can never dismiss an alarm: `STOP` during ALARM is refused and `MUTE` only silences the watch (ADR-0011)
- recovery without authentication exists only when the owner selects `auto_clear` (ADR-0016)
- developer simulation does not introduce an unsecured production dismissal path
- TEST_ALARM is diagnostic and is not auto-cleared merely because the phone is connected

## Platform limitation

Full-screen intent permission/capability is OS/policy-controlled. If denied, notification/audio/vibration still provide escalation. Physical-device behavior must be validated.
