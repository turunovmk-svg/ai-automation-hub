# AI Automation Hub — Project Status / Shared Handoff

> **Current-status pointer:** This file records product goals and working rules, but detailed implementation status belongs in `PROJECT_BACKLOG.md`. The active branch for the current source-only work is `fix/usability-navigation-2026-12-17`; current HEAD is not evidence of build/test success.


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

---

## Historical journal — not current repository status

Everything below this heading is a retained 2026-12-09 snapshot. Branch names, SHAs, CI quotas, pipeline IDs, implementation claims and “next step” instructions are historical and must not be used as current instructions. Current feature status is in `PROJECT_BACKLOG.md`; current document roles are in `PROJECT_DOCS_INDEX.md`. The detailed entries are kept to preserve audit history and prior findings, not because they describe the current branch.

## Historical repository state (verified 2026-12-09)
- GitLab project: https://gitlab.com/turunovmk-svg/ai-automation-hub (project ID 89953405; private).
- Active branch: work/recover-local-progress.
- Latest source checkpoint before this documentation refresh: 38372b2484f8ec4af0e891eb3c6801e18588b937; this documentation commit will advance the branch.
- Latest pipeline on the active branch: 3174239505, status skipped by [skip ci]. No build/tests have run for the current source changes.
- Last known green baseline is pipeline #360 / ID 3173659473 at the older SHA 9772cfc3b36780c5211b56e313cdc0638eabee5f (unit tests and debug APK passed there). That result does not verify the current source.
- CI quota has been exhausted on recent attempts. Keep intermediate commits skipped and do not trigger another pipeline until the implementation pass is complete and a viable quota/runner is available.
- No phone testing, merge, deployment, or release has been performed.

## Recent implementation summary (source-only unless explicitly noted)
- Workflow editor: editable nested Condition/confirmation branches and Loop/Foreach bodies; expanded step catalog; recursive nested-step persistence; version overflow guard; run-state completion reporting.
- Workflow safety: recursive validation of nested steps, URL policy, inline HTTP credentials and duplicate IDs; malformed validation fails closed at UI and runner boundaries.
- HTTP engine: validated DNS addresses are passed to OkHttp through a pinned resolver per request hop; redirects are manually revalidated; cancellation and retry restrictions are present in source.
- Browser Manager: authenticated WebView session, page reading, selector actions, explicit confirmation for mutating browser operations, intercepted request URL/DNS checks. WebView does not pin its socket destination; this remains a P0 security limitation.
- Backend: fail-closed AUTH_SECRET check, account rate limiting, workflow tombstones/conflict handling, and a ciphertext-only encrypted-vault API plus D1 migration.
- Android vault: PBKDF2-HMAC-SHA256 + AES-256-GCM client codec, authenticated version metadata, bounded passphrase, strict allowlisted bundle, and manual upload/restore UI with explicit overwrite confirmations. This is not deployed or runtime-verified.
- Regression tests have been added for these changes but have not been executed. Do not describe them as passing.

## Confirmed gaps / security risks
- No current build/test proof. Latest pipeline was skipped; source compilation and tests after the recent edits remain unverified.
- Browser Manager P0: WebView URL/DNS checks are defense-in-depth only; they do not pin the actual WebView socket destination. Comprehensive prompt-injection defense and browser-session isolation still need review.
- Deployment not verified: Worker requires a real D1 database ID, AUTH_SECRET (at least 32 bytes), and migrations 0001–0003; no deployment or migration was run. The Android client must be configured with the actual HTTPS Worker URL.
- Social integrations: X/TikTok OAuth and in-app publishing flows are not implemented; current rows describe manual tokens as unverified.
- Encrypted vault: client code/API is present in source, but it needs JVM tests, Worker typecheck/integration tests, a deployed D1 migration and a two-device test. Forgotten vault passphrases are not recoverable; no passphrase or plaintext secret is sent to the Worker by design.
- Sync end-to-end: workflow tombstones/conflicts and encrypted vault need integration tests; no claim of cross-device behavior is verified yet.
- Use https://github.com/nextlevelbuilder/ui-ux-pro-max-skill during the final UI-polish stage; improve existing Compose screens rather than rewriting the app.

## Instructions for MiniS
1. Read this file and the relevant audit/backlog before inspecting or changing code.
2. Report exact branch, HEAD, file paths, evidence, and whether a claim is verified.
3. Do not switch branches or overwrite ChatGPT changes independently.
4. If the local checkout differs from GitLab, report the mismatch; do not reset it.
5. Do not claim completion without test/build evidence. No phone test until ready; no merge/release without approval.


## Active implementation pass (2026-12-09)
- Pipeline #369 (ID 3173728613, SHA 777edf2ba5cab0c2a3bedfdab8f0277e1c190abf) was canceled to avoid spending CI on an intermediate build. No build has been run for that SHA.
- Current work is code-first: review HTTP redirect behavior and SSRF validation; add JVM regression tests; audit the editor, browser, backend, and integrations before the one planned full verification run.
- HTTP engine review found redirects were handled inside an inline `use` lambda with `continue`, which is incompatible with the repository's Kotlin compiler level; it also reused authorization/cookie headers across redirected hosts and did not apply normal 301/302/303 method semantics. Fixes are in progress and must be verified by the final CI run.


## Additional implementation findings (2026-12-09)
- HTTP redirects now use an outer loop (compatible with Kotlin 1.9), strip Authorization/Cookie/Proxy-Authorization when origin changes, revalidate the target on the next hop, and apply POST/303 redirect method rules. Regression tests for UrlGuard were added; verification is still pending.
- Backend client previously captured the base URL only once, followed redirects by default, accepted unvalidated URLs, had unbounded response reads, and synced only step counts while creating empty remote placeholders. These behaviors are being corrected; real cross-device sync still requires a compatible deployed backend API.


## Browser Manager foundation (2026-12-09)
- Added a dedicated Browser Manager route reachable from Integrations, with a WebView, manual login/navigation, read-only page-text extraction, HTTP(S)-only top-level navigation, disabled file/content access, mixed-content blocking, safe browsing, and explicit session-clear confirmation.
- This is **not yet full workflow browser automation**: no selector-based click/fill/submit executor is exposed to ScriptStep, and session isolation needs review. Do not mark the mandatory browser automation feature complete.

- Browser Manager now supports manually initiated CSS-selector field filling and click/form-submit actions; click and submit require a confirmation dialog. This remains a user-driven browser tool, not yet a ScriptStep-backed automation executor. Validate selector handling, page behavior, and WebView session isolation in the eventual full test pass.

- Added JVM tests for HTTP cancellation, local-host blocking, private DNS results, empty DNS responses, and safe handling of address-checker exceptions. Backend requests now also reject previously stored non-HTTPS URLs at request time, not only when users change the setting.

- Local script saves no longer spawn untracked network threads or upload incomplete metadata in the background. Sync is explicitly user-triggered and transfers full script definitions.
- Integrations now has an HTTPS-only backend URL field with validation and clear messaging that a compatible deployed backend is required; this app does not magically provision its own cloud server.

- Settings now writes the requested background-execution toggle value instead of blindly inverting a stored preference. Account status is no longer hardcoded; successful login updates UI state, sync is disabled while logged out, and an explicit logout clears the stored backend token without deleting local workflows.

- HTTP redirect handling now strips generic credential-like headers on origin changes, handles only standard redirect status codes, and appends query parameters before URL fragments. A local-server regression test asserts Authorization is not forwarded across hosts; all tests remain unexecuted until the planned final verification pass.

- Final HTTP review bounded all timeouts to 5 minutes and supports empty POST/PUT/PATCH-style request bodies. Reserved IPv4/IPv6 ranges were tightened; regression tests include documentation and benchmarking addresses.

- Integration checks now have real user-triggered Telegram getMe and AI-endpoint probes executed off the UI thread. Telegram is only marked connected when HTTP 200 contains an explicit JSON `"ok": true`; merely storing a token no longer paints it as connected.

- Integrations screen now lists X/Twitter, TikTok, and Mastodon credential slots without falsely marking them connected. These are not full OAuth/social publishing integrations yet; current supported path is secret storage plus the configurable HTTP workflow step, subject to each provider's API permissions. AI key status follows the configured secret name rather than hardcoding AI_API_KEY.

- Script execution now clamps imported delay, loop count, collection input, retry count and retry delay. HTTP retries are limited to five and occur only for network failures, HTTP 429, and 5xx; ordinary 4xx responses are not retried. Added regression tests for retry bounds and client-error behavior.


## CI quota status (2026-12-09)
- Pipeline #383 / ID `3173759250`, SHA `9ffa1ef38c1289bf8cd3e834e0e744a40e6904a1`: both `verify_and_build_debug` and `release_build` failed before runner start with `ci_quota_exceeded`; duration is null, so no compilation/tests ran. Do not trigger more pipelines until quota is available or a different free runner is deliberately selected.
- Future intermediate commits must include `[skip ci]`; the intended final test + debug APK verification should be a single run, when an eligible runner is available.
- Latest code includes unverified changes to HTTP DNS pinning/redirect handling, backend sync, Browser Manager UI foundation, integration checks, workflow retry limits, and new JVM regression tests. Do not claim these compile or pass tests yet.

