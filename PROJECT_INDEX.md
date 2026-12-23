# AI Automation Hub — project index

## Latest continuation checkpoint — 2026-12-23

This is the current source-of-truth snapshot. Older dated checkpoints below are historical; use the requirements ledger and backlog for detailed status.

- Repository: `turunovmk-svg/ai-automation-hub`; active branch: `fix/p0-main-kotlin-compile-2026-12-22`; latest implementation/test checkpoint: `7642e3a151bb5beccb51318a69ed7fea18409547` (followed by documentation-only checkpoint updates).
- `main` remains unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. No APK packaging, device testing, merge, deployment or release.
- Exact-head GitHub Actions run [51263850561, attempt 2](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51263850561) passed Android Kotlin compile and unit tests (no APK packaging) and backend checks. The first attempt hit transient remote Maven fetch failures in 18 tests; retry passed without source changes.
- Graph editor work: canvas pan/pinch/center/fit/reset, validation errors can open the affected step, connect gesture is explained, pending connection can be cancelled, and manual connections now persist the selected output port (`true`, `false`, `confirm`, `cancel`, etc.) instead of losing it. `ScriptDefinition.connectionPorts` is backward-compatible with old JSON and legacy `connections`; graph builder renders port-aware edges, validator rejects a nonexistent source port, the UI lists/removes connections by port, and deleting a step cleans both maps. Regression coverage includes JSON round-trip, invalid-port validation and legacy-edge compatibility.
- Graph/runtime safety slice (2026-12-23): `ScriptEngine` now rejects scripts containing non-empty legacy `connections` or port-aware `connectionPorts` before any host action, returning `UNSUPPORTED_CUSTOM_GRAPH`; regression coverage checks both storage formats and verifies no notification side effects. This is a safe interim guard, NOT graph/runtime parity. Next implement supported explicit-edge execution or a graph-aware compiler with conditions, confirmation branches, loops/foreach, nested steps, checkpoints/resume, cancellation and step limits. Exact-head CI for this change is not yet confirmed.
- Production `ScriptStore` uses transactional SQLite and migrates legacy SharedPreferences entries while retaining the old copy for recovery; repository batch writes/deletes are transactional.
- Overall product readiness estimate remains **39%**. Remaining work estimate **6–12 weeks / 155–275 engineering hours**.
- Newly formalized product requirements (planned, not yet implemented): provider-neutral AI capability contract and provider profiles; app/workflow/run environment variables with secret references; versioned permissioned skill manifests; remote HTTPS MCP client with SSRF, schema, output-limit, confirmation and prompt-injection policy gates. Canonical acceptance criteria and implementation order are in `docs/REQUIREMENTS_LEDGER.md` under “New product requirements — provider portability, environment profiles, skills and MCP (2026-12-23)”.

- Ordered priorities: (1) editor/runtime graph execution parity and nested-step editing; (2) process-death/reboot recovery, idempotency, cancellation, locks and persistence failure UX; (3) preflight, safe import/export and explain-and-fix; (4) URL/SSRF/WebView boundaries and secret/header lifecycle; (5) backend owner-scoped authorization and Issue #24; (6) managed AI browser plan-act-observe-verify with profile isolation; (7) Telegram Saved Messages search/dedupe and X/TikTok feasibility; (8) reconcile PRs #15–#21 patch-by-patch; (9) request separate approval for APK/device validation only after gates pass.
- PR #23 and `main` are intentionally untouched beyond the existing PR branch. Do not merge the divergent docs branch wholesale; reconcile its source patches individually.

## Latest continuation checkpoint — 2026-12-23

This section supersedes older progress snapshots below. Read the canonical ledger for detailed requirements; do not treat old dated status lines as current.

- Source repo: `turunovmk-svg/ai-automation-hub`; source branch `fix/p0-main-kotlin-compile-2026-12-22`; latest source SHA `93e8219d79ad22d26705e3605d2d1cbdae2346ce`.
- `main` remains unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open/unmerged. No merge, APK packaging, device test, deployment or release.
- Exact-head GitHub Actions run [51260217635](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51260217635) passed on `93e8219d79ad22d26705e3605d2d1cbdae2346ce`: Android Kotlin compile/unit tests (without APK packaging) and backend type-check/build/tests, account/sync Worker tests, SQL atomicity and HTTP smoke checks.
- Implemented on the candidate branch: transactional SQLite-backed `ScriptStore` with first-open migration from legacy SharedPreferences (source retained for recovery), atomic batch updates/deletions, graph pan/pinch/center/fit/zoom controls, and a 100% zoom reset. Execution-history overflow cleanup now uses one batch commit and does not trim after a failed record save.
- Current product readiness estimate: **38%**. CI green means this source checkpoint compiles and its automated tests pass; it does not mean the app is end-to-end ready.
- Remaining estimate: **6–12 weeks / 160–280 engineering hours**. Highest priorities: (1) finish graph editor usability and nested-step/editor↔runtime parity; (2) persistence failure/restart/idempotency and history/checkpoint recovery; (3) editor preflight, safe import/export and error-to-fix flow; (4) close SSRF/redirect/WebView subresource and secret/header lifecycle gaps; (5) Worker provenance, owner-scoped auth and resolve Issue #24/duplicate Worker paths; (6) managed browser autonomous loop and profile isolation; (7) Telegram Saved Messages search/dedupe and X/TikTok integration feasibility; (8) reconcile PRs #15–#21 patch-by-patch; (9) only after gates pass, request separate approval for remote APK packaging/device validation.

This file is the entry point for project work. Start here instead of searching chat history.

## Canonical documents

1. **Requirements and implementation status:** [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md) — authoritative requirement → source/branch/SHA → evidence → status mapping.
2. **UX audit (beginner + professional):** [docs/UX_AUDIT_2026-12-22.md](docs/UX_AUDIT_2026-12-22.md) — source findings, audience scorecard, target journeys and acceptance gates.
3. **Current source findings:** [docs/STATIC_SOURCE_AUDIT_2026-12-22.md](docs/STATIC_SOURCE_AUDIT_2026-12-22.md).
4. **Branches, PRs and integration order:** [docs/BRANCH_RECONCILIATION_2026-12-22.md](docs/BRANCH_RECONCILIATION_2026-12-22.md).
5. **No-build readiness gate:** [docs/NO_BUILD_READINESS_PLAN.md](docs/NO_BUILD_READINESS_PLAN.md).
6. **Prioritized tasks:** [BACKLOG.md](BACKLOG.md).
7. **Product goals and constraints:** [GOALS.md](GOALS.md).
8. **Repository working rules:** [AGENTS.md](AGENTS.md).

