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
- Latest source HEAD: `b8e53cea3882a02a6bca9f29eface64e09811dc7`; exact-head GitHub Actions run [#1088](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51442277795) is pending. Last confirmed source gate [#1087](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51441892130) passed Android Kotlin compilation/JVM unit tests and backend checks/tests (no APK packaging).
- Current UI batch adds restrained Bézier graph connections and animated node/port emphasis, preserving the graphite/lime/paper system. See `docs/design/OPEN_UI_MOTION_REFERENCES.md`.
- This is not a release-ready or device-tested claim. Graph/runtime parity, durable workflow dispatch, production backend ownership/configuration, process-death recovery, managed AI browser and provider integrations remain incomplete.

## Safety and contribution rules

- Keep Llama Diagnostic as an in-app technical feature; do not introduce a separate APK/workflow.
- GitHub Actions is the sole intended CI gate; legacy CircleCI/GitLab configuration files are retained but disabled to avoid duplicate runs and accidental APK/release jobs.
- Do not merge to `main`, deploy or release without explicit user approval. APK packaging is disabled for normal CI and may be invoked only through the manual debug-artifact workflow input; do not run device tests on POCO M5 without explicit approval.
- Never commit secrets. Production Cloudflare activation remains blocked until D1/auth configuration and owner isolation are verified.
- A passing CI run proves only the checks on its exact SHA, not device behavior or end-to-end production readiness.
