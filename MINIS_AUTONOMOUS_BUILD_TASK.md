# MiniS task: finish autonomous free cloud APK build

> **Historical task handoff.** The branch, expected commit and build-service assumptions below belong to an earlier task. Do not execute it as-is; consult `PROJECT_DOCS_INDEX.md` and current build instructions first.


## Goal
Set up and operate a free cloud build of this private Android project from the user's phone, using CircleCI, so the user does not have to configure services or download artifacts manually. This task is performed by MiniS with its browser and shell tools. ChatGPT prepared this file and the CircleCI config; MiniS must verify everything and report evidence.

## Repository
- GitLab project: https://gitlab.com/turunovmk-svg/ai-automation-hub
- Branch: `circleci/cloud-build-config`
- Expected latest commit at task creation: `5c659def8fa35f8bb3c70757bb831acd4ded02fa`
- CircleCI config: `.circleci/config.yml`
- This branch is separate; do not merge to main or release.

## Rules
1. Do not make the repository public.
2. Do not enable paid plans, activate paid billing, or enter payment information without explicit user approval.
3. Do not run GitLab CI; its free quota is exhausted. The config commits are marked `[skip ci]`.
4. Do not expose access tokens, passwords, OAuth codes, or secrets in chat, logs, files, screenshots, or commits.
5. Do not merge, release, sign, publish, or test on the user's phone.
6. Prefer least-privilege authorization scoped only to this repository.
7. If an interactive login, consent, CAPTCHA, payment details, or permission approval is required, stop at that exact step and ask the user to complete/approve it. Never pretend the action succeeded.
8. Before triggering any build, inspect the account's current plan/credits and ensure the job is within a verified free allowance. If the plan cannot be verified, do not trigger the build.

## Procedure
1. Open CircleCI using the browser. Check whether the user already has an authenticated session.
2. Check the currently available free plan and confirm whether Linux/Docker jobs are included and what the remaining credits/minutes are. Do not rely on old promotional pages.
3. Connect the existing GitLab Cloud account to CircleCI using its official GitLab integration, and grant access only to the project `turunovmk-svg/ai-automation-hub` if the UI permits repository-level scope. Do not create broad tokens manually if OAuth is available.
4. Configure a CircleCI pipeline for this GitLab repository to use `.circleci/config.yml` on branch `circleci/cloud-build-config`. CircleCI GitLab projects normally start from repository push/webhook events; manual API pipeline triggering is not supported for GitLab projects according to CircleCI docs. Do not assume a button/API works if the UI says otherwise.
5. Inspect the pipeline config and image tags against official CircleCI docs. The Android job should run `./gradlew testDebugUnitTest assembleDebug --no-daemon --stacktrace`; backend job runs `npm test` in `backend/worker`.
6. Only after free-plan verification and authorization, trigger the build by the supported CircleCI UI or repository event. Do not trigger GitLab CI.
7. Track both jobs. If a job fails, capture the exact error/log lines and fix the config/source on this feature branch only. Never claim a fix worked without a rerun result.
8. If successful, locate the artifact `apk/app-debug.apk`, verify its nonzero size and checksum if possible, and make it accessible to the user. Do not publish it publicly.
9. Keep trying within the verified free allowance, stopping before any paid usage. Do not run repeated builds without a concrete change.
10. Report: account plan evidence, authorized integration scope, branch/commit, pipeline URL, both job statuses, artifact path/size/checksum, and any remaining blocker.

## Official docs
- CircleCI GitLab integration: https://circleci.com/docs/guides/integration/gitlab-integration/
- CircleCI triggers limitations: https://circleci.com/docs/guides/modules/orchestrate/pages/triggers-overview.adoc
- CircleCI Android image: https://circleci.com/developer/images/image/cimg/android
