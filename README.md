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
- Latest source HEAD before the current batch: `0ea8891291eb1d56e0d9c50b9e02494a180f6d59`; the next exact-head CI run is pending. Last confirmed source gate [#1087](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51441892130) passed Android Kotlin compilation/JVM unit tests and backend checks/tests (no APK packaging).
- The Home dashboard now previews actions, side effects, validation findings and missing secret names before starting a scenario; invalid or incomplete workflows cannot be launched from this entry point. Graph motion remains restrained and preserves the existing visual system.
- This is not a release-ready or device-tested claim. Graph/runtime parity, durable workflow dispatch, production backend ownership/configuration, process-death recovery, managed AI browser and provider integrations remain incomplete.

## Safety and contribution rules

- Keep Llama Diagnostic as an in-app technical feature; do not introduce a separate APK/workflow.
- GitHub Actions is the sole intended CI gate; legacy CircleCI/GitLab configuration files are retained but disabled to avoid duplicate runs and accidental APK/release jobs.
- Do not merge to `main`, deploy or release without explicit user approval. APK packaging is disabled for normal CI and may be invoked only through the manual debug-artifact workflow input; do not run device tests on POCO M5 without explicit approval.
- Never commit secrets. Production Cloudflare activation remains blocked until D1/auth configuration and owner isolation are verified.
- A passing CI run proves only the checks on its exact SHA, not device behavior or end-to-end production readiness.
