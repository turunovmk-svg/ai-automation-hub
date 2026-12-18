# AI Automation Hub — Current Requirements Ledger

Updated: 2026-12-18  
Active branch: `fix/usability-navigation-2026-12-17`

This file is the single current source for feature status. Historical implementation notes are preserved in `docs/archive/PROJECT_BACKLOG_HISTORY_2026-12-09.md`. A UI, class, commit, or old test report is not proof of runtime completion.

## Status definitions

- **PARTIAL** — some source implementation exists, but acceptance criteria or verification remain.
- **MISSING** — required functionality is not implemented in the active branch's tracked source.
- **UNVERIFIED** — source exists but runtime, provider, deployment, or device behavior has not been confirmed.
- **DONE** — all documented acceptance criteria have evidence. Do not use without evidence.

## User requirements

| ID | Requirement | Current status | Remaining acceptance work |
|---|---|---|---|
| UR-01 | One unified app, including diagnostic capabilities; no separate diagnostic app | PARTIAL | Confirm all useful diagnostic functions are integrated into `:app`; no detached module or broken navigation. |
| UR-02 | AI browser agent uses the user's manually authenticated browser session | PARTIAL / UNVERIFIED | Complete a safe plan–act–observe–verify loop; validate user session/profile boundaries, URL and SSRF policy, prompt-injection defenses, origin-bound write confirmations, secret redaction, navigation and failure recovery. Runtime behavior is unverified. |
| UR-03 | Natural-language request becomes an editable workflow | PARTIAL | Verify generated workflows are schema-validated, editable, deterministic when executed, and safely handle malformed or unsafe AI output. |
| UR-04 | Visual workflow/block editor suitable for both expert and beginner users | PARTIAL | Verify graph/editor/engine consistency, nested steps, mobile usability, explanations, error states and save/restore. |
| UR-05 | Workflow execution, schedules, history, cancellation and recovery | PARTIAL | Verify persistence, retries/cancellation, locks, recovery, error classification, truthful history and scheduling behavior. |
| UR-06 | Notes with timers/reminders | PARTIAL | Source now supports relative timers, date/time reminders, completion/reopen, overdue indication, editor length counters and notification scheduling/cancellation. Existing JSON fields remain backward-compatible; older records with only relative-minute data are labelled as legacy until edited. Still needs runtime verification of notification delivery, exact scheduling, reboot behavior and date/time picker UX. |
| UR-07 | Search subscribed Telegram channels by word/meaning, deduplicate, save matches to Saved Messages | MISSING | Implement a real user-session/MTProto flow, secure session storage, channel search, relevance/context, deduplication, and Saved Messages action. Do not misrepresent the Bot API as equivalent. |
| UR-08 | X/Twitter and TikTok integrations | PARTIAL / UNVERIFIED | Source paths exist; verify app registration, scopes, OAuth, live publication/upload, error handling and workflow integration. TikTok UI flow alone is not proof of working video publication. |
| UR-09 | Local/offline model support alongside remote providers | MISSING | Implement a maintainable provider interface and real on-device inference suitable for constrained Android memory; test cancellation, model lifecycle and memory pressure. Current HTTP AI provider is remote, not offline inference. |
| UR-10 | Account/settings, secure provider keys, sync/restore to another phone | PARTIAL / UNVERIFIED | Verify backend deployment, D1 migrations, secret configuration, auth, encrypted vault round trip, conflicts/tombstones, provider configuration sync and a two-device restore. |
| UR-11 | Professional, polished UI with impressive visible automation feedback | PARTIAL | Review all screens, empty/loading/error states, navigation, accessibility, visual hierarchy and real execution feedback. No device UX verification claimed. |
| UR-12 | Free-first, phone-only practical workflow | ONGOING CONSTRAINT | Avoid unnecessary paid services, subscriptions, laptop-only steps and accidental CI quota use; clearly identify unavoidable external account requirements. |
| UR-13 | Durable project continuity between ChatGPT and MiniS | PARTIAL | Maintain this ledger, source-of-truth docs, exact commit checkpoints and evidence/status boundaries; do not create competing status documents. |
| UR-14 | Future research candidates: Personal OS, UI UX Pro Max, Firecrawl, Microsoft AI Agents for Beginners | PLANNED | Evaluate after core functionality is stabilized; do not treat research candidates as implemented product features. |

## Additional source findings

