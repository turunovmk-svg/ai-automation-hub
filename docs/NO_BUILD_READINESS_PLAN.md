# No-build readiness plan — AI Automation Hub

## Objective
Bring the repository and source code as close as reasonably possible to a working, buildable state **without triggering Android builds** until the source/configuration review and regression-test preparation are complete. Source review can reduce risk, but cannot prove compilation; the first authorized build remains necessary.

## Phase 0 — protect and identify the source (0% until independently confirmed in working environment)
- Record repository root, branch, full HEAD SHA and `git status --short`.
- Record all staged, unstaged and untracked work; do not reset or clean it.
- Compare local/MiniS workspace snapshots with GitHub branches and PRs.
- Identify the intended integration base and all stacked PR dependencies.
- Stop if the repository identity or working tree is ambiguous.

Acceptance: a reproducible source snapshot and a list of preserved changes.

## Phase 1 — documentation and requirements baseline
- Maintain this ledger, `AGENTS.md`, `GOALS.md`, `BACKLOG.md`, and this plan.
- Inventory every source module, Gradle file, manifest, CI workflow, backend package, migration, test and docs folder.
- Map every product requirement to exact source paths/commits and verification evidence.
- Record each unsupported or unverified claim explicitly.

Acceptance: no high-priority requirement exists only in chat or in an unlinked branch note.

## Phase 2 — branch/PR reconciliation (no merge)
- Export a branch table with name, HEAD SHA, base SHA, purpose, files changed, dependency order, overlap/conflicts, test evidence and whether it is reachable from main.
- Inspect PR #3, #5, #7–#9, #12 and relevant closed PRs; verify exact current status and changed files.
- Identify duplicate/stale branches and equivalent fixes. Do not delete branches.
- Build a dependency DAG. Prefer the smallest coherent integration stack; do not blindly merge all branches.

Acceptance: every candidate commit is classified as required, duplicate, superseded, incompatible, or unknown.

## Phase 3 — static source/configuration audit
Review without building:
1. Gradle wrapper, plugin repositories, AGP/Kotlin/JDK/Compose compatibility, dependency versions, module inclusion, application IDs, namespace and manifests.
2. Kotlin compilation risks: imports, visibility, sealed-class exhaustiveness, API signatures, coroutine cancellation, Java/Kotlin target mismatch, generated BuildConfig/resources.
3. Workflow model/schema ↔ editor ↔ validator ↔ runtime consistency.
4. HTTP engine correctness: DNS resolution/pinning, URL parsing, redirect revalidation, retry policy, body/response bounds, cancellation, error redaction and secret substitution.
5. Browser lifecycle and safety: cookies/profiles, navigation allow/deny, proxy lifecycle, DOM stale selectors, fill/submit rules, origin-bound consent, prompt injection, file operations.
6. Android lifecycle/background execution: WorkManager constraints, locks/leases, checkpoint schema/migrations, process death, reboot, notifications/permissions.
7. Secrets/auth: Keystore behavior, encryption/decryption, backup/restore, export/import, logs, provider requests and account tokens.
8. Backend: Worker routes, auth/authorization, request limits, D1 migrations, leases/fencing, idempotency, outbox, retries, deployment secrets and environment separation.
9. UI: graph validation, navigation state, empty/loading/error states, text overflow, accessibility, screen size and beginner/expert clarity.
10. CI: workflow triggers, permissions, artifact paths, caching, failure propagation, test discovery and quota usage.

For each issue, record severity (P0/P1/P2), exact file/line/commit, reproducible reasoning, potential impact, proposed fix and regression test.

Acceptance: defect register reviewed, no untriaged P0 source/configuration finding.

## Phase 4 — repair plan and source fixes without builds
- First make a proposed patch plan; do not perform wide refactors.
- Fix one bounded defect per commit when possible.
- Add/update focused regression tests with every behavior/security fix.
- Use static checks or pure scripts only when available and useful; record exact commands and exit codes. Never label a source inspection as a passing test.
- Review diffs for behavior changes, security regressions, migration compatibility and branch conflicts.
- Preserve all unrelated work and make a rollback/recovery point before each mutation.

Acceptance: all known P0/P1 defects fixed or explicitly blocked with a reason; diff reviewed; tests are ready for execution.

## Phase 5 — pre-build review gate
Checklist:
- [ ] Repository/branch/HEAD identity and working-tree status verified.
- [ ] Candidate source SHA and branch dependency graph recorded.
- [ ] Requirements ledger has evidence/status for all release-critical items.
- [ ] Gradle/manifest/module configuration statically reviewed.
- [ ] All source-level blockers found by review addressed.
- [ ] Regression tests added for fixes; test commands and expected results documented.
- [ ] CI quota and chosen free/quota-safe environment checked.
- [ ] Secrets and deployment changes are not part of the build-prep branch.
- [ ] Final diff reviewed by a second pass.
- [ ] User explicitly authorizes the first build/test run.

Only then run the first build, on remote CI if feasible, against the exact reviewed SHA. A no-build audit cannot guarantee the project compiles.

## Phase 6 — authorized build and release validation
- Run unit/JVM tests, backend type/lint/tests, Android assembleDebug, and required quality gates.
- Diagnose failures from actual logs and repeat only after a focused fix.
- Validate APK install, launch, update/migrations, key workflows, permissions, background behavior and device performance.
- Produce a release candidate only after all agreed release gates pass.
- No merge to main, production deployment or public release without explicit user approval.

## Current progress snapshot (2026-12-22)

- Documentation/requirements ledger: 100% of the current docs set exists; consistency maintenance continues.
- First-pass branch/PR inventory: 100%; full ancestry/patch-overlap reconciliation: 35%.
- Static source/config audit: approximately 42%.
- Full source defect audit: approximately 29%.
- Test/build/CI verification: 0%; intentionally not started.
- Integrated app/device/release verification: 0%.
- Latest open draft PR inventory: #14–#21; no PR merged. Main SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Current known blockers
- Two Worker projects (`backend/` and `backend/worker/`) use the same configured Worker name but expose different route contracts; Android BackendClient matches `backend/worker/`. The former has an empty D1 database ID, the latter a placeholder. Resolve project roles/names/bindings before any deployment.
- Main-branch Android and backend build workflows both failed on observed SHA `991d9fb1...`; failure logs have not yet been inspected.
- Successful build/test claims exist only for other branches and cannot be generalized to main.
- PR #9 explicitly depends on reconciliation with concurrent engine/graph work.
- PR #12 says account API deployment and end-to-end verification are not complete.
- No final release APK or final device-validation evidence is confirmed.

## Reporting template (mandatory for every project update)
- **Changed:** exact files, branch, commit SHA, links.
- **Inspected:** exact source snapshot and scope.
- **Verified:** exact checks/tests and exit codes.
- **Unverified / blockers:** clearly listed.
- **Next actions:** ordered, actionable list.
- **Progress:** phase percentages with basis and evidence.
