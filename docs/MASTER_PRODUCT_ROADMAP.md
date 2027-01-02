# AI Automation Hub — Master Product Roadmap
Last updated: 2026-12-31
Canonical source of truth for feature intent, implementation packages, and acceptance gates.

## Product north star
AI Automation Hub is one free Android application where a user describes an outcome in plain language and the agent plans, executes, verifies, and safely recovers multi-step work across permitted Android capabilities, browser actions, APIs, MCP tools, files, and connected services. The defining promise is not "AI generated a workflow" but "the requested outcome was verified, with evidence and an honest explanation of anything incomplete."

Absolute uniqueness is not promised. Product differentiation should come from reliable autonomous execution, explicit safety, transparent evidence, and recovery—not a raw count of integrations.

## Non-negotiable repository and delivery constraints
- Repository: `turunovmk-svg/ai-automation-hub`.
- Work on `fix/p0-main-kotlin-compile-2026-12-22`, PR #23: https://github.com/turunovmk-svg/ai-automation-hub/pull/23.
- PR #23 remains open, Draft, and unmerged. Base/main SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- One Android app and one `:app` module; do not create a separate diagnostic app.
- No merge, release, deployment, production configuration change, APK packaging/upload, installation, or physical-device testing without explicit user approval. Normal CI must remain build/test-only unless the user explicitly authorizes packaging.
- Keep staging dispatch-only; do not trigger deployment.
- No force push. GitHub Actions is the preferred CI.
- Never call a feature complete based only on UI, compilation, or a mocked path. Use statuses VERIFIED / PARTIAL / MISSING / UNVERIFIED and attach exact evidence.
- Before each package, read this roadmap, `BACKLOG.md`, `docs/REQUIREMENTS_LEDGER.md`, `docs/design/REDESIGN_EXECUTION_PLAN.md`, and relevant design/feature specs. Carry deferred ideas forward; do not silently drop them.
- Deliver large coherent batches with regression tests and one exact-HEAD CI gate. Avoid micro-status loops and unsupported completion percentages.

## Implementation packages (ordered by dependency and risk)

### Package 1 — Reliable execution core and Persistent Agent
**Goal:** make long-running tasks truthful, bounded, recoverable, and resistant to duplicate side effects.

Includes:
- Durable run IDs and source-scenario mapping; multiple runs of one saved scenario without overwriting history/checkpoints.
- Iteration-aware checkpoints for nested conditions, Loop and Foreach; preserve variables, loop cursor/iteration, completed steps, secret-taint metadata, and in-flight/ambiguous steps.
- Pause/resume/stop race handling, deadline/step/resource limits, cancellation, approval continuation, exceptions, and storage failures.
- Explicit process-restart recovery. Never auto-replay an ambiguous external side effect. Document Android process death versus force-stop/OEM restrictions; do not promise impossible always-on execution.
- Foreground service/WorkManager contract where appropriate, truthful notification state, and recovery controls.
- Persistent task state machine, task detail, progress history, actionable diagnostics, and execution notifications.
- Runtime integration tests for process interruption, pause/stop races, exact approval binding, ambiguous outcomes, and duplicate suppression.

Acceptance:
- Same scenario can have distinct durable run records without checkpoint/approval collisions.
- Resume is allowed only from a validated checkpoint matching the workflow fingerprint and exact control-flow position.
- Tests prove completed external effects are not replayed and ambiguous effects stop for explicit recovery.
- All lifecycle transitions and UI actions correspond to durable runner state.
- Exact-head Android tests and backend checks pass; hardware-specific behavior remains separately labeled.

### Package 2 — Dynamic planner and Heracles multi-agent orchestration
**Goal:** turn a plain-language goal into a maintained plan executed by cooperating, auditable roles.

Includes:
- Researcher, planner, executor, critic, and verifier roles with explicit responsibilities.
- Shared task context, handoffs, per-role state, continuation/history, and per-role model settings.
- Dynamic dependency graph, plan updates based on observed results, bounded retries, permitted fallback tools, deadlines and budgets.
- Verify generated workflow schema and preflight before side effects; explain and preview any proposed fix.
- Preserve existing Heracles behavior, MCP capabilities, licensing boundaries, and current app architecture.

Acceptance:
- Each role's input/output and allowed tools are explicit and testable.
- Agent handoffs survive task continuation without losing provenance or approval state.
- Invalid/hostile model output cannot bypass validation or cause unapproved side effects.
- A verifier distinguishes proven results from assumptions and reports incomplete goals honestly.

### Package 3 — Unified tool execution, browser agent, and integrations
**Goal:** expose one safe, consistent tool contract across the supported capabilities.

