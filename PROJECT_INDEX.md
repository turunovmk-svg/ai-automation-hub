# AI Automation Hub — project index

## Current implementation checkpoint — 2026-12-30 (Heracles adaptation and Package 5)

- Repository: turunovmk-svg/ai-automation-hub; branch: fix/p0-main-kotlin-compile-2026-12-22; PR #23 must remain open/Draft/unmerged; protected main base SHA remains 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd.
- Last completed CI run #52828583384 for source HEAD 48dea1cc1c738833dcea40544459a2b203af703a: Android compile/unit tests, debug APK packaging and backend checks all passed. Commit 4485d6d4267b59b6a3ed324891ccbed6ddc781c6 adds process-restart reconciliation and a read-only Persistent Mode status panel; exact-head CI is pending.
- Package 2: core navigation/home source pass is in place; complete visual-system adoption and device accessibility review remain.
- Package 3: lifecycle policy, encrypted bounded metadata repository, optimistic revision checks, coordinator and new-process recovery reconciliation are being wired. Stale RUNNING/PAUSE_REQUESTED/PAUSED records become RECOVERY_REQUIRED (or FAILED after deadline); History now has a read-only persistent-task panel and permits deletion of terminal records. Runner integration, verified checkpoints, explicit resume and approval controls remain incomplete.
- Package 4 — Heracles adaptation: encrypted MCP config persistence, safe custom-header parsing, MCP agent execution through the existing orchestrator, explicit per-call approval, multi-server tool discovery and sensitive URL/error redaction are implemented in source. A bounded three-role team-analysis runtime is exposed in AI screen; all roles currently use the configured provider. Heracles is GPL-3.0 while Hub is MIT; adapt behavior through Hub-native interfaces rather than copying covered source without a licensing decision.
- Package 5 is underway: no-op navigation callbacks are removed, MCP tool details/retry behavior and Android notification/accessibility settings actions are added, and a formal readiness/accessibility gate is documented. No visual/device/accessibility acceptance is claimed yet.
- Explicit remaining parity: full subagent persistence/steering and per-role model UI, true local LLM inference, end-to-end browser/device capability audit, and full persistent-agent runner lifecycle.
- No device-level test, merge, deployment, release or production change is claimed. Keep PR #23 open/Draft/unmerged and main unchanged.


## Active work — Package 1 product inventory (2026-12-30)
- Audit document: [`docs/design/PRODUCT_INVENTORY_PACKAGE1.md`](docs/design/PRODUCT_INVENTORY_PACKAGE1.md), commit `f7ed248b02d582ee70474cbef2bfc4a546e8ee33`.
- Evidence-backed source findings: 17 navigation destinations; `Routes` and `Scenarios` both render `RoutesScreen`; core lifecycle is split across Home, AI generation, preflight, confirmations, scenario detail and History; MagicPath's four-tab concept is prototype-only and must not be copied without real production state.
- Package 1 status: **65%** (inventory and core journey mapping started; complete audit of all route branches, dialogs/actions, and canonical requirement statuses remains).
- Next: finish route-by-route/action inventory, reconcile current requirement statuses, and assign all existing destinations exactly once in a target navigation map before implementing Package 2.
- Current PR #23 head at audit start: `04fcd3d5fa6daa0841addefda78c0520b2da45f7`; base `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. Keep PR open/Draft/unmerged.


This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries are historical checkpoints, not current status.


## Canonical design handoff — 2026-12-28

