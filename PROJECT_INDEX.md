# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest verified source SHA: `3b60cef742fd8f3b3bb30e2552dff9b491554f2b`; exact-head GitHub Actions run [#1074](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51413802107) passed backend checks/tests and Android Kotlin compilation/JVM unit tests. No APK packaging.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Current batch hardens JWT expiry and optional `nbf`/`iat` validation in both backend verifiers, with regression tests; new exact-head CI required.
- No device testing, merge, deploy or release. Production backend ownership/config parity, process-death recovery, browser agent loop and provider integrations remain major gaps.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
