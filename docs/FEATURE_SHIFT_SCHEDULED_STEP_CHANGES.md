# Feature proposal: «Сдвиг» — scheduled changes to workflow steps

Status: partially implemented on the feature branch; NOT user-ready.
Date: 2026-12-16.

## Implementation status (2026-12-16)

Implemented in source:
- Pure conflict-safe nested-step replacement with stable-ID uniqueness, same-step-type enforcement, expected-version and workflow-fingerprint checks.
- Recovery hardening: an idempotency marker alone no longer allows a worker to report `APPLIED`; recovery also checks that the persisted workflow is still at the expected post-edit version and that the target step still equals the planned replacement. A mismatch is finalized as `CONFLICT` instead of being falsely reported as applied.
- Regression coverage added for a stale applied marker paired with a changed version, changed target contents, or a different target ID. These tests are source changes only until Gradle compiles and executes them.
- Validated local plan persistence with explicit lifecycle states and guarded transitions.
- Compose screen linked from «Расписания»: workflow and nested-step selection, supported typed editors, before/after preview, date/time picker, plan list, cancel, reschedule, and apply-now actions.
- Safe undo for an applied change, guarded by the exact post-apply workflow fingerprint and version; the original step and undo marker are persisted atomically.
- WorkManager one-time scheduling, startup recovery for persisted SCHEDULED and APPLYING plans, cancellation and rescheduling.
- Atomic saved-script update plus idempotency marker in one SharedPreferences commit.
- Cross-instance process locking for plan state transitions and atomic due-time claiming, preventing a reschedule/worker race.
- Status-only notifications for successful application and conflicts; notification content excludes step data and secrets.
- Explicit stored time-zone ID; the epoch timestamp remains authoritative across device time-zone changes.
- Unit tests for step replacement/conflict cases, plan validation, lifecycle transitions, future-time predicate, and invalid time-zone IDs.

Still missing before calling this complete:
- The visual editor currently supports string variables, Log, Notification, OpenUrl (HTTP/HTTPS without embedded credentials), and XPublishText. Other step types remain visible but cannot yet be edited in this screen.
- A richer append-only audit trail is not implemented; the plan record currently preserves current status and a safe diagnostic code rather than every lifecycle event.
- DST gaps/overlaps are interpreted by Android's date/time picker; the selected time-zone ID and resulting instant are saved, but the UI does not yet offer a dedicated DST ambiguity warning.
- Full compile and test run on the actual branch. No CI status checks were returned for the latest commit; source inspection is not a substitute for a successful build.
- End-to-end integration verification that nested workflow graph connections and runtime execution snapshots remain valid.

Do not present the feature as complete until the missing items are implemented and verified.
Target product: AI Automation Hub Android app.

## Product intent

Allow a user to prepare a future replacement for one specific step inside an existing active workflow, choose a date/time, and have the app apply that change automatically without rebuilding the whole workflow. This is more powerful than a reminder or a plain note: it is a scheduled, auditable workflow edit.

Working name: **Сдвиг**. UI label options: «Сдвиг», «Запланированные изменения», «Сдвиги». Keep the short feature name in navigation and explain it with a subtitle such as «Изменения автоматизаций по расписанию». Alternative naming candidates: «Такт», «Момент», «Таймшифт». Do not treat the name as final until a visual prototype is reviewed.

## Primary user flow

1. Open «Сдвиг» and create a scheduled change.
2. Select an active workflow and then one exact step by stable step ID, shown with its human-readable name/type and surrounding steps.
3. Choose what to change. Initial scope: replace the selected step's instruction/configuration while preserving its stable identity and all unrelated steps.
4. Set local date/time and review a before/after preview.
5. Save as pending. Show the target workflow, step, scheduled local time/time zone, and concise change summary.
6. At the due time, validate that the workflow and target step are still the expected versions, apply the patch safely, record the result, and notify the user.
7. Provide actions to edit, reschedule, cancel, apply now, or inspect the change history.