- Browser automation is now being wired into the actual workflow model: a new serializable BrowserAction step supports read-text/fill/click/submit, routes execution through an active Browser Manager bridge, stores page text in a named variable, and requires the existing confirmation handler for every write/action. Core integration and end-to-end compile/tests remain unverified due CI quota exhaustion.

- Browser Manager now registers a live WebView executor and can run saved workflows from the browser screen. BrowserAction steps read page text into a named variable and can fill/click/submit only after an explicit run-time confirmation; the executor is unavailable when the browser screen is closed and times out after 30 seconds. This implementation is unverified until CI quota is available.

- Browser session clearing now waits for the asynchronous cookie-removal callback before reporting completion and prevents duplicate clear requests. Added a serialization round-trip regression test for the new BrowserAction workflow step. Changes are committed with CI skipped deliberately to conserve exhausted runner quota; compile/tests remain unverified.

- Browser Manager now validates the initial address and clicked HTTP(S) links/redirects using UrlGuard syntax rules plus DNS-resolved address checks on an IO dispatcher, blocking private/reserved destinations before navigation. This is a defense-in-depth check, not network-layer DNS pinning; WebView still does not provide the same connection-pinning guarantee as HttpEngine.

- Static source audit found and removed a compile blocker in IntegrationsScreen: a local `context` declaration shadowed the function parameter, alongside unused BackendClient/ScriptRepository locals. This is fixed in source but not compiled because GitLab runner quota is exhausted.

- Added a second WebView main-frame request guard for navigation paths that may not trigger shouldOverrideUrlLoading (such as form POST/redirect behavior). It rejects blocked destinations with a no-store 403 response; non-main-frame resources are left alone to avoid excessive DNS checks. This remains best-effort because WebView does not expose socket-level DNS pinning.

- Added an initial deployable Cloudflare Worker + D1 backend API (registration/login, per-user workflow sync, bounded payloads, PBKDF2 password hashing, expiring signed tokens, prepared statements) and deployment instructions. It currently syncs workflows only; encrypted cross-device settings/secrets are still unimplemented. Worker deployment and Android registration wiring remain pending; no CI run was started.

- Account UI now supports switching between login and registration, validates the Worker username/password policy, masks the password field, and clears the password after success. This connects the app to the new Cloudflare registration endpoint; compile and end-to-end backend behavior remain unverified.

- Account session summary now reflects whether an HTTPS backend endpoint is actually configured instead of always reporting “not configured”.

- Fixed a concrete Android/backend contract mismatch: `BackendClient.saveScript()` now sends the `{script: ...}` envelope required by the Worker endpoint. Removed wildcard `Access-Control-Allow-Origin: *`; this native app API does not need browser CORS. These source changes are not yet compiled or exercised against a deployed Worker.

- Added D1-backed rate limiting for account login and registration (10 requests per hashed source IP per 15-minute bucket) and schema migration. The raw IP is not persisted. Edge-level rate limiting is still recommended; this has not been deployed or tested against Cloudflare D1.

- Fixed a real workflow-editor usability defect: newly added blocks now immediately open `StepEditDialog`, so users can configure their URL, method, variables, notification text, conditions, and browser action instead of silently keeping placeholder defaults. This is source-only until final build/tests.


## Code-first continuation — 2026-12-09 09:14 UTC
- Latest branch HEAD before this documentation update: 6f020f49012421c8de82b940321f0b560480cc72 (work/recover-local-progress).
- Additional fixes: Android single-script save payload matches Worker {script: ...} contract; wildcard CORS removed from the native API; account login/register endpoints have D1-backed IP-hash rate limits; newly added editor blocks immediately open their property editor.
- No pipeline was launched. Current source is not compile/test verified. Last known quota blocker: pipeline #383 failed before runner start with ci_quota_exceeded; do not run another pipeline until implementation audit is ready and a viable runner is available.
- Worker deployment still requires a real D1 database ID, AUTH_SECRET, migration, and HTTPS deployment. Android currently synchronizes workflows only; encrypted cross-device settings/secrets sync is not implemented. X/TikTok full OAuth and publishing are not implemented. WebView DNS validation is best-effort and does not pin WebView sockets.
- Editor improvement fixes the default-placeholder trap, but UI still needs a final audit for editing existing steps in graph mode, fresh script list state, and end-to-end execution behavior.

- Hardened Worker request parsing to enforce the 1 MB cap while streaming the body, before buffering the full payload; this protects unauthenticated login/registration endpoints from oversized chunked bodies. Worker typecheck/runtime remains unverified.

- Fixed two editor navigation/state defects found during source audit: (1) creating a workflow from the empty Routes screen now reinitializes the editor when the parent supplies the newly created script; (2) the script selector refreshes after saves, and tapping a graph node now opens its property editor unless the user is actively connecting ports. These are not yet build-verified.

- Workflow persistence now guarantees every saved edit increments the script version when the caller did not already do so. This includes graph layout changes, which previously could retain the same version and be ignored by the backend's version-aware sync merge.


## Browser request-policy follow-up — 2026-12-09 09:16 UTC
- Branch HEAD: `4761125c5dd67e560c1a42cb0e9313c85be10374`.
- Security review found the WebView request interceptor skipped every non-main-frame request, leaving subresources and page fetch/XHR requests outside the explicit URL/DNS policy. Updated `BrowserScreen.kt` to validate intercepted HTTP(S) requests regardless of frame and return a no-store 403 for blocked/non-HTTP(S) requests. This is defense-in-depth only: WebView still does not pin the checked DNS answers to the actual socket, and runtime compatibility/performance is unverified.
- Commit: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/commit/4761125c5dd67e560c1a42cb0e9313c85be10374
- No pipeline started (`[skip ci]`); do not treat as compiled/tested. Continue static audit, then one consolidated verification attempt when a free runner is available.


## Browser action result handling — 2026-12-09 09:22 UTC
- Source audit found a correctness bug in Browser Manager: when WebView `evaluateJavascript` returned null (including page-side JS exceptions such as invalid CSS selectors), the decoder produced a normal-looking message and the action could be reported as successful. Updated the decoder to return an explicit error for missing/unparseable results so `executeBrowserRequest` fails closed.
- Commit: `19a0d5d226c0e4206ffe9b4caa892c854465e445` (source only, `[skip ci]`). No compilation/runtime verification due CI quota; continue audit.


## Notification privacy hardening — 2026-12-09
- Background workflow confirmation notifications no longer display the workflow name or user-defined confirmation prompt on the lock screen. The notification now uses generic text and opens the app for details, reducing accidental disclosure of private workflow context.
- Source change only; no build/test or phone test. Latest expected source checkpoint is this commit; CI remains intentionally skipped due quota exhaustion.


## Script engine exception containment — 2026-12-09
- Added a final exception boundary in `ScriptEngine.execute`: unexpected adapter/host exceptions are converted to a recorded `FAILED` result with a stable error code, and exception text is not copied into logs where it could contain secrets. Cancellation and explicit confirmation paths retain their dedicated handling.
- Source only; compilation and tests remain unverified; CI skipped due quota.


## Encrypted workflow checkpoints — 2026-12-09
- Audit found execution checkpoints were serialized to ordinary private SharedPreferences, including runtime variables that can contain secret-derived values. `ScriptRunner` now stores checkpoint JSON in Keystore-backed `SecurePreferences`; synchronous commit/remove semantics are preserved for checkpoint transitions. Added sync write/remove methods to the secure preferences wrapper.
- Migration note: pre-existing plaintext checkpoints under `ai_automation_hub_checkpoints` are no longer read; a pending old checkpoint may need the workflow to restart rather than resume. Old plaintext entries are not automatically deleted in this change and should be considered for a safe cleanup migration.
- Source-only; no build/tests or phone test. CI remains skipped due quota.

- Follow-up in `ScriptRunner`: added a one-time migration of legacy `cp_*` checkpoint values. Each is removed from the old plaintext preference file only after an encrypted copy exists or is durably written, preserving resumability where possible.


## Secret-taint checkpoint continuity — 2026-12-09
- Found a resume-path confidentiality gap: the engine tracks variables derived from secrets for output masking, but the taint set was not part of execution checkpoints. A resumed run could therefore lose masking for a previously tainted variable. Added `secretDerivedVariables` to checkpoint serialization and a backward-compatible state checkpoint callback; `ScriptRunner` persists it encrypted and `ScriptEngine` restores it before continuing.
- Existing checkpoints without this field deserialize to an empty set; this cannot reconstruct historical taint metadata. Source-only; no build/test run, CI quota remains blocked.


## URL parser error sanitization — 2026-12-09
- `UrlGuard.checkSyntax` previously echoed `URI` parser exception text for malformed URLs. Parser diagnostics may contain fragments of user-provided URLs and query values, so the guard now returns the generic `Invalid URL syntax` error. Added a regression assertion that a token-like input is not reflected in the error. Source-only; tests not executed.


## HTTP error-history redaction — 2026-12-09
- HTTP step failures previously propagated arbitrary `HttpResult.errorMessage` values into `ScriptExecutionException` or the persisted execution log when errors were ignored. Since transport implementations may include sensitive request details, these outputs now retain only status and a generic failure description. Added a regression test using a token-like transport error. Source-only; tests not run.


## HTTP response variable tainting — 2026-12-09
- HTTP response bodies and extracted JSON fields are now marked sensitive for log masking by default; values remain available to workflow logic. Added regression coverage for a response containing an `access_token`, followed by a log step. Tests not run; CI skipped due quota.