- `app/src/main/java/com/minis/aiautomationhub/script/BrowserAutomation.kt` validates absolute HTTPS URLs, non-empty hosts, absence of embedded user-info and valid ports. Regression cases were added in `BrowserAutomationTest.kt`; tests were not run.
- `ShiftPlanRepository.kt` records audit events for key plan transitions and `ShiftScreen.kt` displays recent events. Persistence and UX are unverified.
- `app/src/main/java/com/minis/aiautomationhub/ui/NotesScreen.kt` and `script/NoteReminderWorker.kt` contain the current notes/reminder source. `NotesScreen.kt` now has absolute date/time reminders, task completion/reopen state, overdue state, and compact mobile actions; `AppNavigator.kt` passes the Activity context required by Android date/time dialogs. Source changes are not build-verified.
- `settings.gradle.kts` includes only `:app`. The historical `llama-diagnostic` module is not part of this branch; its existence in an archive does not mean local inference is integrated.
- `backend/worker/wrangler.toml` contains a placeholder D1 database ID. Deployment requires real configuration and migrations; do not commit secrets.

## Repository hygiene and CI

- Removed unused imports confirmed by static reference counts in `BackendClient.kt`, `TikTokPublisher.kt`, `ModelGson.kt`, `ScriptEngine.kt`, `ScriptTransfer.kt`, and multiple UI files. Compose `getValue` / `setValue` imports were preserved because delegated state uses compiler operator resolution.
- Removed redundant same-package imports from UI files and normalized the `StepEditDialog.kt` import block; no same-package import candidates were found in the reviewed script files.
- Normalized import ordering in the updated screens; fixed compressed callback formatting in `AppNavigator.kt`.
- Improved light-theme warning/error semantic colors in `DesignSystem.kt` to use darker foreground colors for stronger contrast, and made `HubTheme.kt` select typography through the active theme palette. Calculated contrast against white is approximately 6.80:1 for warning, 6.54:1 for error and 7.93:1 for the light-theme accent. This is a source-level correction, not a full WCAG audit across all text/background combinations.
- Removed the unused private `ScreenPlaceholder` function after confirming its only reference was its declaration in `AppNavigator.kt`.
- Removed the empty `debug {}` block from `app/build.gradle.kts`; debug uses Gradle's default configuration.
- `QUALITY_GATES.md` now distinguishes the intended checks from historical environment limitations; it no longer presents old tool failures as current status.
- APK build workflow `.github/workflows/build-apk.yml` is manual-dispatch only; pushes do not automatically trigger it.
- Android validation is on pull requests or manual dispatch. GitLab and CircleCI are gated by their respective settings.
- `.gitignore` excludes build artifacts, IDE state, local SDK configuration and signing/secrets files.
- Historical long-form entries remain in `docs/archive/` for traceability and are not current task instructions.

## Verification boundary

The earlier 2026-12-18 source-only cleanup was followed by a confirmed CircleCI manual debug build: pipeline #11 / job `android_debug_build` succeeded on commit `3dd57ee0f9dfc49b2d9fe6aa013744f90c9a08d5` in `fix/usability-navigation-2026-12-17` (`assembleDebug`, 5m 9s). This verifies APK compilation for that exact commit only; tests, runtime behavior, artifact checksum/size and device UX remain unverified. Later source commits are not included in that APK. Continue source review and safe code fixes without waiting for build logs. Do not report the product as complete until acceptance criteria and authorized verification are satisfied.

## Immediate next work

1. Continue source-only audit of the active branch for correctness, dead/duplicate code, unsafe behavior and misleading UI.
2. Fix confirmed issues directly and update this ledger with changed paths and evidence.
3. Review the browser agent's safety and runtime gaps, notes/reminder completeness, workflow persistence/recovery, and integrations.
4. Wait for explicit user authorization before any build/test/Gradle/device verification or merge/release.


## 2026-12-18 implementation checkpoint

