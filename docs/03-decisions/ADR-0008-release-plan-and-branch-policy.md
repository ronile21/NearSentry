# ADR-0008: Reconciled Release Plan and Engineering-Session Branch Policy

- Status: Accepted
- Date: 2026-11-26
- Version: 0.1.0.1

## Context

The roadmap listed overlapping goals (`0.0.1.x` detection prototype and `0.0.3.x` Garmin spike already existed in `0.0.0.1`). `AGENTS.md` required all work on a version branch, but the engineering environment can only push to a tooling-created session branch and cannot create tags. The remote contained `v0.0.0.1` (frozen, tagged) and `v0.0.0.2` (owner work).

## Decision

- The numbered plan in `docs/05-versions/RELEASE_PLAN.md` replaces the roadmap's numbered goals.
- `v0.0.0.1` stays frozen. Audit results are an addendum (`AUDIT_v0.0.0.1.md`), never an edit of the release record.
- Work from this session is committed on the session branch on top of `v0.0.0.2`; per-version commit maps let the owner cut version branches/tags.
- Engineering completion and release acceptance are separate states. Only the owner creates tags, merges and declares a release.

## Alternatives considered

- Re-cutting `v0.0.0.1` with fixes: rejected, it would rewrite released history.
- One squashed "everything" version: rejected, loses traceability to the audit findings.

## Consequences

Branch rules in `AGENTS.md`/`BRANCHING_STRATEGY.md` describe the owner's long-lived policy; the session-branch exception is recorded here.

## Verification

`scripts/check-version-consistency.py` (CI) checks that `VERSION`, app/gradle/pubspec/watch metadata, changelog and version records agree.