## AI provider error redaction — 2026-12-09
- AI provider failures no longer include arbitrary transport exception text, provider error response bodies, or parser exception messages in user-visible errors. This prevents accidental exposure of echoed prompts and sensitive response details. Source change only; tests/build not run.


## Browser page data redaction — 2026-12-09
- Text read from authenticated browser pages is now marked sensitive when stored in a workflow variable, so later log steps mask it. Browser action failures and host failure details for notification/launch/open-url no longer propagate arbitrary messages into execution errors. Confirmation prompts mask selector substitutions. Regression test added; not executed.


## Backend/import parser error confidentiality — 2026-12-09
- Failed backend HTTP response bodies are no longer exposed via BackendResponse; invalid auth payloads no longer return raw bodies. JSON-path and workflow-import parse errors no longer echo parser exception details, and account UI catches use generic network/configuration guidance. Regression tests added for sensitive input echoing. Not executed.


## HTTP ToolResult body exposure — 2026-12-09
- Successful HTTP bodies are no longer copied into `ToolResult.output`, because `ExecutionResult.toolResults` may be surfaced to consumers independently of log masking. Only a short status/length summary is returned; workflow data remains available through explicitly configured response variables, which are taint-marked. Test expectation updated; not run.


## Checkpoint secret-taint regression — 2026-12-09
- Expanded checkpoint serialization coverage for `secretDerivedVariables` and added a resume regression that restores a token-derived variable and asserts logs still show `***`. Test source added; not executed.


## Continuation handoff — 2026-12-09 09:44 UTC
- Active branch: `work/recover-local-progress`.
- Latest code HEAD before this handoff update: `8e4ea9d36c5b64353938b8d75ff77ab5f73e9af7`.
- `8976aa96666c73a3c747b3c8c3dda77423b7831b`: fixed stale secret-taint state when a variable is reassigned; added a JVM regression test proving a public replacement value becomes visible in logs without exposing the earlier HTTP token.
- `8e4ea9d36c5b64353938b8d75ff77ab5f73e9af7`: implemented the previously missing row rendering in `commonIndexBlock`; it now displays supplied items, status, step count, empty state, and invokes `onScriptClick` when a row is tapped. Before this change the component rendered only its heading, so scenario/account/history lists passed to it were invisible.
- Verified through GitLab after each commit that the branch HEAD and edited source/test contents match the intended changes.
- **Not verified:** no tests or Android build have run for these commits. They use `[skip ci]` to avoid spending CI on intermediate changes; do not infer compilation or runtime success.
- Next: continue code-first audit of editor save validation, account/settings actions, browser automation/session isolation, backend sync semantics, and compile-sensitive Compose changes. Perform one consolidated test + debug build only after the implementation pass is ready. No phone testing, merge, or release before explicit approval.


## Continuation handoff — 2026-12-09 09:45 UTC
- Active branch: `work/recover-local-progress`; latest code HEAD before this handoff update: `5fbef92c9797220183066d185a2e64cc2f5a8df2`.
- `7cdc79154c1b6f024535271a6e94220102bc557b`: Account screen's history cleanup entry is now clickable and asks for confirmation; wording explicitly says scripts, secrets, and settings remain intact. It calls the existing callback that clears execution history only.
- `ffb22272f7182778c77c0556b1876c850afb21e8`: HTTP step editor now validates method against GET/POST/PUT/PATCH/DELETE/HEAD/OPTIONS and requires an HTTP(S) URL before saving; invalid input displays a visible validation message rather than silently falling back to GET.
- `5fbef92c9797220183066d185a2e64cc2f5a8df2`: HTTP editor blocks literal values in sensitive headers (Authorization, Cookie, API-key/token/secret/password-like headers) and instructs users to reference `{{secret:NAME}}` or `{{var}}`, reducing accidental credential persistence inside script JSON.
- Pipeline for `5fbef92c` is explicitly **skipped** (pipeline ID 3174005513); no tests/build were run for these commits. UI syntax and runtime remain unverified until the consolidated final CI pass.
- Also in this pass: `8976aa96` fixed stale secret-taint state on reassignment; `8e4ea9d3` made `commonIndexBlock` render interactive rows and empty states instead of only headings.
- Next: audit remaining editor types and nested-step UX, inspect Browser Manager session/selector handling, and check backend sync conflict/deletion semantics before consolidated tests/build. No phone testing, merge, or release before explicit approval.


## Continuation handoff — 2026-12-09 09:46 UTC
- Active branch: `work/recover-local-progress`; latest verified HEAD before this handoff update: `6bc032d61d3ea3a82c46729e806977d52d203061`.
- Added `StepEditDialogSecurityTest.kt` with JVM regression tests for case-insensitive sensitive-header detection and acceptance of `{{secret:NAME}}` / `{{var}}` placeholders. The helper symbols are internal for testing. The test file and source guard are present at the branch HEAD.
- Static browser audit: workflow BrowserAction write operations already invoke the run-time confirmation handler; the executor is only registered while Browser Manager is open and has a 30-second timeout. WebView URL/DNS checks remain defense-in-depth only, not socket-level DNS pinning; browser session isolation and prompt-injection handling still require further review.
- Latest edits remain uncompiled/unexecuted. Intermediate commits intentionally use `[skip ci]`; do not spend the exhausted CI quota on these edits. Continue static review and collect all pending changes for one final verification attempt only when implementation is ready.


## Continuation handoff — 2026-12-09 09:48 UTC
- Active branch: `work/recover-local-progress`; latest verified code HEAD: `348ed09b1373fccf50ab5d30d6db6289bbbfe6b3`.
- New security finding addressed: even though the current HTTP editor blocks hard-coded sensitive headers, older workflows can still contain inline credentials and the sync payload includes complete workflow definitions. `BackendClient.sync()` and single-script `saveScript()` now refuse to upload workflows when nested HTTP header maps contain literal values for Authorization/Cookie/API-key/token/secret/password-like headers. The error tells the user to replace them with `{{secret:NAME}}` or `{{var}}`. This check walks nested lists/maps so it also covers steps inside loops/conditions.
- Added JVM tests for detecting literal credentials, allowing supported placeholders, nested workflow detection, and ordinary headers. Verified through GitLab that the helper, both upload guards, and tests are present at HEAD.
- Limits: this check intentionally focuses on HTTP header values; it cannot prove that arbitrary request bodies or URL query strings do not contain secrets. It does not implement encrypted cross-device secret synchronization.
- Build/tests remain unverified; this commit uses `[skip ci]` to conserve the exhausted GitLab CI quota. Continue static review of sync conflict/deletion semantics and the editor's remaining step types before final consolidated verification. No phone testing, merge, or release without explicit approval.


## Continuation handoff — 2026-12-09 09:49 UTC
- Active branch: `work/recover-local-progress`; latest verified code HEAD: `94ec6754ac8d024b2dbc199cba267b111cd934e2`.
- Extended HTTP editor URL validation: requires a syntactically valid HTTP(S) URI with a host, rejects user-info credentials, and blocks literal values in common credential query parameters (token/API key/auth/password/secret/session/cookie). Secret/variable placeholders are preserved during validation and allowed. The earlier simple startsWith-only check is removed.
- Added JVM regression cases for invalid schemes/missing hosts/user-info and literal versus placeholder query credentials. Verified the editor helper and test cases exist at current HEAD. Build/tests have not run.
- Follow-up sync audit found a remaining product limitation: server sync has no deletion tombstones/conflict UI, so a deleted local script can reappear from the server, and equal-version concurrent edits are effectively last-write-wins at the server while the client only imports strictly newer versions. Do not describe sync as robust conflict-resolving bidirectional sync until this is addressed.
- The current backend Worker source is present but deployment/configuration (D1 binding and AUTH_SECRET) is still not proven live. No phone tests, merge, or release.


## Sync conflict protection (2026-12-09, unverified until CI)
- Worker sync and single-save now preflight same-version records; divergent JSON with the same version returns HTTP 409 with a workflow ID instead of silently overwriting.
- SQL upserts now update only when incoming version is strictly greater; identical same-version payloads are idempotent.
- This is a data-loss guard, not a complete conflict-resolution UI. The Android client currently exposes only a generic HTTP error and does not yet offer a merge/keep-both workflow.
- Automated tests/build were not run in this change chunk to conserve CI quota. Do not claim runtime validation.


## Continuation handoff — 2026-12-09 09:52 UTC
- Active branch: `work/recover-local-progress`; current commit expected: `7e3b6f2019f7216d01f4f5297ab571b921576627`.
- Sync safety changes in this chunk:
  - Worker checks existing records before writes and returns HTTP 409 when the same workflow version contains different JSON.
  - Both bulk sync and single-save only update an existing row when the incoming version is strictly greater; identical same-version saves are idempotent.
  - Bulk sync rechecks stored records after its write batch to detect a concurrent equal-version write that races the preflight.
  - Android backend errors now explain HTTP 409 workflow conflicts without exposing untrusted server error bodies.