- **Notes/reminders:** implemented source-level absolute date/time scheduling in addition to relative minutes, validation against past dates and conflicting reminder modes, completion/reopen state, overdue display, editor counters, and cancellation/rescheduling when status changes. Existing persisted JSON remains readable through default values for new fields. The screen now uses the shared status/header design system and Activity-backed date/time dialogs. Runtime scheduling and notification delivery remain **UNVERIFIED**.
- **Write/navigation safety:** `ScriptStep.HttpRequest` pauses for explicit approval before non-safe methods reach the network; `OpenUrl` requires approval before external navigation; mutating `AndroidAppAction` operations cannot bypass approval even if persisted with `requireConfirmation=false`. Prompts show only a safe origin or action/package and omit request bodies, headers, URL paths/queries and input values. Background execution checkpoints and waits rather than silently acting. Regression tests cover HTTP pre-send pause, URL origin redaction and Android approval bypass; not run.
- **Workflow preflight:** added `script/WorkflowPreflight.kt` for local static analysis of step count, HTTP/network steps, browser actions, Android actions, potential external writes, explicit confirmations (including HTTP writes), secret-reference count without returning names, empty workflows and structural validator errors. It produces step-numbered explanations without echoing URLs, request bodies or secret names. Integrated the report into scenario details and the workflow editor; both UI run entry points and the `ScriptRunner` execution boundary block execution when preflight reports blocking errors, including background/scheduled runs. Added `WorkflowPreflightTest.kt` coverage for empty workflows, POST risk and secret-name redaction. Tests were authored but not run; analyzer correctness and UI behavior remain **UNVERIFIED**.
- **Next product-quality work:** review every screen against the design system and phone constraints; improve consistent hierarchy, spacing, contrast, touch targets, empty/loading/error feedback, accessibility semantics and adaptive layouts. Do not call the design finished until each screen and state has been reviewed.
- **Remaining advanced differentiation candidates to implement and verify:** dry-run/step-by-step trace with input/output redaction; explainable failure recovery that proposes a diff and requires approval; workflow snapshots/rollback and deterministic replay; local-first model adapter after selecting a realistic Android inference runtime. These are roadmap candidates, not implemented features.
- **Current limits:** Telegram user-session search/save and actual offline model inference remain missing. Do not claim product superiority or feature parity without implementation evidence.

## 2026-12-18 CircleCI debug-build configuration checkpoint

- Reviewed the existing `.circleci/config.yml` at branch HEAD `0d9e81d1085920e7dd7dd8b4a1956598d1d2bb46`. The previous configuration had a backend-test job and an Android job that ran `testDebugUnitTest assembleDebug` together; the workflow was gated by a generic `run_verification` parameter and the Android job did not preserve the full Gradle log on a failed build.
- Updated `.circleci/config.yml` on `fix/usability-navigation-2026-12-17` to define a manual-only `run_debug_build` parameter defaulting to false, restrict the job to this branch, use one sequential Android job, verify JDK 17, use the repository Gradle Wrapper, and run only `./gradlew assembleDebug --no-daemon --stacktrace`.
- Added Gradle cache keys covering the wrapper properties, root build script, settings and app build script. The configuration prepares an artifact directory containing the full Gradle log, the APK when produced, its SHA-256 and metadata with the source commit/branch. The real Gradle exit status is restored after artifact upload so a failed build cannot appear successful.
- Configuration commits: `04cf5c961c2fabdf2719a60cad03ff7225fd4f31` (initial CI change) and `9ae0632b068604bb518bf320c8f969f8a15752ad` (preserve logs and propagate build result).
- **Not verified yet:** CircleCI config validation, image availability/JDK version in the live executor, actual CircleCI run, credit usage, artifact upload, APK generation and SHA-256. No CI run was triggered and no Gradle/build/test command was run during this change.
- **Next:** inspect the final config at GitHub; if CircleCI config validation is available without starting a build, validate it first. Then obtain explicit confirmation before starting the first paid-credit-consuming run, unless the user has already authorized that specific run.


## 2026-12-18 CircleCI static-audit follow-up

- Re-read the current .circleci/config.yml from the active branch before editing. No CircleCI tools are exposed in this ChatGPT tool session, so server-side status/credit/run inspection and CircleCI compiler validation could not be performed.
- Updated .circleci/config.yml in commit 673d73b118f10d48e2e869a36215c7b5e9f5ddcd to preserve Android/JDK setup output and its exit status, skip Gradle if setup fails, preserve Gradle's real exit status, and include setup/build logs and status metadata in diagnostic artifacts. This is a source change only.
- The workflow remains manual-only (run_debug_build: false by default), restricted to fix/usability-navigation-2026-12-17, and runs only assembleDebug. No build, tests, Gradle commands, or CircleCI pipeline were run.
- Official CircleCI guidance says circleci config validate can validate configuration without triggering a pipeline; see https://support.circleci.com/en/articles/15090477-how-to-validate-your-circleci-configuration and https://cli.circleci.com/reference/. The CLI/validator is not available in this session, so validation is still UNVERIFIED.
- Remaining checks: validate the edited YAML using CircleCI's validator; confirm the configured Docker image exists and its default Java matches JDK 17; then, only after separate authorization, trigger one controlled debug build and collect its run URL, credit usage, logs, APK and SHA-256.


