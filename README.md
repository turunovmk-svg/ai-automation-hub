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
- Latest backend logic batch: `3604e9d1fd2da6395a56f0799adb41fd05b5029d` (condition literal typing and branch-edge identity); regression tests are in `backend/tests/engine-condition.test.js` at `2662635b6e8f5a295b1f9b40531071b35412b67e`. Exact-head CI is not available yet; do not claim this batch is verified. Earlier run [#51588468333](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51588468333) was cancelled before Android SDK setup, although backend steps had completed successfully. APK packaging is not part of normal CI.
- Approval decisions are bound to the exact pending ID; actions remain busy until completion and failures show safe feedback without execution logs. The Home dashboard displays the real pending-confirmation count and adapts the label to narrow widths. The confirmation queue now exposes a safe cleanup action for orphaned rows after a script is deleted; cleanup requires successful checkpoint removal and fails closed; unit tests cover missing-script, exact-ID, and unresolved-row eligibility.
- Existing AI bounds/cancellation, checkpoint invalidation, graph preflight, browser write confirmation, SSRF defenses and account/sync ownership checks remain in place.
- This is not a release-ready or device-tested claim. Iteration-aware process-death recovery, durable workflow dispatch, production backend ownership/configuration, managed browser agent loop, native Llama inference and provider/social integrations remain incomplete.

## Safety and contribution rules

- Keep Llama Diagnostic as an in-app technical feature; do not introduce a separate APK/workflow.
- GitHub Actions is the sole intended CI gate; legacy CircleCI/GitLab configuration files are retained but disabled to avoid duplicate runs and accidental APK/release jobs.
- Do not merge to `main`, deploy or release without explicit user approval. APK packaging is disabled for normal CI and may be invoked only through the manual debug-artifact workflow input; do not run device tests on POCO M5 without explicit approval.
- Never commit secrets. Production Cloudflare activation remains blocked until D1/auth configuration and owner isolation are verified.
- A passing CI run proves only the checks on its exact SHA, not device behavior or end-to-end production readiness.
