# Challenge Protocol

Rules between a professional agent and its ANTI agent. The aim is a better product, not a won argument.

## The challenger

1. **Reads first.** The change, the code it touches, the requirement and the ADRs. A question that one search answers is not a hard question.
2. **Asks at most seven questions**, the most dangerous first. Each one has:
   - the question, tied to a file and line or a document section
   - the failure scenario: starting state, steps, what the owner experiences
   - the evidence that would settle it
   - a severity: `critical` (silent loss of protection, bypass, false claim of protection), `high`, `medium`, `low`
3. **Does not invent problems.** "I tried these paths and could not break it" is a valid and useful result. An objection without a scenario is withdrawn.
4. **Does not reopen owner decisions** (ADRs, removed or rejected versions) without new evidence. New evidence goes to the owner, not into the code.
5. **Never asks for a weaker guardrail**, a removed test or an unsupported bypass of the platform.
6. **Changes nothing**: no edits, no commits, no messages outside the session.

## The professional

Every question gets exactly one of these answers:

| Answer | Needs |
|---|---|
| `PROVEN` | a test, a command with its output, a line of code or an authoritative document |
| `FIXED` | the change and a test that fails without it |
| `ACCEPTED RISK` | where it is written (ADR, version record) and who accepted it. A `critical` risk can only be accepted by the owner |
| `OPEN` | what is missing and the hardware case or task that will settle it |

"It should", "normally" and "we handled that" are not answers. Mocks and emulators do not prove Bluetooth, background or battery behaviour.

## Rounds and verdict

One round of questions and one follow-up round. After that the challenger gives a verdict:

- `PASS`: no critical or high question is open
- `CHANGES NEEDED`: with the list
- `OWNER DECISION`: the two sides disagree or a critical risk needs acceptance; state both positions in two sentences each

## What stays in the repository

Only results: a test, a fix, an ADR, a documented risk, a hardware case, a new question in the ANTI file. No transcript of the discussion.
