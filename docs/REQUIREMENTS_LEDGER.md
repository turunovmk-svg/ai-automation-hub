# AI Automation Hub — requirements ledger

Last reviewed: 2026-12-22  
Legend:
- **VERIFIED** — implementation and relevant verification evidence are available.
- **PARTIAL** — some implementation exists, but scope or integration is incomplete.
- **MISSING** — required implementation is known to be absent.
- **UNVERIFIED** — insufficient evidence to decide; never interpret as complete.

This is the authoritative ledger. Update the status only with exact file paths, branch/commit SHAs, test names/results, and the scope of verification. “Code exists” and “PR exists” alone do not mean end-to-end verification.

| ID | Requirement | Current evidence / location | Status | Evidence needed / next action |
|---|---|---|---|---|
| CORE-01 | One user-facing Android app; Llama Diagnostic is technical module only | `fix/usability-navigation-2026-12-17` app Gradle config; main `settings.gradle.kts` includes only `:app`; main manifest label was `Llama Diagnostic · AI Hub`; draft PR #15 proposes the single product label and removes the mismatched diagnostic APK workflow; PR #3 candidate includes `:llama-diagnostic` | PARTIAL | Reconcile module graph across candidate branches; confirm only intended launcher/app packaging |
| CORE-02 | Reproducible consolidated Android build | Main runs 48332147111 and 48332147316 failed on SHA `991d9fb1...`; job metadata has empty steps and log endpoint returned 404/BlobNotFound; root cause unknown. Branch e54491b reports assembleDebug success | UNVERIFIED | Inspect failure logs, reconcile branches, later run authorized CI on exact SHA |
| WF-01 | Deterministic workflow engine | ScriptEngine/ScriptRunner and workflow-step code on branches | PARTIAL | Inventory step types; unit/regression matrix and end-to-end workflow |
| WF-02 | Variables, conditions, loops, delays and notifications | Code and format documentation referenced in project history | PARTIAL | Validate editor→serialization→validator→runtime round-trip |
| WF-03 | Background schedules, locks and checkpoints | WorkManager/SQLite/lease/checkpoint code on branches | PARTIAL | Test process death, reboot, lock expiry, duplicate runs, cancellation and migrations |
| WF-04 | Execution history and recovery | SQLite/history/checkpoint work described in branches | PARTIAL | Verify success/failure/cancel/continue paths and no duplicate side effects |
| UI-01 | Polished Compose navigation and settings | Compose recovery and usability branches; PR #3 is open draft | PARTIAL | Reconcile branch, inspect all screens, later UI/device tests |
| UI-02 | Visual graph editor with correct edges/cycles | Graph/editor/validator branches | PARTIAL | Static audit then graph round-trip, invalid edge, cycle and render tests |
| AI-01 | AI provider configuration and workflow draft generation | HttpAiProvider/OpenAI-compatible endpoint work on branches | PARTIAL | Verify secrets, consent, malformed output, cancellation, failure recovery and UX |
| AI-02 | Autonomous plan→act→observe→verify→recover loop | Browser AI currently described as proposing one next action | PARTIAL | Implement/verify orchestration, bounded retries, stop conditions and proof of success |
| AI-03 | Local model integration | Local model ambitions exist; integrated adapter not confirmed | UNVERIFIED | Trace current modules/dependencies and test a target-compatible model only after build authorization |
| BR-01 | Browser uses user's manually authenticated session | Android System WebView and Browser Manager foundations | PARTIAL | Verify cookie/session behavior, profile boundaries and user-visible authorization |
| BR-02 | Browser safe actions, prompt-injection defense and origin-bound consent | PR #9 security changes described; branch-specific | PARTIAL | Reconcile with engine/graph branches and run regression tests |
| BR-03 | Browser profile isolation and file upload/download | Not proven in reviewed evidence | UNVERIFIED | Inspect current implementation; explicitly mark missing if absent |
| SEC-01 | SSRF/DNS/redirect/URL credential protections | e54491b and candidate PR #8/#9/related security branches; PR #8's IPv4-literal change is not in main | PARTIAL | Review final merged-equivalent code and run full URL/DNS regression suite later |
| SEC-02 | Sensitive HTTP header policy is consistent across editor/graph/backend/runtime | commit 7f1fd70 reports shared HeaderSecretValidator and 89 tests | PARTIAL | Confirm exact source ancestry and test coverage in candidate branch |
| SEC-03 | Secrets protected and never logged/exported | AES-GCM/Keystore foundation; sanitization work on branches | PARTIAL | Audit full lifecycle, backups, exports, exceptions, provider requests and crash/log paths |
| SEC-04 | Accessibility automation cannot type passwords or leak sensitive text | Security PR describes runtime/service enforcement | PARTIAL | Reconcile code, imported workflow validation, direct service calls and regression cases |
| ACC-01 | Account/authentication and cross-device sync/restore | Backend PR #12 says account API not deployed/end-to-end verified | UNVERIFIED | Specify contract, audit auth/storage, deploy only with authorization, end-to-end verification |
| INT-01 | Telegram search subscribed channels and save matching posts to Saved Messages with dedupe | User requirement from project history; current implementation not proven | UNVERIFIED | Map auth/API feasibility, search semantics, dedupe keys, safe save operation and tests |
| INT-02 | X/Twitter integration | Publisher/integration code exists on branches | PARTIAL | Verify current API/platform access, credentials, publishing confirmation and failure handling |
| INT-03 | TikTok integration | TikTok publisher/OAuth code mentioned in branches | PARTIAL | Verify supported API scope, auth flow, permissions and real end-to-end behavior |
| BE-01 | Cloudflare Worker/D1 queue/storage/idempotency/outbox | Backend commits/branches; PR #12 open | PARTIAL | Audit schema migration order, transaction/lease semantics, deploy config, type checks and HTTP tests |
| BE-02 | Account API and production backend deployment | PR #12 says not deployed/end-to-end verified | UNVERIFIED | Confirm target environment and credentials; no production mutation without explicit approval |
| CI-01 | CI quality gates provide trustworthy results | Main Android/backend workflows failed on SHA `991d9fb1...`; jobs had no recorded steps and logs could not be fetched (404); cause unverified. Draft PR #15 removes the separate diagnostic APK workflow because main does not include its module; PR #15 is not merged. Quality gate PR #1/#5 remain open | PARTIAL | Inspect logs/config, ensure failure is not masked, run on exact reviewed SHA when authorized |
| REL-01 | Signed release APK, install/update/data migration | No confirmed release artifact/device evidence | UNVERIFIED | Build after authorization, verify signature/install/upgrade and data retention |
| REL-02 | Real-device performance, reliability and UX | User target is POCO M5; no current final-device test evidence | UNVERIFIED | After APK exists, measure memory/heat/battery, background reliability, recovery and screen rendering |
| DOC-01 | Durable project memory and contributor/agent workflow | This ledger plus AGENTS/GOALS/BACKLOG/no-build plan and `docs/BRANCH_RECONCILIATION_2026-12-22.md` are on the docs branch | PARTIAL | Review and keep synchronized with source facts and later MiniS reports |

