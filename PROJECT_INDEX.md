# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Latest functional implementation SHA: `b71322045b6d67ad4d5267a35b8b507c8fa5ac90`. Exact-head GitHub Actions run [#51588468333](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51588468333) is running Android compile/unit tests and backend checks/tests. This SHA is not fully verified until both jobs complete; APK packaging is skipped.
- Runtime approval safety: one-time pending approvals are restored only after known pre-execution failures; ambiguous execution outcomes do not trigger automatic approval replay. Regression tests cover the recovery policy.
- Confirmation UX: decisions are bound to exact pending IDs, actions remain disabled while executing, and safe failure feedback avoids execution logs. Orphaned approvals for deleted scripts now expose a cleanup action; it clears the checkpoint first and refuses to remove the row if safe checkpoint cleanup fails. Regression tests now cover orphan-cleanup eligibility; exact-head CI is pending.
- Home screen pending-confirmation banner now displays the real count and uses a width-aware label for narrow phones.
- Existing implementation: bounded/cancellable AI generation, quote-aware JSON extraction, durable checkpoint invalidation tombstones, graph validation and budgets, SSRF defenses, page-bound browser write confirmation, account/sync ownership checks and version conflict handling.
- Design remains “Оперативный лист”: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono; no duplicate design system or standalone Llama Diagnostic APK.
- Repository `turunovmk-svg/ai-automation-hub`; branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/draft/unmerged; `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No APK packaging, POCO M5 test, merge, deployment or release. Readiness remains a planning estimate of `~49%`, remaining work `~51%`; not release certification.

### План следующих действий

1. Implement durable backend dispatch/status/idempotency and verify deployed Worker/D1/auth ownership configuration before production activation.
2. Complete iteration-aware Loop/Foreach resume and cancellation while preventing side-effect replay.
3. Complete managed browser plan-act-observe-verify, prompt-injection defenses, URL/SSRF policy and document-bound write confirmation.
4. Verify provider/social integrations and native Llama Diagnostic inference in the existing `:app`.
5. Review professional/beginner UX, accessibility, large font and narrow-screen behavior.
6. Keep PR #23 draft and `main` unchanged; no APK/device tests/merge/deploy/release without explicit approval.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
