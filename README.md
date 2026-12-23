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
- Latest source commit verified green: `da0866eabfcda1dddd30675896639b8ca217bb2f` ([GitHub Actions #1009](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51389929981)): Android Kotlin compilation/JVM unit tests and backend checks/tests passed.
- Active implementation branch: `fix/p0-main-kotlin-compile-2026-12-22`; current candidate head is being corrected after exact-head run #1072 found one GGUF filename fallback regression. Android compilation succeeded; 429 unit tests passed and one failed. Do not treat this candidate as verified until a new exact-head GitHub Actions run passes.
- This is not a release-ready or device-tested claim. The debug APK is for manual smoke testing only. Graph/runtime parity, durable process-death recovery, managed AI browser, provider integrations and production backend configuration remain incomplete.

## Safety and contribution rules

- Keep Llama Diagnostic as an in-app technical feature; do not introduce a separate APK/workflow.
- GitHub Actions is the sole intended CI gate; legacy CircleCI/GitLab configuration files are retained but disabled to avoid duplicate runs and accidental APK/release jobs.
- Do not merge to `main`, deploy or release without explicit user approval. APK packaging is disabled for normal CI and may be invoked only through the manual debug-artifact workflow input; do not run device tests on POCO M5 without explicit approval.
- Never commit secrets. Production Cloudflare activation remains blocked until D1/auth configuration and owner isolation are verified.
- A passing CI run proves only the checks on its exact SHA, not device behavior or end-to-end production readiness.
