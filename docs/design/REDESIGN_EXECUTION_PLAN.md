# AI Automation Hub — Product UX and Functionality Rebuild Plan
Date: 2026-12-30
Branch: `fix/p0-main-kotlin-compile-2026-12-22`
PR: #23 (must remain open, Draft, unmerged)
Base `main` SHA: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`
Planning baseline HEAD: `04fcd3d5fa6daa0841addefda78c0520b2da45f7`

## Why this plan exists
Green CI and a buildable APK do not establish product readiness. The app still needs a coherent mobile UX, complete feature-to-requirement traceability, and verification that visible controls are connected to real state and actions. Work must be delivered in large, coherent batches, not cosmetic micro-patches or status-only updates.

## Non-negotiable constraints
- Preserve PR #23 as open/Draft/unmerged and keep `main` at the exact base SHA above.
- Work only on the existing PR branch unless branch reconciliation proves that a separate branch is necessary to protect work.
- Keep a single Android application and the existing `:app` module.
- Preserve existing functionality and security protections; no fake/demo status in production.
- Do not deploy, release, merge, or change production service configuration.
- APK packaging/device validation is a separate gate; prior APK build approval does not imply that the app was installed or tested on a physical phone.
- Report only evidence-backed progress. A CI pass is source/build evidence, not a usability or real-device pass.

## Large implementation packages

### Package 1 — Product inventory, requirements reconciliation, and UX architecture
**Goal:** Establish one trustworthy picture of what exists, what works, what is partial, and what is missing before making broad UI changes.

Scope:
- Inventory every route/screen, dialogs/sheets, navigation destination, state model, and user-visible action in the Compose app.
- Map each promised capability to source, state owner, user entry point, error/recovery behavior, tests, and current verification status.
- Separate real implementation from placeholder/demo behavior and compile-only integration.
- Define one navigation hierarchy around user intent; keep advanced capabilities discoverable without flooding the bottom navigation.
- Record design defects by impact: confusing flows, duplicate concepts, inaccessible actions, misleading states, inconsistent layout.

Acceptance gate:
- No known screen or requirement silently omitted from the inventory.
- Each requirement is marked VERIFIED / PARTIAL / MISSING / UNVERIFIED with evidence and a concrete next action.
- Navigation and core task lifecycle are specified before moving UI elements.
- Exact branch/head and CI state recorded.

### Package 2 — Unified visual system and core operator flow
**Goal:** Make the app feel like one deliberate product, not disconnected screens.

Scope:
- Consolidate semantic colors, type scale, spacing, linework, geometry, status treatments, buttons, fields, banners, list rows, dialogs, empty/error/loading states, and motion in the existing Compose design system.
- Preserve the accepted visual language: graphite `#0A0B0C`, lime `#C6F24E`, warm text `#F3F0E8`, Archivo + IBM Plex Mono, no gradients and no generic rounded-card grid.
- Redesign the Home / “Оперативный лист”, AI task input, scenario plan/detail, execution progress, recent activity, and journal as one connected flow.
- Make the primary state and next action visible without searching through nested cards.
- Remove visual noise and duplicated summaries; ensure that controls use real app state.

Acceptance gate:
- Core flow is visually consistent and understandable from task description through plan, preflight, execution, result, and journal.
- No fabricated telemetry, progress, timestamps, or status.
- Reusable components replace ad hoc styling instead of adding a parallel design framework.
- Source-level tests and exact-head CI pass.

### Package 3 — Persistent Mode, approvals, pause/resume, and recovery UX
**Goal:** Deliver the requested long-running agent experience as a real lifecycle, not a decorative button.

Scope:
- Model and expose Draft, Preflight, Running, Waiting for approval, Paused, Recovering, Completed, Failed/Blocked, and Stopped states.
- Provide task detail with last confirmed checkpoint, next step, elapsed/remaining limits where real data exists, and explicit pause/resume/stop/retry actions.
- Bind each approval to the exact pending action, target, reason, and snapshot; show impact and the consequences of rejection.
- Define and implement process-death/background recovery without unsafe automatic replay of external side effects.
- Explain uncertainty and offer safe recovery choices instead of silently resetting or pretending a run resumed.