## 2026-12-18 CircleCI setup determinism fix

- Re-reviewed the current CI config and fixed two concrete setup issues in commit 424256f5d42850d51e97ebc13797e66d73db2e17: (1) verify that `gradlew` exists as a file, then set its executable bit before invoking Gradle; (2) request both `platforms;android-34` and `build-tools;34.0.0` unconditionally through `sdkmanager`, instead of skipping installation of build-tools whenever the platform alone was already installed.
- This is a source-level correction only. No CircleCI validator, build, test, Gradle command, or pipeline was run. CircleCI integration remains unavailable in the current tool session, so server-side validation, executor image/JDK compatibility, credit usage and artifact results remain UNVERIFIED.


## 2026-12-18 CircleCI JDK selection correction

- Official CircleCI image documentation and the published image definition show that the Android convenience image includes multiple JDKs and selects a newer JDK by default; the current config's strict JDK 17 check could therefore fail even when JDK 17 is installed. References: https://circleci.com/developer/images/image/cimg/android and https://github.com/CircleCI-Public/cimg-android/blob/main/Dockerfile.template.
- Updated `.circleci/config.yml` in commit `09db0400f11692e79662eb6062661a6651a252ba` to explicitly select `/usr/lib/jvm/java-17-openjdk-amd64` and prepend its `bin` directory to `PATH` in both the setup and Gradle build steps, before checking/running Java.
- The configured image tag `cimg/android:2026.10.1` is documented as an available image tag; the image documentation also confirms that it contains Android SDK tooling. Availability is evidence from published docs, not a pull or runtime check.
- **Not verified:** the exact JDK 17 filesystem path inside the live container, CircleCI config validation, SDK manager behavior, build execution, artifact upload, credit consumption and APK hash. No build, tests, Gradle command, or pipeline was run.
- Next safe step: validate this exact branch config with `circleci config validate` using CircleCI CLI or its in-app/VS Code validator. This is a static check and does not start a workflow. Only after that should the first debug build be considered, subject to explicit authorization.


## 2026-12-18 CircleCI executor image tag correction

- Rechecked the official CircleCI Android image documentation. It currently demonstrates `cimg/android:2026.11`; the prior `cimg/android:2026.10.1` tag was not confirmed from the available official image page.
- Changed `.circleci/config.yml` to use the documented `cimg/android:2026.11` tag in commit `fd4aeb558ce62c95c59200ee67d38808689b5fcb`. The official image page documents the Android image and SDK tooling: https://circleci.com/developer/images/image/cimg/android.
- CircleCI's current changelog states that as of 2026-12-14, config validation warnings become hard failures. The intended static check should therefore include `circleci config validate --next` as well as the standard validator where supported: https://circleci.com/changelog/.
- No CircleCI validator is exposed in this session. No pipeline, build, tests or Gradle commands were run. The exact image pull, JDK 17 path, config compilation, credit use and APK output remain UNVERIFIED.


## 2026-12-18 CircleCI Android image security patch update

- Rechecked current CircleCI security guidance. The CircleCI response to CVE-2026-114938 states that `cimg/android:2026.11.3` and later include fixed JDK builds; the unqualified `2026.11` tag is listed as patched in place, but using the explicit `2026.11.3` tag makes the intended baseline clearer: https://discuss.circleci.com/t/circleci-response-to-cve-2026-114938-java4shell-openjdk-vulnerability/55015.
- Updated `.circleci/config.yml` to pin `cimg/android:2026.11.3` in commit `b45df40f80882c4197bb47e43da340605d09ff4f`.
- This is a source change only. The image was not pulled and no CircleCI validation, build, tests, Gradle command or pipeline was run. JDK 17's exact path in this image and the full config compilation remain UNVERIFIED.
- The next non-spending validation is `circleci config validate .circleci/config.yml` and `circleci config validate .circleci/config.yml --next`; the current CLI reference documents both flags. The CircleCI CLI/validator remains unavailable to this session.


## 2026-12-18 CircleCI JDK path hardening

