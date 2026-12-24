# Authorization matrix (0.1.0.17)

Single source of truth: `AuthorizationMatrix.requirements` in `native/android/.../Authorization.kt`; `ControlApiTest` and `AuthorizationMatrixDocTest` keep this file and the code in step.

Principle: anything that makes protection **easier to defeat**, or proves the owner is present after a security event, needs fingerprint/PIN (`STRONG`); anything that only **adds** protection does not (`NONE`). The native `ControlApi` decides; `MainActivity` only shows the prompt and runs the returned action through a single-use, expiring `AuthSession` ticket. Biometric material is never stored or inspected.

| Action | Requirement | Reason |
|---|---|---|
| `arm` | NONE | adds protection |
| `disarm` | STRONG | removes protection |
| `dismissAlarm` | STRONG | ends a security event |
| `confirmChallenge` | STRONG | proves the owner after radio loss |
| `declareFlightMode` | STRONG | suspends separation monitoring |
| `endFlightMode` | NONE | restores monitoring |
| `settings.strengthen` | NONE | adds protection |
| `settings.weaken` | STRONG | reduces protection |
| `anchor.enrollFirst` | NONE | initial setup |
| `anchor.replace` | STRONG | changes the trusted device |
| `profile.select` | NONE | selecting a profile never disarms |
| `profile.leaveMaximum` | STRONG | leaves the locked profile |
| `automation.change` | STRONG | a rule can select weaker protection |
| `backup.export` | STRONG | exposes configuration |
| `backup.import` | STRONG | replaces configuration |
| `data.delete` | STRONG | removes evidence |
| `phoneLock.change` | STRONG | changes theft response |
| `find.phoneRequest` | NONE | locating only |
| `find.watchRequest` | NONE | locating only |
| `features.weaken` | STRONG | reduces protection |
| `features.strengthen` | NONE | adds protection |
| `link.pair` | STRONG | decides which watch is believed |
| `link.unpair` | STRONG | removes message authentication |
| `journal.export` | STRONG | evidence leaves the app |
| `incident.delete` | STRONG | removes evidence |
| `incident.label` | NONE | adds the owner's opinion, removes nothing |

Not a matrix entry because it is not an action: reading snapshots, journal, incidents, diagnostics and reports.