## Reconciliation update — 2026-12-22

- Repository branch API returned 40 branches. All names and selected HEAD SHAs are recorded in `docs/BRANCH_RECONCILIATION_2026-12-22.md`; full per-commit ancestry for every branch is not yet complete.
- Open PRs: #15, #14, #12, #9, #8, #7, #6, #5, #4, #3, #1. Multiple PRs are stacked. PR #3 is 250 commits ahead and 1 behind main; PR #4 is 60 ahead; PR #9 is 86 ahead of its feature base; PR #12 is 22 ahead and 1 behind its base. Do not merge these as independent PRs.
- Current PR #14 metadata says mergeable=true and its branch is 6 commits ahead/0 behind main. An earlier mergeable=false observation was stale/transient. Draft PR #15 is open/unmerged and proposes a narrow app-label/CI-workflow configuration correction.
- Main source inspection found a mismatch between the Compose compiler comment (1.5.14) and configured extension (1.5.10), a hardcoded sdk.dir=/opt/android-sdk entry in gradle.properties that needs investigation, and application label “Llama Diagnostic · AI Hub” which conflicts with the one-user-facing-app requirement. These are review findings; no source fix has been applied yet.
- PR #8 contains a candidate URLGuard IPv4-literal rejection plus tests; not present in main's inspected URLGuard snapshot. PR #3 and main disagree on whether :llama-diagnostic is an included Gradle module.
- The two main workflow runs failed on the same main SHA. Job metadata shows no recorded steps, and log retrieval returned 404/BlobNotFound. Exact root cause remains UNVERIFIED; no workflow was rerun.
- GitHub compare returned “No common ancestor” between main and 14 reviewed candidate branches, including several header-security, URLGuard, UI, graph, checkpoint and work branches. Other branches do compare to main, so repository history has multiple families. Never merge by branch name; inspect commit parents/tree and manually port only reviewed patches where ancestry is absent.
- Actions in this update: GitHub branch/PR inventory, compare metadata for 10 original open PRs plus selected branch ancestry checks, static read of main Gradle/settings/manifest/workflow/UrlGuard and candidate PR #3/#5/#8 files; prepared draft PR #15 with a narrow configuration patch; recorded no-common-ancestor findings. No build/test/CI/deploy/merge performed.

