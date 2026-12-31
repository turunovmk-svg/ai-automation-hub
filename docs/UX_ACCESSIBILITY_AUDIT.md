# UX, accessibility, and state-truthfulness audit

Date: 2026-12-31
Scope: source-level review of the Android Compose application. This document records static observations only; it is not a substitute for TalkBack, narrow-device, lifecycle, or end-to-end tests.

## Screen inventory and review state

| Area | Source reviewed | Acceptance focus | Status |
|---|---|---|---|
| Home / dashboard | `ui/HomeScreen.kt` | Real execution status, empty feed, terminal-only metrics, startable scenario filtering | PARTIAL — helper logic is covered by unit tests; lifecycle/device behavior remains unverified |
| AI workflow creation | `ui/AiScreen.kt` | Endpoint validation, generation errors, editable output, cancellation, untrusted model output | PARTIAL — endpoint validation is source-level; provider round-trip and hostile-output E2E remain open |
| Workflow editor | `ui/RoutesScreen.kt` | Save/validation state, selecting steps, graph/runner parity, narrow layouts, persistent execution | PARTIAL — step selection and validation have regression work; structured graph/runtime parity remains incomplete |
| Execution journal | `ui/HistoryScreen.kt` | Refresh on resume, filter empty states, retryable read failures, exact approval binding, pause/stop/resume truthfulness | PARTIAL — refresh/polling and run-ID controls are implemented in source; approval/rejection now resolve the source scenario ID; exact-head CI and lifecycle tests still required |
| Browser | `ui/BrowserScreen.kt` | Navigation/origin consent, cancellation, stale DOM, prompt injection, safe error messages | UNVERIFIED end-to-end — source defenses are not proof of plan-act-observe-verify |
| Management/navigation | `ui/ManagementScreen.kt` | Button semantics, pending confirmation visibility, small-width labels | PARTIAL — role semantics and ellipsis exist; TalkBack/device validation remains open |
| Account / integrations / connections | `ui/AccountScreen.kt`, `ui/IntegrationsScreen.kt`, `ui/ConnectionsScreen.kt` | Honest auth/provider status, recoverable failures, no misleading destinations | NOT YET FULLY REVIEWED |
| Permissions / secrets / confirmations | `ui/PermissionsScreen.kt`, `ui/SecretsScreen.kt`, `ui/ConfirmationsScreen.kt` | Permission boundaries, redaction, exact consent, retry/cancel paths | NOT YET FULLY REVIEWED |
| Schedules / templates / settings / MCP / diagnostics / scenario detail | corresponding `ui/*Screen.kt` files | Empty/loading/error states, navigation, bounded content, accessibility | PARTIAL — settings/schedule toggle labels fixed in source; full state/error and device review remains open |

## Findings requiring implementation or proof

- **Pause checkpoint guard (source fix prepared):** the transition policy now requires a verified durable checkpoint before accepting PAUSE_REQUESTED → PAUSED, and runtime cancellation passes the verification result into the durable transition. Tests cover both verified and ambiguous pause outcomes; exact-head CI pending.

- **MCP error redaction (source fix in current batch):** connection setup, connection tests, and tool-list errors previously surfaced transport error text without consistently redacting URL query credentials and bearer tokens. UI paths now pass untrusted transport messages through `McpValidator.redactSensitiveText`; regression tests cover URL credentials/query data, bearer tokens, inline secret assignments, and message length. Exact-head CI pending.

0. **Accessible step selection (source fix in current batch):** the clickable step title in the list editor exposed a Button role but no spoken action label. It now announces `Выбрать шаг: <название шага>`; verify by exact-head CI. TalkBack behavior still requires device validation.

1. **Persistent runner identity (source implementation present; exact-head CI pending):** Routes and History share a process-singleton `PersistentTaskRuntime`/`ScriptRunner`, allowing in-process pause/stop to target the active runner. This does not keep work alive after process death.
2. **Persistent run identity / repeated scenario execution (source implemented; exact-head CI pending):** lifecycle records now use a unique run ID and separately persist the source `scriptId`; legacy records without that field fall back to `taskId`. History controls resolve the saved script through that mapping and mutate only the selected run record. ScriptRunner checkpoints remain keyed by the saved script ID, so only one execution of a script can be active and a new run is rejected while an unresolved checkpoint exists. Resume validates that the selected run belongs to the supplied script before changing state. Coordinator regression coverage verifies two runs of one saved script retain distinct history.
3. **Cancellation boundary (partial):** pause is a request, not immediate success. A task may become PAUSED only at a verified checkpoint; otherwise recovery is required. Coordinator/policy tests cover transition rules, but runner-level cancellation and approval-continuation integration tests remain open. Expired WAITING_APPROVAL tasks now fail closed during restart reconciliation while unexpired approvals remain available.
4. **Process death (state recovery implemented; OS-level continuous execution open):** startup reconciliation fails closed to RECOVERY_REQUIRED (or FAILED after deadline), preserves terminal history and never replays automatically. Accepted runs now execute in a process-level runtime scope, so leaving Routes or cancelling the UI waiter does not cancel the run while the process remains alive. This does not keep the process alive in the background or guarantee survival after Android kills it; a foreground-service/WorkManager execution contract and device validation remain open.
5. **Status freshness and lifecycle (source fix in current batch; exact-head CI pending):** History refreshes persistent task state on resume and polls every second only while a task is RUNNING/PAUSE_REQUESTED and the lifecycle is RESUMED. `repeatOnLifecycle(RESUMED)` cancels polling while the Activity is paused, avoiding background polling from a retained navigation destination. Device behavior and lifecycle transitions remain unverified.
6. **Accessibility and responsive behavior (partial):** Settings switches now expose their visible label as a spoken description; schedule toggles announce the associated scenario name. Compose source changes are not TalkBack evidence. Run semantic checks and validate focus order, contrast, font scaling, overflow, touch targets, and narrow widths on device when separately authorized.
7. **Truthful feature claims (open):** local llama.cpp inference, provider/social E2E, browser plan-act-observe-verify, and authenticated deployed Worker/D1 dispatch remain unverified. Endpoint configuration alone is not bundled local inference; source presence alone is not integration proof.

## Acceptance gate

- Exact-head GitHub Actions passes Android Kotlin compilation/unit tests and backend checks.
- Persistent lifecycle tests cover progress monotonicity, deadlines, storage failures, pause-boundary policy, exact approval IDs, interrupted-process reconciliation, reconciliation idempotence, terminal-state preservation, and separate run IDs for repeated scenarios.
- No APK packaging, device install, deployment, release, or merge as part of this audit.
- Each screen above moves from NOT YET FULLY REVIEWED / PARTIAL only when a named test or reproducible evidence supports the change.


## Latest source batch — 2026-12-31 (Persistent Mode race and journal polling)

- Fixed a lifecycle race where a user pause request could be durably recorded just as the runner completed its last step. PAUSE_REQUESTED -> COMPLETED is now an allowed terminal resolution, with a regression test.
- Extracted the journal polling predicate into shouldPollPersistentTasks and added unit coverage: RUNNING/PAUSE_REQUESTED continue refreshing; idle, paused, approval-waiting, recovery-required and terminal states do not keep a background polling loop alive. Added tests that all persistent states have unique, non-empty localized labels.
- The History poll loop is lifecycle-aware and scoped to RESUMED; static source scan is not TalkBack/device or provider/browser E2E proof.
- Verification: PENDING until GitHub Actions passes Android compilation/unit tests and backend checks on the exact final head. No APK packaging, installation, deployment, release or merge.