## Repository baseline

- Repository: `turunovmk-svg/ai-automation-hub`
- Last confirmed PR base/main SHA: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` (refreshed as the base SHA of PRs #14–#21; no newer main SHA confirmed in this pass).
- Product: one user-facing Android app, AI Automation Hub. Llama Diagnostic is not a separate user-facing app.
- Exact-head CI: PR #23 source SHA `79d3f97248da5ce483bcb1b2b02a52f00945108b`, GitHub Actions run `51121595233`, passed Android Kotlin compile + unit tests and backend type-check/build/tests/SQL atomicity/HTTP smoke checks. Separate combined-status query reports CircleCI `backend_tests` failure and `android_build` success; failure logs/step are not yet available. No APK packaging or device validation.
- No PR has been merged as part of this work. Do not merge, deploy or release without explicit user approval.
- Do not build locally on the user's POCO M5; it has previously overheated/glitched during local builds. Prefer a controlled remote/free CI run only after user authorization.

## Backend layout warning

There are two separate Cloudflare Worker projects with the same configured Worker name, `ai-automation-hub-backend`, but different route contracts and D1 configuration:

- `backend/worker/` implements the account/sync/vault/TikTok API used by Android `BackendClient` (`/auth/login`, `/auth/sync`, `/api/v1/scripts`, `/auth/vault`, `/oauth/tiktok/...`). Its `database_id` is still a placeholder.
- `backend/` implements a separate workflow/runtime API (`/workflows`, `/runs`) and its `backend/wrangler.toml` has an empty `database_id`.

Do not deploy either project until the intended roles and names are explicitly reconciled. For the current Android account/sync client, `backend/worker/` is the matching contract, but that does not prove the separate backend is obsolete.

## Current draft PRs

| PR | Purpose | State |
|---|---|---|
| [#14](https://github.com/turunovmk-svg/ai-automation-hub/pull/14) | Project documentation and no-build plan | Open, draft |
| [#15](https://github.com/turunovmk-svg/ai-automation-hub/pull/15) | Single-app label / diagnostic workflow configuration | Open, draft |
| [#16](https://github.com/turunovmk-svg/ai-automation-hub/pull/16) | Browser manual-action confirmation guard | Open, draft |
| [#17](https://github.com/turunovmk-svg/ai-automation-hub/pull/17) | Non-canonical numeric IP URL guard | Open, draft |
| [#18](https://github.com/turunovmk-svg/ai-automation-hub/pull/18) | Sensitive HTTP header policy | Open, draft |
| [#19](https://github.com/turunovmk-svg/ai-automation-hub/pull/19) | Initialize persistent secret store in background worker | Open, draft |
| [#20](https://github.com/turunovmk-svg/ai-automation-hub/pull/20) | Iterative graph cycle detection | Open, draft |
| [#21](https://github.com/turunovmk-svg/ai-automation-hub/pull/21) | Bound workflow import/export size and duplicate IDs | Open, draft |
| [#23](https://github.com/turunovmk-svg/ai-automation-hub/pull/23) | Consolidated single-app source fixes, security guards and CI | Open, draft |

Refreshed GitHub metadata: PRs #14–#21 are open/draft/unmerged; older PRs #1, #3–#9 and #12 also remain open (PRs #3 and #1 are non-draft). PR #14 head is `2158f9ef2816c3a14176609820096fe499ca52b1`; compare reports 89 commits ahead, 0 behind and only 10 documentation files changed; current mergeable flag is true, but the unusually long history remains unexplained. PRs #15–#21 currently report mergeable=true. Do not merge any PR without explicit approval, and investigate #14's history before integration.

## Progress snapshot (2026-12-22)

- Documentation/requirements ledger: 100% of the current documentation set exists; keep it synchronized with code changes.
- Branch inventory: 100% of the first-pass branch/PR list; full ancestry and patch-overlap reconciliation: approximately 43% (PRs #1, #3–#9, #12 and #14–#21 mapped; remaining branches and file-level semantic comparison still open).
- Static source/config audit: approximately 48% (additional review of header policy, secret storage, graph rendering/validation, import/export and PR metadata).
- Full source defect audit: approximately 34%.
- Main-branch build/test verification: 0%. PR #23 candidate `51814cc…` passed exact-head CI run `51118872660`; `main` remains unchanged and has no verification from that run. Do not generalize branch results to `main`.
- Integrated app/device/release verification: 0%.

These are phase estimates, not proof of app readiness.

## Mandatory continuation routine

1. Read this index, then the requirements ledger and latest audit/reconciliation.
2. Refresh main SHA, all open PR states/heads/bases and compare results.
3. Continue from the highest-priority unverified item in the ledger; do not repeat completed inventory without reason.
4. Keep changes isolated on main-based branches; one focused change per PR where practical.
5. After each change, read back the files, compare against main, record exact SHAs, test status and unknowns.
6. Update the ledger, audit and reconciliation documents; remove duplicate/stale entries and keep this index accurate.
7. Do not claim tests/builds ran unless tool evidence confirms them.
8. End every user report with **План следующих действий**, full remaining plan and explicit phase percentages.


## Latest continuation note — 2026-12-22

- The canonical requirements ledger was refreshed with current PR heads and additional source-level findings.
- Secret-store review confirms `AppSecrets` starts with an in-memory delegate until an entry point initializes it; PR #19 fixes the WorkManager path only. Key-loss/corrupted-secret recovery UX remains unverified.
- Graph review confirms the visual builder explicitly materializes top-level and Condition branch nodes, while semantic validation traverses additional nested UserConfirmation/Loop steps. Keep graph/editor/runtime parity open.
- PR #21 transfer parser hardening remains draft-only; no actual user-facing import/export entry point was confirmed in the sampled screens. Treat this as partial, not complete.
- PR #14 is currently flagged mergeable but has 89 commits ahead/0 behind for a 10-file documentation diff. Investigate history/commit provenance before any integration.
- No tests/build/CI/deployment/merge/release were run.


- Branch topology refresh: PR #3 and #1 use the old base SHA `8672e0f7fcc07821d4c77077523cb0dc6b59061c`; #3 has 250 commits and a broad final diff. PR #9 is stacked on #8; #12's declared #9 base is divergent by one commit in explicit compare. PR #6 and #7 overlap in backend credential guards. Details are in the canonical reconciliation matrix.
- Latest progress after this static branch pass: ancestry/overlap reconciliation ~43%; source/config audit ~48%; full source audit ~34%; tests/build/CI and integrated/device/release verification remain 0%.


### Documentation PR history warning — 2026-12-22

PR #14's mergeability flag has alternated between true and false; the latest metadata fetch returned `mergeable=false`. The latest compare before this documentation commit reported 96 commits ahead, 0 behind and only ten changed documentation files. The count grew from 89 during this work because six separate per-file GitHub Contents API updates each created a commit; later documentation edits were bundled into two Git-data commits. This inflated history is an assistant workflow mistake, not a product feature. Do not force-push/rebase or merge automatically. Before integration, inspect the full parent chain and decide whether to keep the history or ask for approval to prepare a clean replacement branch. No history rewrite has been performed.

## Continuation state — 2026-12-22 (supersedes older progress snapshots)

Read docs/REQUIREMENTS_LEDGER.md for the latest source review and the complete next-action plan. The latest static review made focused follow-up changes on the existing draft PR branches:

- PR #17 URL guard latest reviewed head: fd5a5c6cf9ed2214c1882a6b0570823d0b8a8602. Corrected a raw-string regex that did not match dotted numeric hosts and added rejection of trailing-dot numeric host forms. Regression tests were added but not run.
- PR #18 sensitive-header policy latest reviewed head: d64df5ea917a083bf4c4c7dccb2c938f72f5da87. Added recognition and tests for compact sensitive header aliases including X-ApiKey, XAccessKey, XClientKey and XPrivateKey. Tests were added but not run.
- PR #19 latest head remains 83137763b264ebbdddb5e5894f0d2c0829833225.
- PR #20 latest head remains bd395cb00ec22d578231d25a8393faec4327fed2.
- PR #21 latest head remains 3000daebe09e9e7c7531a3c2d47103119764e790.
- PR #14 docs branch latest head before this index update was f252d8982b2c19f49559bf2a2407e7172ff7f3ad for the ledger update; the branch history remains unusually long for a 10-file documentation diff. Do not merge or rewrite its history without explicit approval.

## Current progress (updated after static review)

- Documentation set created: 100%; ongoing synchronization remains required.
- Static source/config audit: 51%.
- Full source defect audit: 36%.
- Branch ancestry and patch-overlap reconciliation: 43%.
- Tests/build/CI: 0% — intentionally not run.
- Integration: 0% — no merges.
- Device/release verification: 0%.

These are estimates of review progress, not app readiness or test coverage. Main remains 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd. All changes remain in draft/unmerged PRs; no build, test, CI, deployment, merge or release was performed.
## Latest continuation update — browser confirmation and secret-store audit

Canonical current findings and the complete remaining plan are in docs/REQUIREMENTS_LEDGER.md. This index is a navigation summary; do not use older snapshots above as newer than that ledger.

- PR #16 browser confirmation latest reviewed head: 7d7f40c5a3f5262007a91b14eaeb37d2be8be371. Confirmation now binds the action to the captured selector/value, and dismissal clears pending fields; fill preview is limited to 300 characters. Not tested.
- PR #17 URL guard latest reviewed head: fd5a5c6cf9ed2214c1882a6b0570823d0b8a8602. Dotted numeric-host regex and trailing-dot numeric-host handling were corrected; regression cases authored, not run.
- PR #18 sensitive header policy latest reviewed head: d64df5ea917a083bf4c4c7dccb2c938f72f5da87. Compact sensitive aliases are recognized; regression cases authored, not run.
- PR #19 latest head: 83137763b264ebbdddb5e5894f0d2c0829833225. WorkManager initializes persistent secret storage, but key-loss recovery UX and other entry points remain open.
- PR #20 latest head: bd395cb00ec22d578231d25a8393faec4327fed2. Iterative graph cycle detection is statically reviewed only.
- PR #21 latest head: 3000daebe09e9e7c7531a3c2d47103119764e790. Import/export resource bounds are present in draft code, but UI wiring is not confirmed and export can serialize an oversized individual script before rejecting it.
- PR #14 docs branch head before this index update was 1490b605f73d0099565e02927fb27b172a3d1e93. GitHub now reports 102 commits ahead, 0 behind and 10 changed files. This history is unsuitable for blind integration; no rebase/force-push/merge has been performed.

### Progress refresh

- Documentation set created: 100%; keeping it synchronized remains ongoing.
- Static source/config audit: 53%.
- Full source defect audit: 37%.
- Branch ancestry/patch-overlap reconciliation: 43%.
- Tests/build/CI: 0%; integration: 0%; device/release verification: 0%.

No tests, build, CI, deployment, merge or release were performed. Main remains 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd. Never build locally on the POCO M5; wait for explicit authorization before one controlled remote CI pass.

## Latest CI evidence (2026-12-22 late pass)

This section supersedes older blanket statements above that no CI was run, but only for the exact branches/runs listed here; it does not establish a green `main`.

- **PR #23:** run [51106887621](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51106887621) passed Android `:app:compileDebugKotlin :app:testDebugUnitTest` and backend checks. Android job log ended `BUILD SUCCESSFUL in 2m 34s`; no APK was packaged.
- **PR #15:** run [51106975153](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51106975153) passed backend checks but Android compilation failed before unit tests. Compiler errors span ten Kotlin files; see the appended CI evidence section in `docs/REQUIREMENTS_LEDGER.md`. Do not port fixes blindly: PR #23's source snapshot compiles, while PR #15's does not.
- The older PR #15 run [51106872958](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51106872958) failed on the legacy APK-build step and is not a desired release build.
- Obsolete standalone diagnostic workflow deletions and compile/test-only workflow changes are on draft PR branches only. **No merge, deployment, release, or device test occurred.** Last confirmed main SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

### Immediate next action

Compare PR #15 and PR #23 head/base snapshots for the compiler-error files, reconcile their intended order, then refresh the static audit and branch reconciliation. Keep the project index and requirements ledger as the canonical entry points; do not create duplicate status documents.


### Latest continuation — cancellation race patch (2026-12-22)

- PR #23 branch now captures the active coroutine `Job` in `ScriptRunner.run()` and combines its activity state with the explicit cancellation flag before each engine step.
- Added `app/src/test/java/com/minis/aiautomationhub/script/ScriptRunnerCancellationTest.kt` with four focused cases.
- Source commit `3ba60d017039292b2f4d8e528270318f3e528c61`; regression test commit `acd39b21aedc626a9dacc4cfb9251c4ff09b17ed`. CI run `51108736598` passed Android compile/unit tests and backend checks on that exact source/test head.
- Follow-up commit `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` changes the launcher label to `AI Automation Hub`, eliminating the incorrect `Llama Diagnostic · AI Hub` product label. Exact-head CI run `51109365022` passed for this manifest change.
- Cancellation between engine steps has passing CI evidence on the previous head; blocking synchronous host-operation cancellation remains unverified and needs dedicated testing.
- Main remains unchanged. No merge, APK packaging, device test, deployment or release.


## Current verified checkpoint — 2026-12-22

Canonical status and the complete ordered remaining plan are in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md), especially “Exact-head CI confirmation — run 51109365022” and “План следующих действий”.

- PR #23 head `631bf03e773a80dbcc9aae0a597bd5236e5b28a9`: exact-head CI passed Android Kotlin compile + unit tests and backend checks. No APK packaging occurred.
- CI run: [51109365022](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51109365022).
- Main SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` as last confirmed; no merge, device test, deployment or release.
- PR #23 is 18 commits ahead/0 behind main. PR #15 remains divergent (9 commits ahead/18 behind PR #23, main is merge base); do not merge or stack blindly.
- Overall project completion estimate: **32%**. Candidate compile/unit CI: **80%**; static source/config audit: **55%**; full defect/security audit: **38%**; branch reconciliation: **45%**; source integration: **18%**; device/release readiness: **0%**. These are scope estimates, not test-coverage numbers.
- Remaining time estimate: **2–5 working days** for candidate reconciliation/P0 fixes; **1–2 weeks** for a verified controlled APK MVP; **6–12 weeks / 160–280 engineering hours** for the full product, dependent on backend/API and integration blockers.

