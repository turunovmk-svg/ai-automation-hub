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

- **Settings navigation semantics:** each clickable setting row now exposes a Button role, an explicit spoken click label, and merged descendants so TalkBack can announce the action and current value together. Compose semantics tests and device validation remain the proof gate.
- **Pause checkpoint guard (implemented and covered by policy/runtime tests):** the transition policy now requires a verified durable checkpoint before accepting PAUSE_REQUESTED → PAUSED, and runtime cancellation passes the verification result into the durable transition. Tests cover both verified and ambiguous pause outcomes; exact-head CI pending.

- **MCP error redaction (source fix in current batch):** connection setup, connection tests, and tool-list errors previously surfaced transport error text without consistently redacting URL query credentials and bearer tokens. UI paths now pass untrusted transport messages through `McpValidator.redactSensitiveText`; regression tests cover URL credentials/query data, bearer tokens, inline secret assignments, and message length. Exact-head CI pending.

0. **Accessible step selection (source fix in current batch):** the clickable step title in the list editor exposed a Button role but no spoken action label. It now announces `Выбрать шаг: <название шага>`; verify by exact-head CI. TalkBack behavior still requires device validation.

1. **Persistent runner identity (source implementation present; exact-head CI pending):** Routes and History share a process-singleton `PersistentTaskRuntime`/`ScriptRunner`, allowing in-process pause/stop to target the active runner. This does not keep work alive after process death.
2. **Persistent run identity / repeated scenario execution (source implemented; exact-head CI pending):** lifecycle records now use a unique run ID and separately persist the source `scriptId`; legacy records without that field fall back to `taskId`. History controls resolve the saved script through that mapping and mutate only the selected run record. ScriptRunner checkpoints remain keyed by the saved script ID, so only one execution of a script can be active and a new run is rejected while an unresolved checkpoint exists. Resume validates that the selected run belongs to the supplied script before changing state. Coordinator regression coverage verifies two runs of one saved script retain distinct history.
3. **Cancellation boundary (partial):** pause is a request, not immediate success. A task may become PAUSED only at a verified checkpoint; otherwise recovery is required. Coordinator/policy tests cover transition rules, but runner-level cancellation and approval-continuation integration tests remain open. Expired WAITING_APPROVAL tasks now fail closed during restart reconciliation while unexpired approvals remain available.
4. **Background execution (foreground-service source implementation added):** starting Persistent Mode launches a non-exported `dataSync` foreground service with an ongoing notification. It polls encrypted lifecycle state and remains active only for RUNNING/PAUSE_REQUESTED work (plus a bounded start grace period). Android may still kill the process; startup reconciliation moves interrupted work to RECOVERY_REQUIRED/FAILED and never replays automatically. Force-stop, OEM battery restrictions and device behavior are not guaranteed by source code and still need device validation.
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


## Foreground execution implementation — 2026-12-31

- Added `PersistentExecutionService` as a non-exported Android foreground service using the `dataSync` type, with required Android 14 manifest permissions and a low-importance ongoing notification.
- Routes starts the foreground service only after the user explicitly presses the Persistent Mode launch control; failure to start the service prevents the scenario from being launched.
- The service polls durable lifecycle state, stays foreground while a live task is RUNNING/PAUSE_REQUESTED, and stops after a bounded startup grace period when no active work exists. Storage-read failures do not cause it to assume the task list is empty.
- Added policy coverage for which lifecycle states keep the service alive and for expired deadlines.
- Limits: foreground service raises process priority but cannot promise survival after force-stop, OS process termination, OEM battery restrictions, or external app UI requirements. Restart recovery remains fail-closed. These require real-device validation; no device/APK test was run.


## Pre-device-test hardening — 2026-12-31

- Fixed foreground-service startup reconciliation: explicit `ACTION_START` (new run, resume, or approval continuation) no longer triggers process-death reconciliation. Only an Android sticky restart with a null Intent invokes reconciliation. This avoids incorrectly moving a currently live run into `RECOVERY_REQUIRED` when the service is started again.
- History now starts the foreground service before resume and approval continuation. If service startup fails, the operation is not resumed/approved and the UI reports that failure.
- Added policy regression coverage for the service-start reconciliation decision. Exact-head CI must pass before the source change is considered verified.
- Remaining pre-device-test acceptance: inspect full current diff; verify exact-head Android compile/unit tests and backend checks; check generated debug APK artifact policy (build-only, no install); then prepare a phone checklist. TalkBack, font scale, narrow widths, real process death, force-stop, and OEM background restrictions still require a device and are not source-verifiable.
