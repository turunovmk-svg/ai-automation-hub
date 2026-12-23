# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest verified source SHA: `5dd34ae03347bdd5222809559623d01618f2b3be`; exact-head GitHub Actions run [#1075](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51414505633) passed backend checks/tests and Android Kotlin compilation/JVM unit tests. No APK packaging.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- JWT expiry and optional `nbf`/`iat` validation passed exact-head CI run #1075. The legacy simulated trigger endpoint now validates JSON content type/body and no longer returns parser details. Current batch additionally enforces the 64 KiB request limit while streaming (even without Content-Length), validates Content-Length strictly, and accepts only valid JSON media types. Current source/test SHAs: `1d8a6ee84582ac43f4dbd84671995c5d578b6e53` / `75a5c8223da76a8392c06f9345b863f0a98bafda`; exact-head CI pending.
- No device testing, merge, deploy or release. Production backend ownership/config parity, process-death recovery, browser agent loop and provider integrations remain major gaps.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
