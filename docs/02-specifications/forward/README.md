# Detailed forward-version specification index

Approved 2026-11-27. This directory contains independent implementation specifications for all 34 approved versions (14 versions were removed on 2026-12-05, see the plan). Each has requirements with stable IDs, component responsibilities, data/state contracts, E2E behavior, failure paths, security/privacy, verification and acceptance gates. These are planned requirements, not evidence of implementation or release. The authoritative approved numbering and common gates are in [FORWARD_RELEASE_PLAN.md](../../05-versions/FORWARD_RELEASE_PLAN.md).

| Version | Detailed implementation specification | Approval |
|---|---|---|
| 0.1.0.2 | [Signal acquisition and proximity inference](v0.1.0.2.md) | APPROVED / PLANNED |
| 0.1.0.3 | [Transient disconnect filtering](v0.1.0.3.md) | APPROVED / PLANNED |
| 0.1.0.4 | [Separation pattern classification](v0.1.0.4.md) | APPROVED / PLANNED |
| 0.1.0.5 | [Adaptive sensitivity](v0.1.0.5.md) | APPROVED / PLANNED |
| 0.1.0.6 | [Phone and wearable motion fusion](v0.1.0.6.md) | APPROVED / PLANNED |
| 0.1.0.7 | [Deterministic risk scoring](v0.1.0.7.md) | APPROVED / PLANNED |
| 0.1.0.8 | [Protection configuration](v0.1.0.8.md) | APPROVED / PLANNED |
| 0.1.0.9 | [Named protection profiles](v0.1.0.9.md) | APPROVED / PLANNED |
| 0.1.0.10 | [Automatic profile selection](v0.1.0.10.md) | APPROVED / PLANNED |
| 0.1.0.11 | [Early warning on watch](v0.1.0.11.md) | APPROVED / PLANNED |
| 0.1.0.12 | [Multi-stage alarm lifecycle](v0.1.0.12.md) | APPROVED / PLANNED |
| 0.1.0.13 | [Independent sound and vibration](v0.1.0.13.md) | APPROVED / PLANNED |
| 0.1.0.14 | [Watch-only silent-phone mode](v0.1.0.14.md) | APPROVED / PLANNED |
| 0.1.0.15 | [High-risk protection preset](v0.1.0.15.md) | APPROVED / PLANNED |
| 0.1.0.16 | [Observable tamper and monitoring failure](v0.1.0.16.md) | APPROVED / PLANNED |
| 0.1.0.17 | [Sensitive action authorization](v0.1.0.17.md) | APPROVED / PLANNED |
| 0.1.0.18 | [Opt-in local phone locking](v0.1.0.18.md) | APPROVED / PLANNED |
| 0.1.0.19 | [Authenticated transport design and implementation](v0.1.0.19.md) | APPROVED / PLANNED |
| 0.1.0.20 | [Impersonation and replay resistance](v0.1.0.20.md) | APPROVED / PLANNED |
| 0.1.0.21 | [Protected security event journal](v0.1.0.21.md) | APPROVED / PLANNED |
| 0.1.0.22 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.23 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.24 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.25 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.26 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.27 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.28 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.29 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.30 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.31 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.32 | [Bidirectional protection](v0.1.0.32.md) | APPROVED / PLANNED |
| 0.1.0.33 | [Find phone from watch](v0.1.0.33.md) | APPROVED / PLANNED |
| 0.1.0.34 | [Find watch from phone](v0.1.0.34.md) | APPROVED / PLANNED |
| 0.1.0.35 | [Last known incident location](v0.1.0.35.md) | APPROVED / PLANNED |
| 0.1.0.36 | [Local incident map](v0.1.0.36.md) | APPROVED / PLANNED |
| 0.1.0.37 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.38 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.39 | [Unified protection dashboard](v0.1.0.39.md) | APPROVED / PLANNED |
| 0.1.0.40 | [Android home-screen widget](v0.1.0.40.md) | APPROVED / PLANNED |
| 0.1.0.41 | [Android Quick Settings tile](v0.1.0.41.md) | APPROVED / PLANNED |
| 0.1.0.42 | [Watch UI refinement](v0.1.0.42.md) | APPROVED / PLANNED |
| 0.1.0.43 | [Six-language localization](v0.1.0.43.md) | APPROVED / PLANNED |
| 0.1.0.44 | [Local reliability analytics](v0.1.0.44.md) | APPROVED / PLANNED |
| 0.1.0.45 | [Phone and watch power optimization](v0.1.0.45.md) | APPROVED / PLANNED |
| 0.1.0.46 | [Self-diagnostics and guided recovery](v0.1.0.46.md) | APPROVED / PLANNED |
| 0.1.0.47 | [Encrypted local backup and restore](v0.1.0.47.md) | APPROVED / PLANNED |
| 0.1.0.48 | Cloud contact alerts | REJECTED / DO NOT IMPLEMENT |
| 0.1.0.49 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |
| 0.1.0.50 | iOS / Apple Watch | REJECTED / DO NOT IMPLEMENT |
| 0.1.0.51 | removed by owner 2026-12-05 | REMOVED / DO NOT IMPLEMENT |

Do not create implementation tasks for rejected entries. Keep version IDs unchanged. At implementation time, create the corresponding permanent release record under docs/05-versions using the repository template; do not treat these prospective specifications as release evidence.
