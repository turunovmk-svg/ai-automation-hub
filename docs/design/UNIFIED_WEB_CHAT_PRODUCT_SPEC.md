# Unified Web + Android + Chat Product Specification

Status: **PRODUCT DIRECTION APPROVED BY USER; IMPLEMENTATION NOT YET VERIFIED**  
Repository: `turunovmk-svg/ai-automation-hub`  
Active branch: `fix/p0-main-kotlin-compile-2026-12-22`  
PR #23 remains open/draft/unmerged. The `main` baseline must remain `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Product goal

AI Automation Hub is one automation product with three coordinated surfaces:
1. **Android app** — phone-native execution and control, Android capabilities, Accessibility-based browser/device actions, local notifications and scheduled/background work.
2. **Web app** — full desktop/mobile web workspace for creating, configuring, observing and managing automations.
3. **Conversational control plane** — chat is the primary interface for describing goals and managing the entire automation lifecycle. The chat must be able to change configuration and perform actions, not merely answer questions.

The web and Android surfaces must use the same authenticated account, workflow definitions, integration metadata, run history, approval queue and sync model. Do not create a separate web-only automation engine or duplicate product.

## Core user journey

1. User describes an outcome in chat (for example: "Every weekday, collect these sources, summarize changes, and ask me before sending the report").
2. Agent clarifies only essential unknowns and proposes a structured plan with tools, data access, schedule, side effects, permissions and failure handling.
3. User reviews the plan as editable steps; chat commands can revise steps, settings, triggers, retries, limits, credentials bindings and approval rules.
4. System validates capabilities, scopes, secrets references, URLs/SSRF, idempotency and authorization before activation.
5. User approves consequential actions and enables the workflow.
6. Execution produces live step state, logs, timestamps, safe errors, artifacts/evidence and a final verified outcome.
7. Chat can explain failures, suggest a repair, preview the change, and request approval before resuming/replaying side effects.
8. The same workflow can be inspected and controlled from Android or web without losing state.

## Functional scope

### A. Conversational automation management
- Natural-language workflow creation, modification, debugging and explanation.
- Chat-based configuration for AI provider/model, tool availability, MCP servers, REST connectors, credentials bindings, triggers, schedules, retry/backoff, timeouts, resource budgets and approval policies.
- Explicit preview/diff before changing an active workflow or security-sensitive configuration.
- Commands to test, run now, pause, resume, cancel, duplicate, export and archive workflows.
- Conversation-to-workflow traceability: show which user request produced each change.
- Ask a question only when a missing detail materially affects correctness or safety; otherwise use safe defaults and disclose them.

### B. Web workspace
- Responsive dashboard with current activity, pending approvals, health/capability status and recent runs.
- Workflow catalog, detail view, visual graph/step editor, version/diff history and reusable templates.
- Chat-first builder with a synchronized visual plan; both views edit the same canonical workflow object.
- Run console with live status, step timeline, structured logs, safe error details, output artifacts and verification evidence.
- Integration/MCP/API management, credential bindings, provider/model settings, schedule management, notifications and account/device sessions.
- Cross-device sync status, conflict resolution and export/backup.
- Accessible keyboard navigation, narrow-screen layouts and clear empty/error/loading states.

### C. Android parity and native capabilities
- Keep phone-native actions on Android and never imply a web server can silently perform actions on the phone.
- Show device capabilities and permissions as explicit, testable states.
- Remote requests for device actions become signed/authorized pending commands, with local consent when required.
- Persistent execution must survive process death safely through durable checkpoints, leases, deadlines, cancellation and no unsafe replay of uncertain side effects.
- Local-only secrets remain protected by Android Keystore; cloud secrets are separately encrypted and access-controlled.

