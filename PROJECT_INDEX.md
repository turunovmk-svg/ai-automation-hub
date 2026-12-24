# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Latest source HEAD: `2a810a28b63548323a87f0698801c3b548efb977`. Exact-head GitHub Actions run [#51539131549](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51539131549) passed Android Kotlin compilation/JVM unit tests and backend checks/tests. APK packaging was skipped.
- AI provider safety/lifecycle: caller-controlled generation input is bounded (description 8,000 chars, model 200 chars, endpoint 2,048 chars). `AiWorkflowProvider.generate()` now accepts a cancellation signal; `AiScreen` passes its coroutine lifecycle into `HttpAiProvider` and `HttpEngine`, so leaving the screen can cancel blocking network I/O rather than only cancelling UI updates. Regression tests cover oversized inputs and cancellation before credential lookup/network I/O.
- Runtime recovery: checkpoints support a durable invalidation tombstone. If successful-run cleanup cannot remove a stale pre-final-step checkpoint, the runner attempts to overwrite it with a non-resumable tombstone; resume rejects invalidated state. Pending-action rejection invalidates checkpoint state before removing the pending confirmation.
- AI response parsing: `WorkflowValidator.extractJsonObject()` respects JSON string quoting and escapes, so braces inside model-generated text do not truncate the extracted object. Tests cover braces, escaped quotes, full-object extraction and unterminated strings.
- Backend sync hardening retained: stale workflow saves/conflicting versions are rejected; corrupt/non-object persisted JSON rows no longer break the full list response; owner-isolation and concurrency regressions are covered. AI-generated drafts pass `ScriptGraphValidator` and iterative output limits (100 total steps / nesting depth 5).
- Design remains the existing Compose “Оперативный лист”: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono, no gradients. No duplicate screen or design system introduced.
- Repository `turunovmk-svg/ai-automation-hub`; branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No APK packaging, POCO M5 test, merge, deployment or release. Readiness remains a rough planning estimate of `~49%`, remaining work `~51%`; this is not a release-readiness certification.

### План следующих действий

1. Implement durable backend dispatch/status/idempotency and owner-scoped persistence; production execution remains blocked until real Worker/D1/auth configuration is verified.
2. Complete structured graph execution/recovery, including iteration-aware Loop/Foreach checkpoints and cancellation, without claiming exactly-once side effects where the destination API cannot guarantee them.
3. Implement the managed browser plan-act-observe-verify loop with URL/SSRF policy, prompt-injection isolation, document-bound write approval and secret-safe logs.
4. Verify provider/social integration contracts and native Llama Diagnostic inference inside the single `:app` module.
5. Perform a professional + beginner UX/accessibility review, including large-font/narrow-screen behavior; actual-device review remains separately gated.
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
