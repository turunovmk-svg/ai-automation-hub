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
- Latest exact-head source verification: commit `3b60cef742fd8f3b3bb30e2552dff9b491554f2b`, GitHub Actions run [#1074](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51413802107) passed backend checks/tests and Android Kotlin compilation/JVM unit tests (no APK packaging).
- Current source batch hardens JWT expiry and optional `nbf`/`iat` validation in both backend verifiers; exact-head CI is pending.
- This is not a release-ready or device-tested claim. The debug APK is for manual smoke testing only. Graph/runtime parity, durable process-death recovery, managed AI browser, provider integrations and production backend configuration remain incomplete.

## Safety and contribution rules

- Keep Llama Diagnostic as an in-app technical feature; do not introduce a separate APK/workflow.
- GitHub Actions is the sole intended CI gate; legacy CircleCI/GitLab configuration files are retained but disabled to avoid duplicate runs and accidental APK/release jobs.
- Do not merge to `main`, deploy or release without explicit user approval. APK packaging is disabled for normal CI and may be invoked only through the manual debug-artifact workflow input; do not run device tests on POCO M5 without explicit approval.
- Never commit secrets. Production Cloudflare activation remains blocked until D1/auth configuration and owner isolation are verified.
- A passing CI run proves only the checks on its exact SHA, not device behavior or end-to-end production readiness.
