# Pre-build readiness — historical snapshot

> **Historical snapshot warning (2026-12-18):** The branch, commit and statuses in this document refer to an older snapshot (`work/recover-local-progress`, 2026-12-09), not the active branch. Do not use this file alone to decide readiness. Current source-of-truth branch: `fix/usability-navigation-2026-12-17`; consult `PROJECT_BACKLOG.md`. No build/test/Gradle commands were run in the latest source-only pass.


Historical snapshot date: 2026-12-09
Repository: https://gitlab.com/turunovmk-svg/ai-automation-hub
Working branch: `work/recover-local-progress`
Snapshot commit: `fba93936618e3026ced7f035ef73b5b16a4ff722`

## Policy
- Do not merge, release, deploy, or test on the user's phone without explicit approval.
- Do not claim build readiness until current-head Android compilation, JVM tests, and Worker tests have successful evidence.
- CI is gated by `RUN_VERIFICATION=true`, a commit message containing `[verify]`, or a tag. A verification pipeline was triggered, but every job failed before execution because GitLab reported `ci_quota_exceeded`; there is no passing build/test evidence.

## Implemented in source in the current branch
- Workflow execution engine, guarded side effects, checkpoint/resume and explicit confirmation handling.
- Local encrypted secret storage and a client-encrypted cross-device vault protocol; vault plaintext byte buffers are now wiped on encryption/decryption paths where mutable buffers exist.
- Android and Worker validation of sync-batch workflow identities, deletion tombstones, versions, and conflicts.
- OAuth/token freshness checks and social-provider source paths for X and TikTok; provider registration, permissions, secrets, and live end-to-end behavior are not verified.
- HTTPS-only Browser Manager with a local CONNECT proxy that validates destination DNS answers and connects to a validated address object without a second destination lookup. Actual WebView proxy routing and runtime behavior are not verified.
- Settings history deletion now requires explicit confirmation and reports whether the repository confirms persistence.
- Fixed a definite Kotlin source error in the history back callback: it calls the state-change callback instead of assigning to an immutable function parameter.
- Added regression tests for duplicate sync identities and multibyte vault plaintext bounds.

## Required before declaring “only build remains”
1. **Current-head verification:** run `gradle testDebugUnitTest assembleDebug` and Worker `npm test` on the exact snapshot; fix every compiler/test failure and repeat until green.
2. **Backend deployment:** provision D1, apply all migrations, configure strong `AUTH_SECRET` and provider secrets, deploy the Worker, and configure its HTTPS URL. No real deployment was performed.
3. **External provider setup:** confirm X/TikTok developer app settings, redirect URIs, review/permissions, OAuth, and publishing behavior with real provider accounts.
4. **Cross-device behavior:** validate encrypted vault upload/restore and workflow sync/conflict/tombstone behavior across two independent devices or a reliable integration environment.
5. **Browser safety:** verify WebView actually uses the installed proxy and that CONNECT pinning is observed per navigation. If runtime proxy behavior cannot be demonstrated, retain fail-closed behavior and do not claim this requirement is complete.
6. **Local model requirement:** native on-device GGUF/llama.cpp inference is not implemented; the current AI path uses a configured HTTP provider. If local inference is mandatory for product acceptance, it must be implemented and verified before build-only status.
7. **Release configuration:** inspect signing and release artifact settings. The current release task produces an unsigned APK unless signing is explicitly configured.

## Latest source changes (not verified by a build)
- `74af86e3`: reject ambiguous sync identities in Android client and add tests.
- `9c736d0b`: clarify browser proxy source implementation versus runtime proof.
- `a48679eb`: reject duplicate workflow identities in Worker sync before database writes and add tests.
- `0c6efb6f`: fix immutable history navigation parameter assignment.
- `8baae952` / `6175c561`: zeroize temporary vault plaintext byte buffers, including failure paths.
- `e02df3a1`: confirm history deletion and report persistence result.
- `dab2addb` / `53820efd`: add/fix the multibyte vault size regression test.

## Status
**Not build-ready yet.** No current-head compile/test result, deployed backend, real provider round-trip, two-device verification, or on-device browser proof is available. This file is the authoritative current checklist; older historical notes in the handoff may describe earlier states.


## Additional sync hardening after the initial checklist snapshot
- `c0cc9e7b`: Worker preflights deletion intent against current live and tombstone versions; stale deletion requests no longer delete newer workflows.
- `7189571b`: Worker response assembly prevents contradictory live/deleted IDs from being returned together when older inconsistent rows exist.
- These changes are source-only and are not covered by a successful current-head Worker test run yet.


## Additional Android-side sync hardening
- `60e4544a`: apply all validated remote deletions through one SharedPreferences editor commit; preflight the entire batch under the repository monitor and fail before mutation if a newer local workflow exists.
- `33ed0048`: removed a duplicate synchronization annotation found during source review.
- This reduces partial local deletion risk but does not make the entire script-plus-vault synchronization a single transaction.


