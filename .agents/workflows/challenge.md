# Workflow: Challenge

Use before closing work that touches protection, alarms, authentication, the watch protocol, permissions or stored data, and whenever the owner asks for it.

1. Name the change (commit range, files or document) and the professional role that owns it.
2. Load `.agents/context/CHALLENGE_PROTOCOL.md` and `.agents/anti-<role>/AGENT.md`.
3. Challenger: read the change, then write the questions with `.agents/templates/CHALLENGE.md`.
4. Professional: answer each one with `PROVEN`, `FIXED`, `ACCEPTED RISK` or `OPEN`.
5. Challenger: one follow-up round, then the verdict.
6. Store the results where they belong (test, ADR, version record, hardware plan). Report the verdict and all open items to the owner in the owner's language.

Run it in the current session by default. Use separate agents only as described under "Cost" in `.agents/README.md`.

Useful pairs: a protocol change `anti-watch` + `anti-security`; a new screen `anti-ux`; a background change `anti-reliability`; a release `anti-release` + `anti-qa`.
