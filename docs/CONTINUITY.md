# AI Automation Hub — continuity checkpoint

Last updated: 2026-12-28 (UTC)
Repository: https://github.com/turunovmk-svg/ai-automation-hub
Working branch: `fix/p0-main-kotlin-compile-2026-12-22`
PR: https://github.com/turunovmk-svg/ai-automation-hub/pull/23

## Non-negotiable boundaries
- PR #23 must remain open, Draft, and unmerged.
- Do not change `main`; required base SHA is `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Do not package/upload an APK, install on a device, run device tests, merge, release, or deploy without explicit user approval.
- Keep the app as a single Android `:app` module. Do not add a separate diagnostic app/module.
- Preserve repository history, branches, stashes, worktrees, backups, and unknown files. Never delete local originals.
- GitHub is the source of truth for remote code and CI. Do not claim access to MiniS local filesystem.

## Current verified state
- Latest verified CI HEAD: `27447efa78715e2df82d09989563d53077fd9378`; current working HEAD is tracked in `docs/STATE.json`.
- CI run #52349610925: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52349610925
- Android source checks and JVM unit tests: success.
- Backend type-check/build/tests, account/sync tests, SQL idempotency check, and HTTP smoke tests: success.
- APK packaging and artifact upload steps were skipped, as required.
- PR base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Product and design
- Android package: `com.minis.aiautomationhub`; minSdk 26, target/compileSdk 34.
- Single free AI automation hub; user describes a task and app builds/runs a workflow.
- Design direction: dark graphite `#0A0B0C`, lime `#C6F24E`, light `#F3F0E8`; Archivo + IBM Plex Mono; no gradients or generic rounded-card-heavy UI.
- Preserve planned Persistent Mode (long-running multi-step agent with checkpoints, limits, approvals, pause/stop/resume) and Persistent Context Engine (layered, evidence-backed memory and task-state/context compilation).

## Recent safety changes already in HEAD
- Both WorkManager and the shared `ScriptRunner.run` execution boundary refuse implicit fresh replay when a checkpoint exists; explicit resume is required.
- If encrypted checkpoint storage is unavailable, the runner treats checkpoint state as unknown/present and blocks fresh execution rather than interpreting the failed read as an empty checkpoint store.
- Checkpoint resume fails closed for malformed, invalidated, in-flight, fingerprint-mismatched, or structurally invalid checkpoints.
- Nested foreground browser actions are rejected for background scheduling.
- SchedulerService reports `FOREGROUND_REQUIRED` instead of false success for unsupported background browser workflows.
- Nested confirmation error handling preserves parent in-flight markers so ambiguous nested execution fails closed.
- HTTP retries are bounded and status-zero retries require explicit transient transport classification; POST/PATCH require an idempotency key.

## Open audit work
1. Implement and test a user-visible, explicit recovery/reset path for invalid checkpoints; do not clear automatically or risk replaying side effects. Never automatically clear a checkpoint if that could repeat external side effects; provide an explicit, clearly surfaced recovery path only if safe.
2. Continue review of process-death, confirmation, scheduling, and background execution invariants.
3. Review provider/browser flows and remaining P1/P2 security/UX issues.
4. After every change, run CI on the exact HEAD and fix failures before calling the stage verified.
5. Re-verify PR is open/Draft/unmerged and base SHA is unchanged.

## Reporting rules
- Respond in Russian.
- Include heading **План следующих действий** in progress reports.
- Report exact SHA and links to CI; distinguish passed, failed, queued, and skipped checks.
- Do not invent completion percentages. If percentage is used, define measurable acceptance criteria first.
- Do not ask user or MiniS to act unless a concrete dependency makes it necessary.
- No merge/release/deploy/APK/device activity without explicit approval.
