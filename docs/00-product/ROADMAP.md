# Roadmap

The numbered release plan, including what is implemented, verified and pending, lives in
[`docs/05-versions/RELEASE_PLAN.md`](../05-versions/RELEASE_PLAN.md). This file keeps the product direction.

## Direction

1. **0.0.0.x** — foundation and MVP (frozen at 0.0.0.1; 0.0.0.2 watch UX / identity).
2. **0.0.1.x** — reliable detection and native background monitoring.
3. **0.0.2.x** — complete alarm lifecycle, authentication and Android reliability.
4. **0.0.3.x** — Garmin companion integration and communication.
5. **0.1.x** — fully validated Closed Alpha: real-device soak, false-positive tuning, crash/reboot/radio-failure scenarios, compatibility matrix.

## Owner-approved forward roadmap (2026-11-27)

The [detailed forward release plan](../05-versions/FORWARD_RELEASE_PLAN.md) is authoritative for the next 48 approved versions through 0.1.0.51. It supersedes the previous unscheduled "Later" list for the approved items only. The Closed Alpha baseline remains subject to hardware acceptance.

| Range | Focus |
|---|---|
| 0.1.0.2–0.1.0.11 | Signal intelligence and adaptive policies |
| 0.1.0.12–0.1.0.21 | Alarm lifecycle and security |
| 0.1.0.32–0.1.0.36 | Bidirectional protection, find phone/watch, last known location and local incident map |
| 0.1.0.39–0.1.0.46 | UX, localization and operational reliability |
| 0.1.0.47 | Encrypted configuration backup |

Explicitly rejected: 0.1.0.48 (cloud contact alerts) and 0.1.0.50 (iOS / Apple Watch). These identifiers remain gaps. On 2026-12-05 the owner removed all planning for other hardware (other Garmin models, Wear OS, Galaxy Watch, Pixel Watch, BLE tags, multiple anchors/assets, luggage), family protection (0.1.0.49) and production distribution (0.1.0.51); only the owner's Garmin Fenix 7X and Samsung phone are in scope (ADR-0016). Their identifiers also remain reserved gaps. No unlisted capabilities are authorized.

For the full development requirements of every approved version, open the [individual version specifications](../02-specifications/forward/README.md).