Acceptance gate:
- Every lifecycle state has explicit allowed actions and truthful copy.
- UI state matches runner/checkpoint/approval persistence.
- Regression tests cover pause/resume/stop, process interruption, stale approval, reset races, and no unsafe replay.
- Any unproven behavior remains explicitly blocked/unverified.

### Package 4 — Missing capability closure: AI, browser, integrations, local model, and cloud
**Goal:** Close the gap between feature names in the UI and end-to-end working capabilities.

Scope:
- Verify natural-language task generation from input to editable executable scenario, including validation and safe failure handling.
- Verify browser plan-act-observe-verify behavior, page/action-bound confirmation, prompt-injection isolation, URL/SSRF policy, redirects, and secret handling.
- Verify provider configuration, Telegram/X/TikTok and REST/MCP connectors according to supported contracts; show honest connection/permission/error states.
- Verify local llama.cpp inference on supported hardware/build variants; distinguish unavailable optional native runtime from working inference.
- Verify account, authentication, owner-scoped sync, durable dispatch/status, idempotency, retry, and conflict recovery end to end. Production activation stays blocked until deployed Worker/D1/configuration parity is proven.

Acceptance gate:
- Each capability has a reproducible happy-path and failure-path test, and clear requirements evidence.
- No screen implies a provider/model/backend is live when it is not.
- Production credentials/configuration are never fabricated or exposed.
- Backend deployment is not performed as part of this package.

### Package 5 — Full-screen polish, accessibility, and release-readiness verification
**Goal:** Remove remaining rough edges across the entire app and verify the result on narrow phones.

Scope:
- Review all secondary screens: templates, graph editor, browser, connections, integrations, MCP, secrets, permissions, schedules, settings, account, diagnostics, confirmations, and onboarding.
- Check 320/360/390 dp widths, large font/display scaling, keyboard/IME, safe areas, back stack, focus, TalkBack semantics, touch targets, reduced motion, empty/offline/timeout/permission-denied/partial-failure states.
- Add UI regression tests and screenshots/preview checks where supported.
- Run source CI on the exact final candidate SHA. Run physical-device validation only under the previously granted device-test scope and only if a supported device channel actually exists; never claim a device test from CI alone.
- Reconcile requirements ledger and progress report with evidence.

Acceptance gate:
- No critical route is unreachable, clipped, or represented only by a mock.
- Every visible primary action has a verified outcome or a clearly explained disabled/unavailable state.
- Exact-head Android and backend checks pass.
- Unverified device/native/deployed-service gates are listed separately from verified source work.

## Execution order and reporting
1. Package 1 first, with a screen/state/requirement inventory and navigation decision.
2. Package 2 next, implementing the core flow as one coherent Compose batch.
3. Package 3, integrating lifecycle and recovery states with real runner/checkpoint/approval state.
4. Package 4 in capability-sized sub-batches, prioritizing actual missing user-visible functions over additional cosmetic work.
5. Package 5 as a full regression and accessibility pass.

After each package, record: changed files and behavior, exact commit SHA, exact GitHub Actions run and result, remaining known gaps, and evidence-based completion for that package. Do not invent a single overall completion percentage before the inventory is complete.

## Current baseline truth
- Current PR head at plan creation: `04fcd3d5fa6daa0841addefda78c0520b2da45f7`.
- PR #23 is open, Draft, and unmerged; base `main` SHA is `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- GitHub Actions run #1715 passed Android compile/JVM tests, debug APK packaging/upload, and backend checks/tests/HTTP smoke tests on the baseline head. This does not prove UI quality, physical-device usability, native llama.cpp inference, or deployed backend readiness.
- Existing mobile-first MagicPath concept is a reference only; its demo interactions are not connected to production Android state. MagicPath edits are currently blocked by the workspace's exhausted external-agent API quota, so do not claim a new prototype revision was produced.


## Package 2 implementation checkpoint — 2026-12-30

