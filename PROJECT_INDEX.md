# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Current source HEAD: `b8e53cea3882a02a6bca9f29eface64e09811dc7`. GitHub Actions run [#1088](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51442277795) is in progress for this exact SHA at the time of this checkpoint.
- Last verified source SHA: `a55114307d682b2f37bd2fd325b98104223d57fc`; exact-head GitHub Actions run [#1087](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51441892130) passed Android Kotlin compilation/JVM unit tests and backend checks/tests. No APK packaging.
- UI motion slice on the current head adds curved Bézier graph connections and animated node/active-port emphasis while preserving the “Оперативный лист” palette and graph hit targets. Prior motion work adds staggered rows, live run state, telemetry transitions and system reduced-motion support. Design references: `docs/design/OPEN_UI_MOTION_REFERENCES.md`.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No device testing, merge, deploy or release. Major remaining gaps: production backend ownership/config parity and durable workflow dispatch; structured graph/runtime parity and safe checkpoint/resume; managed browser agent loop; provider/social integrations; Llama Diagnostic native inference verification.
- Readiness remains an engineering estimate, not a release claim: approximately 48% overall. A complete product is not realistically finishable in one day; prioritize compile-safe core execution, security gates, high-value UX and honest verification.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
