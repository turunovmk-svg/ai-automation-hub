# CURRENT HANDOFF — AI Automation Hub

**Read first:** `PROJECT_STATUS.md`, then `PROJECT_BACKLOG.md` and `PROJECT_AUDIT.md`.

- Repo: `turunovmk-svg/ai-automation-hub` (GitLab project ID 89953405)
- Branch: `work/recover-local-progress`
- Last verified pipeline SHA: `3ac19c52a4ab61667322163d25abf9365896679e` (pipeline #359 failed Kotlin compilation; branch HEAD must be rechecked after the next commit).
- Latest pipeline #359, ID `3173643212`, status **failed**. `run_unit_tests` and `build_debug_apk` both report `AppNavigator.kt:581` unresolved `scope` and line 582 invalid `withContext` context. Logs: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790492680
- Recent fixes: duplicate-run guard; correct active-run reporting; preserve pending confirmation; move account/settings network work off UI thread; improve backend error/token validation. See PROJECT_STATUS.md for commit SHAs.
- Next: fix scope in `ScreenContent` with `rememberCoroutineScope()`, rerun GitLab CI, inspect results; then add regression coverage and continue code audit before implementing Browser Manager.
- Product is NOT declared ready. Do not test on phone yet. Do not merge/release without explicit user approval.
- At every session start, verify actual branch/HEAD/CI. At every session end, update PROJECT_STATUS.md with evidence and next action.