Includes:
- Shared tool registry/schema, capability declarations, per-tool permissions, timeout/cancellation, bounded outputs, structured errors, and idempotency metadata.
- Browser plan-act-observe-verify loop, origin-bound confirmation, URL/redirect/SSRF policy, prompt-injection isolation, navigation drift detection, and secret-safe logs.
- Android/system tools only where platform permissions allow; files/documents, notifications/calendar, APIs, MCP servers, and supported connected services.
- Provider, Telegram/X/TikTok, REST and MCP integration contract checks; no fake connected state.
- Durable backend dispatch/status, owner-scoped authorization, idempotency/outbox/retries and conflict recovery. Production activation remains blocked until Worker/D1/auth configuration parity is independently verified.

Acceptance:
- Every visible integration has a real, tested happy path and failure path or is clearly labeled unavailable.
- Tool calls are attributable to a task/run and respect its permission and cancellation scope.
- Browser confirmation is bound to the exact origin/action/target snapshot.
- No deployment is part of this package.

### Package 4 — Verified outcomes, recovery UX, and auditability
**Goal:** make success evidence-based and failures diagnosable.

Includes:
- Postconditions/evidence per important step; distinguish planned, attempted, completed, verified, and ambiguous.
- Explain-and-fix validation with a narrowly scoped diff/preview and user confirmation before applying.
- Safe retry/replay choices with explicit non-idempotent side-effect warnings.
- Timeline of decisions, tool inputs/outputs with redaction, checkpoints, costs/time when genuinely measured, and reproducible run context.
- Failure notifications that open the exact run/step and offer safe retry/cancel choices.

Acceptance:
- No fake progress, timestamps, telemetry, or success claims.
- Every terminal result includes what was verified and what was not.
- Logs, notifications and exports never reveal secrets, cookies, tokens, or sensitive response bodies.

### Package 5 — Security, permissions, secrets, and trust controls
**Goal:** keep autonomy bounded and understandable.

Includes:
- Per-tool and per-action permissions; exact-action approvals for send/publish/delete/pay and other sensitive operations.
- Preview of consequences, destination/target, affected data, reversibility, and reason before approval.
- Emergency stop, resource/time/cost limits, retry limits, policy enforcement, audit trail and revocation.
- Android Keystore-backed secret handling, secret-use inventory, missing/unused references, rotation guidance without revealing values.
- Import/export must exclude provider keys, cookies, tokens and secret values; validate hostile workflows and imported permissions.
- Sensitive text tainting and restrictions for passwords, hidden fields, files, and Accessibility-based actions.

Acceptance:
- Permission checks occur at the execution boundary, not only in UI.
- Stale/mismatched approvals are rejected; destructive actions cannot inherit a generic prior consent.
- Security and import/export regression tests pass; no secrets in logs/crash text/notifications.

### Package 6 — Real local/cloud hybrid AI
**Goal:** support honest model selection by privacy, capability, latency, connectivity, and cost.

Includes:
- Real on-device LLM inference on supported builds/hardware (including llama.cpp only if the current dependency/runtime can actually execute).
- Cloud providers as optional capabilities; model routing based on task type, quality needs, privacy setting, latency and configured budget.
- Offline queue for supported work, graceful degradation and explicit resumption when connectivity returns.
- Per-role model configuration for Heracles, bounded context, token/cost reporting only when measured.
- Clear unavailable/unsupported states; a configured endpoint is not proof of local inference.

Acceptance:
- Local inference has a reproducible real-device test and resource/performance profile.
- Provider failure, offline operation, cancellation and secret handling are tested.
- No paid provider/API or subscription is introduced without user approval; deterministic workflows remain usable without AI.

### Package 7 — Workflow lifecycle, schedules, portability, and reusable library
**Goal:** make successful automations reusable and maintainable.

Includes:
- Event/schedule triggers with bounded retries, deduplication, pause/disable controls, and loop prevention.
- Scenario import/export with schema versioning, size/depth limits, duplicate-ID handling, validation and restore preview.
- Reusable subtasks/subflows with explicit inputs/outputs and bounded nesting, introduced only after core runtime is reliable.
- Versioned workflow library/templates, safe test/dry-run mode, workflow diff and controlled promotion of improvements.
- Suggestions to optimize a workflow only after evidence; never silently replace the user's working version.

Acceptance:
- Imports cannot bypass preflight, permissions, validation or secret policy.
- Dry-run is visibly simulated and cannot make external/device changes.
- Repeated triggers cannot create unbounded or duplicate execution.

### Package 8 — Unified mobile UX, accessibility, and operator experience
**Goal:** make every core capability coherent on a real phone.

