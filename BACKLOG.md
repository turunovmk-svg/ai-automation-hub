# AI Automation Hub — prioritized backlog

Status labels: `VERIFIED`, `PARTIAL`, `MISSING`, `UNVERIFIED`. A status may only be upgraded with evidence in `docs/REQUIREMENTS_LEDGER.md`.

## P0 — establish a trustworthy baseline (no build)
- [ ] Inventory all branches, open/closed PRs, commit ancestry, and branch stacking.
- [ ] Verify repository root, branch, HEAD, and dirty-tree status in the actual working environment before local edits.
- [ ] Identify the intended consolidated Android app and backend source snapshots; do not infer from branch names.
- [ ] Build the requirements ledger with exact file paths, SHAs, evidence, and status.
- [ ] Audit Gradle/plugin/Kotlin/Compose/JDK compatibility, manifests, namespaces, application IDs, module inclusion, wrapper files, and dependency versions.
- [ ] Audit CI workflows and determine why the latest known main-branch APK/backend workflows failed; inspect logs before proposing a fix.
- [ ] Reconcile the two Worker projects (`backend/` and `backend/worker/`) that share a configured name but expose different APIs; assign canonical roles/names and verify D1 bindings before deployment.
- [ ] Inventory tests and map each known defect to a regression test.
- [ ] Review ScriptTransfer import/export bounds, duplicate IDs and UI error handling (draft PR #21; tests authored, not run).
- [ ] Inspect current diffs and protect all unrelated/uncommitted user work.

## P0 — static code and security review (no build)
- [ ] HTTP engine: URL parsing, DNS resolution/pinning, redirects, timeouts, response limits, cancellation, retry/idempotency, error redaction.
- [ ] Browser: WebView lifecycle, cookie/profile isolation, safe navigation, origin-bound consent, DOM changes, fill/submit guards, prompt injection, proxy lifecycle.
- [ ] Workflow engine: validator/runtime parity, step limits, variable substitution, conditions/loops, checkpoints, cancellation, duplicate execution, lock expiry.
- [ ] Secrets: Android Keystore/AES-GCM, storage lifecycle, backup/export, logs, crash messages, provider key handling.
- [ ] Android accessibility: runtime consent, sensitive text tainting, password/file/hidden-field restrictions, imported-workflow validation.
- [ ] Backend: auth/authorization, D1 migrations, atomic leases, idempotency, outbox, queue retries, payload limits, deployment config, secret bindings.
- [ ] UI/graph: graph connections/cycles, edit/save round-trip, validator parity with runtime, navigation, empty/error/loading states, accessibility and small-screen layout.
- [ ] Integrations: provider configuration, Telegram auth/search/save/deduplication, X/TikTok platform/API constraints and safe error paths.

## P1 — repair in small reviewable changes
- [ ] Fix only confirmed defects, each with a focused regression test where feasible.
- [ ] Keep source fixes separate from formatting and unrelated refactors.
- [ ] Re-review each diff for security regressions and compatibility with stacked branches.
- [ ] Record static checks and their exact commands/results; do not call them tests if they were only source inspections.

## P1 — no-build readiness gate
- [ ] All P0 items have an explicit status and evidence.
- [ ] No unresolved source-level compile blockers found by review; note that only an actual compiler can finally confirm compilation.
- [ ] Test suite is mapped and test fixes are ready.
- [ ] CI quota/provider is confirmed and a quota-safe first build plan exists.
- [ ] User explicitly authorizes build/test execution.

## P2 — after authorization only
- [ ] Run the first CI build and full tests on the exact reviewed SHA.
- [ ] Diagnose failures from logs; fix and repeat.
- [ ] Device/install/update/migration and end-to-end validation.
- [ ] Release candidate, signing, release notes, limitations, and rollback plan.

## P3 — after stable release baseline
- [ ] Complete autonomous browser plan-act-observe-verify-recover loop.
- [ ] Confirm local-model integration and device performance.
- [ ] Complete account sync/restore and supported social/Telegram flows.
- [ ] Finish UX polish with beginner/expert review and screenshot/UI validation.