No local POCO M5 build. No merge, deployment, release or destructive branch operation without explicit approval.


## CI guardrail refresh — 2026-12-22

- PR #21 candidate head `0d4ceb6305fdb044d6e750f9250841e4413fb1dc`: backend passed; Android APK job was still running at last check. An earlier Android attempt failed during dependency resolution because Maven Central returned HTTP 429 for multiple artifacts, not because a source compilation error was reported. Exact-head verification remains pending.
- CI-only follow-up commits remove obsolete `.github/workflows/build-llama-diagnostic.yml` and align `.github/workflows/build-apk.yml` with PR #23's compile + unit-test workflow (no APK packaging). PR #21 workflow guard commit: `7d57dd7f18602f760118ce556b886d60823e4761`; docs branch workflow guard commit: `4d8cc8e553f32bee3913192eaee9eb5422aa1f08`.
- New docs-branch CI run `51110730223` is queued. Recheck exact-head jobs before marking this guardrail fix verified. Existing PRs may still run the base-branch workflow until their candidate changes are merged; do not merge without approval.
- Current overall product estimate remains 32%; see the canonical requirements ledger for phase breakdown, ordered remaining plan, and time-to-completion.


## Latest source candidate update — 2026-12-22

- Selectively ported bounded JSON export serialization and two size-regression tests onto the compile-fix candidate branch: `c9fbcee7355f558a4ba1ecbca203366bef50f5ab`.
- The full PR #21 branch `0d4ceb6305fdb044d6e750f9250841e4413fb1dc` fails Android Kotlin compilation in unrelated files because it is based on a divergent source snapshot; do not merge or copy it wholesale.
- Latest exact-head CI for `c9fbcee7355f558a4ba1ecbca203366bef50f5ab` is pending/unconfirmed. Last verified passing SHA is `631bf03e773a80dbcc9aae0a597bd5236e5b28a9`, run `51109365022`.
- Documentation-only PR changes now have path-ignore filters for docs/index/workflow-only changes to reduce wasteful builds. The default branch remains unchanged.
- Overall product estimate **32%**; full plan and time estimates are in `docs/REQUIREMENTS_LEDGER.md`.