Includes:
- One connected flow: goal → plan → preflight → approvals → execution → verified result → journal/recovery.
- Preserve the approved “Оперативный лист” system: graphite #0A0B0C, lime #C6F24E, warm text #F3F0E8, Archivo + IBM Plex Mono, no gradients and no generic rounded-card grid.
- Honest loading/empty/offline/error/permission-denied/timeout/partial-result states; remove dead/misleading controls.
- Voice/text/widgets/quick actions where feasible; simple task overview plus advanced graph/logs without a novice/pro toggle.
- TalkBack semantics, scalable fonts, contrast, focus, touch targets, keyboard/IME, safe areas, reduced motion, narrow screens, and navigation/back-stack behavior.
- Memory/context screen showing what the agent uses, source/provenance and controls to inspect/correct saved context.

Acceptance:
- Every visible primary action has a real outcome or an explicit disabled/unavailable reason.
- Compose semantics and narrow-width/font-scale tests pass; TalkBack and device-specific behavior remain unverified until actual authorized device testing.
- No mock/prototype is described as implemented Android behavior.

### Package 9 — End-to-end validation and release readiness
**Goal:** produce a trustworthy evidence bundle, not just a green build.

Includes:
- Exact-head CI: Android compile/unit/UI tests that do not package APK unless separately authorized, backend checks/tests and security regressions.
- Test matrix for provider/API failures, process interruption, duplicate actions, permission denial, offline state, malformed imports, stale approvals and recovery.
- Device checklist for 320–360 dp and typical widths, large fonts, TalkBack, service notification, background limits, restart, force-stop, network loss and app update.
- Reconcile requirements ledger, known limitations, data/security behavior, rollback/recovery instructions and release notes.

Acceptance:
- No unresolved critical defect hidden by a green CI result.
- Each capability has a verification status and evidence; native model, physical device, and deployed service tests are called out separately.
- No merge, release, deployment, APK packaging/upload, installation or device test without explicit approval.

## Cross-package deferred feature register (must not be lost)
- Pre-run preview/dry-run; missing input/secret/permission checks.
- Explain-and-fix with exact step, reason and diff/preview.
- Safe recovery/replay with non-idempotent warnings.
- Secure workflow import/export and restore preview.
- Actionable execution notifications.
- Secret-use inventory and rotation helper.
- Reusable subflows only after runtime reliability.
- Persistent context/memory engine with provenance/confidence and user correction.
- Autonomous browser plan-act-observe-verify and prompt-injection containment.
- Graph/runtime parity including conditions, loops/foreach, nested steps, cancellation and checkpoint/resume.
- Durable backend dispatch/status, outbox, owner-scoped idempotency and conflict recovery.
- Account sync/restore and supported provider/social integrations.
- Real local llama.cpp inference and hybrid model routing.
- Schedules/event triggers, template/catalog ecosystem, workflow versioning and controlled optimization.
- Accessibility and real-device validation.

## Current starting point — evidence snapshot
- Branch head at roadmap creation: `cb39960fe6f55821ebaafcbb8473820a4392301c`.
- PR #23 open/Draft/unmerged; base/main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Latest known exact-head CI run #52937707881 passed Android compile/unit tests (no APK packaging) and backend checks on `cb39960fe6f55821ebaafcbb8473820a4392301c`.
- Package 1 is PARTIAL: durable run/source mapping and several lifecycle guards/tests exist, but iteration-aware Loop/Foreach checkpoint recovery remains explicitly fail-closed and must be implemented safely.
- Package 2 is PARTIAL: some researcher/planner/critic and generation paths exist; orchestration, state handoff, role-specific model settings and verification still need evidence.
- Package 3 is PARTIAL: integrations/tool paths exist, but browser E2E, backend durable dispatch, provider contracts and local inference are not all verified.
- Package 4 is PARTIAL: preflight, safe logging and some checkpoint/error behavior exist; full evidence-based postconditions and repair flow remain open.
- Package 5 is PARTIAL: encrypted secret storage and confirmation protections exist; permission matrix, inventory/rotation and complete import/export audit remain open.
- Package 6 is MISSING/UNVERIFIED for true on-device LLM inference; configured providers do not prove local inference.
- Package 7 is PARTIAL: schedules/templates/import-export foundations exist; full safe lifecycle/versioning/subflow guarantees remain open.
- Package 8 is PARTIAL: navigation/design/audit work exists; full screen coverage and device accessibility checks remain open.
- Package 9 is PARTIAL: exact-head source CI passed at the snapshot; physical device, native inference, and deployed service validation remain outstanding.

## First implementation batch
Start with Package 1, specifically iteration-aware checkpoints for Loop/Foreach and nested control flow. Preserve the current fail-closed behavior until the new checkpoint format and tests can prove safe continuation. The first code batch must include the checkpoint schema, serialization/validation, resume cursor semantics, and regression tests for interruption at multiple iteration positions. Do not loosen the guard without these tests.


## Package 1 implementation checkpoint — first safety batch

