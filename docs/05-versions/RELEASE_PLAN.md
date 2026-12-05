# Release Plan

This plan reconciles the roadmap (`docs/00-product/ROADMAP.md`, which listed overlapping goals) with the repository as it actually exists. It supersedes the numbered goals of the earlier roadmap; the roadmap file now points here.

## Verified repository state (2026-11-26)

`git ls-remote origin` showed:

| Ref | Commit | Meaning |
|---|---|---|
| `refs/heads/master`, `develop`, `v0.0.0.1` | `eb35be7` | v0.0.0.1 closed |
| `refs/tags/v0.0.0.1` | annotated → `eb35be7` | released |
| `refs/heads/v0.0.0.2` | `79a14fa` | owner's in-flight V2 (touch UX, reconnect, branding) |

`claude/vibrant-planck-o2vj6s` is a temporary engineering-session branch created by the tooling, **not** one of the project's version branches. All work in this document was committed there on top of `79a14fa`; no remote branch other than that session branch was written, no tag was created, nothing was force-pushed or deleted.

## Versions

Numbering is `MAJOR.MINOR.PATCH.BUILD`. Scope per version, mapped to the work that exists in this repository:

| Version | Theme | Scope | Status |
|---|---|---|---|
| **0.0.0.1** | Foundation / MVP | Frozen. Audit addendum `AUDIT_v0.0.0.1.md`; no code or release-note rewrites | Released; audited |
| **0.0.0.2** | Watch UX, reconnect, identity | Touch controls, reconnect reconciliation, branding (owner work on `v0.0.0.2`); state synchronisation moved to 0.0.3.1 | Source complete; hardware validation pending |
| **0.0.1.1** | Reliable detection / native background monitoring | `ProtectionCoordinator` architecture, `DeadlineTimer`, wake lock, Doze-capable health supervision, prerequisite watcher, reboot/process recovery, visible DEGRADED, durable writes, conformance vectors | Engineering complete; hardware pending |
| **0.0.2.1** | Alarm lifecycle & authentication | Dismissal authentication policy and failure UX, alarm-screen lifecycle, recovery/STOP/simulation policy ADRs | Engineering complete; hardware pending |
| **0.0.3.1** | Garmin companion integration | Protocol v2 (ordering, ACK, retry, resync, replay protection), watch admission logic, protocol spec | Engineering complete; Monkey C compile + hardware pending |
| **0.1.0.1** | Closed Alpha release candidate | CI, coverage gates, version-consistency gate, hardware validation kit and compatibility matrix | Engineering-complete RC; **owner acceptance and hardware evidence pending** |

Additional wearable vendors, multiple anchors and other forward capabilities remain out of scope for the six baseline versions above. On 2026-11-27 the owner approved 48 further versions, with explicit exclusions; see [Forward Release Plan](FORWARD_RELEASE_PLAN.md) for the authoritative detailed scope and gates.

### Why the engineering commits are not one branch per version

The environment could push only to the session branch and could not create tags. Commits on that branch are grouped by version in `docs/05-versions/v0.1.0.1.md` ("Commit map") so the owner can cut `v0.0.1.1`, `v0.0.2.1`, `v0.0.3.1` and `v0.1.0.1` at the listed commits, or accept the branch as a single squashed integration. Engineering completion and release acceptance stay separate: the owner decides tags, merges (`close-version` skill) and the Closed Alpha declaration.

## Gates per version

A version is *engineering-complete* when:

1. all documented requirements for it have an automated test or are explicitly listed as hardware-only;
2. CI-equivalent local run is green (see `docs/04-testing/TEST_STRATEGY.md`);
3. documentation, changelog and version record match the code;
4. every hardware-only requirement has a numbered procedure in `HARDWARE_VALIDATION_PLAN.md`.

A version is *accepted* only after the owner records hardware evidence. Until then every hardware row stays `UNVERIFIED`.

## Owner decisions requested

| ID | Decision | Recommendation | Default until decided |
|---|---|---|---|
| D-1 | Behaviour when monitoring degrades during GRACE (R-01) | Escalate to ALARM when degradation happens with the anchor already absent (fail-secure) | Current behaviour: DEGRADED + loud notification. **Decided and implemented 2026-12-05: fail-secure (ADR-0016).** |
| D-2 | Whether anchor recovery after a real alarm should clear the alarm without authentication (F-04) | Keep, but add an opt-in "require authentication to clear alarm" setting | Current behaviour preserved. **Decided and implemented 2026-12-05: owner-selectable `alarmClearPolicy`, default `require_auth` (ADR-0016).** |
| D-3 | Reboot policy (FR-012) | Revalidating auto-resume (implemented) | Implemented as ADR-0015 |

## Owner-approved forward roadmap (2026-11-27)

- [Detailed forward release plan](FORWARD_RELEASE_PLAN.md): 0.1.0.2–0.1.0.47 remain approved (34 versions); 0.1.0.48 and 0.1.0.50 were rejected and, on 2026-12-05, 14 more were removed by the owner (other hardware, family protection, distribution). Preserve numbering and separate prospective scope from release history.
- Final approved target: 0.1.0.47. No future version is represented as implemented or verified by this approval. Complete baseline hardware acceptance and outstanding owner decisions before closing subsequent versions.
- [Independent implementation specifications for every approved forward version](../02-specifications/forward/README.md), including stable requirement IDs and version-specific acceptance tests.
