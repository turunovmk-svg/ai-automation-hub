# Package 1 — Canonical route map and navigation decisions

Date: 2026-12-30
Branch: `fix/p0-main-kotlin-compile-2026-12-22`
PR #23: https://github.com/turunovmk-svg/ai-automation-hub/pull/23
Protected base SHA: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`

## Scope and confidence

This map covers all 17 values declared in `HubScreenRoute` in `ui/BottomNavigationBar.kt` and all route branches identified in `ui/AppNavigator.kt`. It is a source-level architecture map, not a claim that every provider/device journey is working. Where an action is a no-op or route wiring is misleading, that is called out explicitly.

## Current route-to-screen map (all enum routes, once each)

| Route | Current source destination | Current user job / observed wiring | Package 2 target ownership | Decision |
|---|---|---|---|---|
| `Home` | `HomeScreen` | Task creation, scripts, templates, approvals, execution telemetry | **Главная / Оперативный лист** | Keep as task-first entry and current-run summary. |
| `Routes` | `RoutesScreen` | Graph/list workflow editing | **План / редактор** | Canonical editor route. |
| `Scenarios` | `RoutesScreen` | Same editor; also target for create/edit and AI draft save | **План / редактор** | Remove as a separate navigation destination only after replacing internal references with Routes and preserving back/edit state. Do not keep two tabs for the same screen. |
| `Templates` | `TemplatesScreen` | Create a script from a template, then route to Scenarios | **Создать → шаблоны** | Keep as a creation source, not a primary top-level tab. Route created drafts to canonical Plan/editor. |
| `History` | `HistoryScreen`; selected ID opens `ScenarioDetailScreen` | Inspect past executions and selected record | **История / журнал** | Keep as durable audit history; separate historical record from live task status. |
| `Integrations` | `IntegrationsScreen` | Browse integrations; add callback currently routes to Secrets; browser shortcut | **Инструменты → Интеграции** | Keep, clarify setup flow and ownership; callback into Secrets is an unresolved UX defect. |
| `Settings` | `SettingsScreen` | Theme, notifications, language, timeout, background, sync and links to account/secrets/schedules/confirmations/diagnostics | **Управление → Настройки** | Keep as app preferences; move feature-specific controls to their owning sections only after behavior mapping. |
| `Account` | `AccountScreen` | Authentication/account/sync-related actions | **Управление → Аккаунт и синхронизация** | Keep distinct from app preferences. |
| `Secrets` | `SecretsScreen` | Credential storage; back routes to Settings | **Инструменты → Секреты** | Keep as protected credential vault; entry points should be contextual and direct. |
| `Schedules` | `SchedulesScreen` | Manage scheduled workflow execution | **План → Расписание** | Keep as task scheduling; verify actual WorkManager limits/status before promising background execution. |
| `Confirmations` | `ConfirmationsScreen` | Approve/reject pending exact actions | **Текущая задача / очередь подтверждений** | High-priority contextual destination; visible whenever unresolved approvals exist, not buried only in overflow. |
| `AiGenerate` | `AiScreen` | Generate/save a workflow draft | **Главная → описать задачу / План** | Make this the primary task-creation path; save must open the resulting draft in Plan/editor. |
| `Browser` | `BrowserScreen` | Browser interaction | **Инструменты → Браузер** | Keep advanced; show connection/session state and real limitations. |
| `Diagnostics` | `DiagnosticsScreen` | Runtime diagnostics and links to settings/AI | **Управление → Диагностика** | Keep advanced; do not label native inference as available without runtime evidence. |
| `McpTools` | `McpToolsScreen` | Discover/use MCP tools; tool selection opens a detail dialog and refresh triggers rediscovery; invocation is through AI agent with confirmation, while end-to-end MCP round-trip tests remain outstanding | **Инструменты → MCP** | Visible capability gap: tool invocation and refresh are no-ops in current wiring. Must show disabled/unavailable or implement before claiming usable. |
| `Connections` | `ConnectionsScreen` | Configure MCP servers/connections and credentials | **Инструменты → Подключения** | Keep but define boundary versus Integrations/MCP/Secrets. |
| `Permissions` | `PermissionsScreen` | Explain/request required Android permissions | **Управление → Разрешения** | Keep as a system capability checklist with current state and direct settings actions. |

## Target mobile navigation (intent-based, not enum order)

Primary dock should contain exactly four destinations initially:
1. **Главная** — task input, current active task, actionable approvals, one concise recent-activity strip.
2. **План** — canonical scenario/workflow editor and saved plans. Templates and AI-generated drafts enter here.
3. **История** — completed/failed/stopped execution records and their detail.
4. **Управление** — grouped secondary destinations with visible counts/status, search or clear categories where needed.

“Управление” groups (all existing routes assigned exactly once):
- **Рабочие процессы:** Templates, Schedules, Confirmations (confirmations should also have contextual entry from Home).
- **Инструменты и подключение:** Integrations, Connections, McpTools, Browser, Secrets.
- **Аккаунт и приложение:** Account, Settings, Permissions, Diagnostics.

Routes mapping policy:
- Routes and Scenarios collapse to one canonical Plan route after all references and tests are migrated.
- AiGenerate is a task-creation action reachable from Home, not a destination in the primary dock.
- A pending approval must remain discoverable from Home and notifications/deep link, even though its full queue lives under Management.
- The selected run detail must have an explicit distinction between workflow definition and execution record.
- No “Memory” tab until a persistent, user-visible memory/context model and its ownership/privacy controls exist.

## Core flow contract for Package 2

`Home(task input) → AI generation → editable Plan draft → preflight → exact-action confirmation if required → execution state → result → History`

The UI must not skip Plan review, auto-run a generated draft, invent progress, or imply a provider/backend is connected without runtime state. Existing preflight/confirmation safeguards must be reused, not bypassed by a new visual flow.

## Package 1 exit criteria and residual unknowns

- [x] All 17 declared routes enumerated and assigned once in the target structure.
- [x] Duplicate Routes/Scenarios behavior documented with a safe migration decision.
- [x] Core journey and destination ownership documented.
- [x] Wiring defects and current implementation boundaries recorded; MCP refresh/detail actions are now active, while Integrations → Secrets remains a UX defect.
- [x] MagicPath demo separated from production truth.
- [ ] End-to-end behavior of every provider and device-specific UI is not established by source inspection; it remains UNVERIFIED and is carried into Packages 4–5, not silently marked complete.
- [ ] Physical-device, TalkBack, large-font, narrow-width visual acceptance remains a later verification gate.

Package 1 is **complete as a source-based inventory and architecture decision**. The current-branch reconciliation supersedes stale notes about the primary navigation and MCP refresh/detail callbacks; runtime and device claims remain unverified. This does not mean all runtime requirements are verified. Package 2 may now begin against this map.


## Current branch delta — 2026-12-30

Source reviewed at `3cd4f2f8e87ad4d0f837c2432208ae2becb87006`. The actual primary dock is four destinations, not the first five enum values. MCP refresh reloads discovery and tool selection opens a schema/detail dialog; the AI agent invokes tools only after explicit approval. Integrations still sends “add” directly to Secrets, so integration ownership/setup remains unresolved. Persistent Mode has durable lifecycle metadata and restart reconciliation, but the actual runner and operator controls are incomplete.


## Package 2 current implementation — 2026-12-30

- Primary dock targets `Главная`, `План`, `История`, and `Управление`. AI generation is reached from Home and excluded from the primary dock and secondary route list.
- `Управление` is a dedicated searchable screen grouping every remaining route into workflows, tools/connections, and account/app settings. Pending confirmation count is read from persisted pending-confirmation records.
- No fake Memory tab is created: the persistent context/memory model and provenance/privacy controls are not established. Persistent Mode controls, plan/run detail unification, and visual adoption across screens remain open.

- Core flow correction: AI draft save now assigns the saved draft to the editor's current-script state and clears the selected run-detail ID before opening Plan. This preserves the distinction between a saved workflow draft and a historical execution.
