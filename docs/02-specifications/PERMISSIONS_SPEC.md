# Android Permissions Specification

## Manifest permissions

- `BLUETOOTH` / `BLUETOOTH_ADMIN` for Android <= 11 compatibility
- `BLUETOOTH_CONNECT` for modern connected-device access
- `POST_NOTIFICATIONS` on Android 13+
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_CONNECTED_DEVICE`
- `VIBRATE`
- `WAKE_LOCK`
- `USE_FULL_SCREEN_INTENT`
- `RECEIVE_BOOT_COMPLETED`: protection is checked again after a restart (ADR-0015)
- `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`: optional; only for the last known place of an incident and for place rules. Requested only when the owner switches on `recordLocation` or adds a place rule, never at start
- `FOREGROUND_SERVICE_LOCATION`: lets the running monitoring service read the last known place. The service declares this type only when a location permission is granted; without it monitoring runs unchanged
- Device admin `force-lock` (0.1.0.18): optional, granted by the owner in the system screen

There is no `INTERNET` permission (`scripts/check-no-network.py`).

## Required at arm time

- Bluetooth enabled
- BLUETOOTH_CONNECT granted when runtime permission applies
- notification permission/enabled when runtime permission applies

## Recommended/conditional

- battery optimization exemption: recommended because OEM policies can interrupt monitoring
- full-screen intent capability: preferred for alarm UX but Android may restrict it

## UX behavior

Every prerequisite exposes:
- stable ID
- user-facing label
- current state
- required/recommended classification
- explanation
- action path when available

No permission is requested solely because it might be useful later.