- Commits: `05809ece` (conflict checks and strict version update), `7aa383c7` (scope correction), `d0c9a077` (race postflight), `7e3b6f20` (client conflict message).
- Verification performed: reread the changed Worker and client sources through GitLab; confirmed two strict-version upserts and no remaining `>= scripts.version` clause at the current source revision.
- **Not verified:** TypeScript compilation, Android compilation, unit tests, deployed D1 schema/configuration, or runtime API behavior. CI was intentionally skipped to conserve quota. Do not treat these commits as release-ready.
- Remaining sync limitations: no deletion tombstones, no merge/keep-both conflict UI, and no server-provisioned encrypted settings/secret sync. A 409 prevents silent overwrite but user-facing resolution remains incomplete.


## Continuation handoff — 2026-12-09 09:57 UTC
- Working branch: `work/recover-local-progress`.
- Source checkpoint before this journal update: `2ec982fa72e4f5f3d963cc424ff41f53e16a483a`.
- Implemented since the previous checkpoint:
  - Added local deletion tombstones in ScriptRepository and included them in Android sync payloads.
  - Added D1 `deleted_scripts` table migration `0002_script_deletions.sql`; Worker accepts bounded deletion records, removes older/equal server versions, returns `deletedScripts`, and lets only a higher-version workflow resurrect a deleted ID.
  - Added strict equal-version conflict detection, remote-copy payload for explicit conflict resolution, Android parsing that refuses remote copies containing inline sensitive HTTP headers/query credentials, and an Account screen dialog to keep the server version or increment and keep the local version.
  - Tightened inline credential checks: placeholders must represent the whole sensitive value (or `Bearer {{secret:NAME}}` for Authorization); mixed literal+placeholder values are rejected. Legacy workflow URLs with literal credential query parameters are blocked from cloud sync. Added JVM regression tests.
  - Browser Manager already exists in the current branch; corrected the confirmation title for fill actions. Secret entry is now masked and its storage explanation corrected.
  - Added missing Compose imports for BrowserScreen and the Browser navigation icon.
- Verification performed: reread current branch sources and confirmed migration file, tombstone request/response handling, conflict dialog, typed conflict model, and new regression tests are present.
- **Not verified:** no TypeScript compilation, Android compilation, JVM tests, Worker runtime/D1 migration, or end-to-end sync run. Recent commits use `[skip ci]` to conserve the exhausted CI quota. These changes are not release-ready.
- Remaining known limitations: settings and secrets are not synced cross-device; secrets intentionally stay local and encrypted. Conflict resolution is explicit but has not been tested end-to-end. Browser WebView DNS validation is not socket-level DNS pinning; do not claim complete SSRF/DNS-rebinding protection. Worker deployment and D1/AUTH_SECRET configuration remain unconfirmed.
- Next: finish a static pass across routes/settings/integrations/browser/engine; inspect Worker API and migration compatibility; then, only when the implementation pass is complete, attempt one consolidated CI build/test run if the quota permits. No phone test, merge, or release without explicit approval.


## Continuation handoff — 2026-12-09 09:59 UTC
- Active branch: `work/recover-local-progress`; source checkpoint before this note: `5e44b4d8e34d42645638f3e713190124aad9468d`.
- Additional runtime-safety work in this pass:
  - WorkManager `onStopped()` now signals the shared ScriptRunner cancellation flag.
  - Cancellation is passed through the ScriptHost HTTP API into HttpEngine. An active OkHttp call is cancelled by a short-lived watcher when the run is cancelled, rather than waiting for the request timeout. Cancelled HTTP steps now preserve the CANCELLED status instead of being misreported as FAILED.
  - HTTP retries remain bounded, but POST/PATCH retries now require an explicit nonblank `Idempotency-Key`; GET/HEAD/OPTIONS/PUT/DELETE retain bounded retries for retryable statuses. Added regression tests for active-call cancellation, cancellation status, and idempotency-key gating.
  - Restoring a workflow at a version greater than its local deletion tombstone clears that stale tombstone.
- Static review found and fixed missing Compose imports in BrowserScreen/navigation, duplicate imports in Account/Settings screens, and a misleading old secret-store implementation comment.
- **Still unverified:** no JVM tests, Android build, TypeScript compile, D1 migration execution, or deployed Worker integration test. CI remains skipped to avoid consuming the exhausted quota. Source checks are not a substitute for compilation.
- Browser Manager is present and has an authenticated WebView, page text reading, selector actions, explicit action confirmation, scenario execution while open, and session clearing. WebView DNS checks do not pin the socket destination, so SSRF/DNS-rebinding protection remains incomplete for browser traffic; the separate HTTP engine does pin validated DNS addresses.
- Still outstanding: settings sync and secret sync across devices (secrets intentionally not uploaded in plaintext; a client-side encrypted vault needs a separate passphrase/key protocol), complete end-to-end conflict tests, and final consolidated CI/test/build attempt when the implementation pass is finished and quota permits.


## Final static-pass checkpoint — 2026-12-09 10:00 UTC
- Active branch: `work/recover-local-progress`; source HEAD before this journal commit: `20e829c508c90226eb1e98043cb8cd8dc49605f3`.
- Extended the cloud-sync credential guard to recognize literal access/refresh tokens, API keys, passwords, authorization, cookies, and similar credential fields inside legacy HTTP request bodies, in addition to sensitive headers and URL query parameters. Added a JVM regression test for literal vs secret-placeholder body values.
- Added runtime cancellation propagation: WorkManager stop -> ScriptRunner cancellation flag -> ScriptHost cancellation-aware HTTP call -> HttpEngine cancels the active OkHttp Call. Cancellation now remains CANCELLED in the execution result. Added a cancellation integration test.
- Added retry safety: POST/PATCH retries require a nonblank `Idempotency-Key`; bounded retries remain available for GET/HEAD/OPTIONS/PUT/DELETE. Added a JVM regression test.
- Latest GitLab pipeline for source SHA `20e829c5` is **skipped** (pipeline 3174073633) because commits use `[skip ci]`; this is not a build/test result. No new pipeline was triggered because the project previously reported exhausted CI quota and user asked to conserve limits.
- Static source checks confirm the deletion migration, tombstone sync payload, conflict-resolution dialog, credential guards, cancellation watcher, and retry gate are present. **No test/build execution has verified them.**
- Remaining product gaps: encrypted cross-device settings/secret sync; full end-to-end conflict/tombstone tests; browser WebView DNS pinning is not complete; Worker/D1 deployment configuration is unverified. No phone testing, merge, or release.


## Continuation checkpoint — 2026-12-09 10:03 UTC
- Active branch `work/recover-local-progress`; source HEAD before this journal update: `1146cc88f6ee0d0b8d0affbaeca35b99efbcef7e`.
- Further sync correctness work:
  - Workflow JSON is canonicalized by recursively sorting object keys before Worker persistence/comparison, avoiding false equal-version conflicts caused only by property order. Corrupt stored JSON is treated as a conflict rather than silently overwritten.
  - Explicit local deletion tombstones now advance beyond the current workflow version and cannot be erased by an older server tombstone.
  - If the server has a newer live copy for a locally deleted ID, Android raises the tombstone above that version and retries sync once instead of silently resurrecting the workflow. Retry is bounded; failure is surfaced.
  - Tombstone version overflow is guarded.
- UI fixes: secret-storage card no longer presents inert “run/open” actions; it provides a working navigation action to manage secrets. AI integration initial status now checks the configured secret name rather than always checking `AI_API_KEY`.
- Static source inspection only. No Android/JVM/TypeScript build, tests, D1 migration or end-to-end sync has run. Commits continue using `[skip ci]` because CI quota had been exhausted. Do not treat skipped pipelines as passing.
- Remaining release blockers unchanged: secure cross-device settings/secret sync protocol, browser WebView socket-level DNS protection, deployed Worker/D1/AUTH_SECRET confirmation, and one consolidated test/build pass after implementation is complete.


## Security/UI continuation — 2026-12-09
- Source HEAD before this note: `48a44e048205ca4543ead6dbae82d13f161e3809` on `work/recover-local-progress`.
- Backend now fails closed for authentication/sync/script API routes when `AUTH_SECRET` is missing or shorter than 32 UTF-8 bytes; it returns a generic 503 and does not issue tokens with weak configuration.
- `UrlGuard` now blocks IPv6 Teredo (`2001:0000::/32`) and 6to4 (`2002::/16`) transition ranges, which can tunnel to embedded IPv4 destinations. Regression cases were added to `UrlGuardTest`; they have not been run.
- Integrations UI no longer shows a misleading “Mastodon API” row; it now accurately identifies the generic HTTP API/Webhook path. Social APIs still do not claim OAuth support that is not implemented.
- No build, tests, migration, deployment, or device test was run. Latest source changes are committed with `[skip ci]` due to CI quota constraints. Browser WebView still performs DNS checks but cannot pin the actual WebView socket destination; this remains a documented security limitation, not considered fixed.
- Cross-device secret/settings sync remains intentionally unimplemented until a client-side encrypted vault protocol, recovery behavior, and explicit user-consent flow are designed and tested.


