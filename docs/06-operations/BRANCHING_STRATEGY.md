# Branching Strategy

## Active version branch

Current active development branch:

- `v0.0.0.2` — the only branch used for implementation, fixes, build tooling, tests, and documentation for version `v0.0.0.2`.

Version `v0.0.0.1` is released and frozen.

Until the user explicitly changes this rule:
- do not develop on `develop`
- do not develop on `master`
- do not modify released `v0.0.0.1`
- do not automatically merge `v0.0.0.2` into long-lived branches

## Long-lived branches

- `master` — stable released branch.
- `develop` — integration branch and source used to open the current version branch.

## Version flow

1. Open the next version branch from the synchronized released/integration head.
2. Work directly on the explicitly selected version branch.
3. Keep all commits for that version on that branch.
4. Validate the version branch independently.
5. Close the version using `.agents/skills/close-version/SKILL.md`.
6. Merge/synchronize only when the user explicitly instructs version closure.

## Current rule

For the owner's V2 work `v0.0.0.2` is the authoritative branch. The consolidated engineering line through 0.1.0.1 is described in `docs/05-versions/RELEASE_PLAN.md`; its commits live on the session branch recorded in `docs/05-versions/v0.1.0.1.md` until the owner cuts the version branches.


## Engineering-session exception (ADR-0008)

Automated engineering sessions may be restricted to a tooling-created branch (for example `claude/<name>`) and cannot create tags or version branches. Work from such a session lands on that branch, grouped by version in the version record's commit map. The owner cuts version branches/tags from those commits and performs closure with `close-version`. This exception does not allow writes to `master`, `develop` or a released version branch.

## Owner decision 2026-12-05: two long-lived branches only

The owner wants only `develop` and `master`; version branches are short-lived and removed after closure. Consolidation (merging the `v0.0.0.2` / `0.1.0.1` work into `develop`, then releasing to `master`, and deleting the other branches) is a human action. Engineering sessions restricted to a tooling-created branch do not perform it. Suggested sequence for the owner:

```bash
git fetch --all --prune
git checkout develop && git merge --no-ff claude/blissful-cannon-jyzq97
git checkout master && git merge --no-ff develop && git tag v0.1.0.1   # only after hardware acceptance
```

Delete the superseded branches only after checking `git branch -r --merged develop`.
