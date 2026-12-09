# AI Automation Hub — Project Status / Shared Handoff

> Durable source of truth for ChatGPT and MiniS. This file is not proof that code works: verify repository state and CI evidence.

## Product goal
One polished, free-first Android app combining AI Automation Hub + Llama Diagnostic (not separate apps). Phone-first workflow builder/executor with editable steps/blocks, deterministic execution without AI, templates, history/logs, settings, secure secrets, integrations, AI text-to-workflow, and a real authenticated Browser Manager. Browser automation must use a user-authorized session and require confirmation before consequential actions.

## Working rules
- Main implementer: ChatGPT. MiniS is an information source when needed.
- Verify branch/HEAD and latest CI before work; record exact evidence after each work chunk.
- Do not test on the user's phone until the app is ready.
- Do not merge, publish, or release without explicit user approval.
- Prefer free GitLab CI; GitHub Actions quota was exhausted previously.
- Never mark a feature complete based only on a UI placeholder, commit, or running pipeline.
- Do not overwrite unrelated repositories or make unrequested destructive changes.

## Current repository state (verified 2026-12-09)
- GitLab project: https://gitlab.com/turunovmk-svg/ai-automation-hub (project ID 89953405; private)
- Working branch: `work/recover-local-progress`
- Last code HEAD before this CI-optimization commit: `9772cfc3b36780c5211b56e313cdc0638eabee5f`
- Pipeline #360, ID `3173659473`, SHA `9772cfc3b36780c5211b56e313cdc0638eabee5f`: `run_unit_tests` **passed** (job 18790616443); `build_debug_apk` **passed** (job 18790616442). Release build was started but the pipeline was canceled during the release stage to avoid spending CI on an unsigned release artifact while the product is not ready.
- Pipeline: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3173659473
- Unit tests: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790616443
- Debug APK build: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790616442
- This proves the test task and debug APK build passed for that SHA. It does not prove release packaging or product readiness.
- CI optimization commits `95979cb38a7cb49f82bfb78987b9df705069bec9` (#362) and `6ea80668c2cb56980ee81a2b5049f0eca0624fea` (#363) both created pipelines that failed immediately without jobs. The `rules` gate is not behaving as expected in this project's pipeline context; next fix removes rules from the verification job entirely, guaranteeing it exists whenever GitLab creates a pipeline. Release remains manual on branches.

## Recent code changes (verify against current HEAD)
- `a28a8de1794a59ebd285b53998e426027311e21e` — prevent concurrent duplicate script execution.
- `4b6b51a6f5d9504beb52f0b8083ac5bc8029dc56` — correct active-run reporting.
- `9d54d24f84955462c11f9c80f6dc129380d7ebee` — preserve pending confirmation when execution cannot start.
- `9587d74c4aa2d431b5b83924b7051babfe257c3b` — move account network calls off UI thread.
- `859dddc9d900dcc978e2b967bf0ad05eb6be5874` — move settings sync into background coroutine.
- `3ac19c52a4ab61667322163d25abf9365896679e` — improve backend HTTP error handling and reject login success without an auth token.
- `9772cfc3b36780c5211b56e313cdc0638eabee5f` — add a coroutine scope inside `ScreenContent` to fix the prior Kotlin compile failure.

## Confirmed gaps / security risks
- **Browser Manager is absent** from the current source tree; search found no `BrowserManager` class or WebView implementation. It remains a critical product requirement.
- The HTTP engine validates resolved DNS addresses and then opens a URL through `URL.openConnection()`, which can resolve the host again. Treat DNS rebinding / validation-to-connection mismatch as a security risk to harden and test before claiming SSRF protection is complete.
- Audit workflow editor, integrations, account/backend sync, secrets, and browser behavior for real functionality, not just screen presence.
- Review cancellation, confirmation/resume, retries, concurrency, and WorkManager lifecycle; add regression tests where feasible.
- Use https://github.com/nextlevelbuilder/ui-ux-pro-max-skill during the UI-polish stage; improve the existing Compose app rather than rewriting it.

## Current handoff
- **Checked (UTC):** 2026-12-09, after pipeline #360 verification jobs completed.
- **Branch / last verified code HEAD before CI follow-up:** `work/recover-local-progress` / `6ea80668c2cb56980ee81a2b5049f0eca0624fea`.
- **CI evidence:** unit tests passed; debug APK build passed; release job intentionally canceled with the pipeline.
- **Changes in the current work chunk:** optimize CI to run tests and debug build in one job; make branch release packaging manual; remove the verification job's rules after pipelines #362 and #363 were created with zero jobs; update this handoff/backlog with verified evidence.
- **Next concrete actions:** verify the corrected CI configuration; then harden HTTP DNS validation and implement Browser Manager in a staged, tested way.
- **Do not repeat:** do not launch separate test/build/release jobs on every small commit; do not test on the phone until product readiness; no merge/release without approval.

## Instructions for MiniS
1. Read this file and the relevant audit/backlog before inspecting or changing code.
2. Report exact branch, HEAD, file paths, evidence, and whether a claim is verified.
3. Do not switch branches or overwrite ChatGPT changes independently.
4. If the local checkout differs from GitLab, report the mismatch; do not reset it.
5. Do not claim completion without test/build evidence. No phone test until ready; no merge/release without approval.