### D. Shared platform and backend
- One versioned workflow schema/API contract shared by web and Android.
- Authenticated, owner-scoped API for workflow CRUD/versioning, runs, approvals, schedules, integrations, sync and audit history.
- Durable queue/outbox, idempotency keys, retry policy and execution leases for server-side work.
- Clear distinction between server-executable tools and Android-device-only capabilities.
- WebSocket/SSE or equivalent authenticated event stream for run progress and approval updates.
- Production stays fail-closed when authentication, durable storage, queue or secret-encryption configuration is missing.
- Never expose provider tokens, raw secret values, sensitive headers or private device data in logs or model prompts unless specifically authorized and necessary.

### E. Security and user control
- Least-privilege tool grants, scoped credentials, URL/SSRF defenses and prompt-injection isolation.
- Explicit confirmation for publishing, sending, deleting, purchasing or other consequential actions.
- Preview changes to active workflows and security settings before applying them.
- Pause/stop controls always visible during active runs.
- Audit records for who requested, approved, changed and executed an action.
- No hidden unattended device control; local Android permission and platform constraints remain authoritative.

## Architecture rules

- Treat chat, visual editor and workflow API as three views of the same canonical workflow/version model.
- Do not implement a second execution engine in the website.
- Keep execution adapters capability-based: server tools, MCP tools, REST integrations and Android-local actions must declare where they can run.
- Use typed, versioned request/response schemas and contract tests across clients.
- Store workflow definitions and run evidence separately from credentials; secret values must never be part of workflow JSON or exported backups.
- Sync uses explicit revisions and conflict detection, not silent last-write-wins for concurrent edits.
- Every consequential mutation is auditable and idempotent where possible.

## Delivery phases and acceptance gates

### Phase 1 — Contract and gap audit
- Inventory existing Android screens, AI runtime, workflow model, backend Worker/D1 schema, account/vault/sync APIs and current CI.
- Map every user-visible capability to Android, web, shared backend and tests.
- Identify gaps and security boundaries before adding UI that only looks functional.
- Acceptance: a traceable capability matrix with statuses `VERIFIED`, `PARTIAL`, `MISSING`, or `UNVERIFIED`.

### Phase 2 — Shared API and identity foundation
- Complete owner-scoped authentication, workflow CRUD/versioning, runs, approvals and event delivery.
- Add typed API contract tests, cross-owner isolation tests, idempotency and migration tests.
- Acceptance: both clients can create/read/update the same workflow and view the same run from the same account; unauthenticated production requests fail closed.

### Phase 3 — Web shell and chat-first builder
- Add a real web application to this repository (currently the source tree contains Android/Kotlin and backend TypeScript; no production web frontend was found in the inspected tree).
- Implement responsive app shell, chat builder, plan preview, visual step editor and workflow persistence through the shared API.
- Acceptance: creating/editing a workflow in chat is reflected in the graph editor and remains after reload; no mock-only controls.

### Phase 4 — Run console, approvals and integrations
- Implement run timeline, logs/evidence, approvals, schedules, MCP/API configuration and safe chat-driven operations.
- Acceptance: a user can configure, test, approve, run, pause and inspect a supported workflow end-to-end with durable state and regression tests.

### Phase 5 — Cross-device parity and persistent mode
- Connect Android and web to the same account/workflow/run data; add safe device-command handoff and recovery.
- Acceptance: changes made on either client synchronize; Android-only actions correctly require an available device and permissions; recovery tests prove no unsafe duplicate side effects.

### Phase 6 — Hardening and release readiness
- Accessibility, responsive behavior, rate limits, observability, threat-model review, backups, recovery drills and end-to-end tests.
- Acceptance: exact-head CI green, security checks pass, no fake success states, documented operational requirements. Deployment/release requires separate user authorization.

## Evidence and reporting policy

- Do not mark a feature complete because a screen, class or endpoint exists.
- Report source implementation, automated tests, CI, staging verification and device verification separately.
- Never invent completion percentages, test results, hosted URLs or deployment status.
- Keep PR #23 open/draft/unmerged and keep `main` at its protected baseline unless the user explicitly changes that instruction.
