# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest source change: `5f252be44ceb8f5e96d9e0d660b129fc407c9b32`; exact-head Android CI is still running.
- Last confirmed green source: `fd6627d10dcb68148674cd9e5f674764a03fd16c`, [run #51451047848](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51451047848). New exact-head run [#51453234226](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51453234226): backend passed; Android compilation/unit tests pending at last check. No APK packaging.
- Runtime: fixed repeated nested Loop/Foreach execution, added unsafe-loop-resume coverage, made the loop-resume guard linear-time, reset repeated-execution depth at execution start, and serialized shared ScriptEngine calls with a coroutine Mutex plus an isolation regression test.
- Design: MagicPath “Оперативный лист” prototype built and type-checked; responsive graphite/lime dashboard with Archivo + IBM Plex Mono. It is not yet integrated into Compose.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No device test, merge, deploy, release or APK packaging. Major gaps: Compose visual integration/accessibility review; durable process-death resume; production Worker/D1 owner isolation and dispatch; managed browser agent loop; provider/social integration; native Llama Diagnostic inference validation.
- Overall readiness remains a rough ~49% planning estimate, not release readiness. The remaining work is not realistically guaranteed to fit into one day; prioritize safe end-to-end core workflows rather than inflating completion claims.



## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
