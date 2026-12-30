# Package 1 — Product inventory and UX reconciliation
Date: 2026-12-30
Branch: `fix/p0-main-kotlin-compile-2026-12-22`
PR #23: https://github.com/turunovmk-svg/ai-automation-hub/pull/23
Initial planning source HEAD: `04fcd3d5fa6daa0841addefda78c0520b2da45f7`
Latest source review HEAD: `3cd4f2f8e87ad4d0f837c2432208ae2becb87006`
Main base must remain: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`

## Audit boundary
This is a source-level inventory based on the current PR branch's README, project index, requirements ledger, design master brief, mobile UX audit, AppNavigator, BottomNavigationBar, DesignSystem, HomeScreen, RoutesScreen and HistoryScreen. It is not a physical-device usability test. Any capability whose runtime/provider/device behavior was not observed is UNVERIFIED, even if a class or screen exists.

## High-confidence architecture findings

1. Navigation is an enum-driven collection of 17 destinations in `BottomNavigationBar.kt`: Home, Routes, Scenarios, Templates, History, Integrations, Settings, Account, Secrets, Schedules, Confirmations, AiGenerate, Browser, Diagnostics, McpTools, Connections, Permissions. Four intent-based destinations (Home, Routes/Plan, AI task creation, History) are pinned in the primary bottom dock; remaining routes are discoverable through “Ещё”. This is technically discoverable but the ordering is driven by enum declaration, not a proven user-task hierarchy.
2. There are two destinations that render `RoutesScreen`: `Scenarios` and `Routes`. This is a likely information-architecture duplication and a source of confusion. Determine whether they represent distinct user jobs before redesign; do not remove either without behavior mapping.
3. The home screen mixes task creation, AI generation, templates, pending approvals, scenario selection, and execution telemetry. It has useful real repository/runner state, but the visible hierarchy needs a task-first redesign and narrow-screen review.
4. The navigator creates a blank “Новый сценарий” with no steps. The UI must make the empty draft state and next step explicit; it must not imply a ready-to-run workflow.
5. `RoutesScreen` contains both graph and list editor modes and handles nested Condition/UserConfirmation/Loop/Foreach children. The editor is a core feature, but its phone usability, graph pan/zoom, list fallback and edit/save feedback remain unverified on a real device.
6. `HistoryScreen` uses persisted execution records and filters; a selected record may route to scenario detail. It should remain the audit log, not duplicate live agent status or plan editing.
7. The design system already declares the intended graphite/lime/paper palette, Archivo/IBM Plex Mono fonts, spacing, component sizes and shapes. Existence of tokens does not prove every screen consistently uses them. The master brief and mobile UX audit explicitly state that device visual validation and complete per-screen audit are incomplete.
8. The current MagicPath “Agent OS — Mobile First” is a demo reference, not a production UI. Its four tabs (Главная, План, Память, История) cannot be copied blindly because the Android app exposes more capabilities and does not yet prove equivalent production memory/plan flows.
9. The current README claims several features “implemented” (AI generation, browser automation, X, MCP, REST connectors, schedules, secret storage, import/export). Those labels are too broad for product acceptance without end-to-end evidence. In particular README says there is no built-in AI model and browser automation requires AccessibilityService/open browser session; local llama.cpp inference must be verified separately and not assumed available.
10. Current branch still routes the Integrations “add” action directly to Secrets, which does not explain which credential/integration is being configured. MCP tool refresh now actively reloads discovery and selecting a tool opens its detail dialog; it does not directly execute the tool. AI-agent MCP invocation is a separate path with an explicit approval dialog. Account/sync callbacks alone still do not prove deployed end-to-end behavior.

## Screen and destination inventory

Status key:
- **PARTIAL** — source path exists and some behavior is visible, but end-to-end/UX acceptance is incomplete.
- **UNVERIFIED** — source-level existence is known, behavior/usability not established.
- **MISSING** — no implementation evidence found in this audit sample; not a global proof of absence.

| Destination / area | Source evidence | User job | Status | Main audit questions / next action |
|---|---|---|---|---|
| Home / Оперативный лист | `ui/HomeScreen.kt` | See current work and choose next action | PARTIAL | Reduce competing CTAs; distinguish live run, pending approval, draft and recent history; verify no misleading metrics; 320–390 dp review |
| Routes | `ui/RoutesScreen.kt` | Inspect/edit workflow graph | PARTIAL | Clarify why separate from Scenarios; test graph vs list editor, branch editing, pan/zoom, empty draft, save/failure feedback |
| Scenarios | `AppNavigator.kt` maps to RoutesScreen | Create/edit saved scenario | PARTIAL | Duplicate destination; decide canonical ownership and navigation semantics |
| Templates | `TemplatesScreen` wired from navigator | Start from reusable scenario | UNVERIFIED | Inventory templates, validation, create/copy semantics and empty state |
| History / Journal | `ui/HistoryScreen.kt` | Inspect past runs/results | PARTIAL | Separate historical records from live status; verify filter semantics, error details, export and record-to-scenario navigation |
| Scenario detail | `ScenarioDetailScreen` wired for selected history ID | Inspect one scenario/run | UNVERIFIED | Decide whether detail is scenario detail or execution detail; back-stack consistency and real run logs |
| AI generation | `AiGenerate` route and Home callback | Describe task and generate editable scenario | PARTIAL | Verify provider config, loading/cancel/timeout, malformed output, validation, retry, draft ownership and no auto-execution |
| Confirmations / approval queue | Route + repository pending count + runner decision wiring | Approve/reject exact risky action | PARTIAL | Exact action/target/scope/impact, stale action, busy/error states, rejection outcome, orphan cleanup and exact pending-ID binding |
| Run preflight | `RunPreflightDialog.kt` | Review blockers/warnings before launch | UNVERIFIED | Full states, actionable validation errors, secret/provider readiness, no side effects before approval |
| Persistent Mode / task lifecycle | Design brief defines lifecycle; runner/checkpoints exist in source | Run long tasks, pause/resume/stop/recover | PARTIAL | UI-to-runner lifecycle parity; durable pause; process death; no unsafe replay; honest resource limits |
| Browser | `BrowserScreen` referenced in source audit/navigator | Observe and act in browser | PARTIAL | Plan-act-observe-verify loop, session/profile isolation, URL/SSRF and redirects, prompt injection, confirmation snapshot, WebView/proxy limitations |
| Integrations | `IntegrationsScreen` | Discover/configure integrations | PARTIAL | Clarify ownership among integrations, connections, MCP and secrets; verify real connect/test/disconnect workflows |
| Connections | `ConnectionsScreen` route | Manage connection endpoints/status | UNVERIFIED | Relationship to Integrations and provider settings; real health/status/error state |
| MCP tools/servers | `McpTools` route, `McpToolsScreen.kt`, `McpAiOrchestrator` | Discover tools and inspect schemas; invoke via AI agent | PARTIAL | Refresh and tool-detail dialog are wired; direct execution is through the AI agent with explicit approval. Full discovery→call→result E2E coverage still required |
| Secrets | `SecretsScreen` route; Keystore architecture described | Add/manage credentials safely | PARTIAL | Never display values; migration/deletion failure UX; clear secret ownership and provider binding |
| Schedules | `SchedulesScreen` route; WorkManager described | Schedule workflows | PARTIAL | Permissions, minimum 15-minute constraints, disabled/background limits, run status and cancellation behavior |
| Settings | `SettingsScreen` wired in navigator | Configure app/runtime | PARTIAL | Consolidate duplicated provider/account/sync controls; language/theme/background and failure feedback |
| Account / sync | `AccountScreen` route; backend client and owner-scoped APIs described | Sign in and sync owned data | PARTIAL | Auth expiry, conflict resolution, owner isolation and deployed Worker/D1 parity not verified end to end |
| Permissions | `PermissionsScreen` route | Enable required Android capabilities | UNVERIFIED | Explain why each permission is needed, direct system settings, recheck state after return |
| Diagnostics / local model | `DiagnosticsScreen`; README says built-in AI model absent and old diagnostic module not connected | Diagnose runtime and optional local inference | UNVERIFIED | Do not promise llama.cpp inference until native model load/inference is tested inside :app |
| Onboarding | `OnboardingScreen` in navigator | Understand product and first task | PARTIAL | Current flow seeds/runs demo scenario; ensure demo is labelled, optional, reversible and cannot be mistaken for user data |
| Import/export | `ScriptTransfer` exists per source audit; UI integration was not found in sampled screens | Backup/move workflows | UNVERIFIED | Find actual entry point, size/duplicate errors, secret exclusion and restore semantics |
| Visual memory/context | Present in design concept only; no production screen/runtime mapping established in this audit | Inspect facts/rules agent relies on | MISSING from confirmed production UX | Reconcile with actual memory model and persistence; do not ship a fake “Memory” tab |
| Persistent agent resource/time budgets | Design brief proposes them; actual runtime limits partially exist | Understand bounded long-running work | PARTIAL | Display only real configured/enforced limits; expose stop/recovery controls |
| Accessibility and narrow-screen behavior | Shared semantics/tokens and route test noted in audit | Use app with large text/TalkBack/compact phones | UNVERIFIED | 320/360/390 dp, font scale, keyboard, insets, TalkBack, focus, 48 dp targets and reduced motion |
| Backend durable dispatch/outbox | Existing backend APIs, but project docs flag missing durable dispatch/status/idempotency | Reliably dispatch and recover cloud runs | PARTIAL / UNVERIFIED | Owner-scoped persistence, idempotency, retry/outbox and deployed configuration parity |
| Native llama.cpp inference | README says no built-in AI model; design brief expects verification in existing app | Run local model on supported device | UNVERIFIED | Native library packaging, model acquisition/loading, memory pressure, cancellation, inference output and device capability gate |

## Core user journeys to verify

### Journey A — plain-language request to safe execution
Home → describe task → provider readiness → generate structured plan → edit/review → preflight → exact-action confirmation if required → run → observe actual state → result → journal.
- Current assessment: **PARTIAL**. Entry points and AI/runtime pieces exist, but the whole journey is not proven end to end.
- Failure states to test: provider absent, timeout/cancel, invalid JSON, invalid graph, missing secret, permission denied, stale confirmation, runner busy, process death, side-effect outcome ambiguous.

### Journey B — long-running/persistent task
Create/review → start → Running → Waiting for approval / Paused → resume or stop → process interruption → Recovering → safe user-visible recovery choice → terminal result.
- Current assessment: **PARTIAL**. Checkpoint and approval safety work exists, but persistent lifecycle UX and real device recovery are not accepted.
- Safety invariant: no blind replay of external side effects and no claiming a task resumed unless persisted runner state proves it.

### Journey C — manage existing workflow
Home/Routes → select workflow → inspect/edit graph or list → save → preflight → run → inspect result/history.
- Current assessment: **PARTIAL**. A concrete UX risk is duplicated Routes/Scenarios destinations and the new blank scenario path.

### Journey D — connect external capability
Integrations/Connections/MCP/Secrets/Account → configure endpoint/credential → verify → expose actual status → use in workflow → recover auth/network failure.
- Current assessment: **PARTIAL**. Multiple screens/routes exist; ownership of each step and end-to-end provider status need reconciliation.

### Journey E — schedule and background work
Choose workflow → configure schedule → grant/verify permissions → show actual schedule state → background execution → observe result/retry safely.
- Current assessment: **UNVERIFIED** end to end. WorkManager source exists; real device/Doze/reboot behavior not tested here.

## Navigation decision for Package 2
Do not implement a simple 4-tab clone of the MagicPath prototype. Adopt these user-intent destinations as the target hierarchy, subject to validation against all existing routes:

1. **Главная** — current agent state, tasks needing attention, one primary “describe task” action, compact recent activity.
2. **План** — current task's proposed steps and workflow editor; draft is clearly distinct from running task.
3. **Память / Контекст** — only after the real memory/context data model and provenance controls are identified. If no production implementation exists, do not show a fake destination; surface actual context inside task details until memory is real.
4. **История** — persisted execution records and audit log.
5. **Tools / Управление** (secondary navigation) — templates, workflow library/editor entry, browser, integrations, MCP, secrets, schedules, permissions, account, diagnostics/settings. This must be a named, searchable or grouped destination rather than an opaque “Ещё” dump.

**Important:** This is the target concept, not yet an approved code change. Before implementation, Package 2 must map every existing route to one primary home and remove the duplicate conceptual ownership between Routes and Scenarios without deleting functionality.

## Severity-ranked findings

### P0 — address before broad visual polish
- F-01: **Routes and Scenarios both render RoutesScreen**. Users cannot infer a meaningful difference from navigation alone. Target: one canonical workflow library/editor entry and one explicit task/plan/detail surface; keep route compatibility until all callers are mapped.
- F-02: **17 routes are organized primarily by enum order**. Five tabs plus “Ещё” containing 12 destinations creates an undifferentiated overflow. Target: task-frequency hierarchy and named groups.
- F-03: **Core task lifecycle is split across Home, Routes, AiGenerate, RunPreflightDialog, Confirmations, ScenarioDetail and History**. Target: one lifecycle owner/task detail, with Plan and Journal having distinct jobs.
- F-04: **Feature claims in README/old ledgers exceed evidence level**. Reconcile each capability status to tests/provider/device/deployed evidence; no “implemented” based only on class existence.
- F-05: **MagicPath memory/plan flows are not production-backed**. Do not copy prototype tabs without matching real state models.

### P1 — must close in Packages 2–5
- F-06: Home combines several competing actions and telemetry; establish one primary CTA and a clear “needs you” queue.
- F-07: New blank scenarios have zero steps; the next action and draft status need explicit UI.
- F-08: Integration setup is split among Integrations, Connections, MCP, Secrets, Account and Settings; define ownership and one coherent setup journey.
- F-09: All screens still need narrow-width, large-font, keyboard, insets and accessibility validation.
- F-10: Persistent Mode UI must reflect durable runner/checkpoint states and safe recovery.
- F-11: Import/export is not discoverable in the sampled screen paths; locate or mark missing.
- F-12: Local llama.cpp inference and backend cloud runtime are not established as end-to-end working by current CI.

## Acceptance status at audit close
- Source/route inventory: **PARTIAL** — key navigation and core screens inspected, but remaining route composables and every dialog/control need line-by-line audit.
- Requirements reconciliation: **PARTIAL** — top-level capabilities mapped; the canonical ledger still contains stale dated checkpoints and needs a clean current-state matrix rather than relying on historical entries.
- Navigation architecture: **DECISION PROPOSED, not implemented**.
- Visual device validation: **UNVERIFIED**.
- Functional E2E on physical device: **UNVERIFIED**.
- Package 1 completion: **65%** — based on the current source sample and core journey mapping; remaining 35% is a full sweep of all route implementations, dialogs, visible controls, and per-requirement evidence reconciliation. This is package progress only, not overall product readiness.

## Next actions
1. Continue the inventory across every remaining route branch in AppNavigator and the corresponding screen/dialog files; record all primary actions and state ownership.
2. Replace stale top-of-ledger summary with a current evidence-backed matrix while preserving dated history below.
3. Produce a compact route map and target navigation decision with all 17 existing routes assigned exactly once.
4. Start Package 2 only after the inventory reveals which current controls are duplicate, dead-end, placeholder, or real.


## Package 1 closure — 2026-12-30

Canonical assignment of every declared navigation route and the Package 2 migration decision are in [`ROUTE_MAP_PACKAGE1.md`](ROUTE_MAP_PACKAGE1.md), commit `baaa05e2f67d9e90631fd0bc90f5bd1a4086003d`. The inventory phase is complete at the source-architecture level; all runtime, provider, device, accessibility and deployed-service behaviors that lack direct evidence remain UNVERIFIED and are explicitly deferred to the corresponding implementation/verification packages. This completion status is not a product-readiness claim.


## Current-branch reconciliation — 2026-12-30

- Reviewed the current PR head `3cd4f2f8e87ad4d0f837c2432208ae2becb87006`, not only the earlier planning snapshot.
- Navigation now has four intent-based primary destinations; the older “first five enum values are primary” note was stale and is superseded above.
- MCP refresh and tool-detail display are implemented. Direct tool invocation is exposed through the AI-agent flow with a confirmation gate; full server/provider E2E execution and result validation remain unverified.
- The Integrations → Secrets shortcut remains a UX ownership defect. Keep it explicitly open rather than claiming the setup journey is complete.
- Persistent Mode is still partial: lifecycle metadata/reconciliation exists, but no fully integrated durable runner or complete pause/resume/stop controls.
