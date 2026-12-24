# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24, latest source commit `7f23f58979a82a60b2760fc9faadaf417237c5f9`

- Repository: `turunovmk-svg/ai-automation-hub`; branch: `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 remains open/draft/unmerged: https://github.com/turunovmk-svg/ai-automation-hub/pull/23.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, deploy, release, APK packaging or POCO M5 device test.
- CI finding: run [#51453451148](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51453451148) passed backend checks but Android failed at unit-test Kotlin compilation, not production source compilation. The exact compiler error was JUnit `assertTrue` arguments reversed in the new unsafe-loop-resume regression assertion (`ScriptEngineTest.kt:968`). Fixed in commit `7f23f58979a82a60b2760fc9faadaf417237c5f9` by putting the message first. This fix is **not yet verified by an exact-head CI run**; do not claim green.
- Runtime batch now includes repeated nested Loop/Foreach execution fixes, fail-closed loop resume, linear-time resume guard, execution-scope reset and a coroutine mutex plus shared-engine state-isolation regression test.
- The “Оперативный лист” graphite/lime visual language and Archivo + IBM Plex Mono are already present in the Android Home screen/theme/graph work. The separate MagicPath prototype remains a reference, not the production Android UI.
- Overall readiness is a rough `~49%`; remaining work `~51%`. This is a planning estimate, not release readiness. Highest-value gaps: exact-head CI recovery, iteration-aware durable resume/cancellation/idempotency, end-to-end Worker/D1 owner-scoped dispatch/status, broader Compose/accessibility integration, managed browser agent loop, provider/social integrations and native Llama Diagnostic inference verification.

### План следующих действий

1. Confirm GitHub Actions on exact source SHA `7f23f58979a82a60b2760fc9faadaf417237c5f9`; repair any failure immediately without APK packaging.
2. Harden execution resume/cancellation and external side-effect idempotency; preserve fail-closed behavior when iteration identity is unavailable.
3. Continue one coherent Android UX batch across Home, scenario detail and graph editor using the existing “Оперативный лист” system; check mobile layout/accessibility.
4. Verify Worker/D1 authentication, owner isolation, durable dispatch/status/idempotency and retry semantics; production routes stay fail-closed until proven.
5. Continue browser URL/SSRF, prompt-injection and secret-redaction boundaries, then provider/social integration contracts.
6. Keep Llama Diagnostic inside the single Android `:app` product.
7. Keep PR #23 open/draft and `main` unchanged; no APK, device test, merge, deploy or release without explicit approval.

---

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