## Consolidated implementation pass — 2026-12-09
- Fixed a workflow-run UI defect: Routes now awaits the runner result, shows a terminal status, and clears the running indicator in finally; stop requests keep the scenario marked active until the runner actually exits. Unexpected errors are shown generically.
- Import errors no longer echo parser/clipboard exception details into the UI.
- Made the existing sync preference visible and functional: authenticated users can enable/disable script sync from Settings; unauthenticated users are directed to account setup; the preference is persisted before sync is launched.
- Added an explicit Browser Manager trust-boundary warning that website text is untrusted content, not system instructions. This is a UI reminder, not a complete prompt-injection mitigation.
- Source-only change; no build or tests executed due the known CI quota block. WebView socket-level DNS pinning remains unresolved; cross-device encrypted secret/settings sync and social OAuth remain incomplete. No phone test, merge, deployment, or release.


## Editor consistency follow-up — 2026-12-09
- Layout editor state is now keyed to the selected scenario ID, preventing a previously selected workflow's node positions from leaking into another workflow.
- The explicit Save action now uses the version-advancing persistence path and only reports success when the repository save succeeds; this preserves sync version semantics.
- Import now refreshes the scenario list and reports partial save failures instead of claiming every imported workflow was saved.
- Source-only, no compile/tests due the known CI quota issue. No phone testing, merge, or release.


## UI contract correction — 2026-12-09
- Removed the obsolete RoutesScreen run callback after execution ownership moved into the screen so it can observe completion and cancellation; this avoids a dead callback path.
- Corrected Settings sync affordance to say “sync now” rather than imply a persistent on/off switch. It invokes the existing authenticated one-shot sync; it does not claim background/continuous sync is implemented.
- Source-only; no build/test run.


## Static audit follow-up — 2026-12-09
- Removed obsolete `onRunScript` arguments from both RoutesScreen call sites after the editor began owning its cancellable execution lifecycle. Parent navigation components still retain their own runner callback for other screens.
- This was caught by source-level call-site audit; no compiler has verified the complete patch set yet.


## Nested workflow editor — 2026-12-09
- Condition TRUE/FALSE branches, user-confirmation accept/cancel branches, fixed-loop bodies, and foreach bodies can now add, edit, and delete nested steps using the same step-property dialog. The prior UI exposed only branch/body counts, which was insufficient for a real workflow builder.
- Supported nested additions in this editor: delay, notification, HTTP request, and log; once added, each opens the validated property editor.
- Source-only implementation. Compose recursion and API compatibility still require the consolidated compile/test pass; no phone testing.


## Step catalog expansion — 2026-12-09
- Added a secondary step picker so top-level workflows can create variables, log steps, loops, foreach, user confirmations, app launch, and open-URL actions in addition to delay/notification/HTTP/browser/condition.
- Each newly created step still opens the property editor immediately. Nested branch/body editor supports delay, notification, HTTP, and log additions.
- Source-only; compile/test and UX sizing remain to be verified.


## Mobile layout adjustment — 2026-12-09
- Moved the additional-step picker out of the five-button quick-add row into a full-width control so it does not crowd the phone-sized editor.
- Source-only; visual sizing needs later emulator/device verification, which remains deferred until the product is ready.


## Recursive workflow validation — 2026-12-09
- `ScriptGraphValidator` now recursively validates nested condition branches, confirmation branches, loop bodies and foreach bodies. It validates HTTP/Open URL scheme, host and absence of URL user-info, variable identifiers, browser output-variable names, condition operators, loop bounds and nonblank confirmation prompts.
- Duplicate step IDs are now detected throughout every nested step container (previously nested Loop and UserConfirmation children were omitted).
- Added JVM regression tests for unsafe nested HTTP URLs, duplicate nested IDs and invalid nested variable names. Tests have not run because CI quota remains blocked.


## HTTP credential-entry hardening — 2026-12-09
- Step editor now applies the credential placeholder policy to sensitive query fields and obvious credential fields in request bodies as well as headers and URL query strings. Literal credentials are rejected; exact secret/variable placeholders are accepted.
- Added JVM regression cases for body tokens/passwords, safe placeholders and sensitive query field names. The body scanner is intentionally heuristic and is not proof that arbitrary payloads contain no secrets; cloud sync still applies its own guard.
- Not compiled or test-run due the known CI quota block.


## Credential scanner syntax review — 2026-12-09
- Corrected the Kotlin raw-regex escape sequence in the HTTP-body credential scanner so whitespace and placeholder delimiters are interpreted by the regex engine rather than as literal backslash characters. Tests remain unrun.


## Nested-step persistence fix — 2026-12-09
- Fixed a critical persistence bug exposed by the new nested editor: saving a child step now recursively replaces it inside Condition, UserConfirmation, Loop and Foreach containers. Previously the screen only searched top-level steps, so nested edits would appear to save but be discarded.
- Added JVM tests for nested replacement while preserving sibling branches and unrelated confirmation content. Not executed yet.


## Nested step catalog — 2026-12-09
- Expanded the nested-step picker to expose variable, browser action, condition, loop, foreach, user confirmation, app launch and open-URL types in addition to delay, notification, HTTP and log. Newly added nested steps open the same editor immediately.
- Source-only; nested dialog recursion and phone-sized layout still need the deferred final compile/emulator pass.


## Import consistency review — 2026-12-09
- Added the explicit BrowserOperation import used by the expanded nested-step picker. Static review is continuing; compilation remains unverified.


## Run-time validation gate — 2026-12-09
- Routes now refuses to start a workflow while the recursive graph validator reports any ERROR, instead of allowing an invalid imported or edited scenario to run. The existing HTTP validator message retains lowercase `http` wording expected by its regression test.
- Source-only; no build/tests executed.


## Execution-boundary validation — 2026-12-09
- Added the same recursive validator at `ScriptRunner.run` entry, not just the UI button. Imported, scheduled and background workflows with critical validation errors now fail with a generic `VALIDATION_FAILED` result recorded in history rather than bypassing the editor gate.
- Source-only; compile and regression tests are still pending.


## Empty-workflow sync correction — 2026-12-09
- Sync now imports and updates valid empty workflow drafts when the server payload includes the complete `steps` field. It still avoids creating placeholder scripts from metadata-only records that omit the field.
- Source-only; sync integration tests/build remain pending.


## Workflow version overflow guard — 2026-12-09
- Prevented integer overflow when advancing workflow versions during editor saves and local/server conflict resolution. At the maximum Int version, the app refuses to pretend it advanced and asks the user to export/create a copy instead.
- Added a JVM regression test for ordinary version advancement and the max-version boundary. Not run.


## Imported-workflow credential gate — 2026-12-09
- Recursive validation now uses `UrlGuard` syntax policy for HTTP/Open URL steps and rejects obvious literal credentials in HTTP headers, sensitive query fields and request bodies. Exact secret/variable placeholders remain allowed. This closes the editor-bypass gap for imported and scheduled workflows when `ScriptRunner` validates before execution.
- Added regression tests for unsafe and placeholder-based HTTP credentials. These tests are source-only and unrun.


## Recursive credential regex review — 2026-12-09
- Corrected raw-string regex escaping in the recursive validator's credential checks. The source now uses single regex escapes for braces and whitespace, matching the already-tested editor policy's intended syntax. Regression tests remain unrun.


## URL credential validation — 2026-12-09
- Recursive execution validation now rejects literal sensitive query parameters in HTTP/Open URL steps even when a workflow came from import or sync; exact `{{secret:NAME}}` / `{{var}}` placeholders remain permitted.
- Added a regression test contrasting a hardcoded access token with a secret placeholder. Test not run.


## Encrypted vault backend foundation — 2026-12-09
- Added authenticated `GET/PUT /auth/vault` endpoints and D1 table for an opaque client-encrypted vault blob. The Worker validates Base64 encoding, salt/IV/ciphertext sizes, enforces monotonic versions and detects racing writes; it never receives a passphrase or plaintext secrets.
- Added migration `0003_encrypted_vault.sql` next; deployment remains unperformed and requires applying migrations. Android crypto/UI integration is still in progress.
- No Worker tests/typecheck or deployment were run.


## Vault cryptography — 2026-12-09
- Added a client-side codec using PBKDF2-HMAC-SHA256 (310,000 iterations), random 16-byte salt, AES-256-GCM, random 12-byte IV, and authenticated ciphertext. Derived key bytes are cleared after use; passphrases are not stored or sent to the server.
- Added JVM tests for round-trip encryption, wrong-passphrase rejection and minimum passphrase/version validation. Tests have not run.


## Vault bundle schema — 2026-12-09
- Added a strict local bundle codec for secrets plus an explicit allowlist of five non-authentication settings. Backend URL, login token and other auth state are excluded. Restore rejects unexpected settings, invalid secret names, unsupported values and oversized bundles.
- Added JVM tests for bundle round-trip and rejection of invalid fields. Not run.


## Encrypted vault UI — 2026-12-09
- Added manual upload/restore controls on the Secrets screen. The user enters a separate vault passphrase; upload requires confirmation before replacing an existing cloud copy, and restore requires confirmation before replacing local secrets/settings. The passphrase is not persisted and its char array is cleared after use.
- Bundle includes only secrets and an explicit allowlist of five settings; backend URL and account token are excluded. Upload requires an authenticated account and rejects corrupt local secrets/oversized bundles.
- Restore validates the decrypted bundle before applying it. Source-only; no compile, crypto tests, network tests, deployment or phone testing has run. Compose and restore atomicity need final audit.


## Vault restore integration review — 2026-12-09
- Restoring a vault now notifies the root navigator to re-read the restored theme preference immediately, rather than leaving the old theme active until restart.
- Replaced an object callable reference in bundle creation with an explicit validation call to reduce Kotlin compiler ambiguity.
- Source-only; UI compile and restore rollback behavior remain unverified.


