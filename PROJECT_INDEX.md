# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest verified source SHA: `a225f2b03c9ad1ab979adc3767ea929c8a866c8f`; exact-head GitHub Actions run [#1073](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51410365830) passed backend checks/tests and Android Kotlin compilation/JVM unit tests. No APK packaging.
- PR #23 is open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Next source batch adds Home run-start race protection and safer runnable-scenario selection, plus history filters. These changes require a new exact-head CI run.
- No device testing, merge, deploy or release. Full product remains incomplete; production backend ownership/auth parity, process-death recovery, browser agent loop and provider integrations are major gaps.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