### Latest continuation checkpoint — 2026-12-22

PR #23 run 51111105829 passed Android Kotlin compile/unit tests and backend checks on c9fbcee7355f558a4ba1ecbca203366bef50f5ab. A focused URL-guard follow-up was committed to the same candidate branch as d11d6ea2a6724359310d6250435dea88497cfa9c: non-canonical numeric IPv4 blocking plus syntax-stage private IPv6 literal blocking and regression tests. GitHub read-back confirms the changed source and test files. No Actions run is associated with this new SHA yet, so verification is pending. Overall product estimate 32%; P0 fixes 2–5 working days, controlled APK MVP 1–2 weeks, full product 6–12 weeks / 160–280 engineering hours. Main unchanged; no merge, APK, device test, deployment or release.


## Latest verified candidate and UX checkpoint — 2026-12-22

- PR #23 candidate HEAD: d11d6ea2a6724359310d6250435dea88497cfa9c.
- Exact-head workflow run 51111870989 succeeded: Android Kotlin compile + unit tests and backend type-check/build/tests/SQL atomicity/HTTP smoke tests. This is not an APK build or device validation. [Run](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51111870989).
- URL Guard hardening for non-canonical numeric IPv4 and syntax-stage private IPv6 literals is now CI-verified on that exact SHA.
- Added canonical UX audit: docs/UX_AUDIT_2026-12-22.md. Initial static assessment: beginner 2/5 overall, professional 3/5 overall; visual identity 4/5 but end-to-end comfort is unverified. High-priority source issues include stale Home data after navigation, silent template-save failure, unclear empty workflow/placeholder safety, and graph connection discoverability. These are source-review ratings, not user testing.
- Main unchanged; PR #23 remains draft/unmerged; no APK/device test/deployment/release. Product completion estimate 33%; P0 candidate security fixes 2–5 working days, controlled APK MVP 1–2 weeks, full product 6–12 weeks / 160–280 engineering hours.


## Latest code follow-up — 2026-12-22

