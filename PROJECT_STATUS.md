# AI Automation Hub — Project Status / Shared Handoff

> **Purpose:** durable source of truth for ChatGPT and MiniS between sessions. Read this file before doing work; update it after every meaningful change. This file is not proof that code works—verify repository state and CI.

## Product goal
One polished, free-first Android app combining AI Automation Hub + Llama Diagnostic (not separate apps). Phone-first workflow builder/executor with editable steps/blocks, deterministic execution without AI, templates, history/logs, settings, secure secrets, integrations, AI text-to-workflow, and a real authenticated Browser Manager. Browser automation must use a user-authorized session; require confirmation before consequential actions.

## Working rules
- Main implementer: ChatGPT. MiniS is an information source and can help inspect/report; coordinate through this file.
- Before each session: read this file, verify branch/HEAD and latest CI, inspect relevant code before assuming status.
- After each work chunk: record exact commit SHA, changed paths, reason, test/CI links and verified outcomes, plus next action.
- Do not test on the user's phone until the app is ready.
- Do not merge, publish, or release without explicit user approval.
- Prefer free GitLab CI; GitHub Actions quota was exhausted previously.
- Never mark a feature complete based only on a UI placeholder, a successful commit, or a pipeline that is still running.
- Do not overwrite unrelated repositories or make unrequested destructive changes.

## Current workspace (last verified 2026-12-09)
- GitLab project: https://gitlab.com/turunovmk-svg/ai-automation-hub (project ID 89953405; private)
- Working branch: `work/recover-local-progress`
- Latest verified branch pipeline: **#359**, pipeline ID `3173643212`, commit `3ac19c52a4ab61667322163d25abf9365896679e`, status **failed**. Both `run_unit_tests` and `build_debug_apk` failed at Kotlin compilation: `AppNavigator.kt:581` unresolved `scope`; line 582 `withContext` called outside coroutine. Job traces inspected.
  URL: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3173643212
- Do not infer success from the earlier pipeline. Poll this pipeline and inspect each job/test report before reporting.
- Existing repository documents: `PROJECT_AUDIT.md`, `PROJECT_BACKLOG.md`, `MINIS_STORAGE_AUDIT.md`, `REMOTE_BUILD.md`.

## Recent work reported in this session
Verify each commit still exists on the current branch before relying on it:
- `a28a8de1794a59ebd285b53998e426027311e21e` — prevent concurrent duplicate script execution.
- `4b6b51a6f5d9504beb52f0b8083ac5bc8029dc56` — make `isRunning()` check active map membership, not cancellation flag.
- `9d54d24f84955462c11f9c80f6dc129380d7ebee` — preserve pending confirmation when execution cannot start.
- `9587d74c4aa2d431b5b83924b7051babfe257c3b` — move account network calls off UI thread.
- `859dddc9d900dcc978e2b967bf0ad05eb6be5874` — move settings sync into background coroutine.
- `3ac19c52a4ab61667322163d25abf9365896679e` — improve backend HTTP error handling and reject login success without an auth token.
These are change descriptions, not a claim that all fixes pass tests. Latest known CI #359 is running.

## Known product gaps / risks
- A complete Browser Manager was reported absent in this branch and remains a required major feature. Re-check the current tree before implementation.
- Workflow editor, integrations, account/backend sync, secrets, and browser capabilities must be audited for real behavior—not just screen presence.
- Inspect `ScriptRunner` and `ScriptRunnerWorker` for cancellation, pending-confirmation, retry, concurrency, and WorkManager lifecycle edge cases.
- Add regression tests for the duplicate-run and active-state fixes where feasible.
- Review existing audit/backlog documents and reconcile them with actual source before adding duplicate TODOs.
- Use https://github.com/nextlevelbuilder/ui-ux-pro-max-skill during the UI-polish stage; improve the existing Compose app rather than rewriting it from scratch.

## Session handoff template — update every time
- **Checked at (UTC):**
- **Branch / HEAD:**
- **Latest pipeline + status:**
- **Changes made (commit + paths + rationale):**
- **Evidence:** tests, job links, logs; clearly mark unverified items.
- **Open issues / blockers:**
- **Latest CI finding (verified):** Pipeline #359 failed in `AppNavigator.kt` because `ScreenContent` referenced `scope` without declaring it in that composable. Fix being applied by creating a `rememberCoroutineScope()` inside `ScreenContent`; then rerun CI and inspect all job traces.
- **Next concrete action:**
- **Do not repeat / decisions already made:**

## Instructions for MiniS
1. Read this file and the relevant audit/backlog before inspecting or changing code.
2. Report exact branch, HEAD, file paths, evidence, and whether a claim is verified.
3. Do not independently switch branches or overwrite ChatGPT changes. If local checkout differs from GitLab, report the mismatch; do not “fix” it by resetting.
4. Add findings to this file (or send a proposed update for ChatGPT to commit) so the next session can continue without relying on chat history.
5. Do not claim completion without tests/build evidence. No phone test until ready; no merge/release without approval.
