# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Latest implementation commit: `395207bdf34439f16f582061e6f4132693a4f7aa` (small technical typography now uses more readable 12sp mono labels and 11sp small labels).
- Security change immediately before it: `ce54f3bc952c7d1fe6caab1f0539e532125867c8` pins JWT verification to HS256 and validates optional JWT type metadata; regression tests cover unsupported algorithms and malformed headers.
- Exact-head CI for the security commit: [run #51527952329](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51527952329). Backend checks/tests passed. Android attempt 1 compiled production and test Kotlin but 18 Robolectric/repository tests failed while MavenArtifactFetcher tried to fetch external test dependencies. The failed Android job was rerun; its second attempt was still in progress at checkpoint creation. The typography commit and docs update are newer and must receive their own exact-head CI before being called green.
- The app already uses the “Оперативный лист” design system in Compose: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono, thin technical rules, no gradients. MagicPath is a design reference/prototype, not a separate production UI.
- Repository: `turunovmk-svg/ai-automation-hub`; branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 remains open/draft/unmerged: https://github.com/turunovmk-svg/ai-automation-hub/pull/23. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No APK packaging, POCO M5 test, merge, deployment or release. Overall readiness is a rough `~49%`; remaining work `~51%` (planning estimate, not release readiness).
- Highest-value remaining gaps: exact-head CI recovery; iteration-aware durable resume and external side-effect idempotency; production Worker/D1 owner-isolated sync; managed browser agent loop; provider/social integrations; accessibility/large-font and narrow-screen review; native Llama Diagnostic inference validation.

### План следующих действий

1. Finish the targeted Android CI retry for the Maven dependency fetch failure; only modify source if a reproducible code failure remains.
2. Run one exact-head CI gate for the combined security + typography + docs head.
3. Harden execution resume/cancellation/idempotency without weakening fail-closed side-effect safety.
4. Verify Worker/D1 authentication, owner isolation, durable dispatch/status/retry; keep production routes fail-closed until proven.
5. Continue managed browser URL/SSRF, prompt-injection and secret-redaction boundaries.
6. Keep Llama Diagnostic inside the single Android `:app` product and continue provider/social contracts.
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