- Exact-head CI run 51111870989 passed on candidate SHA d11d6ea2a6724359310d6250435dea88497cfa9c.
- Two P0 usability fixes are now authored on PR #23 candidate at 81c47df01fd47b77e0667d2ed6b6a938f622a7c3: Home refreshes persisted scripts, experience mode and execution history on lifecycle resume; template-save failures are displayed without closing the dialog or losing entered parameters.
- Latest SHA 81c47df01fd47b77e0667d2ed6b6a938f622a7c3 has no Actions run recorded yet. Do not treat parent CI as validation of these UI changes.
- Next: obtain exact-head CI; fix any compile/test issues; then continue UX P0 empty-workflow validation and graph-editor discoverability.


## Continuation checkpoint — 2026-12-22, exact head verified

- PR #23 remains open/draft/unmerged; exact head `81c47df01fd47b77e0667d2ed6b6a938f622a7c3` passed run `51113016559`: Android `:app:compileDebugKotlin` + `:app:testDebugUnitTest`; backend type-check/build/tests, SQL idempotency atomicity and HTTP smoke tests. No APK packaged.
- The Home resume refresh and template-save error-preservation fixes are now CI-verified on that exact head.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; no merge, deploy, release or device test.
- UX remains PARTIAL; graph editor, blank workflow guidance, secret/SSRF parity and cancellation require further review.
- Current scope estimate: product 34%; not an automated metric or test coverage. See the requirements ledger for full ordered continuation and time estimates.


## Continuation checkpoint — graph guidance change pending CI (2026-12-22)

- Latest candidate branch commit: `ef8ac060661425f600595e6285fe4b803c41cedb`. It adds a visible instruction strip to `GraphEditor.kt` explaining the port-to-node connection gesture and how to cancel port selection by tapping the same port again.
- Exact-head Actions runs for this SHA were not returned by GitHub for `pull_request` or `push` at the time of this checkpoint. Therefore this newest UI change is **not CI-verified**; previous run `51113016559` verifies only parent `81c47df01fd47b77e0667d2ed6b6a938f622a7c3`.
- PR #23 remains draft/unmerged; main unchanged. No APK packaging/device testing.


## Verified continuation checkpoint — 2026-12-22

- Exact candidate SHA `ef8ac060661425f600595e6285fe4b803c41cedb` is confirmed by Actions run `51113807062`: Android compile + unit-test task and backend type-check/build/tests/SQL atomicity/HTTP smoke tests all passed.
- The graph connection hint in `GraphEditor.kt` is therefore compile/unit-CI verified on this exact SHA. It explains port-to-target selection and tapping the same port to cancel. UX still needs interaction tests and device testing.
- PR #23 is open, draft and unmerged. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, merge, deployment or release.
- Current scope estimate: overall product 35%. CI success is not product-completion percentage.


## Empty-workflow guard — 2026-12-22 (CI pending)

- Candidate branch `fix/p0-main-kotlin-compile-2026-12-22`, commit `aaff04eeebb08c1652286c1387a0e3b3b4b85b21` adds a guard in `RoutesScreen.kt`: a script with no steps cannot be run and receives the Russian instruction to add at least one step.
- Parent graph UX commit `ef8ac060661425f600595e6285fe4b803c41cedb` passed run `51113807062`; that evidence does not verify the new empty-workflow guard. Exact-head CI has not yet been returned.
- PR #23 remains draft/unmerged; no APK/device test, main merge, deployment or release.


## Current continuation checkpoint — 2026-12-22, latest verified candidate

- Exact-head workflow run [51114540143](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51114540143) passed for candidate SHA `aaff04eeebb08c1652286c1387a0e3b3b4b85b21`: Android Kotlin compile + unit tests and backend checks (type-check/build/tests/SQL atomicity/HTTP smoke tests). No APK was packaged; no device test occurred.
- The empty-workflow execution guard in `RoutesScreen.kt` is compile/unit-CI verified on that exact SHA.
- Follow-up source review found that the run/stop and save buttons were nested inside the professional-mode condition together with import/export. This made those core actions unavailable in Simple mode. Focused follow-up commit `8c9eeedcbe56303853d9c0d0921419291d7df4d7` moves the professional-mode condition to wrap only import/export, exposing run/stop and save to both modes. Source read-back confirms the new condition boundary; exact-head CI is pending, so do not mark this follow-up verified yet.
- PR #23 remains open/draft/unmerged; main last confirmed at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, APK packaging, device test, deployment or release.
- Current scope estimate remains 35% pending the next CI result. Current full-product estimate: 6–12 weeks / 160–280 engineering hours; controlled remote APK MVP 1–2 weeks after explicit approval.

Start future work from this checkpoint and the latest “План следующих действий” in `docs/REQUIREMENTS_LEDGER.md`; older snapshots above are historical.


## Latest work checkpoint — 2026-12-22 (follow-up fixes)

- CI run [51115270655](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115270655): backend type-check, build, tests, SQL atomicity, Wrangler readiness and HTTP smoke tests all passed. Android Kotlin compile + unit tests were still running at the latest status check.
- Source commit `8c9eeedcbe56303853d9c0d0921419291d7df4d7` moves only import/export behind the professional-mode condition so run/stop/save remain visible in simple mode. Exact-head CI is running; do not mark verified yet.
- Follow-up commit `0d2490582903028798f9ae0003db12de176fa373` fixes two save-failure UX paths in `RoutesScreen.kt`: don't open a step editor if the newly added step could not be persisted, and keep the property dialog open when saving fails so entered values can be retried. Exact-head CI has not yet appeared in workflow results; status pending.
- PR #23 remains open/draft/unmerged; main unchanged. No APK packaging, device test, deployment or release.
- Overall product scope estimate remains 35%; full product remaining 6–12 weeks / 160–280 engineering hours; controlled remote APK MVP 1–2 weeks after explicit approval.


## Latest continuation checkpoint — 2026-12-22, current source head

- Latest PR #23 source head: `3d5c2cf0147278e8d040843806d043a2e0dce983` (draft/unmerged). No main merge, APK, device test, deployment or release.
- Previous exact-head CI run [51115270655](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115270655) passed backend and Android compile/unit tests for SHA `8c9eeedcbe56303853d9c0d0921419291d7df4d7`.
- Subsequent commits: `0d249058...` preserves step editor state on save failure; `cfab4395...` improves touch targets, gives graph ports 48dp hit areas with semantics, and clears invalid self-connection state; `3d5c2cf0...` bounds import JSON size and script count and prevents echoing untrusted app metadata in errors. Exact-head CI for the latest source head is not yet confirmed.
- Current scope estimate 35%; remaining full product 6–12 weeks / 160–280 engineering hours; controlled remote APK MVP 1–2 weeks after explicit approval.


