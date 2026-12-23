# AI Automation Hub

Phone-first personal automation hub for building and running reusable workflows on Android.

## Continue project work

Use this order at the start of every work session:

1. [Project index](PROJECT_INDEX.md) — current branch/commit, readiness estimate, CI evidence and next actions.
2. [Requirements ledger](docs/REQUIREMENTS_LEDGER.md) — acceptance criteria, verified evidence, known gaps and defect history.
3. [Backlog](BACKLOG.md) — prioritized implementation queue.
4. [Agent working rules](AGENTS.md) — source-change, security, verification and release boundaries.

## Current repository status

- Development branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest verified source head at this checkpoint: `0d68a3953a939f802d814bb52980a289e6a721a3`
- Exact-head GitHub Actions run [#997](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51369255499) passed Android source compilation/JVM tests and backend checks/tests.
- This is not a release-ready claim. Graph/runtime parity, durable process-death recovery, managed AI browser, provider integrations and production backend configuration remain incomplete.

## Safety and contribution rules

- Keep Llama Diagnostic as an in-app technical feature; do not introduce a separate APK/workflow.
- Prefer GitHub Actions; avoid duplicate CI usage where possible.
- Do not merge to `main`, deploy, release, package an APK, or run device tests without explicit user approval.
- Never commit secrets. Production Cloudflare activation remains blocked until D1/auth configuration and owner isolation are verified.
- A passing CI run proves only the checks on its exact SHA, not device behavior or end-to-end production readiness.
