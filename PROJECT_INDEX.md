# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Last fully verified source baseline: `3f78ac7c2debbbbd8935dd8a3116b9c046b9278b`; exact-head GitHub Actions run [#51536541136](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51536541136) passed backend checks/tests and Android Kotlin compilation/JVM unit tests. APK packaging was skipped.
- Recent functional changes: AI-generated workflows now pass `ScriptGraphValidator` before returning to the editor; invalid Android targets/selectors are rejected. The backend workflow list skips corrupt/non-object persisted JSON rows without leaking another user's data. The idempotency in-flight test uses a scheduling-safe delay rather than a 100 ms race.
- Current batch extends the verified baseline with iterative enforcement of the AI prompt's declared limits (100 total steps, nesting depth 5) and regression tests. Exact-head CI for this batch is pending; do not mark it green until both jobs finish.
- Design remains the existing Compose “Оперативный лист”: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono, no gradients. No duplicate screen or design system introduced.
- Repository `turunovmk-svg/ai-automation-hub`; branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No APK packaging, POCO M5 test, merge, deployment or release. Readiness remains a rough planning estimate of `~49%`, remaining work `~51%`; this is not a release-readiness certification.

### План следующих действий

1. Finish exact-head CI for the current AI-generation bounds batch; fix any real failure at source.
2. Implement iteration-aware checkpoint/resume or a safer explicit recovery UX without replaying completed external side effects.
3. Close Worker/D1 dispatch/status and durable idempotency gaps before enabling production execution routes.
4. Continue the managed browser plan-act-observe-verify loop, prompt-injection defense, URL policy and secret redaction.
5. Verify provider/social integration contracts and native Llama Diagnostic inference inside the single `:app` module.
6. Keep PR #23 draft and `main` unchanged; no APK, device test, merge, deploy or release without explicit approval.

---

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