- First source batch implements the intent-based four-destination dock (`Home`, `Plan`, `History`, `Management`) and searchable/grouped secondary navigation. AI task creation remains an action from Home.
- Regression tests cover primary destinations, one-time assignment of canonical routes, omission of duplicate `Scenarios` and action-only `AiGenerate`, and completeness/uniqueness of management groups.
- Remaining Package 2 work: unify reusable design-system components across Home, AI input, Plan/editor, preflight, execution/result and History; clarify draft vs run detail; remove competing Home summaries; map primary controls to real state; add honest empty/error/loading treatments; verify exact-head CI.
- The feature backlog is preserved at `BACKLOG.md`, and the canonical capability ledger at `docs/REQUIREMENTS_LEDGER.md`. Deferred proposals remain backlog items until implementation and evidence meet their acceptance bars.

## Package 2 core-flow correction — 2026-12-30

- AI-generated draft save previously navigated to Routes without passing the saved script into `currentEditingScript`. This could send the user to a stale/empty editor and broke the required Home → AI generation → editable Plan draft flow.
- Fixed the callback to store the actual returned `ScriptDefinition`, clear any selected run detail, then open Plan. Renamed the visible workflow screen title to “План”. Exact-head CI must validate the change.


## Package 3 safety-test checkpoint and Package 4 start — 2026-12-31

- Package 3 regression tests added for terminal STOPPED behavior and exact pending-approval preservation across restart reconciliation. Exact-head GitHub Actions run [#52833421166](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52833421166) passed Android and backend jobs on `0f5f8d84f3cce65d333d6be6f4f115a63449df8a`.
- **Package 3 remains PARTIAL, not complete.** The coordinator is still not connected to a bounded persistent runner, durable execution checkpoints, cancellation, approval round-trip, or task-control UI. The existing lifecycle record is metadata, not proof that a task can continue autonomously after process death.
- Package 4 first confirmed UI mismatch: both “manage secrets” and “add credentials” actions on Integrations navigated to the same Secrets screen. Changed both labels to truthfully say “open secrets vault” and renamed the callback to `onOpenSecrets`; no provider integration was claimed as completed by this correction.
- Package 4 must continue with evidence-led capability sub-batches: AI text-to-editable workflow + validation, browser plan/act/observe/verify and injection/SSRF checks, provider/MCP contracts, local llama.cpp truthfulness, and authenticated owner-scoped cloud dispatch/sync. Deployed backend activation remains blocked pending independent Worker/D1/config verification.
- Verification for this new code batch is pending exact-head CI. No APK packaging, physical-device test, deployment, release or merge.


## Package 4 regression found and next acceptance gate — 2026-12-31

- Exact-head CI run [#52918141787](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52918141787) passed both Android compile/unit-test and backend jobs for the callback correction at `6a31c3229d0e2cd91aab3eb1f43554219fc03396`.
- Code review found a concrete AI workflow parsing defect: `WorkflowValidator.extractJsonObject` counted braces inside quoted JSON strings as structural delimiters. Fixed extraction to track JSON string state and escaped characters, with regression tests for brace characters, escaped quotes, and missing/unclosed objects.
- New parser fix/test commits are `29954377c55ec99e25c2ec55f6bef82a7eb3e93c`, `b0fedbc9057d82cd87ce574169488816d7b01cd2`, `49e6cd77cffddc499b103d763a91723a7210a3bb`, `5422d22c318633f62a14a784bd94b8b694d069e6`, and `cb582bcf97c0a18e65279fb00dce16de8d4e3877`. They require a new exact-head CI run; no pass is claimed yet.
- Package 4 is still open: this fixes JSON extraction only, not end-to-end AI generation, browser automation, local inference, or cloud dispatch. After exact-head CI, continue with iteration-aware persistent checkpoint/replay safety and browser/provider integration gaps. Package 5 must not be marked complete without its own source and test evidence.
- No APK packaging, physical-device validation, deployment, release or merge. PR #23 remains open/Draft and `main` stays at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