## Newest checkpoint — 2026-12-22, source head `914c9d99a0fabebedc2f22f38c0ebf98abbe9d84`

- CI run [51115676364](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115676364) passed for `0d249058...`; run [51115906675](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115906675) passed for `cfab4395...`. The earlier run [51115270655](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115270655) passed for `8c9eeedc...`.
- Current source head adds bounded import parsing (document length and script count) with regression tests, removes untrusted app metadata from errors, and rejects scoped IPv6 URL literals. The source tree was read back and confirms both the import bounds and IPv6 guard. Exact-head CI for `914c9d99...` is not yet confirmed.
- PR #23 remains open/draft/unmerged; main unchanged. No APK, device test, deployment or release.
- Overall scope estimate 35%; full product remaining 6–12 weeks / 160–280 engineering hours; controlled remote APK MVP 1–2 weeks after explicit approval.


## Branch reconciliation evidence — 2026-12-22

GitHub compare results confirm PR branches must not be blindly combined:
- PR #23 branch `fix/p0-main-kotlin-compile-2026-12-22`: 29 commits ahead of main, 0 behind; merge base is main SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- PR #15 branch `fix/p0-single-app-ci-config-2026-12-22`: 9 commits ahead of main, 0 behind; same merge base.
- PR #15 vs #23 are diverged (29 commits ahead / 9 behind from their respective sides), even though both include the single-app CI direction. Keep separate; compare individual overlapping patches before any consolidation.
- PR #21 branch `fix/script-transfer-import-size-guard-2026-12-22`: 16 commits diverged from #23 with the same base at main; do not merge its whole snapshot. Selectively compare only relevant import-guard changes.
- Latest source head `914c9d99a0fabebedc2f22f38c0ebf98abbe9d84` exact-head CI run [51116305270](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51116305270) had backend success and Android compile/unit tests in progress at last poll.


## Latest continuation checkpoint — 2026-12-22 (PR #23 source head `79d3f97248da5ce483bcb1b2b02a52f00945108b`)

- PR #23 branch `fix/p0-main-kotlin-compile-2026-12-22` is open/draft/unmerged. Exact-head CI run [51121595233](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51121595233) passed Android Kotlin compile + unit tests and backend type-check/build/tests/SQL atomicity/HTTP smoke checks for `79d3f97248da5ce483bcb1b2b02a52f00945108b`.
- Source changes after the prior verified candidate `51814cc67389d1c9e62c8365f41eccf1e792ed7e`: runtime sensitive-header template enforcement; custom credential header detection in sync guard; custom sensitive-header stripping on cross-origin redirects; browser manual write confirmation bound to exact URL/origin/page generation/input snapshot/proxy state; iterative graph cycle detection with a 12,000-step regression test. `Idempotency-Key` remains usable and is not misclassified as a credential.
- Also selectively represented PR #16 (browser confirmation), #17 (non-canonical numeric IP), #18 (sensitive-header policy), and #20 (iterative graph validation), alongside prior selective PR #15/#19/#21 changes. No divergent branch was merged wholesale.
- PR #14 documentation branch CI run [51119426443](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51119426443) failed Android compilation against its old `main`-based source tree; backend passed. The failures are in stale source files on that docs branch, not the PR #23 candidate. Do not treat this as evidence against PR #23; do treat `main` as unverified/broken until its own source is reconciled.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, APK packaging, device test, deployment or release.

### Progress snapshot
- Overall product scope: approximately 37%.
- Documentation/navigation 99%; branch inventory 100%; branch reconciliation 75%; static source audit 75%; security/defect audit 65%; exact-head CI for current PR #23 candidate 100%.
- Import/export hardening 75%; URL/SSRF 68%; secret lifecycle 58%; cancellation/background recovery 40%; editor/runtime parity 48%; beginner UX 50%; professional UX 50%; managed AI browser 35%; integrations/auth/sync 20%; APK/device/release readiness 0%.
- Remaining time estimate: P0 audit/fixes and branch reconciliation 2–4 working days; controlled remote APK MVP 1–2 weeks after explicit approval; full product 6–12 weeks / roughly 160–280 engineering hours.

### План следующих действий
1. Continue URL/SSRF review: canonicalization, DNS rebinding, redirect parity, subresources and external-browser TOCTOU boundary.
2. Complete sensitive-header and secret lifecycle audit across editor, import/export, sync, runtime, checkpoints and execution history.
3. Test HTTP cancellation, Worker stop, process death/recovery, lock expiry, duplicate execution and post-reboot secret access.
4. Finish editor/runtime parity and UX P0 regression tests for simple mode, empty workflows, graph accessibility and template/save recovery.
5. Reconcile PR #15–#21 by file-level evidence only; keep PR #23 as the current integration candidate, do not merge divergent snapshots wholesale.
6. Audit backend authorization, D1 bindings/migrations, encrypted vault/sync contracts and error redaction; no deployment.
7. Continue managed AI browser safety: profile isolation, session lifecycle, plan-act-observe-verify, prompt-injection resistance and origin-bound consent.
8. Audit Telegram search/save-to-Saved-Messages/deduplication and X/TikTok authentication/API limits.
9. Keep this index, `docs/REQUIREMENTS_LEDGER.md`, `docs/UX_AUDIT_2026-12-22.md` and `docs/BRANCH_RECONCILIATION_2026-12-22.md` as the canonical map; update existing files, do not create duplicate reports.
10. After source/automated gates pass, request separate explicit approval for remote APK packaging, then separate approval for target-device validation. Never build locally on POCO M5; no merge/deploy/release without explicit approval.


## Latest verified checkpoint — 2026-12-22, source SHA 79d3f972

- PR #23 remains draft/open/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- GitHub exact-head CI passed on `79d3f97248da5ce483bcb1b2b02a52f00945108b`; CircleCI separately reports a backend test failure that still needs log-level diagnosis. Do not call CI globally green.
- Static review of `backend/src/index.ts` found no application-level auth check visible in `handleRequest()` for workflow/run routes. Infrastructure protections remain unknown. Tracked as P0 [Issue #24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24); no deployment is permitted until the auth boundary and per-owner authorization are verified.
- The repository has two separate Worker projects, `backend/worker/` and `backend/`, with different route contracts and placeholder D1 IDs. Reconcile roles before any deployment.
- URL guard review confirmed syntax and DNS-preflight coverage for private/reserved IPs, noncanonical numeric IPv4, mixed DNS answers, DNS failures and redirect protections. External-browser preflight does not pin DNS.
- Canonical status and requirement mapping were refreshed in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md), latest commit `e20f1344a7eaaec28a57b8d331529b7d78ee7598`. The ledger distinguishes the account/sync Worker (bearer JWT checks visible) from the separate workflow/run Worker (application-level auth not visible in the inspected router); see Issue #24.
- No APK packaging, device test, deployment, merge or release occurred. Continue from the full ordered plan in the requirements ledger; keep PRs draft and main unchanged.