## Source/configuration patch status — 2026-12-22

Draft PR #15: https://github.com/turunovmk-svg/ai-automation-hub/pull/15  
Branch HEAD: `fe1b989ec8a473652ba1554878c79387086175f0`; base main SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. Current PR metadata: open, draft, unmerged, mergeable=true.

Proposed changes are limited to four paths:
- Remove `.github/workflows/build-llama-diagnostic.yml`, whose task and expected APK do not match the observed main module graph.
- Change launcher label to `@string/app_name` and define `AI Automation Hub`.
- Correct the misleading Compose compiler comment; the actual version remains unchanged.

The patch was read back from GitHub and its changed-file list/diff inspected. No build, tests, or CI were run. Compilation and the final local-model/module decision remain unverified. This does not establish that the app is buildable.

## Static source audit update — 2026-12-22

Detailed evidence is in [`docs/STATIC_SOURCE_AUDIT_2026-12-22.md`](STATIC_SOURCE_AUDIT_2026-12-22.md).

### Additional finding — persistent secret store initialization in WorkManager

- `AppSecrets` defaults to `InMemorySecretStore`; `MainActivity.onCreate()` is the only initialization call found in the inspected main paths. `ScriptRunnerWorker.doWork()` can run after reboot/process death without creating MainActivity and therefore can resolve secrets through the empty in-memory delegate.
- Proposed fix: [PR #19](https://github.com/turunovmk-svg/ai-automation-hub/pull/19), branch `fix/background-worker-secret-store-init-2026-12-22`, HEAD `83137763b264ebbdddb5e5894f0d2c0829833225`; initializes `AndroidSecretStore(applicationContext)` before workflow execution. One file changed, read-back verified, no tests/build/CI.
- PR #19 latest metadata reported `mergeable=false`, while compare says one commit ahead/zero behind. Exact reason unverified.

### Newly confirmed findings and isolated drafts

- Browser manual-action confirmation bypass: main `BrowserScreen.kt` called `executeBrowserRequest()` directly from the manual Fill/Click/Submit dialog, bypassing coordinator proxy/origin/navigation guards. Proposed fix: [PR #16](https://github.com/turunovmk-svg/ai-automation-hub/pull/16), branch `fix/browser-manual-action-confirmation-guard-2026-12-22`, HEAD `31b5a97137b411ea7831e65072d32efc6d114047`. Captures origin, URL, generation and routes through coordinator. Read-back verified; no tests/build/CI.
- Syntax-only URL validation gap: `AndroidScriptHost.openUrl()` checks `UrlGuard.checkSyntax()` then launches ACTION_VIEW, but main's syntax checker did not reject browser-special numeric IPv4 host spellings. Proposed fix: [PR #17](https://github.com/turunovmk-svg/ai-automation-hub/pull/17), branch `fix/p0-urlguard-noncanonical-ipv4-2026-12-22`, HEAD `73ca6762a03b44cafec8fb78f6ca2f6e98fe4d32`. Adds syntax-stage numeric-host rejection and regression tests. Read-back verified; no tests/build/CI.
- PR #18 adds runtime sensitive-header policy absent from main: Authorization/Proxy-Authorization must use whole-value Bearer secret placeholders; other sensitive headers must use whole-value secret/variable placeholders. The check is before substitution and network dispatch, with unit tests plus a ScriptEngine regression test authored. Branch HEAD `5389c3ca701d499afd524387e7fe45b739df89bf`; four files changed. Tests are not run.
- PRs #15, #16, #17 and #18 are all draft and unmerged. No source fix has been integrated into main.
- Inspected supporting foundations: HttpEngine manual redirects/DNS pinning/cross-origin header stripping, UrlGuard resolved-address checks, ScriptEngine step limits/cancellation/checkpoint validation/secret taint, Worker background setting and stop cancellation, BrowserScreen URL checks and user consent. These are static observations, not proof of complete correctness.
- Main test/build/CI verification remains 0%; no builds, tests, or workflow reruns have been launched. Full source audit estimate moves from 10–15% to approximately 15%; static configuration/source review estimate approximately 38%.

## New draft PR — sensitive HTTP headers

[PR #18](https://github.com/turunovmk-svg/ai-automation-hub/pull/18)  
Branch: `fix/p0-sensitive-http-header-policy-2026-12-22`  
HEAD: `5389c3ca701d499afd524387e7fe45b739df89bf`  
Changed files: `HeaderSecretValidator.kt`, `ScriptDefinition.kt`, `HeaderSecretValidatorTest.kt`, `ScriptEngineTest.kt`.

Reason: main's HTTP step had no runtime enforcement for sensitive header templates before substitution. The proposed policy is intentionally strict. Regression tests were added but not run; compatibility with existing workflows must be reviewed. Draft, unmerged, no build/CI.

### Additional graph-validation risk

- `ScriptGraphValidator.findCycle()` used recursive DFS despite support for workflows up to 10,000 steps and imported JSON up to 1,000,000 characters. A long linear graph risks JVM stack exhaustion. Draft [PR #20](https://github.com/turunovmk-svg/ai-automation-hub/pull/20) replaces recursion with iterative three-state DFS and adds a 12,000-step regression test. Two files changed; read-back/compare verified; no tests/build/CI. Latest PR metadata reported mergeable=false, reason unknown.

### Workflow import/export size and ambiguity guard — PR #21

- Main source `app/src/main/java/com/minis/aiautomationhub/script/ScriptTransfer.kt` (blob `966f459cd86930a8868a0ad8f3a253c87caed065`) parsed the outer transfer wrapper without a document-level limit or maximum script count. Per-script validation is capped at 1,000,000 characters, but the wrapper could allocate a larger Gson object graph before validating each entry.
- Duplicate valid script IDs were accepted in the returned list, leaving persistence behavior order-dependent.
- Draft [PR #21](https://github.com/turunovmk-svg/ai-automation-hub/pull/21), branch `fix/script-transfer-import-size-guard-2026-12-22`, HEAD `8919c048569fd8ecf8026f9294fcdbe06f1f896a`: caps import/export documents at 5,000,000 characters and 500 scripts, rejects duplicate valid IDs in wrapped imports, and adds four regression tests.
- Read-back verified; compare shows two commits ahead, zero behind, only `ScriptTransfer.kt` and `ScriptTransferTest.kt` changed. Tests/build/CI not run; import UI error handling remains unverified.

### Further findings — execution, graph and deployment configuration

- `ScriptRunner` has a per-script concurrent running map/atomic cancellation flag, validates checkpoint script identity and known step IDs, and fails closed if durable checkpoint persistence fails. Present in main but not runtime-tested.
- `ScheduleManager` bounds periodic intervals (15 minutes–7 days), uses unique WorkManager jobs and respects background-enabled setting. Reboot/cancellation/race behavior still needs tests.
- Visual graph construction explicitly materializes top-level steps and Condition branch children; semantic validation recursively inspects nested Condition, UserConfirmation, Loop and Foreach steps. This difference warrants a dedicated graph/editor/execution consistency pass; it is not yet a proven bug.
- `backend/worker/wrangler.toml` still contains `REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID`; backend deployment is not ready until the actual binding is configured and verified. Never guess or deploy with the placeholder.
- AndroidSecretStore uses Android Keystore AES-GCM and tracks failed decryptions, but key-loss recovery UX and corrupted-data edge cases remain unverified.

## Current draft PR inventory — refreshed 2026-12-22

- [#15 config/single-app label](https://github.com/turunovmk-svg/ai-automation-hub/pull/15)
- [#16 browser confirmation guard](https://github.com/turunovmk-svg/ai-automation-hub/pull/16)
- [#17 numeric IP URL guard](https://github.com/turunovmk-svg/ai-automation-hub/pull/17)
- [#18 sensitive HTTP header policy](https://github.com/turunovmk-svg/ai-automation-hub/pull/18)
- [#19 background secret-store initialization](https://github.com/turunovmk-svg/ai-automation-hub/pull/19)
- [#20 iterative graph cycle detection](https://github.com/turunovmk-svg/ai-automation-hub/pull/20)
- [#20 iterative graph cycle detection](https://github.com/turunovmk-svg/ai-automation-hub/pull/20)

All are draft and unmerged. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No tests/build/CI/deploy/merge were performed. At latest metadata refresh PRs #14–#21 reported mergeable=true; refresh flags and exact heads again before integration.

## Change log rule
Each ledger update should record:
- date;
- source branch and full SHA;
- exact files changed;
- commands actually run and exit codes;
- tests passed/failed/skipped;
- what remains unverified;
- next action and phase completion percentages.