- Static review found that the config hard-coded `/usr/lib/jvm/java-17-openjdk-amd64`. The official `cimg/android` image template uses Debian's versioned JDK directory naming (for example, `java-1.21.0-openjdk-amd64` for its default JDK), so the old JDK 17 path was not proven and could cause setup to fail.
- Replaced the fixed path in both setup and build steps with a guarded search for installed JDK 17 directories matching `java-17-openjdk-*` or `java-1.17.0-openjdk-*`. The job fails closed if neither candidate exists, rather than silently building on another JDK.
- Config change commit: `01b97acbcd68a3fcb074e213e1c03ec0034c77af`.
- Source-level only; no CircleCI config compilation, image pull, build, tests, Gradle commands, or pipeline run was performed. Confirm the selected path against the live `cimg/android:2026.11.3` image during authorized validation.
- Official references: https://github.com/CircleCI-Public/cimg-android/blob/main/Dockerfile.template and https://discuss.circleci.com/t/circleci-response-to-cve-2026-114938-java4shell-openjdk-vulnerability/55015.


## 2026-12-18 Cross-provider CI trigger audit

- Static audit found two additional automatic-trigger paths outside the manual-only CircleCI workflow:
  - `.github/workflows/android-validation.yml` ran compile and JVM unit tests on every pull request.
  - `.gitlab-ci.yml` allowed tag-triggered pipelines and tag-based automatic release packaging.
- GitHub Android validation is now `workflow_dispatch` only. GitLab pipeline admission now requires `RUN_VERIFICATION=true` or a commit message containing `[verify]`; tags alone no longer start a pipeline. GitLab release packaging is manual for branches and tags.
- Commits: GitHub workflow `e13a5a472f2c47bd846d42e955727b265f182e79`; GitLab config `704e4fcebcec63a3dddc40e185f04a8198c98120`.
- This is a source-level trigger review only. No GitHub Actions, GitLab pipeline, CircleCI pipeline, Gradle command, build, or tests were started. CI platform syntax/behavior remains unvalidated until authorized static validation is available.


## 2026-12-18 Manual GitHub APK fallback aligned with build-only policy

- Static review found that `.github/workflows/build-apk.yml` was manual-only but still ran `testDebugUnitTest lintDebug assembleDebug`, which conflicts with the current approved first-step policy of only `assembleDebug`.
- Updated it to run only `./gradlew :app:assembleDebug --no-daemon --stacktrace`, restrict the job to `fix/usability-navigation-2026-12-17`, and retain the real Gradle exit code while uploading the full build log and metadata even on failure. If an APK exists, the artifact includes the APK and SHA-256 checksum. Artifact retention is seven days.
- Commits: workflow policy update `4399c16dea66d6059779c06aa1cffa6607eadbcc`; diagnostics newline correction `56f03eb36d2e497bb84858eb87f963785d8aaf73`.
- No workflow, build, Gradle command, tests, lint, or pipeline was executed. This is static source editing only; GitHub Actions workflow validation remains pending.


## 2026-12-18 Manual workflow branch guard and deployment blocker review

- Added an explicit branch guard to `.github/workflows/android-validation.yml` so manual Android verification only runs on `fix/usability-navigation-2026-12-17`, matching the APK fallback and CircleCI scope. Commit: `d2011383636748fcaa51310f46640c11a215d2f0`.
- Static review confirmed that `backend/worker/wrangler.toml` still contains `database_id = "REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID"`. This is a real deployment blocker until a valid D1 database ID is supplied; do not substitute a guessed ID. Deployment and backend live behavior remain UNVERIFIED.
- Important GitHub Actions limitation: GitHub documents that a `workflow_dispatch` workflow must exist on the default branch to be manually triggered from the UI/API. These workflow edits are currently only on the work branch and must not be merged to the default branch without approval. Therefore, the manual GitHub workflows are source-configured but are not yet proven runnable through the UI while the no-merge restriction remains in force. Reference: https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows.
- No deployment, CI validation, workflow, build, test, lint, Gradle command, or pipeline was run.


## 2026-12-18 CircleCI compile failure fixes

- **Observed evidence:** CircleCI pipeline #3 on commit `16ea4c7f16df2340aedcf474b4f2c3a818120a8f` failed in `:app:compileDebugKotlin`; the compiler reported an unresolved `ID_PATTERN` reference in `script/ShiftPlanRepository.kt`, unresolved `activity` references in `ui/AppNavigator.kt`, an expression-body return error in `ui/NotesScreen.kt`, and an extra top-level closing brace in `ui/RoutesScreen.kt`. No APK was produced.
- **Source fixes committed on the existing work branch (not main):**
  - `a6abf033222330d42331fb44924490b281b2b535` — add the repository-scoped ID validation pattern used by the audit-trail reader.
  - `0fc0f154546d39a299431bc7d93f1fad33819430` — pass the Activity-backed context through tablet/phone layouts to ScreenContent.
  - `69379b25f645669e438a7034cbf98713c5a61146` — change the notes store loader to a block body so early return is valid Kotlin.
  - `1920ffdac0e3c50081d26df873d0a465b34e07b5` — remove the extra closing brace at the end of RoutesScreen.
