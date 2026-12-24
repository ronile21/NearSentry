# NearSentry Agent Infrastructure

Permanent engineering roles for this repository. Any agent tool or person can use them; Claude Code finds them through `.claude/agents/`.

Each professional has an **ANTI agent**. The professional builds; the ANTI agent asks the hard questions that a thief, a dead battery or a tired owner would ask, and does not accept a guess as an answer.

| Professional | Owns | Challenger |
|---|---|---|
| [`orchestrator`](orchestrator/AGENT.md) | splits work, assigns owners, closes tasks | [`anti-orchestrator`](anti-orchestrator/AGENT.md) |
| [`product`](product/AGENT.md) | requirements, scope, acceptance criteria | [`anti-product`](anti-product/AGENT.md) |
| [`architect`](architect/AGENT.md) | boundaries, contracts, ADRs | [`anti-architect`](anti-architect/AGENT.md) |
| [`domain`](domain/AGENT.md) | deterministic state machine | [`anti-domain`](anti-domain/AGENT.md) |
| [`android`](android/AGENT.md) | native runtime, service, alarm effects | [`anti-android`](anti-android/AGENT.md) |
| [`bluetooth-garmin`](bluetooth-garmin/AGENT.md) | watch presence and Garmin feasibility | [`anti-bluetooth-garmin`](anti-bluetooth-garmin/AGENT.md) |
| [`watch`](watch/AGENT.md) | Connect IQ app on the Fenix 7X | [`anti-watch`](anti-watch/AGENT.md) |
| [`flutter`](flutter/AGENT.md) | phone screens and bridge use | [`anti-flutter`](anti-flutter/AGENT.md) |
| [`ux`](ux/AGENT.md) | clarity under stress, accessibility | [`anti-ux`](anti-ux/AGENT.md) |
| [`localization`](localization/AGENT.md) | six languages, right-to-left | [`anti-localization`](anti-localization/AGENT.md) |
| [`security`](security/AGENT.md) | threats, authentication, data exposure | [`anti-security`](anti-security/AGENT.md) |
| [`qa`](qa/AGENT.md) | tests and evidence | [`anti-qa`](anti-qa/AGENT.md) |
| [`reliability`](reliability/AGENT.md) | background survival, timing, battery | [`anti-reliability`](anti-reliability/AGENT.md) |
| [`docs`](docs/AGENT.md) | coherence and history | [`anti-docs`](anti-docs/AGENT.md) |
| [`release`](release/AGENT.md) | versions, CI, installation, closure | [`anti-release`](anti-release/AGENT.md) |

## How to use them

In Claude Code, name the agent in the request:

- "Use the `android` agent to ..."
- "Use `anti-security` on the last change"
- "Run a challenge on the pairing screen": follow `workflows/challenge.md`

Other tools and people read `AGENT.md` of the role together with the shared files below.

## Cost

- Agents run only when the owner asks for them, or when a workflow that the owner asked for names them. They never start by themselves and are not part of CI.
- The default is **one session that takes the roles in turn**: work as the professional, then read the ANTI file and answer its questions. A separate agent is worth its cost when an independent view matters, above all for `anti-security`, `anti-qa` and `anti-architect`.
- Start at most one professional and one challenger for a change, unless the owner asks for more. An agent does not start other agents.
- When the owner says stop, stop everything at once and check that nothing is still running.

## Shared files

- `context/PROJECT.md`: what exists and what is unknown
- `context/GUARDRAILS.md`: assumptions that are never allowed, evidence classes
- `context/CHALLENGE_PROTOCOL.md`: rules between professionals and ANTI agents
- `workflows/`: feature, challenge, feasibility spike, incident debugging
- `templates/`: task, handoff, review, challenge
- `skills/close-version/SKILL.md`: the only way to close a version (documentation gate, version to `develop`, `develop` to `master`, tag and release)

## Changing or adding a role

1. Edit or create `.agents/<role>/AGENT.md` and `.agents/anti-<role>/AGENT.md`, and add the role to the table above.
2. Run `python3 scripts/sync-agents.py`. It writes `.claude/agents/`; do not edit those files by hand.
3. CI runs `python3 scripts/sync-agents.py --check`: every professional needs a challenger, and every repository path named in an agent file must exist.

When a real defect slips through, add the question that would have found it to the matching ANTI agent.

This directory holds durable instructions only: no private reasoning, no transcripts, no scratch notes.