## Navigator callback wiring correction — 2026-12-09
- Added the restored-settings callback to `ScreenContent`'s own signature; the first propagation pass had added it to phone/tablet wrappers but missed the content function. Static call-site review caught this before any build.
- No build/tests run.


## Vault restore failure handling — 2026-12-09
- Restore now snapshots readable local secrets and the allowlisted settings before applying the decrypted bundle, and attempts a best-effort rollback if device storage fails partway through. Corrupted old secrets cannot be reconstructed, but successful restore replaces them.
- This is still source-only and needs failure-injection tests; rollback cannot be guaranteed if the local Keystore itself is failing.


## Vault UI cleanup — 2026-12-09
- Made bundle validation explicit in the UI helper and clear the passphrase field when the user cancels either overwrite/restore confirmation.
- Added the encrypted-vault migration and smoke-test steps to backend documentation. No deployment or test run performed.


## Vault codec JVM portability — 2026-12-09
- Switched vault Base64 encoding/decoding to `java.util.Base64` (available at the app's min SDK 26) so the pure JVM crypto tests do not depend on Android framework stubs.


## Vault source cleanup — 2026-12-09
- Removed an unused settings-preference local from bundle creation, replaced a callable reference with an explicit delete lambda, and removed an overly narrow checked-exception annotation from authenticated decryption (which may throw other validation/crypto exceptions).


## Browser workflow side-effect confirmation — 2026-12-09
- Browser Manager workflow requests now use the same explicit confirmation dialog for FILL, CLICK and SUBMIT operations; READ_TEXT remains read-only and does not require confirmation.
- Confirmation identifies the current site origin and bounded selector, but deliberately omits the value being typed and page-derived instructions. If another confirmation is already pending, the mutating request fails closed.
- Added pure JVM coverage for the confirmation policy/prompt. Source-only; no tests/build executed because CI quota remains exhausted. WebView DNS socket pinning and comprehensive prompt-injection defense remain unresolved.


## Vault AAD revalidation — 2026-12-09
- Reapplied AES-GCM additional authenticated data binding the ciphertext to protocol ID `AI-AUTOMATION-HUB-VAULT-v1` and the server-visible vault version. This prevents an attacker or storage bug from changing version metadata without decryption failure.
- The AAD change was present in an intervening branch commit but was accidentally overwritten by a later source cleanup; it is restored here and the tamper-version regression test is retained. Existing ciphertext created before this AAD format would not decrypt; no deployment/user vault is confirmed, so keep the migration concern explicit before release.


## Backlog status reconciliation — 2026-12-09
- Updated Browser Manager integration rows to distinguish code present from security/test gaps: ToolResult and mutating-action confirmations exist in source, AppSecrets integration is partial, and WebView DNS/socket pinning remains an open P0 security blocker.
- Marked Android encrypted-vault codec/UI/bundle regression-test source as implemented while keeping Worker deployment/runtime verification and ciphertext-format compatibility strategy open.
- No tests/build run; no pipeline triggered.


## Browser confirmation formatting follow-up — 2026-12-09
- Corrected the Kotlin string escaping so the mutating-action confirmation displays actual line breaks in the dialog. This was caught by checking the committed source after the first correction.
- No build/tests run; pipeline skipped by design.


## Vault version sequencing — 2026-12-09
- Worker now requires a new vault to start at version 1 and every update to advance exactly one version. This prevents a client from accidentally or maliciously jumping the counter to a value that would make future updates impossible; same-version identical retries remain idempotent.
- Source-only; Worker typecheck/integration tests and D1 deployment are still pending.


## Vault version range guard — 2026-12-09
- Capped Worker vault versions to the Android `Int` range and made the client reject out-of-range version metadata instead of silently wrapping it during parsing.


## Validator failure containment — 2026-12-09
- Both editor diagnostics and the execution boundary now fail closed if validation itself throws on malformed imported data. The UI shows a generic validation error; scheduled/background execution records a sanitized FAILED result rather than crashing out of the runner.
- Source-only; no tests/build run.


## Credential regex correction — 2026-12-09
- Corrected the recursive validator's placeholder and body-field raw regexes to single regex escapes; a source-level read showed the previous cleanup still emitted double escapes. This restores matching of `{{secret:NAME}}`, `{{var}}`, and whitespace-delimited credential fields. Tests remain unrun.


## Vault passphrase bounds — 2026-12-09
- Capped vault passphrases to 12–256 characters in the crypto codec and UI; the field truncates longer input and the crypto boundary independently enforces the limit. Added a regression test for oversized passphrases.


## Integration error redaction — 2026-12-09
- Removed raw `HttpResult.errorMessage` from Telegram and AI integration status text. Raw transport errors can include the requested URL; Telegram bot tokens are part of its URL path, so the previous detail path could leak credentials into the UI.
- Integration failures now expose only a fixed provider label and HTTP status, or a generic network/endpoint hint. Added JVM tests for the sanitizer. Source-only; no build/tests run.


## Vault failure-state refresh — 2026-12-09
- The Secrets screen now refreshes the displayed secret list and active theme even after a failed restore/rollback attempt, so UI state reflects whatever local state remains after a storage failure.


## Vault bundle size hardening — 2026-12-09
- Added an aggregate secret-byte cap and rejected unsupported control characters before JSON serialization, limiting memory amplification from unexpectedly large local secrets. Switched the vault-only JSON codec to a dedicated Gson without HTML escaping; the payload remains bounded by the encoded-size limit.
- Added regression tests for aggregate size and control-character rejection. Not run.


## Vault codec syntax correction — 2026-12-09
- Corrected Kotlin expression-body/return structure in bundle validation and fixed escaped control-character literals in the regression test. The validator now returns false on malformed deserialized bundle state rather than allowing a null-related exception to escape.


## Vault aggregate-size test correction — 2026-12-09
- Adjusted the size regression to use multiple individually valid secrets whose aggregate exceeds the cap, so it actually exercises aggregate-size enforcement rather than only the per-secret limit.


## Worker workflow JSON resource bounds — 2026-12-09
- Added bounded canonicalization (depth 64, 50,000 nodes), constrained workflow IDs, and strict validation for explicitly supplied versions.
- Source commits: `75437a98711192f7bafad3613b814dcfc58586c8`, `e73905a8f986e97b88f78d9a90f4bfbfc03b8a83`.
- Verification: NOT RUN. Pipelines skipped by design to conserve exhausted CI quota; no claim of typecheck/test/build success.


## Browser error disclosure hardening — 2026-12-09
- Browser Manager now displays only the execution status and a generic pointer to history instead of rendering raw exception text in the UI, reducing the chance that URLs or other sensitive request details are shown directly.


## Sensitive-field variable-placeholder bypass closed — 2026-12-09
- Sensitive HTTP headers, query fields, URL query values and recognizable body credentials now accept only explicit {{secret:NAME}} placeholders (and Bearer {{secret:NAME}} for Authorization). Generic {{var}} placeholders are rejected in sensitive fields because the validator cannot prove the variable is secret-derived.
- Updated editor, cloud-sync guard and recursive runner validation consistently; added regression cases for ordinary variable placeholders. Tests are unrun.


## Vault passphrase lifecycle — 2026-12-09
- Passphrase state is also cleared when remote-vault lookup fails or no remote copy exists, not only after crypto operations or confirmation cancellation.


## Sensitive query/header name consistency — 2026-12-09
- Aligned the editor, cloud-sync guard and recursive validator on a broader set of sensitive HTTP field names, including refresh tokens, API-key variants, proxy authorization, access keys and session/cookie fields.
- Added regression assertions for refresh-token query values and access-key headers. Not run.


## Final source checkpoint for this work pass — 2026-12-09
- Source checkpoint before this documentation commit: 836701c4d770e6311c0ea178bcce963c45297bf1.
- Latest pipeline at that checkpoint: 3174239505, skipped by [skip ci]. Current code remains unbuilt and untested.
- Implementation work continued across workflow editing/validation, HTTP credential handling, browser action confirmation, encrypted vault API/client UI, and backend connection-state handling. No deployment, phone test, merge or release.


## Consolidated security and UX follow-up — 2026-12-09
- Worker canonical JSON now rejects over-depth/over-budget workflow structures, invalid IDs and malformed explicit versions; auth configuration rejects obvious low-entropy signing secrets and unknown-user login attempts perform dummy PBKDF2 work.
- Boot event receiver is non-exported. Vault restore replaces the encrypted secret set with a single persistence transaction and has in-memory regression coverage.
- Integrations now has a real `/health` probe tied to the saved HTTPS URL; a URL edit invalidates previous status. Settings sync awaits a result and reports conflict/session/network outcomes instead of silently launching work.
- Latest work is source-only and commits use `[skip ci]`. No Android compile, JVM suite, Worker typecheck, deployed backend test or device test has run. Release blockers remain: WebView socket-level DNS pinning, actual Cloudflare D1/secret deployment verification, and provider OAuth/publishing configuration.


## Vault compatibility pass — 2026-12-09
- Added a narrowly scoped legacy decrypt fallback for ciphertexts written before AES-GCM version AAD was introduced, with a regression test. Current-format encryption remains authenticated and unchanged. No tests were executed.


## Cross-device configuration completeness — 2026-12-09
- Expanded the encrypted vault allowlist to include AI provider endpoint/model/secret-name and backend HTTPS URL, while excluding device-specific login tokens. Introduced vault bundle format v2 with validated v1 migration. This is source-only; tests and a two-device round trip remain outstanding.


## AI endpoint safety — 2026-12-09
- Hardened the AI provider setup screen against credential-bearing or malformed endpoint URLs and invalid secret identifiers. Added JVM policy tests; source-only and unverified by build.


## Backend storage credential boundary — 2026-12-09
- Worker `validateScript` now rejects obvious inline HTTP credentials before scripts can be stored in D1, independently of Android-side checks. Regression coverage and TypeScript verification still need an executable Worker test harness.


## Worker testability — 2026-12-09
- Added a dependency-free Node 22 test harness and CI job for the server-side credential gate. This enables targeted backend regression testing without Gradle/Android SDK setup. The job has not run.


## Implementation continuation — 2026-12-09 (source-only)

- Browser Manager: TLS/certificate failures now remain visible after WebView finishes an error/interstitial page. Mutating workflow actions still require Browser Manager's in-WebView confirmation in addition to the engine confirmation; this intentionally preserves the origin-aware safety boundary until a single confirmation path can be implemented without a navigation race.
- Worker readiness: `GET /health` now returns ready only when AUTH_SECRET passes validation and all required D1 tables exist (`users`, `scripts`, `deleted_scripts`, `auth_rate_limits`, `user_vaults`). Added mocked Worker regression coverage for healthy, missing-migration and invalid-secret states.
- Social integrations: added read-only X `/2/users/me` and TikTok `/v2/user/info` token checks and UI actions; only marks them connected after a provider response confirms the user token. This does NOT implement in-app OAuth authorization or publishing. Provider developer credentials and granted scopes are still required.
- Latest known HEAD: `5ec1fb3f10bb840293dd6b1674ae73085ce38041`. All these changes are source-only and CI was intentionally skipped due the known quota issue. Do not describe them as compiled or tested.


## Continuation after user requested uninterrupted completion — 2026-12-09

- Sync safety: local workflow serialization now fails closed instead of silently omitting any workflow; outbound backend JSON requests are size-bounded before network transmission.
- Browser Manager: destructive workflow actions now carry the exact HTTPS origin shown in the first confirmation; execution is rejected if the WebView navigates to another origin before action dispatch. Added coordinator/origin regression tests. WebView reads used for the post-confirmation check are dispatched to the UI thread.
- Secrets UI: clarified that plaintext file export is disabled but the encrypted cross-device vault below is the supported transfer path.
- Latest source HEAD: `ad29cc26a66485a7039dcd0e3de1eb083a19771f`. A later test-only and wording update was included in the branch; this note should be refreshed after the next HEAD check.
- Verification status unchanged: no current-HEAD Android build/JVM tests/Worker tests have run. CI remains intentionally skipped to conserve quota. The app is not release-ready; WebView socket-level DNS pinning, deployed Cloudflare configuration, true social OAuth/publishing and end-to-end two-device restore still block completion.


## Correction and editor continuity — 2026-12-09

- Browser confirmation no longer needs a second, duplicate confirmation dialog for workflow actions: the first confirmation is bound to the full HTTPS origin and the action is rejected if the active WebView origin changes. WebView URL reads used for the post-confirmation check run on the UI thread. This is an additional guard, not socket-level DNS pinning.
- Editor state: `RoutesScreen` now reloads the latest persisted script by ID when a stale parent object is passed back in, reports persisted edits to `AppNavigator`, and saves edited steps through the common versioned persistence path. This prevents parent/editor state drift after navigating between screens.
- Added explicit response-shape regression tests for X and TikTok read-only token checks.
- Current branch HEAD after these source changes: `e25c54bf709500976a0e099bae0af7d593e0c422`. Documentation update follows separately. No build or test execution has occurred.


## Integrated continuation checkpoint — 2026-12-09 11:56 UTC
- Active branch: `work/recover-local-progress`; source HEAD before this journal commit: `7fa50c9736a2b2515d7c747ea96010956a4a3aa3`.
- Android accessibility actions are now exposed in the step editor and installed-app picker, serialized to/from JSON, included in graph and AI summaries, guarded against AI disabling confirmation/password/output privacy, and wait for the target app foreground. Accessibility node snapshots are recycled. Regression tests were added for JSON round-trip, validator, AI safety, wire names and offline scheduling; none run yet.
- Browser socket pinning exists in `PinnedWebViewProxy`: WebView's CONNECT tunnel resolves once, rejects any mixed/private/reserved answer, and connects to the exact validated address object; no direct fallback when proxy installation fails. Added parser/mixed-DNS regression coverage; runtime WebView proxy support still unverified.
- X PKCE/text publishing and TikTok OpenSDK/video publishing are present in source; added local token disconnect controls and removed stale UI copy claiming OAuth is absent. Provider app registrations, permissions and actual account publication are not verified.
- Schedule UI now matches network dependency rules for browser/URL steps. No Android build, JVM suite, Worker tests/typecheck, deployment, or two-device round trip executed. GitLab commits continue to use `[skip ci]` to preserve quota. No phone testing, merge or release.
- External blockers remain: actual Cloudflare D1 ID/secrets/migrations and deployed Worker; provider-side credentials/approval; real two-device sync verification; integrated build/test pass after the implementation audit.


## Source implementation checkpoint — 2026-12-09 12:06 UTC
- Branch `work/recover-local-progress`, pre-journal HEAD `f16dcdfa066e27e1ecdf7e7065136b0f2f31163f`.
- Added deterministic X text publishing as a workflow step, with a mandatory confirmation, 280-code-point validation, rejection of direct/derived secrets, editor/menu/AI-schema/graph wiring, and JVM regression tests. X publishing is now included in WorkManager network constraints.
- Scheduler core refuses background runs for workflows requiring the visible authenticated Browser Manager, and one-time network workflows now wait for connectivity. Schedule UI explains this limitation and cancels legacy browser schedules.
- Unified Diagnostics screen now validates saved workflows locally and reports structural error counts. Local GGUF/llama.cpp inference remains explicitly unimplemented; the diagnostics screen does not misrepresent a remote endpoint as local inference.
- Sync now validates the entire remote response before applying deletions/imports, validates workflow versions/identity and rejects unsafe/incomplete payloads; local persistence failures are surfaced. Session token clears on authenticated 401 and Account UI returns to login state.
- Android Accessibility step now has resource-ID reporting enabled, reduced event subscription, lifecycle cleanup, target app picker, beginner entry point and Russian operation/selector labels.
- No compile, JVM tests, Worker tests/typecheck, deployment, device test, or two-device round trip has run. Build is intentionally deferred per project instruction; all new code/tests remain unverified by compilation.
- Remaining release blockers: actual local model runtime, configured/deployed Cloudflare Worker/D1 and secrets, provider registration/approval and live OAuth/publishing, integrated build/test pass, and two-device sync/vault verification.


## Latest implementation checkpoint — 2026-12-09 12:10 UTC
- Branch `work/recover-local-progress`; pre-checkpoint HEAD `982e77a2dbb21d635b51b7cb8abb7a115d20b2b9`.
- Added X text publishing as a deterministic scenario step: editor and simple-mode entry point, AI schema, graph/summary/serialization, mandatory confirmation, 280-code-point validation, secret/secret-derived text rejection, HTTP network constraints, and sync-boundary guards on both Android and Worker. Regression tests were added but not run.
- Scheduler core now blocks both periodic and one-time background BrowserAction workflows, derives network constraints from stored scripts, and keeps the UI from leaving legacy browser schedules active.
- Added Android Accessibility resource-ID reporting, reduced event subscription, app picker, foreground wait, node cleanup, and diagnostics for workflow structural errors.
- Current source still lacks native on-device LLM inference; Diagnostics accurately labels this gap. Cloudflare D1 deployment, provider approvals/credentials, current-HEAD compilation/tests, real browser socket behavior and two-device sync remain unverified.
- No build/test/device/merge/release actions were performed; commits use `[skip ci]`.


## Vault payload bounds follow-up (2026-12-09 12:42 UTC)
- Latest source checkpoint: `38372b2484f8ec4af0e891eb3c6801e18588b937` on `work/recover-local-progress`.
- `VaultCrypto` rejects oversized plaintext before UTF-8 allocation and caps decoded encrypted payload size before/after Base64 decoding; added JVM regression cases.
- Source-only, NOT VERIFIED. CI intentionally skipped due exhausted quota. No phone test, merge, deployment, or release.


## Scenario JSON input bound — 2026-12-09 12:44 UTC
- Source checkpoint: `602da47633d8a40dc56c7991e2bef36e34233799` on `work/recover-local-progress`.
- Added a pre-deserialization size cap and a regression test for oversized scenario JSON. Source-only, NOT VERIFIED.


## Vault AEAD downgrade fix — 2026-12-09 12:45 UTC
- Source checkpoint: `7e79f3a93cc02a9d707869b18dd843faa81e1790` on `work/recover-local-progress`.
- Fixed legacy fallback after AES-GCM AAD failure; added explicit `aadVersion` marker and Worker/D1 persistence for cross-device restore. Migration `0006_vault_aad_version.sql` is required on deployed D1. Regression test added, NOT RUN.


## Vault format round-trip/readiness follow-up — 2026-12-09 12:46 UTC
- Latest source checkpoint: `4e942549670bc362bfc206007eaea38c16529205`.
- Restore parser preserves `aadVersion`; Worker health checks migration 0006 column existence. Regression test added, NOT RUN; no build or deployment.


## Workflow parser hardening — 2026-12-09 12:49 UTC
- Latest source checkpoint: `b6a01cc6887409d9f43de4b0c3a17d7e7359209f` on `work/recover-local-progress`.
- Invalid nested step arrays/entries no longer silently disappear during JSON decoding; top-level null step entries are rejected. Added regression tests. Worker migration instructions now explicitly include migration 0006.
- Source-only and NOT VERIFIED. Build/tests remain blocked by exhausted CI quota; no device test, merge, deployment, or release.


## Scenario parser nesting guard — 2026-12-09 12:50 UTC
- Latest source checkpoint: `4ed2d2b191a72690313438c1d71663cf4186e6a9`.
- Scenario JSON now has both a 1,000,000-character bound and a structural nesting-depth limit of 64 before Gson parsing. Added tests for deep nesting and bracket characters inside text.
- Source-only and NOT VERIFIED; no build/tests or phone test. CI quota remains exhausted.


## Checkpoint persistence failure handling — 2026-12-09 12:50 UTC
- Latest HEAD: `9919d8d917d07a54ceb4141be6833561efbe3ecb`.
- Workflow execution now stops with a generic recorded failure if an encrypted checkpoint cannot be committed, rather than silently continuing without reliable resume state.
- Not compiled or tested; CI remains skipped due exhausted quota. No phone test, merge or release.


## HTTP transport secret-taint defense-in-depth — 2026-12-09 12:51 UTC
- Latest source checkpoint: `6198ac072fcefa64110cdbb24be99527192820e5`.
- Secret-derived template taint is now propagated in the HTTP request specification and independently enforced at the transport boundary before DNS resolution. Regression test added.
- Source-only, NOT VERIFIED; no build/test run due exhausted CI quota.


## Per-step approval boundary — 2026-12-09
- Source commit: `6c84c6fc33fdf4d73bfa3bdcd6e9fd4983acf84f` adds per-step confirmation IDs and a regression test to prevent one approval from implicitly authorizing a later confirmation.
- The active UserConfirmation handler in `ScriptDefinition.kt` receives the step ID; `approvePending` only approves the matching step and pauses again when a different confirmation is reached. Legacy pending records without a step ID fail closed.
- Verification remains pending: CI quota exhausted; no build/test/device verification.


## Browser action checkpoint on confirmation — 2026-12-09
- BrowserAction now persists execution state before pausing for explicit approval, consistent with other side-effecting confirmation-gated steps. Source-only; tests/build not run.


## Pending approval durability — 2026-12-09
- A workflow no longer reports `WAITING_CONFIRMATION` if the pending approval record failed to commit. It returns a generic failure state instead. Not compiled/tested.


## Confirmation persistence result propagation — 2026-12-09
- Fixed the execution return path to propagate the persisted result. A failed pending-confirmation save can no longer be converted to FAILED only in history while the caller still receives WAITING_CONFIRMATION. Unverified without CI.


## Approval resume must have a valid checkpoint — 2026-12-09
- `approvePending` fails closed when the stored checkpoint is absent or unparsable rather than replaying the workflow from the beginning. No CI execution available.


## Rejection storage result handling — 2026-12-09
- Pending-confirmation rejection now fails closed when durable deletion fails, and does not clear the resume checkpoint in that case. Unverified source change.


## Authoritative update — 2026-12-09, latest implementation pass
- Sync now rejects duplicate or contradictory workflow identities across the complete remote live-script and deletion-tombstone lists before applying any mutation. Regression tests were added but have not been run.
- This is a source hardening change only; no current-head build or tests have passed. The latest known green CI is an older commit and is not evidence for this source.
- Remaining gates before calling the app build-ready: current-head compile/test, actual WebView socket-level destination pinning or a documented safe fallback, native on-device model runtime if local inference is a required product feature, configured/deployed Worker and D1 secrets/migrations, provider app setup, and end-to-end two-device sync/vault verification. No phone test, deployment, merge, or release.


## Browser transport clarification — 2026-12-09
- `PinnedWebViewProxy` is present in source and connects the upstream socket to a validated DNS address object after rejecting unsafe address sets; the connection path does not perform a second destination DNS lookup.
- Remaining limitation is runtime evidence: `ProxyController` override and the actual WebView CONNECT path have not been verified on-device. Treat socket pinning as implemented in source, not as runtime-proven. No phone test has been performed.


## Server-side sync identity validation — 2026-12-09
- Cloudflare Worker sync now rejects duplicate/contradictory workflow identities before mutating D1, and unit coverage checks duplicate live IDs, duplicate deletion IDs, live/deletion overlap, and valid disjoint identities.
- Verification is pending: current-head Worker tests and Android compile/tests have not run. Do not call the branch build-ready until verification succeeds.


## Source audit finding — 2026-12-09
- Fixed a definite Kotlin compile error in AppNavigator.kt: the history back callback now calls onScenarioIdChange(null) instead of assigning to a val function parameter.
- Current branch is still not verified by Gradle; this source fix must be confirmed by a current-head build.


## Vault memory hardening — 2026-12-09
- VaultCrypto zeroizes temporary plaintext byte arrays after encryption/decryption and on key-derivation failure. This is best-effort memory hygiene, not a claim that immutable JVM Strings can be erased.
- Current-head compile and VaultCryptoTest remain unverified.


## Vault cleanup edge case
- Encryption now wipes the serialized plaintext buffer on all exits, including the UTF-8 size-limit failure path and failures during key/cipher setup. Verification remains pending.


## Settings safety UX
- Clearing execution history from Settings now requires confirmation and reports persistence success/failure instead of deleting immediately on a single tap. Scenarios/secrets are not part of this action.
- No compile or UI test has been run for the current branch.


## Worker deletion intent preflight
- Incoming remote deletion records are filtered against existing live and tombstone versions before mutation; stale deletes no longer create contradictory live/tombstone state. Four policy tests were added; execution is pending.


## Latest sync safety pass — 2026-12-09
- Added stale-delete preflight and response normalization to prevent a newer live workflow from being deleted or returned simultaneously with a tombstone. Policy regression tests were added, but execution remains pending.


## Atomic local deletion apply
- Remote deletion tombstones are prevalidated and applied with one SharedPreferences commit. This narrows the partial-deletion failure window and rejects a batch if any targeted workflow advanced locally after preflight. Current-head verification remains pending.


## Atomic remote deletion batch
- Client remote deletions now use one SharedPreferences commit after batch validation. This narrows partial local mutation risk and serializes against script saves/deletes; current-head Gradle verification remains pending.


## Worker sync batch atomicity
- Server sync now submits planned tombstone changes, stale workflow deletions, tombstone removals for resurrection, and workflow upserts through one D1 batch after validation/preflight. D1 storage failures should no longer commit only a prefix of those planned writes.
- Concurrent-write behavior and Worker tests remain unverified on current HEAD.


## Server-side batch transaction
- Worker sync mutation statements are now submitted as one D1 batch after conflict preflight, reducing partial server state if a statement fails. Concurrent race handling still needs integration tests; no successful current-head Worker run exists.


## Atomic local restore transition (2026-12-09)
- `ScriptRepository.saveScript()` now writes a restored workflow and removes its older deletion tombstone in the same `SharedPreferences.Editor.commit()`. Previously, separate commits could leave a newer live workflow alongside a stale tombstone if the second commit failed.
- Source-only change; current-head compilation and tests remain unverified.


## Authoritative correction — vault implementation vs verification (2026-12-09)
- Older historical notes in this file that say the client-encrypted vault protocol is wholly unimplemented are stale. Current source contains encrypted-vault payload/crypto and backend fetch/save paths.
- The **end-to-end vault feature is not accepted as complete**: recovery/passphrase UX, deployed backend configuration, and a real two-device encrypt-upload-fetch-decrypt round-trip remain unverified. Do not infer operational readiness from the presence of source code.


## Verification pass requested (2026-12-09)
- The source changes are now ready for a first integrated verification pass: Android JVM unit tests plus debug APK assembly and Cloudflare Worker tests. This is a verification build only; release packaging and phone installation remain excluded.
- CI is intentionally triggered by a commit containing `[verify]` because the connected GitLab API rejected pipeline variable injection. Do not treat the trigger as proof until job results are visible.


## Verification attempt result — CI quota exhausted (2026-12-09 13:29 UTC)
- Pipeline `3175107262` was created for commit `59e28a875ea8678a721b65c3f2cadae9d6787b6d` after correcting the `[verify]` rule.
- GitLab reports all three jobs failed with `failure_reason=ci_quota_exceeded`: `backend_unit_tests` (job `18802347477`), `verify_and_build_debug` (`18802347478`), and `release_build` (`18802347479`). This is infrastructure quota failure, not evidence of source compile/test failure and not a passing result.
- Pipeline: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3175107262
- No phone install/test, merge, or release was performed. Verification remains blocked until CI quota/runner access is available or an independent build environment is provided.