### Latest follow-up — CircleCI test fixture fixed; backend deployment drift tracked (2026-12-22)

- Current PR #23 candidate: `ffb5c42ccc4cf376188ccf12c197c6e1cf0fefeb`. The prior URL guard fix is included: local hostname policy now trims trailing dots, with regression coverage for five local targets.
- Root cause of CircleCI `backend_tests` failure was confirmed through a newly added GitHub Actions account/sync Worker test step. The `healthyEnv` D1 test mock implemented only `prepare().bind().all()`, but production `databaseSchemaIsReady()` correctly calls `prepare(...).all()` directly for the vault-column probe. The mock threw, health treated schema as not ready, and the test expected 200 but received 503. Fixed the fixture to model both direct `.all()` and bound `.all()`; CircleCI `backend_tests` now passes on `ffb5c42...`.
- CI coverage improved in `.github/workflows/build-apk.yml`: GitHub Actions now also runs `backend/worker/tests/credential-guard.test.mjs`, the suite that CircleCI was already running. Exact-head GitHub Actions run [51127432782](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127432782) backend job passed type-check/build, both backend test suites, SQL atomicity, and HTTP smoke checks. Android compile/unit-test job was still in progress at last poll; no APK/device test.
- CircleCI `backend_tests` is now **success** on current SHA; `android_build` remains **pending** at last status poll. Do not call all CI green until it finishes.
- Read-only Cloudflare audit still shows deployed `ai-automation-hub-backend` has production env, D1, `API_TOKEN`, and an enabled `workers.dev` hostname; deployed bundle centrally checks Bearer auth except `GET /health`. Cloudflare Access is not enabled. Deployed auth/route contract differs from checked-in `backend/src/index.ts`; shared token does not establish per-user ownership. [Issue #24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24) remains open. No live configuration/deployment change.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 and docs PR #14 remain draft/open/unmerged. Overall product estimate remains ~37%.

### План следующих действий
1. Verify the final Android compile/unit-test result for exact PR #23 SHA `ffb5c42...` and the CircleCI `android_build` result; diagnose if either fails.
2. Reconcile the deployed Worker bundle and route contract with a versioned source commit; choose the intended Worker project/name and document single-user service-token vs per-user owner-scoped trust model.
3. Add negative authorization tests (missing/wrong token, health, cross-user data access) and keep Issue #24 open until deployment is reproducible from reviewed source.
4. Continue URL/SSRF audit: DNS rebinding, redirect parity, WebView subresources, external-browser DNS TOCTOU and pinned-proxy behavior.
5. Complete sensitive-header/secret lifecycle review across editor, import/export, sync, runtime, checkpoints and execution history.
6. Test HTTP cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs and post-reboot secret access.
7. Finish editor/runtime parity and UX P0 regression matrix; reconcile PRs #15–#21 file by file, without blind merges.
8. Continue managed browser profile isolation, session lifecycle, plan-act-observe-verify and prompt-injection resistance; audit Telegram Saved Messages and X/TikTok integration contracts.
9. Keep canonical docs synchronized with exact SHA/path/evidence/status; do not create duplicate reports.
10. After source and automated gates pass, request separate approval for remote APK packaging, then separate approval for device validation. No merge, deployment or release without explicit approval.


### CI cleanup checkpoint — 2026-12-22

- GitHub Actions is the intended primary CI because it runs Android Kotlin compile/unit tests, backend type-check/build, both backend test suites, SQL atomicity and HTTP smoke checks. The last fully confirmed comprehensive pass is run [51127432782](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127432782) on source SHA `ffb5c42ccc4cf376188ccf12c197c6e1cf0fefeb`.
- A minimal follow-up commit `d788eeba56c307dd50be5371fbd859d7fb4369bc` changes only `.circleci/config.yml`: the Android job now runs Kotlin compile/unit tests without `assembleDebug` and no longer uploads an APK artifact. This is only a draft-branch config change; it does not disable CircleCI project integration or alter main.
- GitHub Actions run [51128732693](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51128732693) on that follow-up: backend succeeded; Android remained in progress at last check. CircleCI backend tests succeeded; its Android compile-only job status needs a fresh check. Do not report the new exact head as fully green until both Android jobs finish.
- The docs PR #14 run [51127873554](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127873554) failed Android compile because that branch is based on old main; backend passed. Do not chase these old Kotlin errors on a documentation-only branch. Reconcile source ancestry with PR #23 instead.
- Policy: GitHub Actions is authoritative; CircleCI is redundant legacy CI until its integration is deliberately retired. Do not package/publish APK artifacts without separate explicit approval.


## Latest continuation — 2026-12-22

- Source branch HEAD: `1d467e6da6c3300ec7593a84ca857c7a835f0c23`.
- Latest source change centralizes script-ID validation across local and remote mutation paths; three regression tests were added. Exact-head CI is still unverified; previous green GitHub Actions run [51172634385](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51172634385) is for the prior SHA `14a9e7ff...`.
- Overall product readiness remains 37% pending exact-head validation and end-to-end gates. The authoritative status and full remaining plan are in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md).
- Do not merge, package APK, test on device, deploy or release without the existing separate approvals.


## CI policy (2026-12-22)

Use **GitHub Actions only** as the authoritative CI for backend tests and Android compile/JVM tests. CircleCI is legacy duplicate configuration and must not be used as a required gate or queried routinely. Its config remains in the repository; actual project/integration disablement must be done in CircleCI settings or by removing the integration, and must not be falsely claimed based on repository state alone. See the CI policy and exact run evidence in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md).