- **Verification status:** these edits are source-level only until a new manual CircleCI debug APK build succeeds. No tests were added or run in this correction cycle; no merge or release was performed.


## 2026-12-18 Global zero-paid-tools policy

- **User requirement:** all tools and services used for AI Automation Hub and project work must be free or have a usable free tier/allowance.
- Do not buy credits, subscribe, enable paid add-ons, or enable automatic wallet reload without explicit user approval.
- Prefer connected GitHub capabilities and other already-available free integrations over metered browser automation.
- Before adopting a service, document its free-tier limits, relevant quotas, and any payment-card requirement; do not imply a free tier is unlimited.
- When a free quota is exhausted or a tool requires payment, stop that operation and look for a free alternative instead of spending money.
- Prefer deterministic local code and optional local models where feasible; paid AI/API use must never be a hard dependency for core app workflows.
- Apply this policy to CI/build services too: use free allowances only and check current quota/limits before starting expensive or repeated jobs.


## 2026-12-18 Consolidated follow-up after CircleCI build

- **Confirmed build evidence:** CircleCI pipeline #11 succeeded on branch `fix/usability-navigation-2026-12-17`, commit `3dd57ee0f9dfc49b2d9fe6aa013744f90c9a08d5`, workflow `manual_debug_build`, job `android_debug_build`, running `assembleDebug` only (no tests). Pipeline: https://app.circleci.com/pipelines/github/turunovmk-svg/ai-automation-hub/11. Artifacts listed by the successful job: `app-debug.apk`, `app-debug.apk.sha256`, `apk-metadata.txt`, `assembleDebug.log`, `android-setup.log`, `setup-metadata.txt`. APK size and checksum value have not been read; do not claim them verified. The current branch contains later source commits, so this APK does not include subsequent changes.
- **New security fix committed:** `4f0172565739ee77d1037f80aca6db8321e29946` updates `app/src/main/java/com/minis/aiautomationhub/ui/BrowserScreen.kt`. AI actions already approved by the user now require the same HTTPS origin, exact URL and exact page-generation value at execution time; stale/missing confirmation bindings fail closed. This adds defense-in-depth at the coordinator boundary by repeating the document-binding check; source review also found that the downstream execution helper already checks the exact URL and generation immediately before JavaScript execution. Therefore this is hardening, not a proven exploitable defect. No tests/build were run after this patch; the fix is **source-level, not runtime-verified**.
- **Browser subsystem static audit:** the active branch uses Android System WebView, disables file/content access and native JS bridges, rejects non-HTTP(S) navigation, validates top-level and subresource targets, uses a local CONNECT proxy with DNS/IP pinning checks, rejects TLS certificate errors, and gates mutating browser operations on confirmation. The AI page flow is consent-gated and capped at eight actions, with read-after-action verification. These are source-level findings, not proof of device/network correctness. Remaining gaps include runtime validation of proxy behavior on the target Android/WebView version, browser profile/cookie isolation, resilient DOM observation and file upload/download support.
- **Notes/reminders static audit:** local persistence, relative and absolute reminders, unique WorkManager jobs, notification tap routing to Notes, completion/reopen, edit and delete/cancel paths are present. Notification delivery, exact timing under Android battery restrictions, reboot behavior and legacy-note migration remain **UNVERIFIED**.
- **Known deployment blocker remains:** `backend/worker/wrangler.toml` contains `database_id = "REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID"`. Do not guess a database ID or deploy until the real D1 resource is configured and migrations are reviewed. Backend auth, encrypted vault round trip and two-device sync remain unverified.
- **Current constraints:** no paid/metered browser automation used for this audit; no tests, Gradle commands, new build, deployment, device test, merge or release performed in this follow-up. Keep all tool usage within free allowances. Do not merge to `main`.
- **Next sequence:** (1) use free GitHub-connected capabilities to inspect CI/artifact metadata where available; do not spend browser credits merely to read CircleCI artifacts; (2) source-audit the remaining execution/security and integration code, fixing only concrete defects; (3) refresh the requirements ledger with exact changed paths and verification boundaries; (4) request permission before any new build/test run, and first confirm the service's free quota.