Example: tomorrow at 18:00 replace the image-generation prompt for the daily social post workflow with a winter-holiday style prompt; text generation and publishing steps remain untouched.

## Safety and correctness requirements

- Bind the scheduled change to workflow ID, stable step ID, and the expected workflow/step revision or fingerprint at scheduling time. Never identify a target by display name alone.
- Store a structured patch for the selected step, not an unbounded instruction that lets an AI rewrite the entire workflow.
- Preview the exact before/after change before saving. Clearly indicate that it will be applied automatically at the scheduled time.
- If the workflow or target step was edited, deleted, replaced, or structurally changed before the due time, do not silently apply a stale patch. Mark it as CONFLICT, preserve the current workflow, and explain how to review/rebase the change.
- Apply the patch atomically. Preserve all other steps, IDs, connections, conditions, secrets, and workflow metadata. Validate the workflow after patching and roll back if validation fails.
- Never modify a running execution's in-memory snapshot. Apply the change to the saved workflow for subsequent runs; make this explicit in the UI.
- Use idempotent execution so a retry, app restart, duplicate worker, or delayed scheduler cannot apply the same scheduled change twice.
- Persist scheduled changes locally and recover pending work after process death/reboot. Use Android WorkManager for durable scheduling; explain that Android background limits mean execution may occur later than the exact minute, especially in Doze or when the device is off. Do not promise exact-time execution while the phone is powered off.
- Store the time zone explicitly and define behavior for daylight-saving transitions. Display both local date/time and zone where ambiguity matters.
- Keep an audit trail: created, edited, applied, skipped, conflict, failed, cancelled; include workflow/step IDs and revision fingerprints but never secret values or generated sensitive payloads.
- Notify on success/failure/conflict. Allow undo by restoring the prior step configuration, provided no subsequent edit makes the rollback unsafe.
- A scheduled change must not publish content or perform an external side effect by itself; it changes the saved step configuration. Normal workflow execution and existing confirmation gates remain in force.

## MVP scope

- Local-first Android feature; no new paid backend dependency.
- List and filter pending/completed/conflicted/cancelled changes.
- Create one scheduled change for one step in one workflow.
- Date/time picker, step picker, before/after diff, confirmation to schedule.
- Durable scheduling, idempotency, conflict detection, atomic patching, validation, notifications, and audit history.
- Manual cancel/reschedule/apply-now and safe undo.
- Tests for restart/retry, duplicate firing, target deletion, workflow edit conflict, invalid patch, time-zone changes, and ensuring unrelated steps remain byte-for-byte/logically unchanged.

## Future extensions (not MVP)

- Recurring step changes and staged campaigns.
- Reusable presets and templates for step configurations.
- A visual timeline of upcoming changes alongside workflow runs.
- Optional AI assistance to draft the new instruction, always showing a diff and requiring explicit scheduling approval.

## Acceptance criteria

1. A user can schedule a specific step change without editing the rest of the workflow.
2. At due time, only the intended step changes and the operation is recorded once.
3. A conflicting manual edit prevents silent overwrite and is shown clearly.
4. A running execution remains on its original workflow snapshot; the next execution sees the updated saved step.
5. Restart/reboot or repeated worker execution cannot duplicate the change.
6. The user can inspect, cancel, reschedule, and safely undo a change.
7. Tests prove secrets are absent from logs and unrelated workflow content is preserved.
8. UI clearly communicates that Android background scheduling is durable but not guaranteed to fire at the exact minute if the device is off or background work is restricted.

## Design direction

Make this feel like a compact automation control room, not a generic notes app: a vertical timeline, clear countdown, target step card, before/after preview, and a strong status language (scheduled, applied, conflict, failed, cancelled). Keep the first-time flow understandable for a beginner while exposing IDs/revisions and change history in an advanced details view.