## Latest verified checkpoint — 2026-12-22

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, HEAD `1d467e6da6c3300ec7593a84ca857c7a835f0c23`.
- Exact-head GitHub Actions run [51173704113](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51173704113) passed backend checks and Android Kotlin compile/JVM tests. No APK was packaged.
- Overall product readiness remains **37%**: CI verifies the covered compile/tests, not complete editor workflows, crash-safe storage, device runtime, or production backend authorization.
- Reporting correction: do not count test additions/commits as product readiness. Track user-visible milestone acceptance criteria and exact evidence. Prioritize complete end-to-end slices over scattered micro-fixes.
- Full plan and remaining estimate are maintained in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md). Current planning estimate: **6–12 weeks / 160–280 engineering hours** for the full product; nearest bounded editor/import/backend-contract milestone **2–5 working days**, subject to blockers.
- GitHub Actions is the sole authoritative CI. No APK packaging, device tests, merge, deployment or release without separate approval.


## Graph milestone — latest source checkpoint

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, HEAD `f4d10fb2f2809cb9a31148a8a42e3d1b20781e34`.
- Added one regression test in the existing `ScriptRepositoryBatchPersistenceTest.kt` to verify a graph node position computed through the production px→dp/scale policy survives repository reload without changing another node.
- Exact-head GitHub Actions run has not appeared for this commit; test remains **UNVERIFIED**. Do not add more source changes until the verification gap is resolved.
- Overall readiness remains 37%; this is a test-coverage increment, not a complete UI milestone. Remaining full-product estimate: 6–12 weeks / 160–280 engineering hours.
- The detailed remaining plan and exact evidence are in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md). GitHub Actions only; no APK packaging, device test, merge, deployment or release without separate approval.


## Latest checkpoint — Android unit-test compile correction

- Failed commit `f4d10fb2f2809cb9a31148a8a42e3d1b20781e34`; GitHub Actions run `51174483699`: backend passed, Android unit-test compilation failed at `ScriptRepositoryBatchPersistenceTest.kt:310` due to Kotlin smart-cast of nullable public `initial.layout`.
- Targeted fix committed as `f81668a8709c9ca4847ab1e41bccc47ed7660e37`: capture `requireNotNull(initial.layout)` into `initialLayout` and reuse the local value. File readback and commit diff confirm the change.
- Exact-head GitHub Actions run `51175224832` (run #859) has started for the fix commit; backend and Android jobs are in progress. Status remains **UNVERIFIED** until both jobs finish successfully. Do not stack more code changes while this verification is running.
- Overall readiness stays **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**, nearest milestone **2–5 working days**.
- Full ordered plan and evidence are maintained in [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md). GitHub Actions only; no APK packaging/device testing/merge/deployment/release without separate approval.


## Latest user-visible feature — graph viewport controls

- Passing baseline CI: run `51175224832` (#859) passed both backend and Android jobs on commit `f81668a8709c9ca4847ab1e41bccc47ed7660e37`.
- New feature commit: `f728193ea7cea061f8d24b90fad9d851a533ac41` adds zoom-out, zoom-in, visible zoom percentage, and reset zoom/pan controls to `GraphEditor.kt`, with 48dp hit targets and Russian accessibility descriptions.
- Exact-head CI for this feature commit has not yet appeared; it is committed but **not CI-verified**.
- Overall readiness now **38%** (small user-visible improvement, not a completed graph milestone). Full-product estimate **6–12 weeks / 160–280 engineering hours**.
- Full remaining plan and evidence: [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md). GitHub Actions only; no APK packaging/device testing/merge/deployment/release without separate approval.


## Latest graph editor functionality slice

- User requested a shift from test-centric work to user-visible functionality first; verification is now batched at meaningful feature milestones.
- Confirmed passing baseline run #859 (`51175224832`) passed both backend and Android jobs on `f81668a...`.
- `GraphEditor.kt` commits:
  - `f728193ea7cea061f8d24b90fad9d851a533ac41`: zoom controls, percentage, reset pan/zoom, accessible 48dp targets.
  - `dc3570ae1a4961570ee6192ab1c19c6343007ff7`: center graph content in the available viewport based on node bounds.
- Run #862 (`51176179754`) for the first viewport commit had backend success and Android still in progress at last observation; no exact-head run found yet for the centering commit. Treat feature as **unverified**, not passed.
- Readiness remains **38%**; full product estimate **6–12 weeks / 160–280 engineering hours**. Full ordered remaining plan: [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md).
- GitHub Actions only; no APK packaging/device tests/merge/deployment/release without separate approval.


## Latest source checkpoint — graph centering compile fix (2026-12-22)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`; latest commit `761b16ec9f637a6647ea6a20a2dbde2edb32f7e0`.
- Run #864 ([51176416287](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51176416287)) failed Android compilation because `GraphEditor.kt` accessed `BoxWithConstraints.maxWidth/maxHeight` inside a click callback with a different implicit receiver. Backend checks passed.
- Root cause fixed by capturing viewport width/height in the `BoxWithConstraints` scope before entering the click callback. Exact-head CI for the fix has not appeared yet; do not claim it passes.
- Product readiness remains **38%**; full product estimate **6–12 weeks / 160–280 engineering hours**, next bounded editor milestone **2–5 working days**.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open/unmerged. GitHub Actions only. No APK packaging, device test, merge, deployment or release.
- Full evidence and the ordered remaining plan: [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md). Keep development focused on complete user-visible functionality slices, then batch verification; avoid scattered micro-commits and duplicate documentation.


## Graph editor viewport interaction slice — 2026-12-22

- Previous compile fix verified: GitHub Actions run #866 (`51176986198`) passed Android and backend on `761b16ec9f637a6647ea6a20a2dbde2edb32f7e0`.
- New source changes on `fix/p0-main-kotlin-compile-2026-12-22`:
  - `c42c405d4d8f39928437aa39ae0303c883ec6d8e`: one-finger canvas pan starts only on empty space after touch slop; node bodies/ports remain interactive; two-finger pan/zoom remains.
  - `a521729aa50c39ee5fb0c7c2ce7189cfa704bb9f`: fit-to-screen action added alongside center and reset.
- Exact-head GitHub Actions run #870 (`51177575872`) is queued for the current head; feature slice remains unverified until it completes.
- Readiness remains **38%**; full-product estimate **6–12 weeks / 160–280 engineering hours**, next editor milestone **2–5 working days**.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 is open/draft/unmerged. No APK packaging, device test, merge, deployment or release.
- Detailed evidence and full remaining plan: [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md). Work in coherent feature slices; batch verification after implementation and avoid duplicate scattered project records.
