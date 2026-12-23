# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-24

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest verified source HEAD: `fd6627d10dcb68148674cd9e5f674764a03fd16c`.
- Exact-head GitHub Actions run [#51451047848](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51451047848) passed Android Kotlin compilation/JVM unit tests and backend checks/tests. No APK packaging.
- Runtime fix: repeated nested Loop/Foreach execution no longer skips a body step merely because the same stable step ID completed in an earlier iteration; nested conditions inherit the repeated-execution scope. Regression test added.
- MagicPath prototype: “Оперативный лист” dashboard built and type-checked in project “My First Project”; responsive graphite/lime styling, Archivo + IBM Plex Mono, scenario list, run history and mobile navigation. Prototype is not yet integrated into Android Compose.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No device testing, merge, deploy, release or APK packaging. Major remaining gaps: Android design integration/accessibility review; durable process-death recovery and broader checkpoint/resume guarantees; production Worker/D1 auth/ownership and durable dispatch; managed AI browser agent loop; provider/social integrations; native Llama Diagnostic inference verification.
- Readiness estimate: keep the previous ~48% as a rough planning estimate only; the current batch improves engine correctness and delivers a design prototype, but does not complete the major end-to-end blockers. A full product cannot honestly be declared complete within one day.



## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
