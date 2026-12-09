# CURRENT HANDOFF — AI Automation Hub

**Read first:** `PROJECT_STATUS.md`, then `PROJECT_BACKLOG.md` and `PROJECT_AUDIT.md`.

- Repo: `turunovmk-svg/ai-automation-hub` (GitLab project ID 89953405)
- Branch: `work/recover-local-progress`
- Earlier verified code SHA: `9772cfc3b36780c5211b56e313cdc0638eabee5f`; current branch HEAD must be read from GitLab before any further work.
- Pipeline #360, ID `3173659473`: unit tests passed (job 18790616443), debug APK build passed (job 18790616442); pipeline canceled during release packaging to conserve CI because the app is not ready for release.
- Evidence links: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3173659473 ; https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790616443 ; https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790616442
- CI improvement attempt: one verification job runs `testDebugUnitTest assembleDebug`; branch release packaging is manual, tags can build release automatically. Attempts #362–#364 failed at creation with zero jobs because YAML interpreted the unquoted shell pipe in the sdkmanager license command as a block scalar. GitLab's API returned the exact YAML parser error; the license command is quoted and the package-install command is now a block scalar. Validate config before proceeding.
- Product is NOT ready. Browser Manager UI foundation now exists, but workflow execution, prompt-injection protection, and session isolation remain incomplete. HTTP DNS pinning and redirects have been changed but are unverified.
- Pipeline #383 (ID `3173759250`, SHA `9ffa1ef38c1289bf8cd3e834e0e744a40e6904a1`) failed both jobs with `ci_quota_exceeded` before runner start. No build or tests ran for the latest code. Do not create more pipelines until quota resets or an alternative free runner is selected. Use `[skip ci]` on intermediate commits. Continue implementing Browser Manager workflow integration, review the engine/security changes, and update the backlog. Do not test on phone yet. Do not merge/release without explicit approval.
- Avoid repeat CI runs: no separate pipeline for each small fix; batch related changes and run verification once.