## Server mutation batching
- `b30b38e0`: all planned D1 tombstone changes, stale workflow deletes, tombstone clears for resurrection, and workflow upserts are now submitted as one D1 batch after preflight. This improves all-or-nothing behavior on database write failures. Concurrent conflict races are still possible and must be tested.


## Atomic local restore transition (2026-12-09)
- `ScriptRepository.saveScript()` now writes a restored workflow and removes its older deletion tombstone in the same `SharedPreferences.Editor.commit()`. Previously, separate commits could leave a newer live workflow alongside a stale tombstone if the second commit failed.
- Source-only change; current-head compilation and tests remain unverified.


## Account history deletion feedback (2026-12-09)
- The account screen now reports whether history deletion was actually persisted, instead of closing the confirmation dialog without feedback. The callback returns the repository's Boolean commit result.
- Source-only change; no compile or test result is implied.


## Verification infrastructure correction (2026-12-09 15:32 local)
- The `[verify]` trigger is active in `.gitlab-ci.yml`; pipeline `3175107262` was created successfully.
- All jobs were rejected by GitLab because the project exhausted CI quota. This prevents current-head compilation and tests; it is not a source-code pass or failure.
- Snapshot updated to the actual branch head at the time of this record. No merge, release, deployment, or phone test was performed.

## Latest super-step changes
- `5e8ca32d`: a workflow restore and removal of its older tombstone now share one `SharedPreferences` commit, avoiding a split persisted state if the second write would have failed.
- `ef656ae8`: account history deletion now displays success/failure based on the repository's actual persistence result. Both AccountScreen call sites return the commit result.
- Both are source-only changes. The branch still has no current-head compile/test evidence; these commits intentionally used `[skip ci]` and must not be described as verified.


## Authoritative correction — vault implementation vs verification (2026-12-09)
- Older historical notes in this file that say the client-encrypted vault protocol is wholly unimplemented are stale. Current source contains encrypted-vault payload/crypto and backend fetch/save paths.
- The **end-to-end vault feature is not accepted as complete**: recovery/passphrase UX, deployed backend configuration, and a real two-device encrypt-upload-fetch-decrypt round-trip remain unverified. Do not infer operational readiness from the presence of source code.


## Verification trigger usability (2026-12-09)
- The GitLab connector rejected `create_pipeline` with `Insufficient permissions to set pipeline variables`, so the documented `RUN_VERIFICATION=true` trigger was not usable through this connected session.
- `.gitlab-ci.yml` now permits an explicitly marked `[verify]` commit to run the existing Android unit-test/debug-APK and Worker-test jobs without granting variable-setting permissions. The release job remains manual on branches; no release is triggered by this rule.
- A marked commit should be used only after the current source pass is ready for verification. This rule change itself is not a passing build result.


## Verification pass requested (2026-12-09)
- The source changes are now ready for a first integrated verification pass: Android JVM unit tests plus debug APK assembly and Cloudflare Worker tests. This is a verification build only; release packaging and phone installation remain excluded.
- CI is intentionally triggered by a commit containing `[verify]` because the connected GitLab API rejected pipeline variable injection. Do not treat the trigger as proof until job results are visible.


## CI trigger regex correction (2026-12-09)
- The first commit-message trigger expression was over-escaped and did not create a pipeline for `[verify]`; this has been corrected to match the literal marker. The previous pipelines remain skipped; only the next marked commit can confirm the correction.


## Verification attempt result — CI quota exhausted (2026-12-09 13:29 UTC)
- Pipeline `3175107262` was created for commit `59e28a875ea8678a721b65c3f2cadae9d6787b6d` after correcting the `[verify]` rule.
- GitLab reports all three jobs failed with `failure_reason=ci_quota_exceeded`: `backend_unit_tests` (job `18802347477`), `verify_and_build_debug` (`18802347478`), and `release_build` (`18802347479`). This is infrastructure quota failure, not evidence of source compile/test failure and not a passing result.
- Pipeline: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3175107262
- No phone install/test, merge, or release was performed. Verification remains blocked until CI quota/runner access is available or an independent build environment is provided.


## Latest consolidated state after CI quota result
- Current source head before this documentation refresh: `ac5463c85fef6cb28dae9c82d17cda524d0527a3`.
- Code changes include atomic local restore/tombstone persistence, history-clear persistence feedback, sync preflight/transaction batching, encrypted vault buffer zeroization, and earlier workflow/checkpoint/security fixes.
- The `[verify]` trigger is now functional and created pipeline `3175107262`, but GitLab CI quota immediately failed the Android build, Worker tests, and release job before code execution. No source test result is available.
- External deployment/OAuth approval, live two-device sync/vault round-trip, actual WebView network-route proof, and native local GGUF inference remain open. Therefore this is not a build-only handoff.