- Read `docs/design/DESIGN_MASTER_BRIEF.md` before creating, redesigning, or implementing any UI. It is the durable design source for the mobile-first direction, design tokens, screen/state architecture, accessibility and narrow-screen acceptance criteria, MagicPath IDs/links, and ChatGPT/MiniS continuity protocol.
- Current lead visual exploration: **Agent OS — Mobile First** at https://designs.magicpath.ai/v1/gently-soil-1984 (MagicPath project `488366624609542144`, component `488368363186302976`, latest revision `488370028287238144` (initial revision `488368363186302977`)). This is a demo prototype, not connected to Android runtime state; do not call it production implementation.
- Preserve the established “Оперативный лист” identity: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono. Mobile phone layout is the source of truth; larger layouts adapt from it.
- Design handoff: `docs/design/DESIGN_MASTER_BRIEF.md`; source-level audit and decisions: `docs/design/MOBILE_UX_AUDIT.md`. Latest documentation commits: `363d9097880558632611bbb2510f9bc868ddab6d` (audit), preceded by `d8a7b70a8ba0bbd71ef183d9ff7fe32662440b7d` (prototype revision recorded). These are documentation/design checkpoints only; they do not establish UI integration or device-level validation.

## Current development checkpoint — 2026-12-24

- Latest backend logic batch: source commit `3604e9d1fd2da6395a56f0799adb41fd05b5029d`; regression tests commit `2662635b6e8f5a295b1f9b40531071b35412b67e`. The batch fixes typed JSON primitive comparisons in condition nodes and preserves connection identity when true/false branch edges converge on the same node. Exact-head CI has not run for this batch. Earlier run [#51588468333](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51588468333) was cancelled before Android SDK setup; backend steps completed, but it is not exact-head evidence for this batch. Normal CI skips APK packaging.
- Runtime approval safety: one-time pending approvals are restored only after known pre-execution failures; ambiguous execution outcomes do not trigger automatic approval replay. Regression tests cover the recovery policy.
- Backend condition engine: numeric/boolean/null JSON literals retain their types, legacy unquoted string literals remain compatible, and each condition branch uses its own connection metadata. New tests cover numeric/boolean comparisons and converging true/false edges. This is authored but unverified until exact-head CI runs.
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


## Package 1 exit — source inventory complete; Package 2 started (2026-12-30)

- Canonical route map: [`docs/design/ROUTE_MAP_PACKAGE1.md`](docs/design/ROUTE_MAP_PACKAGE1.md), commit `baaa05e2f67d9e90631fd0bc90f5bd1a4086003d`.
- Package 1 is complete as a **source-based inventory/architecture decision**: all 17 `HubScreenRoute` entries are mapped once; duplicate Routes/Scenarios ownership, no-op MCP callbacks, integration-to-secrets navigation, and the target intent-based navigation are explicitly recorded.
- Runtime/provider, native inference, backend deployment, physical-device, accessibility and narrow-screen acceptance remain **UNVERIFIED** where no direct evidence exists; this is not a claim that the product is complete.
- Package 2 now begins from the canonical route map: one primary task-to-plan-to-preflight-to-execution-to-history flow, shared design system, and removal of duplicate navigation concepts only with reference/test migration.
- PR #23 must remain open/Draft/unmerged; protected `main` base remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.


## Package 2 — first implementation slice (2026-12-30)

- Source commit: `4047451530397d74acef54c1873d03731e8fa208`.
- Changed `app/src/main/java/com/minis/aiautomationhub/ui/HomeScreen.kt`: the home entry copy now explains the actual safe task flow (describe goal → review plan → confirm before execution), reduces jargon, and distinguishes starting from a template from creating an empty plan. The existing live repository/runner data and preflight dialog remain in place.
- Package 2 progress: **8%** — first task-first home hierarchy pass only. The shared component system, canonical navigation migration, AI draft-to-plan state continuity, screen-level regression tests and device acceptance are still outstanding. This is not a product-readiness percentage.
- CI for exact source HEAD `4047451530397d74acef54c1873d03731e8fa208`: **no associated run returned by the GitHub Actions API at checkpoint time**; therefore this change is **UNVERIFIED**, not green.
- Next: inspect workflow triggers/obtain exact-head source CI; then migrate Routes/Scenarios to one canonical Plan route with regression coverage and continue the core Home → AI draft → Plan → preflight flow. Keep PR #23 open/Draft/unmerged and base `main` SHA fixed at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.


## Package 2 closure / Package 3 started — 2026-12-30

- Package 2 source implementation at `b5a86a539528c7966c857c08327f80cd203b5b2b`: `BottomNavigationBar.kt` pins four intent-based destinations (Home, Plan/Routes, AI task creation, History), hides duplicate Scenarios from navigation while retaining the enum as a compatibility route, and keeps every other canonical destination in overflow. `AppNavigator.kt` sends scenario creation and AI-draft save callbacks to canonical Routes/Plan. `HomeScreen.kt` clarifies the safe task flow and removes the duplicate empty-plan CTA.
- Regression tests updated in `app/src/test/java/com/minis/aiautomationhub/ui/BottomNavigationRoutesTest.kt` to verify four primary routes, no duplicate alias, and discoverability of all remaining destinations.
- CI run #1726: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52822782361 ran backend checks successfully but its Android job had not completed at the last observed poll; it predates the Persistent Mode policy commit below and is not exact-head verification.
- Package 3 first slice is the pure Kotlin Persistent Mode lifecycle policy and JVM tests, plus `docs/design/PERSISTENT_MODE_RUNTIME_CONTRACT.md`. It is not yet wired to durable storage, orchestration or UI; do not claim Persistent Mode is implemented until stages 2–5 pass.
- PR #23 remains open/Draft/unmerged; protected `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

- Latest code/documentation head before this index refresh: `c8b49de96747421c43316342da72baf8fa2e8ad9`. Persistent Mode policy/tests were added as a single Git tree commit; exact-head CI must be observed separately. Package 2 Android test verification is still pending, not assumed green.



## Continuation checkpoint — 2026-12-30 (current-head reconciliation)

- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Source head at audit: `3cd4f2f8e87ad4d0f837c2432208ae2becb87006`. Exact-head CI #52829326062: backend checks/tests/HTTP smoke tests passed; Android compile/unit tests were still running at checkpoint time. Run: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52829326062
- Persistent Mode remains PARTIAL: policy, encrypted metadata repository, coordinator and restart reconciliation exist; bounded runner integration, verified checkpoints, no-replay semantics and complete pause/resume/stop/approval UI are not complete.
- Package 1 inventory and route map were reconciled against current source: four primary destinations, MCP refresh/detail behavior active, Integrations → Secrets shortcut still unresolved. Package 1 is complete as source inventory, not runtime/device acceptance.
- Small hardening queued with this checkpoint: MCP approval dialog cleanup is made cancellation-safe; persistent lifecycle states are displayed with Russian labels rather than raw enum names.
- APK packaging/upload is now manual-dispatch opt-in only; normal PR checks remain source-only. No APK install, physical-device test, merge, release or deployment performed.

- Exact-head CI trigger checkpoint commit follows; verification is not assumed until the Android and backend jobs for the branch's final HEAD complete.


## Package 2 implementation checkpoint — 2026-12-30

- Package 1 inventory is closed at source-architecture level. The durable feature backlog remains `BACKLOG.md`; capability status and evidence remain in `docs/REQUIREMENTS_LEDGER.md`. These are canonical recovery sources for requested functions; do not discard or replace them with chat-only notes.
- Package 2 first implementation batch: a dedicated searchable “Управление” destination groups all secondary routes by user intent. AI generation remains a Home task-creation action, not a primary tab; the workflow destination is labelled “План”.
- Source-level navigation/IA only. Core screen visual consistency, task-detail lifecycle ownership, real persistent-context screen, full dialog/control audit, and device accessibility remain open.
- Previous exact-head CI for source head `3bcabb1752858864a233749ad595e7ba45a0609d` passed Android compile/JVM tests and backend checks/tests: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52830814740. It does not verify this batch.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, device test, merge, release, or deployment.


- Package 2 implementation commit: `d29a5fa86452203c778482cbcd89948346eb0910` adds a searchable/grouped Management screen and changes the dock to Home / Plan / History / Management. Exact-head CI is required; no run had appeared immediately after updating the branch ref. The canonical backlog and requirements ledger remain the durable source for deferred functions.

- Package 2 follow-up identified and fixed a core-flow defect: saving an AI-generated draft now passes the actual saved `ScriptDefinition` into the editor state before navigating to Plan; it no longer merely changes route and risks opening a stale/empty editor. The Plan screen title is aligned with the navigation label. Exact-head CI still required.

- Latest Package 2 source commit is `111cebb1420e7a48914bb80c3188f208de2ae8d3`; it follows the grouped navigation batch and fixes AI draft handoff into Plan. Exact-head CI is the acceptance gate; no APK packaging/upload is requested.


## Current implementation checkpoint — 2026-12-31 (exact-head CI + accessibility pass)

- Repository/branch: `turunovmk-svg/ai-automation-hub` / `fix/p0-main-kotlin-compile-2026-12-22`; source head before this batch: `ef09443ae9193737d5041e0256ed9d35011a823e`. PR #23 remains open/Draft/unmerged; protected `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head GitHub Actions run [#52918645761](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52918645761) completed successfully on `ef09443ae9193737d5041e0256ed9d35011a823e`: Android compile + JVM unit tests and backend type-check/build/tests + local Worker smoke tests. The workflow did not package an APK; no device test was run.
- Package 5 source audit found two interactive list rows without explicit accessibility roles. Added `Role.Button` semantics to Management route rows and History record rows. This is a focused accessibility improvement, not completion of the full accessibility/device audit; exact-head CI for the new batch is required.
- Phase planning estimates (not telemetry): Package 1 inventory/architecture ~85%; Package 2 core navigation and draft handoff ~60%; Package 3 Persistent Mode ~20%; Package 4 AI/browser/provider/backend integration ~8%; Package 5 accessibility/responsive/regression audit ~10%. Overall readiness remains a rough ~49% complete / ~51% remaining until the acceptance ledger is recalculated from verified end-to-end criteria.
- Unverified / incomplete: Persistent Mode is not connected end-to-end to a bounded runner and verified checkpoints; browser plan-act-observe-verify and prompt-injection containment remain partial; bundled llama.cpp inference and production Worker/D1/auth configuration are not verified; responsive/device accessibility review is not complete. No production activation, merge, release, APK packaging or device test.
- Next actions: (1) run exact-head source CI and fix any failure; (2) implement a truthful persistent-runner/checkpoint/control round-trip without replaying ambiguous side effects; (3) complete browser/provider/MCP end-to-end acceptance tests; (4) verify owner-scoped backend dispatch/idempotency without deploying; (5) continue screen-by-screen accessibility, responsive and error/loading-state audit.


## Implementation continuation — 2026-12-31 (accessibility + browser approval-dialog hardening)

- Exact-head CI for `e5946f56fc1708f5b404fdd758a66e8d7d5d70a6` passed in [run #52919182807](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52919182807): Android compile/unit tests and backend checks/tests/Worker smoke tests. The current changes below are a new batch and are not verified until their own exact-SHA run passes.
- `RoutesScreen.StepListRow`: connected the existing row selection callback (it was passed but unused), and gave the row's up/down controls explicit button semantics and action labels. This fixes a real editor interaction gap and improves screen-reader discoverability.
- `BrowserOperation.confirmationPrompt`: strips control characters from untrusted origin/selector labels before inserting them into a multi-line confirmation. Added a regression test for newline/carriage-return dialog-line injection. This hardens the confirmation presentation only; it does not replace browser content isolation, user confirmation, URL/DNS controls, or the plan-act-observe-verify integration tests.
- Persistent Mode runner/checkpoint/control round-trip, cloud owner-scoped dispatch, local llama.cpp inference, full browser E2E, narrow-screen and device accessibility audits remain incomplete. No device tests, APK packaging, deployment or release.
- PR #23 stays open/Draft/unmerged; protected `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.


## Accessibility and narrow-width follow-up — 2026-12-31

- Source audit found additional unlabeled Compose click targets in `RoutesScreen.kt`: scenario switcher rows, validation issues that open a step, connection-delete labels, editor-mode controls, and add-step controls. Added explicit button roles/action labels; the step label now ellipsizes rather than silently clipping on narrow screens.
- These are source-level improvements only. The current verified head before this follow-up is `bc061f7a8500bbe44ad6c6d1723cc997fd9fcee6`; the pending CI run is [#52919885132](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52919885132). Do not claim this follow-up is tested until its own exact-SHA CI passes.
- Remaining: screen-reader/device verification, narrow-screen layout audit across every screen, standardized loading/error/empty states, and Persistent Mode runtime integration. PR #23 remains open/Draft/unmerged; `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging or device tests.


## Block 1 — full product audit baseline (2027-01-01)

- Audit: [`docs/PRODUCT_AUDIT_BLOCK1_2027-01-01.md`](docs/PRODUCT_AUDIT_BLOCK1_2027-01-01.md).
- Audited exact source HEAD: `0e2efbc78fbda3c75e20d6ab0b7b69e66d311741`; GitHub Actions [#1971](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53132599330) passed on that exact SHA.
- Inventory: 361 tracked files, 133 production Kotlin source files, 103 JVM test source files, 68 backend files; one Android module (`:app`). These are repository-tree counts, not a quality score.
- Initial status matrix: workflow engine, Persistent Agent, AI orchestration, Browser Manager (product-wide acceptance), backend deployment parity, integrations, local llama.cpp, schedules, permissions, UX/accessibility and release readiness remain PARTIAL or UNVERIFIED as specified in the audit.
- Critical gaps: iteration-aware Loop/Foreach resume with no-replay guarantees; deployed Worker/D1/auth parity and owner-scoped access; actual WebView socket/IP pinning; real native llama.cpp inference; Persistent Agent runtime recovery; TalkBack/narrow-screen/device lifecycle checks.
- Block 1 remains **IN PROGRESS** until every requirement in the ledger and every screen/action/dialog is mapped to current source, evidence and a status. No completion percentage is asserted from file counts.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device testing, merge, deployment or release.


## Block 1 audit reconciliation — 2027-01-01

- Audit baseline: [`docs/PRODUCT_AUDIT_BLOCK1_2027-01-01.md`](docs/PRODUCT_AUDIT_BLOCK1_2027-01-01.md); route map: [`docs/design/ROUTE_MAP_PACKAGE1.md`](docs/design/ROUTE_MAP_PACKAGE1.md).
- Confirmed from `backend/CLOUDFLARE_READINESS.md`: live Worker configuration/schema has a documented hard blocker — `AUTH_SECRET` was absent from the observed workflow Worker secret inventory, migration `009_workflow_ownership.sql` was not recorded as applied, and `owner_id` was absent from live workflow/run/idempotency tables. Do not deploy or mutate live resources; the issue requires authorized reconciliation of issuer, Worker, D1 and auth configuration.
- Current source confirms `McpToolsScreen` refresh/connect routes are implemented; older route-map notes calling them no-ops are historical. End-to-end invocation remains unverified.
- The Integrations screen's explicit “Open secrets storage” action is wired to Secrets as labeled; this is intentional rather than a confirmed defect. A direct MCP tools entry was added in commit `24fd71d2cd89dc71359fcde32fd608aacb3200e8`.
- Sampled callback-default scan found empty-lambda defaults in Home, History, Settings and Secrets. These are not automatically defects; all production call sites must be checked before the screen/action inventory can close.
- Block 1 remains IN PROGRESS: reconcile all canonical ledger rows with current evidence and map every visible screen/action/dialog. No guessed overall readiness percentage.

- Current audit reconciliation commit: `957e198b306aadc0ccf0a17abe6943f485358378`; exact-head CI is pending. The requirements ledger and state checkpoint now reference this SHA.
