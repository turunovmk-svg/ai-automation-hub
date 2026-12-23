# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Current source HEAD: `b7cc7f5bad2d69d6db6198bb598fa75a3a789735`.
- Exact-head GitHub Actions for previous source SHA `c0958492d1653a21ed2d32d3b4a5df98490de7f6`: [run #1093](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51443180549) passed both Android Kotlin compilation/JVM unit tests and backend checks/tests (no APK packaging). The new preflight classification/test commits are newer and still require exact-head CI confirmation.
- Functional UX: Home dashboard performs side-effect-free workflow preflight off the UI thread and fails closed if secret availability cannot be inspected. The review blocks validation errors/missing or corrupt secrets, hides secret values and request bodies, and shows at most 50 actions on mobile.
- Latest focused improvement: Android preflight now distinguishes read-only text lookup/wait operations (no confirmation required) from scroll/navigation operations (explicitly flagged as state-changing); regression test added in `ScriptPreflightTest.kt`. This is a source change, not yet CI-verified.
- Graph editor retains Bézier connections, selected-node/active-port emphasis and reduced-motion-aware animation; visual references/checklist: `docs/design/OPEN_UI_MOTION_REFERENCES.md`.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No device testing, merge, deploy, release or APK packaging. Major gaps: graph/runtime parity and iteration-aware resume; production Worker/D1 auth/ownership and durable dispatch; managed AI browser agent loop; provider/social integrations; native Llama Diagnostic inference verification.
- Readiness estimate remains approximately 48% and is not a release claim. The one-day target requires prioritizing end-to-end core reliability and demonstrable user value; the full product scope cannot honestly be declared complete in one day.


## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
