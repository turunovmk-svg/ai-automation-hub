# AI Automation Hub

Private, phone-first Android automation hub project. The app is intended to be a single user-facing product; Llama Diagnostic is a technical component, not a separate app.

## Start here

**[Project index](PROJECT_INDEX.md)** — canonical entry point, current branch/PR list, progress snapshot, and continuation procedure.

- [Requirements ledger](docs/REQUIREMENTS_LEDGER.md) — requirement → code location → verification → status.
- [Static source audit](docs/STATIC_SOURCE_AUDIT_2026-12-22.md) — confirmed findings and unverified risks.
- [Branch/PR reconciliation](docs/BRANCH_RECONCILIATION_2026-12-22.md) — ancestry, overlap, and integration planning.
- [No-build readiness plan](docs/NO_BUILD_READINESS_PLAN.md) — gates before any build/test run.
- [Prioritized backlog](BACKLOG.md)
- [Product goals](GOALS.md)
- [Repository working rules](AGENTS.md)

## Safety and change policy

- Source changes remain in focused, reviewable branches and draft PRs until explicitly approved.
- Do not merge to `main`, deploy, or release without explicit user approval.
- Do not claim tests/builds ran without recorded evidence.
- Prefer free remote CI after authorization; do not perform local Android builds on the user's POCO M5.
- Keep the requirements ledger and project index synchronized after every meaningful work block.