- Added semantic checkpoint-progress validation before resume: sequential top-level progress must be a prefix; completed nested steps require completed control parents; mutually exclusive branches cannot both be represented as completed; loop/foreach body steps cannot masquerade as durable per-step completions.
- Added regression coverage proving malformed progress is rejected before external side effects.
- This is a safety hardening step, not iteration-aware loop resume. Loop/Foreach continuation remains fail-closed until the checkpoint schema carries an exact control-flow cursor and tests prove iteration-safe resume.
- Exact-head CI is required before marking this batch VERIFIED.


## Execution checkpoint — 2027-01-01 (Blocks 1–4)

Current branch changes are in PR #23 only. The PR must remain open/Draft/unmerged and the `main` base SHA must remain `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

### Block 1 — product/source audit: IN PROGRESS
- Reconciled audit notes with the actual tree and current `AppNavigator.kt` wiring; prior stale notes that treated Integrations callback wiring as missing have been corrected. `onOpenSecrets`, `onOpenBrowser`, and `onOpenMcpTools` are wired to real routes; whether the generic Secrets destination is the correct setup UX is a product/flow question, not a no-op finding.
- Source evidence exists for the script execution engine, tool contract, prompt-facing AI registry, MCP catalog/orchestrator, and persistent task runtime. Remaining exit gate: full `REQUIREMENTS_LEDGER.md` requirement-by-requirement mapping and complete route → action/dialog → handler → test inventory. Do not close this block based on package/screen names alone.

### Block 2 — shared execution architecture: IMPLEMENTATION IN PROGRESS
- `docs/design/SHARED_EXECUTION_ARCHITECTURE_BLOCK2.md` now reconciles the existing `script/ToolExecutionContract.kt`, `ai/AiToolRegistry.kt`, `mcp/bridge/McpToolCatalog.kt`, `McpAiOrchestrator`, and `PersistentTaskRuntime` rather than implying no contract exists.
- The current contract classifies workflow steps for preflight; it is not a universal MCP/REST/browser/shell executor. MCP tool discovery and MCP execution still follow a distinct path.
- Prompt-facing `AiToolRegistry` was hardened against concurrent access and now returns detached membership/list snapshots. Commits: `6eeeca16bee7578ff6d2046358cf568ee4194f5e` (source), `a91cd9493c892324bedbed078205b33479c3280f` (regression tests). Architecture reconciliation: `302c47dbe5be2984cde1dc2546932b783351d795`. Exact-head CI is not yet confirmed.
- Remaining implementation gate: stable invocation descriptor that composes existing models, adapter-specific authorization, approval snapshot, cancellation/timeout, bounded result, and audit event; then end-to-end contract tests across coordinator → adapter → persistence.

### Block 3 — dynamic planner and multi-agent orchestration: STARTED / AUDIT FIRST
- Existing `AiAgent`, `SubAgentOrchestrator`, `AiRuntimeModels`, and `AiProviderRegistry` are present. They provide a starting point; presence is not proof of a dynamic dependency graph or durable role handoffs.
- Next: trace actual call sites and provider selection, then test role output provenance, cancellation/deadlines, plan revalidation after each observed result, bounded replanning, and verifier distinction between completed and verified outcomes. Do not add a second orchestrator until current one is mapped.

### Block 4 — main chat as application control plane: STARTED / ROUTE AUDIT
- Existing navigation and dedicated screens expose settings, integrations, MCP tools, secrets, browser, scenarios, schedules, history, diagnostics and permissions. The next task is to map each chat/tool intent to a real app capability and owner, with confirmation and evidence—not to add a second settings architecture.
- Chat must be able to inspect and configure only supported providers/connections/workflows/schedules/terminal projects/permissions through existing APIs. If a capability is not implemented or permissioned, the UI must state that instead of simulating success.
- Acceptance: route-to-action ownership table, tests for allowed/denied/unsupported intents, confirmation for destructive settings/actions, and result evidence tied to the task/run ID.

### Current verification
- CI run `53149492616` (#1997) was queued on the earlier source/test commit `a91cd9493c892324bedbed078205b33479c3280f`; it is not exact-head verification for the later documentation commit `302c47dbe5be2984cde1dc2546932b783351d795`.
- No completion percentage is assigned until the block exit criteria are scored against a current-head evidence matrix.
- No APK packaging/upload, installation, physical-device testing, deployment, release or merge was performed.

### План следующих действий
1. Get exact-head CI for the registry concurrency/snapshot change; fix any failures before extending the API.
2. Complete the Block 1 requirement and route/action matrix against the current branch HEAD.
3. Implement the shared invocation seam in Block 2 using existing contracts; add contract and adapter integration tests.
4. Trace `AiAgent`/multi-agent/provider call paths and add dynamic plan/handoff/verifier tests for Block 3.
5. Map the main chat to real app capabilities and implement the highest-impact missing handoff/settings action for Block 4.
6. Keep PR #23 open/Draft/unmerged and `main` unchanged; no deploy, APK, or device actions without separate approval.
