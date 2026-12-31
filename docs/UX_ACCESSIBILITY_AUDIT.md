# UX, accessibility, and state-truthfulness audit

Date: 2026-12-31
Scope: source-level review of the Android Compose application. This document records static observations only; it is not a substitute for TalkBack, narrow-device, lifecycle, or end-to-end tests.

## Screen inventory and review state

| Area | Source reviewed | Acceptance focus | Status |
|---|---|---|---|
| Home / dashboard | `ui/HomeScreen.kt` | Real execution status, empty feed, terminal-only metrics, startable scenario filtering | PARTIAL — helper logic is covered by unit tests; lifecycle/device behavior remains unverified |
| AI workflow creation | `ui/AiScreen.kt` | Endpoint validation, generation errors, editable output, cancellation, untrusted model output | PARTIAL — endpoint validation is source-level; provider round-trip and hostile-output E2E remain open |
| Workflow editor | `ui/RoutesScreen.kt` | Save/validation state, selecting steps, graph/runner parity, narrow layouts, persistent execution | PARTIAL — step selection and validation have regression work; structured graph/runtime parity remains incomplete |
| Execution journal | `ui/HistoryScreen.kt` | Refresh on resume, filter empty states, retryable read failures, exact approval binding, pause/stop/resume truthfulness | PARTIAL — refresh-on-resume and retry are present; runtime controls require shared runner identity and process lifecycle tests |
| Browser | `ui/BrowserScreen.kt` | Navigation/origin consent, cancellation, stale DOM, prompt injection, safe error messages | UNVERIFIED end-to-end — source defenses are not proof of plan-act-observe-verify |
| Management/navigation | `ui/ManagementScreen.kt` | Button semantics, pending confirmation visibility, small-width labels | PARTIAL — role semantics and ellipsis exist; TalkBack/device validation remains open |
| Account / integrations / connections | `ui/AccountScreen.kt`, `ui/IntegrationsScreen.kt`, `ui/ConnectionsScreen.kt` | Honest auth/provider status, recoverable failures, no misleading destinations | NOT YET FULLY REVIEWED |
| Permissions / secrets / confirmations | `ui/PermissionsScreen.kt`, `ui/SecretsScreen.kt`, `ui/ConfirmationsScreen.kt` | Permission boundaries, redaction, exact consent, retry/cancel paths | NOT YET FULLY REVIEWED |
| Schedules / templates / settings / MCP / diagnostics / scenario detail | corresponding `ui/*Screen.kt` files | Empty/loading/error states, navigation, bounded content, accessibility | PARTIAL — settings/schedule toggle labels fixed in source; full state/error and device review remains open |

## Findings requiring implementation or proof

- **MCP error redaction (source fix in current batch):** connection setup, connection tests, and tool-list errors previously surfaced transport error text without consistently redacting URL query credentials and bearer tokens. UI paths now pass untrusted transport messages through `McpValidator.redactSensitiveText`; regression tests cover URL credentials/query data, bearer tokens, inline secret assignments, and message length. Exact-head CI pending.

0. **Accessible step selection (source fix in current batch):** the clickable step title in the list editor exposed a Button role but no spoken action label. It now announces `Выбрать шаг: <название шага>`; verify by exact-head CI. TalkBack behavior still requires device validation.

1. **Persistent runner identity (source fixed; exact-head CI pending):** constructing a new `PersistentTaskRuntime` for each History button created a fresh `ScriptRunner`, so pause/stop could not reach the runner started from Routes. The runtime is now exposed through a process singleton and both launch/control screens use that shared instance. This only solves in-process identity; it does not keep work alive after process death.
2. **Persistent run identity / repeated scenario execution (open):** the lifecycle store keys records by `script.id`, so starting the same saved scenario again conflicts with an existing record. A future change must introduce a durable run ID and mapping to the saved script/checkpoint; it must not overwrite prior run history or accidentally resume the wrong checkpoint.
3. **Cancellation boundary (open):** pause is a request, not immediate success. A task may become PAUSED only at a verified checkpoint; otherwise recovery is required. Tests must exercise cancellation during a step, at a saved boundary, and after the deadline.
4. **Process death (source fix; exact-head CI pending):** `PersistentTaskRuntime` invokes `reconcileAfterProcessRestart` during singleton construction, and History initializes that singleton before presenting persisted task state. Interrupted active/paused tasks are reconciled to RECOVERY_REQUIRED (or FAILED after deadline); terminal history is preserved and no workflow is replayed. This is state reconciliation, not a guarantee that a running task survives process death. A real foreground/WorkManager contract for Persistent Mode is still not established, so continuous execution after Android kills the process is not claimed.
5. **Status freshness and lifecycle (source fix in current batch; exact-head CI pending):** History refreshes persistent task state on resume and polls every second only while a task is RUNNING/PAUSE_REQUESTED and the lifecycle is RESUMED. `repeatOnLifecycle(RESUMED)` cancels polling while the Activity is paused, avoiding background polling from a retained navigation destination. Device behavior and lifecycle transitions remain unverified.
6. **Accessibility and responsive behavior (partial):** Settings switches now expose their visible label as a spoken description; schedule toggles announce the associated scenario name. Compose source changes are not TalkBack evidence. Run semantic checks and validate focus order, contrast, font scaling, overflow, touch targets, and narrow widths on device when separately authorized.
7. **Truthful feature claims (open):** local llama.cpp inference, provider/social E2E, browser plan-act-observe-verify, and authenticated deployed Worker/D1 dispatch remain unverified. Endpoint configuration alone is not bundled local inference; source presence alone is not integration proof.

## Acceptance gate

- Exact-head GitHub Actions passes Android Kotlin compilation/unit tests and backend checks.
- Persistent lifecycle tests cover progress monotonicity, deadlines, storage failures, pause-boundary policy, exact approval IDs, interrupted-process reconciliation, reconciliation idempotence, and terminal-state preservation.
- No APK packaging, device install, deployment, release, or merge as part of this audit.
- Each screen above moves from NOT YET FULLY REVIEWED / PARTIAL only when a named test or reproducible evidence supports the change.


## Latest source batch — 2026-12-31 (Persistent Mode race and journal polling)

- Fixed a lifecycle race where a user pause request could be durably recorded just as the runner completed its last step. PAUSE_REQUESTED -> COMPLETED is now an allowed terminal resolution, with a regression test.
- Extracted the journal polling predicate into shouldPollPersistentTasks and added unit coverage: RUNNING/PAUSE_REQUESTED continue refreshing; idle, paused, approval-waiting, recovery-required and terminal states do not keep a background polling loop alive. Added tests that all persistent states have unique, non-empty localized labels.
- The History poll loop is lifecycle-aware and scoped to RESUMED; static source scan is not TalkBack/device or provider/browser E2E proof.
- Verification: PENDING until GitHub Actions passes Android compilation/unit tests and backend checks on the exact final head. No APK packaging, installation, deployment, release or merge.
