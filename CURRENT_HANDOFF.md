# CURRENT HANDOFF — AI Automation Hub

**Read first:** `PROJECT_STATUS.md`, then `PROJECT_BACKLOG.md` and `PROJECT_AUDIT.md`.

- Repo: `turunovmk-svg/ai-automation-hub` (GitLab project ID 89953405)
- Branch: `work/recover-local-progress`
- Last verified code SHA: `9772cfc3b36780c5211b56e313cdc0638eabee5f` (the CI-optimization commit may advance HEAD; verify it before relying on this SHA).
- Pipeline #360, ID `3173659473`: unit tests passed (job 18790616443), debug APK build passed (job 18790616442); pipeline canceled during release packaging to conserve CI because the app is not ready for release.
- Evidence links: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3173659473 ; https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790616443 ; https://gitlab.com/turunovmk-svg/ai-automation-hub/-/jobs/18790616442
- CI improvement attempt: one verification job runs `testDebugUnitTest assembleDebug`; branch release packaging is manual, tags can build release automatically. Attempts #362 and #363 both failed at creation with zero jobs even after changing the rules. The next fix removes the verification job's rules entirely; verify that the next pipeline creates a real job before continuing.
- Product is NOT ready. Browser Manager is missing. The HTTP engine may be vulnerable to DNS rebinding because address validation and the subsequent URL connection can resolve DNS separately.
- Next: validate that the next CI pipeline actually creates and runs verification; then fix DNS validation/connection binding with tests and implement Browser Manager. Do not test on phone yet. Do not merge/release without explicit approval.
- Avoid repeat CI runs: no separate pipeline for each small fix; batch related changes and run verification once.
