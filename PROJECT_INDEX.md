# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Latest source HEAD: `d5406240ba9e64e57ff865ad5a3d7003fb67530b`. Exact-head GitHub Actions run [#51537780911](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51537780911) passed both Android Kotlin compilation/JVM unit tests and backend checks/tests. APK packaging was skipped.
- Runtime recovery hardening: checkpoints now support a durable invalidation tombstone. If successful-run cleanup cannot remove a stale pre-final-step checkpoint, the runner attempts to overwrite it with a non-resumable tombstone; resume rejects invalidated state. Pending-action rejection invalidates the checkpoint before removing the pending confirmation, so a leftover approval cannot resume stale state. Regression test confirms an invalidated checkpoint does not replay a side effect.
- AI response parsing: `WorkflowValidator.extractJsonObject()` now respects JSON string quoting and escapes, so braces inside model-generated text do not truncate the extracted object. Regression tests cover braces, escaped quotes, full-object extraction and unterminated strings.
- Previous verified source baseline `c18d5471f0f3c0b1a796682e91664359f55fc08e` passed run [#51537084708](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51537084708). Earlier changes retained in this branch include AI graph validation, output limits (100 steps / nesting depth 5), corrupt-row tolerance in Worker sync and owner-isolation tests.
- Design remains the existing Compose “Оперативный лист”: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono, no gradients. No duplicate screen or design system introduced.
- Repository `turunovmk-svg/ai-automation-hub`; branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No APK packaging, POCO M5 test, merge, deployment or release. Readiness remains a rough planning estimate of `~49%`, remaining work `~51%`; this is not a release-readiness certification.

### План следующих действий

1. Continue with a substantial runtime/backend slice: durable dispatch and status semantics, owner-scoped persistence and idempotent start requests; keep production execution fail-closed until configured and verified.
2. Implement the managed browser plan-act-observe-verify loop with URL/SSRF policy, prompt-injection isolation, explicit write approval bound to the current document and secret-safe logs.
3. Complete structured graph execution/recovery, including iteration-aware Loop/Foreach checkpoints and cancellation, without claiming exactly-once side effects where the destination API cannot guarantee them.
4. Verify provider/social integration contracts and native Llama Diagnostic inference inside the single `:app` module.
5. Perform a professional + beginner UX/accessibility review, including large font/narrow-screen behavior; actual-device review remains separately gated.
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
