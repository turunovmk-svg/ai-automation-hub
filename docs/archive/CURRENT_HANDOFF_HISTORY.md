# CURRENT HANDOFF — AI Automation Hub

> **Historical handoff warning (2026-12-18):** This file previously described branch `work/recover-local-progress` and an older HEAD. It is not the current implementation status. Active branch: `fix/usability-navigation-2026-12-17`; current HEAD is tracked by GitHub. Use `PROJECT_BACKLOG.md` for current feature status and remaining gaps. No build, Gradle, or test commands were run for the 2026-12-18 source-only pass.


**Read first:** `PROJECT_STATUS.md`, then `PROJECT_BACKLOG.md` and `PROJECT_AUDIT.md`.

- Repo: turunovmk-svg/ai-automation-hub (GitLab project ID 89953405).
- Branch: work/recover-local-progress.
- Latest branch HEAD at handoff refresh: 38372b2484f8ec4af0e891eb3c6801e18588b937 (branch `work/recover-local-progress`).
- Current-head verification: not compiled and no current-head JVM/Worker tests have passed. Pipeline 3174844908 failed immediately with `ci_quota_exceeded` before any runner started; it produced no APK. CI is now gated behind explicit `RUN_VERIFICATION=true` or a tag so source commits stop generating failed quota jobs.
- Implemented in source: workflow editor/execution and guarded deterministic steps; local encrypted secret store and encrypted cross-device vault upload/restore; account sync conflict/tombstone handling; X OAuth/text publishing path; TikTok OpenSDK/Worker OAuth and video upload path; Android Accessibility actions; Browser Manager with HTTPS-only navigation, socket-level pinned CONNECT proxy, origin-bound confirmation, and fail-closed current-navigation tunnel proof.
- Remaining before “only build remains”: current-head compile and tests; genuine on-device GGUF/llama.cpp inference (not implemented); deploy/configure Cloudflare Worker/D1 and secrets; provider-side app registration/approval and live OAuth/publishing verification; real two-device sync/vault round-trip. External account setup cannot be truthfully marked complete from source alone.
- Do not phone-test, merge or release. When implementation and external setup gates are ready, manually start one verification pipeline with `RUN_VERIFICATION=true`; its jobs run Android JVM tests + debug APK and Worker tests.


## Current implementation state (2026-12-09 09:00 UTC)
- Latest HEAD before this grouped audit fix: `a98f46eea72b58fec7c0930a2cfb6dc401c36e82` on `work/recover-local-progress`.
- Recent code-first changes: HTTP DNS pinning and redirect hardening; bounded retry/timeouts; backend URL validation and explicit offline-first sync; Telegram/AI endpoint checks; Browser Manager workflow actions with confirmations and URL/DNS checks; regression tests for redirects, retries, URL guard and BrowserAction serialization.
- CI quota remains exhausted: pipeline #383 (`3173759250`) failed before runner start with `ci_quota_exceeded`; no tests/build have run for the recent changes. Intermediate commits use `[skip ci]`. Do not trigger CI until a viable free runner is available and the implementation pass is ready for one final verification.
- No merge/release, no phone testing before readiness. Remaining critical gaps: backend server is not included/deployed; settings/secrets cross-device sync not implemented; X/TikTok OAuth/publishing are not complete; WebView checks are defense-in-depth and do not pin its network connection; full build/test is unverified.


## Latest handoff — 2026-12-09 09:14 UTC
- Latest verified branch HEAD before this documentation update: 6f020f49012421c8de82b940321f0b560480cc72 (work/recover-local-progress).
- Latest changes: a3a95f2e aligns Android single-script payload with Worker API and removes wildcard CORS; 42505b35 adds D1-backed account rate limiting by hashed source IP; 6f020f49 opens step properties immediately after adding a workflow block.
- CI intentionally not run. Latest known runner quota failure remains pipeline #383 (ci_quota_exceeded before runner start). Do not claim compile/test success for changes since the last green pipeline.
- Remaining: validate all Kotlin source with one final build/test pass; Worker typecheck/tests/deploy; encrypted settings/secrets sync; full X/TikTok OAuth/publishing; final UI/Browser Manager audit. No phone testing, merge, or release until readiness/approval.


## Verified latest source checkpoint
- GitLab reports branch HEAD `13d9826c5e9a09dfb40981d3bf73f60df5d7da08` as of 2026-12-09 09:15 UTC.
- Follow-up editor fixes after the prior checkpoint: create-from-empty now refreshes editor state; graph-node taps open the properties dialog; script selector refreshes after save; all persisted workflow edits advance the version so backend sync can detect layout-only changes.
- No CI, merge, release, or phone testing was triggered. Build/tests remain unverified due the last known CI quota failure.


## Browser request-policy follow-up — 2026-12-09 09:16 UTC
- Latest branch HEAD: `4761125c5dd67e560c1a42cb0e9313c85be10374`.
- `BrowserScreen.kt` now checks intercepted HTTP(S) requests for subresources as well as main-frame requests; blocked/non-HTTP(S) targets receive a no-store 403 response. This closes the obvious policy bypass where a public page could issue embedded requests to private destinations, but does not provide socket-level DNS pinning.
- Commit: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/commit/4761125c5dd67e560c1a42cb0e9313c85be10374
- No CI or phone testing. Latest source remains unverified; continue audit and batch verification later.


## Browser action result handling — 2026-12-09 09:22 UTC
- Latest code commit: `19a0d5d226c0e4206ffe9b4caa892c854465e445`.
- Fixed false-success reporting when WebView JavaScript evaluation returns null or an unparseable response. Such cases now become explicit errors, not successful browser actions.
- No CI or phone testing. Latest source remains unverified.


## Notification privacy hardening — 2026-12-09
- Updated `ScriptRunnerWorker`: confirmation notifications no longer expose workflow names or user-authored prompt text in notification previews; generic text directs the user to open the app.
- Source-only change; no compile/test verification. CI quota remains blocked; no phone test, merge, or release.


## Script engine exception containment — 2026-12-09
- `ScriptEngine.execute` now converts unexpected exceptions into `FAILED / UNEXPECTED_STEP_ERROR` instead of letting them escape the workflow coroutine. The logged detail is limited to the exception class; raw exception text is not logged. Explicit cancellation/confirmation exceptions remain handled first.
- No compile/test run; quota blocked CI. No phone testing, merge, or release.


## Encrypted workflow checkpoints — 2026-12-09
- Checkpoint JSON (including execution variables) previously lived in ordinary app-private SharedPreferences. It is now written/read through Keystore-backed `SecurePreferences`, with synchronous persistence preserved for save/clear operations.
- Existing checkpoints in the old plaintext preference file are not migrated or automatically removed by this source change; legacy pending resumes may be unavailable and a follow-up cleanup/migration should be considered. Build/tests remain unverified; no phone test, merge, or release.

- Follow-up: legacy `cp_*` entries are migrated to encrypted storage before resume and removed from plaintext storage only after successful encrypted persistence (or when an encrypted copy already exists).


## Secret-taint checkpoint continuity — 2026-12-09
- Fixed an additional resume confidentiality issue: secret-derived variable names were not persisted in checkpoints, so output masking could be lost after resume. The engine now serializes/restores `secretDerivedVariables`; `ScriptRunner` writes it to encrypted checkpoint storage. The checkpoint JSON deserializer remains compatible with older records by defaulting the new field to empty.
- Legacy checkpoints cannot recover taint metadata that was never stored. No compilation/tests or phone tests performed; CI remains skipped due quota.


## URL parser error sanitization — 2026-12-09
- URL syntax errors now use a generic message rather than exposing `URI` parser diagnostics that might reflect sensitive input. Added a regression test with a token-like malformed URL. Not build/test verified; CI remains skipped because of quota limits.


## HTTP error-history redaction — 2026-12-09
- Prevented arbitrary transport error details from being persisted in workflow history. HTTP failures now log status only and use a generic exception description; regression test verifies a token-like error string is not present in logs or result error. Not build/test verified.


## HTTP response variable tainting — 2026-12-09
- Treat stored HTTP bodies and extracted response fields as sensitive in logs. Execution values are unchanged; secret-derived placeholders are masked. Regression test added, not executed.


## AI provider error redaction — 2026-12-09
- Removed raw HTTP/provider error body and exception messages from AI generation failures. Errors retain the HTTP status or a generic invalid-response message. Not build/test verified.


## Browser page data redaction — 2026-12-09
- Browser READ_TEXT output stored in variables is now sensitive by default; failure errors for browser/system host operations are generic, and confirmation prompts mask selector substitutions. Regression test added, not run.


## Error payload redaction — 2026-12-09
- Redacted non-2xx backend response bodies and parser exception details from JSON-path/import errors; login/sync UI no longer surfaces arbitrary exception messages. Added regression tests, not run.


## HTTP output confidentiality — 2026-12-09
- ToolResult now returns a response summary instead of raw HTTP body, preventing unmasked server content from leaking through execution result objects. Test updated, not run.


## Checkpoint taint regression — 2026-12-09
- Regression coverage now checks taint metadata survives checkpoint serialization and prevents a restored sensitive variable from appearing in resumed logs. Not run.


## 2026-12-09 continuation — sync and security implementation
- Working branch `work/recover-local-progress`; source checkpoint before this note: `2ec982fa72e4f5f3d963cc424ff41f53e16a483a`.
- Added D1 deletion tombstones and Android local tombstone persistence, plus sync conflict protection that rejects divergent same-version workflow writes. Android Account UI now offers an explicit local-vs-server choice when a safe remote copy is available.
- Tightened sensitive credential placeholder matching and blocked legacy literal credentials in sensitive URL query parameters before cloud sync. Added JVM regression cases; they have not been executed.
- Corrected Browser Manager/secret-screen notes and a browser action confirmation label; added missing Compose imports found during static inspection.
- No tests/build/Worker runtime were run. CI is still being conserved; this is source-only progress, not verified readiness. Cross-device settings/secret sync remains unimplemented by design until a separately reviewed client-side encrypted-vault protocol exists. Browser URL validation still cannot guarantee DNS pinning inside WebView.


## 2026-12-09 runtime-safety pass
- Source checkpoint before this note: `5e44b4d8e34d42645638f3e713190124aad9468d` on `work/recover-local-progress`.
- WorkManager stop now signals ScriptRunner cancellation; cancellation propagates into HttpEngine and aborts an active OkHttp call. HTTP cancellation preserves CANCELLED status. POST/PATCH retries require an Idempotency-Key; added regression coverage but did not run tests.
- Workflow deletion tombstones, equal-version conflict protection and local/server resolution UI remain source-only and untested. Browser Manager exists, but WebView DNS validation is not socket-level pinning.
- No build, tests, migration execution, deployment, phone test, merge, or release. Cross-device settings/secret sync remains unimplemented.


## Final static-pass checkpoint — 2026-12-09
- Latest source HEAD before this note: `20e829c508c90226eb1e98043cb8cd8dc49605f3` on `work/recover-local-progress`.
- Added body-level credential detection to prevent legacy HTTP request bodies with obvious literal token/key/password fields from being uploaded; placeholders must occupy the full credential value. Regression test added.
- The latest pipeline is skipped due `[skip ci]`, not passed. CI quota remains a constraint; no build or tests were run.
- Outstanding: settings/secret sync via reviewed client-side encryption; end-to-end tests of tombstones and conflict choices; browser WebView socket-level DNS protection; confirm real Worker/D1 configuration. Do not test on phone or merge/release.


## 2026-12-09 sync correctness/UI checkpoint
- Source HEAD before this note: `1146cc88f6ee0d0b8d0affbaeca35b99efbcef7e` on `work/recover-local-progress`.
- Worker uses stable canonical JSON for workflow equality checks. Android deletion tombstones are versioned above the deleted copy; stale remote tombstones no longer erase newer local deletion intent. A newer server workflow encountered for a locally deleted ID triggers one bounded deletion retry rather than automatic restoration.
- Replaced inert secret-storage run/open buttons with a direct secrets-management navigation action. AI integration status now uses the configured secret key name.
- All changes remain unverified by compilation/runtime tests; CI pipelines were skipped. No phone test, merge, or release.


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
- SecretsScreen now offers manual client-encrypted upload/restore, explicit overwrite confirmations, separate passphrase entry, allowlisted settings, and no passphrase persistence. All code is source-only and unverified.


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


## Worker JSON resource-boundary pass — 2026-12-09
- Hardened `backend/worker/src/index.ts` canonical JSON serialization with depth 64 / 50,000-node budgets to reduce stack/CPU abuse from adversarial deeply nested workflow payloads.
- Workflow IDs now use a constrained identifier alphabet. Explicit invalid/unsafe/out-of-range versions are rejected; only an omitted legacy version defaults to 1.
- Commits: `75437a98711192f7bafad3613b814dcfc58586c8` and `e73905a8f986e97b88f78d9a90f4bfbfc03b8a83`.
- These commits used `[skip ci]`; Worker typecheck/tests were not run. Treat as source changes only, not verified.


## Browser error disclosure hardening — 2026-12-09
- Browser Manager now displays only the execution status and a generic pointer to history instead of rendering raw exception text in the UI, reducing the chance that URLs or other sensitive request details are shown directly.


## Boot event receiver hardening — 2026-12-09
- Changed `EventTriggerReceiver` to `android:exported="false"`. This reduces the ability of another app to directly invoke the receiver using the vendor quick-boot action and trigger user-configured workflows.
- Android manifest/device behavior not yet build- or device-verified.


## Sensitive-field variable-placeholder bypass closed — 2026-12-09
- Sensitive HTTP headers, query fields, URL query values and recognizable body credentials now accept only explicit {{secret:NAME}} placeholders (and Bearer {{secret:NAME}} for Authorization). Generic {{var}} placeholders are rejected in sensitive fields because the validator cannot prove the variable is secret-derived.
- Updated editor, cloud-sync guard and recursive runner validation consistently; added regression cases for ordinary variable placeholders. Tests are unrun.


## Vault restore persistence hardening — 2026-12-09
- Added `SecretStore.replaceAll` and an Android implementation that encrypts all values before a single `SharedPreferences.commit()`. Vault restore and rollback now replace the secret set rather than issuing many asynchronous writes, reducing partial-restore risk.
- Added JVM tests for `InMemorySecretStore.replaceAll`. Not run; Android Keystore/storage failure injection remains outstanding. Secrets and settings live in separate preference files, so cross-file rollback is still best-effort, not a true database transaction.


## Vault passphrase lifecycle — 2026-12-09
- Passphrase state is also cleared when remote-vault lookup fails or no remote copy exists, not only after crypto operations or confirmation cancellation.


## Backend connectivity status — 2026-12-09
- Added `BackendClient.checkHealth()` and a user-triggered Integrations health probe. A configured URL is no longer shown as connected until `/health` returns the expected `ai-automation-hub-backend` service identity; error detail remains generic.
- Source-only; no Android build or deployed Worker test has run.


## Sensitive query/header name consistency — 2026-12-09
- Aligned the editor, cloud-sync guard and recursive validator on a broader set of sensitive HTTP field names, including refresh tokens, API-key variants, proxy authorization, access keys and session/cookie fields.
- Added regression assertions for refresh-token query values and access-key headers. Not run.


## Settings sync action result — 2026-12-09
- The Settings sync row now awaits the backend result instead of launching a fire-and-forget coroutine. It disables duplicate requests while running and surfaces generic success, conflict guidance to Account, expired-session, or network/configuration feedback without echoing raw backend details.
- Source-only; no Compose compile or runtime sync test has run.


## Final source checkpoint for this work pass — 2026-12-09
- Source checkpoint before this documentation commit: 836701c4d770e6311c0ea178bcce963c45297bf1.
- Latest pipeline at that checkpoint: 3174239505, skipped. No current build/test proof; deployment and device tests remain deferred.


## Browser security warning exposed in UI — 2026-12-09
- Browser Manager now explicitly tells users that its DNS check does not pin the actual WebView socket destination and warns against internal-network or critical operations until this is resolved.
- This is disclosure only, not a fix. A socket-pinning-capable proxy/runner architecture remains a release blocker.


## Backend security and connectivity follow-up — 2026-12-09
- Worker auth configuration now rejects low-diversity placeholder secrets (a sanity check only; still use a cryptographically random secret). Login for an unknown username performs dummy PBKDF2 work before returning the same generic 401 message.
- Added explicit `/health` check UI. The button only probes the saved URL; edits invalidate old status, and the row stays unverified until the expected Worker service identity is returned.
- Settings sync now awaits and displays generic result states, including directing 409 conflicts to Account.
- `SecretStore.replaceAll` is now an explicit contract implemented by Android Keystore storage, in-memory storage, and delegating adapters. Vault restore uses the atomic Android preference replacement path.
- Source review only. CI pipeline remains skipped; do not mark build/tests/runtime as passed.


## Schedule stability follow-up — 2026-12-09
- ScheduleManager now clamps persisted/imported interval values to 15 minutes–7 days before creating WorkManager requests, avoiding crashes from corrupted preference values. Flex duration is bounded by the interval.
- SchedulesScreen now keys its rows to the refresh state; toggling or changing an interval refreshes the displayed switch/status rather than incrementing an unread state variable.
- Added `ScheduleIntervalPolicyTest` for min/max and presets. Not run due to the known CI quota/runner limitation.


## Vault ciphertext format compatibility — 2026-12-09
- `VaultCrypto.decrypt` first verifies the current AES-GCM AAD format, then falls back only on an authentication-tag failure to the prior no-AAD format. The legacy ciphertext still has to pass AES-GCM authentication; all newly encrypted payloads continue using authenticated metadata. This prevents older encrypted copies from becoming unrestorable after the AAD hardening.
- Added a JVM regression test generating a legacy-format encrypted payload. Not run; UI-level re-encryption behavior still needs verification.


## WorkManager isolation and vault input bounds — 2026-12-09
- Added a dedicated tag to periodic and one-shot script work. `ScheduleManager.cancelAll()` now cancels only tagged workflow jobs and resets persisted schedule status, instead of globally cancelling unrelated WorkManager tasks.
- Vault decrypt now enforces the same maximum passphrase length as encrypt (12–256 chars); a regression assertion was added. Not tested at runtime.


## Vault now includes provider configuration — 2026-12-09
- Vault bundle format v2 includes AI endpoint, model, configured secret name, and the HTTPS backend URL alongside basic settings and encrypted secret values. The backend auth token remains device-specific and is not copied.
- Restore applies the expanded settings to the appropriate preference stores; validation rejects unsafe URLs and malformed secret names. Version-1 bundles are validated then migrated with empty endpoint/model/backend URL and default `AI_API_KEY`.
- Added codec tests for v1 migration and unsafe configuration. Tests not run; cross-device restore is not runtime verified.


## AI endpoint configuration validation — 2026-12-09
- AI configuration now validates URL syntax and HTTP(S) scheme, requires a host, rejects embedded credentials/query/fragment, bounds model length, and validates the secret-name identifier before persisting settings or sending a key. Values are trimmed before save. Plain HTTP remains explicitly warned for user-chosen local endpoints.
- Added `AiEndpointPolicyTest`; not run due the CI quota limitation.


## Worker-side inline-credential rejection — 2026-12-09
- Added recursive server-side validation before workflow persistence. HTTP sensitive headers/query fields and URL query parameters reject literal credential values; recognizable token/key/password fields in HTTP bodies are also rejected. Exact `{{secret:NAME}}` placeholders are permitted, with `Bearer {{secret:NAME}}` allowed only for Authorization headers.
- This mirrors Android guards but does not prove arbitrary free-form bodies contain no secret. No Worker TypeScript test/build ran; backend test infrastructure remains a release blocker.


## Backend unit-test harness — 2026-12-09
- Added `backend/worker/package.json` and Node 22 built-in tests for `containsInlineWorkflowCredential`, and added a dedicated `backend_unit_tests` CI job that does not install Android SDK packages.
- Tests cover literal sensitive headers, exact secret placeholders, URL/query/body credentials, nested branches, malformed query values and avoiding false positives on unrelated workflow data. Not run in this environment; Node's built-in TypeScript stripping is used to avoid external dependencies.


## Background execution toggle now functional — 2026-12-09
- The global background setting now persists synchronously, pauses tagged script work while retaining each schedule's enabled preference, and re-enqueues enabled periodic jobs when switched back on. `ScheduleStatus.PAUSED` is shown in the schedule UI.
- `ScriptRunnerWorker` and the boot receiver fail closed while the global toggle is off. No WorkManager runtime/device verification has run.


## Restore side-effects reconciliation — 2026-12-09
- After vault restore, AppNavigator now refreshes the theme and reconciles scheduled jobs with the restored global background setting. Disabled state pauses jobs; enabled state re-enqueues each saved enabled schedule. Not runtime-verified.


## HTTP timeout setting now affects runtime — 2026-12-09
- `step_timeout_sec` is now passed from ScriptRunner into ScriptEngine and exposed to HTTP steps as a global maximum. A longer configured HTTP step is capped at 15/30/60 seconds according to Settings; a shorter step timeout remains unchanged.
- Settings label changed to `Макс. HTTP-таймаут` with explanatory copy. Added two JVM regression tests; not run.


## Compile-blocker and restore rollback fix — 2026-12-09
- [x] Correct Kotlin import ordering in `ScheduleManager.kt` (declarations appeared before imports, which is a compile error).
- [x] Prevent a failed/rolled-back vault restore from invoking the success-side settings/scheduler reconciliation callback.
- [ ] Verify by Android unit-test/build job; not run yet.


## Real scenario detail screen — 2026-12-09
- [x] Replace demo-only hardcoded status/time/log/step content with the selected script's actual definition and persisted execution history.
- [x] Add real run-now and open-editor callbacks; display empty and missing-script states honestly.
- [x] Show the latest actual execution log, status and duration rather than invented successful runs.
- [ ] Verify Compose compilation and navigation through Android unit/build job.


## Account screen no-op navigation — 2026-12-09
- [x] Wire the account/session index rows to the real Settings screen instead of leaving their click callback empty.
- [ ] Verify navigation and Compose compilation in Android build.


## Onboarding demo behavior — 2026-12-09
- [x] Correct the welcome screen so its demo description matches the actual local variable/condition/notification workflow instead of claiming HTTP/Telegram calls.
- [x] Make “run demo” actually execute the local demo after ensuring it exists; make “open scenario” navigate to the actual scenario history/detail screen.
- [ ] Verify first-run flow and execution in Android build/runtime tests.


## Vault restore success reporting — 2026-12-09
- [x] Keep a successful vault restore marked as successful if follow-up UI/scheduler reconciliation fails; surface a separate warning instead of reporting decryption/restore failure after data was already committed.
- [ ] Failure-injection test and runtime verification remain pending.


## Browser cleartext transport policy — 2026-12-09
- [x] Browser Manager now rejects HTTP and non-HTTPS URLs for top-level navigation, subresources and typed address navigation; authenticated cookies/session data are not intentionally sent over cleartext HTTP.
- [x] Add pure URL-scheme regression tests.
- [ ] This does not solve WebView socket-level DNS pinning; the browser remains not release-secure until that transport boundary is redesigned and tested.


## First-run onboarding state fix — 2026-12-09
- [x] Fix `firstRun` as mutable Compose state; previously callbacks wrote SharedPreferences but never changed the remembered state, so the onboarding screen could remain visible after skip/demo.
- [x] Centralize idempotent demo creation and ensure “open scenario” works on a fresh install before the demo has been created.
- [x] Persist first-run completion synchronously and update Compose state for run, open and skip actions.
- [ ] Verify first-run flow and demo execution in a build/runtime test.


## Scenario detail navigation escape — 2026-12-09
- [x] Add an explicit return-to-journal action so opening a scenario detail does not trap the user on a screen whose decorative dock has no navigation callbacks.
- [ ] Verify navigation and screen state restoration in the final UI test.


## Background network constraints — 2026-12-09
- [x] Periodic schedules now recognize Open URL and Browser Manager steps as network-dependent, including when nested inside condition branches, loops, foreach, and confirmation branches.
- [x] Added unit tests for direct and nested network-dependent steps; tests not executed yet.


## Browser TLS failure handling — 2026-12-09
- [x] Explicitly cancel WebView navigation on TLS/certificate errors and surface a generic warning; no “continue anyway” bypass is offered for authenticated sessions.
- [ ] Device/browser runtime test remains pending; DNS socket pinning is still an unresolved release blocker.


## Worker authentication configuration regression tests — 2026-12-09
- [x] Exported the pure auth-secret sanity validator for unit tests and added coverage for missing/short secrets, repeated-character low entropy, padded whitespace and a valid diverse secret.
- [ ] Node Worker tests have not been executed in this environment; deployment secret must still be independently generated and configured in Cloudflare.


## Scenario detail execution feedback — 2026-12-09
- [x] Detail-screen Run now awaits the actual execution result, disables duplicate taps while running, displays the returned status and refreshes the persisted execution history/log on completion.
- [ ] Verify Compose compilation and execution-state behavior in the final build; not run yet.


## SSRF reserved-address coverage — 2026-12-09
- [x] Expanded URL guard to reject additional special-purpose IPv4 anycast ranges, ORCHIDv2 IPv6, and NAT64 destinations that embed private/reserved IPv4 addresses.
- [x] Added regression cases to `UrlGuardTest`; execution still pending.


## Android build-toolchain alignment — 2026-12-09
- [x] Align Android Gradle Plugin with the checked-in Gradle 8.11.1 wrapper (`AGP 8.9.0`), retaining Kotlin 1.9.22 and Compose compiler extension 1.5.10.
- [ ] Build remains unverified; this is compatibility alignment, not a passing build claim.


## Android backup boundary — 2026-12-09
- [x] Disable OS-managed app backup so local automation definitions, execution history and preference files are not silently copied outside the app's explicit encrypted vault flow.
- [ ] Verify backup/restore behavior on supported Android versions; this does not replace device testing.


## Continuation handoff — 2026-12-09 11:56 UTC
- Current working branch: `work/recover-local-progress`; source checkpoint `7fa50c9736a2b2515d7c747ea96010956a4a3aa3`.
- Recent implementation: Android accessibility action editor/picker/serialization/AI safety/validation, foreground wait and AccessibilityNodeInfo lifecycle; browser proxy DNS pinning regression cases; X/TikTok local disconnect controls; schedule network-classifier parity.
- Keep doing integrated source work; do not launch CI/build/device tests until the user approves the readiness/build stage. Current code and tests are not verified by compilation.


## Integrated security follow-up — 2026-12-09 11:58 UTC
- Latest confirmed source HEAD before this handoff update: `f147316b46f06ba6e307c0c4de1dddea1aadb281` on `work/recover-local-progress`.
- `PinnedWebViewProxy.kt` now implements a loopback HTTPS CONNECT proxy. It resolves each CONNECT host once, rejects the full answer if any IP is private/reserved, then connects to the validated `InetAddress` object without a second DNS lookup. WebView proxy override is fail-closed; no direct fallback. Parser regression tests exist. **Not yet compiled or runtime-verified**; confirm WebView proxy support, lifecycle teardown, and actual subresource behavior in the final verification stage.
- TikTok upload URL policy now accepts only the official `open-upload.tiktokapis.com` host rather than arbitrary subdomains of `tiktokapis.com`; added regression tests for evil subdomains and the bare API root.
- TikTok Worker OAuth claim consumption now uses a conditional `DELETE … RETURNING` after state validation, so concurrent requests cannot both receive the same one-time claim. The `claim` and `refresh` endpoints now also use rate limits. OAuth callback and native code-exchange state rows are consumed atomically before the one-time token exchange, closing SELECT/DELETE race windows.
- These changes are source commits only; no Android compile, JVM tests, Worker tests/typecheck, deployment, or phone test was run. CI quota remains constrained; do not trigger pipelines until the implementation is batched and an approved final verification window is available.
- Still not release-ready: current-source build/tests are unverified; Cloudflare D1 migrations and secrets are not deployed/verified; actual two-device encrypted vault restore/sync is unverified; real X/TikTok provider credentials/callback registration and end-to-end publishing are not verified; no merge/release. Continue the integrated audit rather than treating this checkpoint as completion.


## OAuth account-binding and final source-audit checkpoint — 2026-12-09 12:00 UTC
- Current branch HEAD observed during audit: `79fd9ba018da807270a4c11ee179c15959b37e48` (`fix: correct account sync session handling block structure [skip ci]`). Branch continues to receive parallel source-only commits; re-fetch HEAD before any future edits.
- Tightened TikTok upload URL allowlist to the official `open-upload.tiktokapis.com` host and added regression cases for untrusted subdomains/root host.
- Hardened TikTok OAuth against concurrent replay: callback and native exchange state rows are atomically consumed with conditional `DELETE … RETURNING`; claim rows are atomically consumed after state validation. Claim/refresh routes are rate-limited.
- Added D1 migration `0005_tiktok_token_binding.sql`: Worker stores only a SHA-256 fingerprint of the TikTok refresh token, binds it to the authenticated Hub user, checks ownership before refresh, and conditionally rotates the fingerprint after provider token rotation. Health readiness and Node regression fixture now require the eighth table. Migration and test edits are source-only and not executed.
- A duplicate local timestamp declaration introduced during the callback hardening was found in static review and fixed in the following commit. This demonstrates why final Worker syntax/typecheck and Android compile are still mandatory; do not treat source review as build proof.
- No CI/build/tests/device run has been performed. Cloudflare D1 migration 0005 and secrets are not deployed; the actual TikTok/X app registrations and OAuth/publishing are not verified; two-device vault restore is not runtime-verified. No phone testing, merge, or release. Continue source audit until the integrated implementation pass is ready, then request approval for one final build/test pass.


## Unified diagnostics module — 2026-12-09 12:04 UTC
- Source HEAD observed before this note: `ceb6e6149206872be491c981447e1f81aa90217e` (`test: require approval before X publishing side effects [skip ci]`).
- Added a single in-app `Llama Diagnostic · AI Hub` entry point: new Diagnostics screen is reachable from Settings and the overflow navigation; launcher label now identifies both product origins. It checks Android runtime, local scenario count, encrypted-secret integrity (without showing values), Accessibility, notification permission, AI HTTP provider setup, WebView proxy API support, account state and configured backend health. Diagnostics do not upload workflows or secret values.
- Important truthful limitation exposed in the screen: a bundled local GGUF/llama.cpp inference runtime is not present in the current source. The existing AI generator uses a configured HTTP endpoint; a true offline local model runtime remains an implementation gap, not something the diagnostic module can fake.
- The diagnostics screen, navigation, and manifest changes are source-only and have not been compiled or tested. Review compile compatibility and screen behavior in the eventual approved final verification pass.


## Latest source checkpoint — 2026-12-09 12:06 UTC
- Branch: `work/recover-local-progress`; source HEAD before this note: `f16dcdfa066e27e1ecdf7e7065136b0f2f31163f`.
- X publishing is wired as a deterministic workflow step; browser-only workflows are blocked from headless scheduling; sync response application is hardened; diagnostics validates workflow structure; Accessibility resource IDs and lifecycle are fixed.
- The app is not ready to build/release: native local Llama inference is still absent, and external backend/provider setup plus runtime verification are outstanding. Continue source work; do not run build/tests/device checks until the user authorizes that stage.


## Latest continuation handoff — 2026-12-09 12:10 UTC
- Source HEAD before this checkpoint: `982e77a2dbb21d635b51b7cb8abb7a115d20b2b9`, branch `work/recover-local-progress`.
- X publishing step is now wired through the workflow engine with mandatory approval and secret-taint protections; Android action editor is beginner-accessible; scheduler refuses headless authenticated-browser actions; sync validates complete remote responses before applying changes.
- Keep the build gate closed until the code-only pass is finished and the user explicitly authorizes building. Current HEAD is not compiled/tested. Native local LLM runtime and external Cloudflare/provider setup are outstanding.


## Integrated continuation update — 2026-12-09 12:20 UTC
- Branch `work/recover-local-progress`; observed HEAD before this handoff note: `47adf41610e5d7e42141ff8a4d80ea5893aaeb58` (`fix: detect encoded credentials in cleartext URL paths [skip ci]`). No merge/release; no phone testing.
- Unified the old Llama Diagnostic identity into the AI Hub app source: launcher label, navigation route, Settings entry and a local diagnostics screen. It reports device/API, local script count, secret-store integrity status without exposing values, Accessibility and notification permission, HTTPS AI endpoint setup, WebView proxy API support, account/backend state. It explicitly states that a bundled GGUF/llama.cpp local inference engine is absent; HTTP AI is not misrepresented as local inference.
- Added Android runtime and Worker-side guards against secret-bearing cleartext HTTP, including sensitive headers/query/body, secret placeholders, credential-like URL paths and Telegram bot-token paths. AI provider credentials now require HTTPS in the editor/provider execution path and encrypted vault restore validation.
- Fixed an actual source compile blocker in X OAuth callback handling: an undefined `isCancelled()` call had been placed inside `completeCallback`, where no cancellation callback exists. Removed it; the cancellable X publish method retains cancellation handling through `HttpEngine`.
- Added cancellation propagation through TikTok creator lookup, staging of the user-selected video, API requests, in-flight chunk uploads and status polling. The upload call is cancelled if the owning coroutine is cancelled, and cancellation is rethrown rather than converted into a false publication result.
- Improved legacy X/TikTok token refresh behavior when older installs lack expiry metadata: if a refresh token exists, refresh rather than treating the access token as immortal.
- Added/updated regression tests for cleartext credential transport and AI endpoint policy. Tests have NOT been run on this HEAD. GitLab pipelines for commits tagged `[skip ci]` are skipped; CI quota was previously exhausted. The old green pipeline is not evidence for current source.
- Remaining release blockers are still real: current full Android compile/JVM tests and Worker typecheck/tests unverified; Cloudflare AUTH_SECRET/D1 migrations/deployment not verified; true on-device local LLM runtime not bundled; browser IP pinning implemented in source but needs runtime/build verification and careful bypass review; OAuth and actual publishing need provider credentials/scopes and runtime confirmation; two-device encrypted vault/settings sync needs an end-to-end test; final UX and app-level regression audit remains. Do not claim product complete until these are closed.


## Social publishing cancellation + transport follow-up — 2026-12-09 12:22 UTC
- Observed branch HEAD before this note: `1f61a0946f4ce7d424bc3f262b9bfc5b2ebcb7c6`.
- X publishing now passes the owning coroutine's cancellation state to `HttpEngine` and exposes an explicit cancel control. The X OAuth callback no longer contains the undefined cancellation call found during source review.
- TikTok video publishing now propagates cancellation across creator info, video staging, API calls, chunk upload (including cancellation of the active OkHttp call), and status polling; UI exposes a cancel action and warns that a server-accepted publication may still complete. Network aborts are checked against cancellation rather than always reported as a generic failure.
- Android cleartext-HTTP policy now also blocks literal credential patterns in URL paths, including Telegram bot-token path patterns, with regression tests. Backend sync-side validation applies the same path policy.
- No current build, JVM test, Worker typecheck/test, runtime OAuth, or publication was executed. Source edits remain unverified until one consolidated verification pass; CI is deliberately skipped during implementation to avoid wasting the known quota. No device testing or release actions.


## Browser socket-verification hardening — 2026-12-09 12:25 UTC
- Observed HEAD before this note: `f3fe98ec251e613f8adf5c2530f8c7294c8d987a`.
- Browser Manager now records successful CONNECT tunnels at the actual proxy socket boundary and tracks which destination hosts have established a pinned connection. A page is not considered verified merely because `ProxyController.setProxyOverride` returned: the current page host must have been observed through the local proxy before page reading, AI suggestions, form actions, or workflow BrowserAction execution are enabled.
- A page navigation resets the verified state; TLS errors invalidate it; failed proof disables navigation and browser actions. IPv6 host brackets are normalized for host matching. This is a source-level safety gate, not yet runtime proof that all WebView traffic uses the proxy; the final device/runtime test is still required.
- Browser AI requests, browser action execution, scenario runs and proxy setup now propagate coroutine cancellation instead of swallowing it as a generic exception.
- Social publishing has explicit X/TikTok cancel controls and cancellation reaches network/upload operations. If a platform already accepted a publish request, cancellation cannot guarantee that the remote post will be withdrawn; the UI says to check platform status.
- No build/test was run; commits still skip CI due prior quota exhaustion. Do not phone-test, merge, or release before the consolidated verification pass and explicit user approval.


## Browser first-connection fail-closed check — 2026-12-09 12:27 UTC
- Observed HEAD before this note: `e11f46a1b8985d5979e6c5f26a5384d07c5af855`.
- Added an explicit user-triggered WebView proxy self-test before the first user-supplied URL can be opened. It loads only `https://example.com/`, and initial redirects/subresources to other hosts are blocked until the local proxy records a successful CONNECT for that host. The user-entered GO control remains disabled until the test has proved that WebView traffic reached the proxy socket. The active site must independently be observed through CONNECT before browser actions or workflow BrowserAction steps are allowed.
- This reduces the risk of exposing an arbitrary user-supplied URL if WebView proxy override is ineffective; only the fixed public test host is used for the first probe. The implementation remains unverified until build/runtime testing proves Android WebView behavior on the supported WebView versions.
- Current source remains unbuilt and tests remain unrun. No phone test, merge, or release.


## Local LLM dependency compatibility check — 2026-12-09 12:28 UTC
- Observed HEAD before this note: `2a21c11d6d13d2f177934e26770058c37e573c08`.
- Evaluated the public Llamatik llama.cpp Android library as a candidate for the missing on-device GGUF runtime. The current upstream release line uses Kotlin 2.4.21, AGP 9.5.3 and compileSdk 37; even the older checked release line uses Kotlin 2.2.x and AGP 8.11+. This app currently uses Kotlin 1.9.22 / Compose compiler 1.5.10 / AGP 8.9.0 / Gradle 8.11.1. Adding that artifact directly would be incompatible with the present compiler/toolchain, so I did not add a dependency that is likely to break compilation or falsely claim offline inference.
- Local llama.cpp/GGUF inference remains an explicit blocker requiring a deliberate toolchain migration and then a real model-download/load/generate test. Existing HTTP AI remains a remote provider and is clearly labeled as such in diagnostics.


## Multi-step browser navigation behavior — 2026-12-09 12:29 UTC
- Observed HEAD before this note: `a9f9d7239bedf82f92f087df67f0afaba0aa8c54`.
- Browser workflow CLICK/SUBMIT steps now allow the WebView navigation callback to arrive and wait for the next document to finish with the current host's proxy CONNECT verified before the next workflow action proceeds. Failed/unverified navigation stops the sequence rather than executing the next step against a stale page.
- This is a source-level coordination improvement; race behavior and the 20-second navigation timeout still require automated/runtime verification.


## Browser navigation failure handling — 2026-12-09 12:29 UTC
- Observed HEAD before this note: `458504214c7049bfc81e98fa38f7df9131eaa25f`.
- Added main-frame WebView network-error and HTTP-error handlers. Failed navigation, TLS errors, or HTTP status >= 400 invalidate the active-page verification so browser actions and workflow steps cannot operate on a WebView error/interstitial page just because a CONNECT tunnel existed.
- The current Browser Manager policy is intentionally strict: initial fixed-host proxy self-test; HTTPS-only browsing; socket-level destination IP pinning; current-host CONNECT verification; origin-bound confirmation for mutations; wait for verified navigation after click/submit; and fail closed on unverified/error pages. These remain source-only until runtime validation.


## Final source review checkpoint — 2026-12-09 12:30 UTC
- Observed HEAD before this note: `91d960fc7606993bb66a223a8db8c41779228e45`.
- X refresh requests now receive the same cancellation callback as X post requests, so cancellation can stop the HTTP call instead of waiting through a separate token-refresh request first.
- The most recent integrated pass also adds Browser Manager first-use proxy self-test, per-host socket tunnel tracking, navigation waits between click/submit steps, main-frame HTTP/network error guards, and explicit X/TikTok publishing cancellation controls.
- No current-head compile or test evidence exists. The current branch is intentionally using `[skip ci]` while the implementation pass is being batched. The known prior GitLab/GitHub CI quota issues still apply; do not treat skipped pipelines as tests.
- Not ready for final build approval: the true local GGUF/llama.cpp runtime is not integrated; toolchain compatibility requires a planned Kotlin/AGP/Compose migration. Cloudflare deployment secrets/D1 migrations and actual OAuth/publishing still require external setup; cross-device vault needs end-to-end testing; current Android and Worker source needs a consolidated build/test pass.


## Continued static audit — 2026-12-09 12:33 UTC
- Branch `work/recover-local-progress`; static review started from HEAD `7581511665e54fb288a04ace92ae61539623a301`.
- Fixed two additional source-level compile blockers found during the consolidated audit: (1) `BrowserScreen.shouldOverrideUrlLoading` returned a `WebResourceResponse` where Android requires a Boolean; it now fails closed with a clear navigation error. (2) `AppNavigator` omitted the required `onRunScript` callback when constructing both phone and tablet layouts; the existing execution callback is now passed through.
- Fix commits: `7e20ed2a0fc864e9f11ccdcff45840f110207128` and `a4bb0e89823fce8813f0b8f61afa0569a7b0dcad`.
- These are source fixes only. Current-head compile/tests remain unverified; no CI was launched because the latest known GitLab pipelines were blocked by exhausted CI quota. No phone test, merge, or release.
- Remaining product blockers are unchanged: configured/deployed Worker+D1, provider credentials/permissions and real OAuth/publishing verification, two-device vault round-trip, bundled on-device LLM runtime if offline inference remains required, and a consolidated Android/Worker verification pass.


## Browser tunnel-proof race fix — 2026-12-09 12:36 UTC
- Current branch: `work/recover-local-progress`; source HEAD before this journal update: `fa1c646c1a3d098bb702fef574ea8493a5067202`.
- Fixed a stale-proof weakness in Browser Manager: a historical CONNECT to a host is no longer enough to validate a later navigation. Proof now requires a CONNECT established after navigation start or an actively open tunnel to that normalized host.
- Tunnel lifecycle counts are tracked per host and decremented atomically on close. Added a pure policy regression test for historical, recent and active tunnel cases.
- CI was triggered automatically by the source push and failed immediately with `ci_quota_exceeded` for `backend_unit_tests`, `verify_and_build_debug`, and `release_build`; no runner started, no compilation/tests occurred, and no APK artifact was produced. Pipeline: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3174844908
- Do not infer successful verification from these commits. No phone testing, merge or release.
- Remaining before a truthful “build-only” handoff: current-head compile and all tests; resolve any compiler/test failures; local GGUF inference runtime (not implemented); deploy/configure Cloudflare Worker+D1 with real secrets; real X/TikTok app registration/permissions and live OAuth/publish checks; two-device encrypted vault round-trip. Provider and Cloudflare setup require account-owned credentials and cannot be truthfully marked done from source-only changes.


## CI quota protection — 2026-12-09 12:37 UTC
- Latest branch HEAD before this note: `30860588fd2c74bb871fa4b7ef060f0621817667`.
- Updated `.gitlab-ci.yml` so source pushes do not repeatedly create jobs that immediately fail while the free CI quota is exhausted. Verification now runs only when explicitly started with `RUN_VERIFICATION=true`, or for a tag. When implementation is ready for the one consolidated build/test pass, manually run a GitLab pipeline with that variable set. Branch release packaging remains manual.
- This change does not claim tests passed and does not start a build.


## Vault payload bounds — 2026-12-09 12:42 UTC
- Source commits: `8e8fe84544d6ca34d5823a07336de5129758a283` and `38372b2484f8ec4af0e891eb3c6801e18588b937`.
- `VaultCrypto` now rejects oversized plaintext before UTF-8 allocation, bounds encoded encrypted-vault fields before Base64 decoding, enforces a 500,000-byte ciphertext ceiling aligned with the Worker API, and checks the decrypted plaintext ceiling. Added JVM regression cases for oversized inputs.
- Verification: NOT RUN. Pipeline is skipped intentionally because CI quota is exhausted; no compile, JVM test, APK, phone test, merge, or release.


## Scenario JSON input bound — 2026-12-09 12:44 UTC
- Source commit: `602da47633d8a40dc56c7991e2bef36e34233799`.
- `ScriptDefinition.fromJsonSafe` now rejects serialized scenario input larger than 1,000,000 characters before passing it to Gson. Added a JVM regression test for oversized imported/synced JSON.
- Verification remains NOT RUN due exhausted CI quota; no compile/test result is implied.


## Vault authentication downgrade fix — 2026-12-09 12:45 UTC
- Source commits: `67f904e179dea87cfd7bae9f881d539fc2b9d1c3`, `d4c077201f548d1ebf7535acd702961d7a26470f`, `7e79f3a93cc02a9d707869b18dd843faa81e1790`.
- Audit found a real crypto issue: decrypt tried legacy no-AAD mode after AES-GCM AAD failure, which could allow a version-field tamper/downgrade. New payloads now explicitly set `aadVersion=1`; decrypt selects legacy mode only for explicit/missing legacy marker and never falls back after an authenticated tag failure. Worker GET/PUT and D1 migration `0006_vault_aad_version.sql` persist that marker across devices. Added regression assertion for AAD downgrade.
- Existing D1 deployments must apply migration 0006 before deploying this Worker revision. This change is source-only and NOT VERIFIED; no build/tests ran because CI quota is exhausted.


## Vault format round-trip/readiness follow-up — 2026-12-09 12:46 UTC
- Source commits: `e4182e477d92e3be50531fc19eaadd3654a66e33`, `4e942549670bc362bfc206007eaea38c16529205`.
- Android vault restore now reads `aadVersion` from Worker responses (missing field remains legacy 0). Worker health checks the actual `aad_version` column, not only table existence, so a deployment missing migration 0006 should fail readiness instead of later failing vault requests. Added mocked health regression coverage; NOT RUN.


## Strict workflow decoding and migration checklist — 2026-12-09 12:49 UTC
- Source commits: `73c99889b6ccb16f48750b2810b0d5416f135482`, `8567852e03200b95fbb0f7c8c81dc37980739c87`, `b6a01cc6887409d9f43de4b0c3a17d7e7359209f`.
- Corrected Worker deployment documentation to explicitly include migration `0006_vault_aad_version.sql` and explain why readiness stays unhealthy without the new column.
- Hardened Android scenario decoding: malformed nested step lists and non-object entries now reject the scenario instead of being silently dropped; top-level null steps are also rejected before execution. Added JVM regression cases.
- Latest HEAD: `b6a01cc6887409d9f43de4b0c3a17d7e7359209f`.
- Verification NOT RUN. CI remains intentionally skipped to preserve exhausted quota; no Android compile, JVM/Worker tests, APK, deployment, phone test, merge, or release.


## JSON parser depth guard — 2026-12-09 12:50 UTC
- Source commits: `13b48b7a2821a9d5555a3951d7b7f757ee5a0b80`, `4ed2d2b191a72690313438c1d71663cf4186e6a9`.
- Added a pre-Gson structural scan that rejects scenario JSON with nesting depth above 64, while correctly ignoring brackets inside quoted strings and honoring JSON backslash escapes. Added JVM regression cases for excessive depth and bracket characters in ordinary text.
- Latest HEAD: `4ed2d2b191a72690313438c1d71663cf4186e6a9`.
- Not compiled or executed; no build/test result implied. CI remains skipped due exhausted quota. No phone test, deployment, merge or release.


## Checkpoint durability guard — 2026-12-09 12:50 UTC
- Source commit: `9919d8d917d07a54ceb4141be6833561efbe3ecb`.
- `ScriptRunner.saveCheckpoint` now checks the synchronous encrypted-preferences commit result. If persistence fails, it raises a generic internal failure that the engine records as a failed run instead of continuing while falsely implying resume state is durable.
- Latest source checkpoint: `9919d8d917d07a54ceb4141be6833561efbe3ecb`.
- Source-only; compile/tests NOT RUN due exhausted CI quota. No phone test, deployment, merge or release.


## HTTP secret-taint transport guard — 2026-12-09 12:51 UTC
- Source commit: `6198ac072fcefa64110cdbb24be99527192820e5`.
- Fixed a defense-in-depth gap: after a workflow resolves a secret-derived template, the HTTP transport previously received only resolved strings and independently rechecked cleartext requests with taint hardcoded false. `HttpRequestSpec` now carries `containsSecretDerivedSubstitution` from the step to `HttpEngine`; the transport rejects secret-derived cleartext before DNS resolution. Added JVM regression test.
- Latest source checkpoint: `6198ac072fcefa64110cdbb24be99527192820e5`.
- Not compiled/tested; CI quota exhausted. No phone test, deployment, merge or release.


## Per-step confirmation security — 2026-12-09 12:54 UTC
- Source commit: `6c84c6fc33fdf4d73bfa3bdcd6e9fd4983acf84f`.
- Approval now carries the exact workflow step ID; pending-confirmation records persist it. `approvePending` authorizes only that step. If execution reaches a second confirmation, it throws a new pause instead of approving it. Legacy pending records without a step ID fail closed.
- Added a regression test for two sequential confirmations. Updated UI and workflow confirmation handlers for the step-ID contract.
- Active execution routes `UserConfirmation` through `ScriptDefinition.kt`; the similarly named direct handler in `ScriptEngine.kt.backup` is an inactive backup and was not changed.
- Not compiled or executed. CI quota remains exhausted; no phone test, deployment, merge or release.


## Browser action pause checkpoint — 2026-12-09 12:56 UTC
- Source fix: the BrowserAction step now synchronously saves its checkpoint before raising a pending-confirmation pause, matching the X publish and Android action paths.
- This avoids relying only on an earlier step's checkpoint when the first confirmation occurs inside a nested branch or at a boundary where no prior durable checkpoint exists.
- Not compiled or tested; CI quota exhausted.


## Pending-confirmation persistence failure — 2026-12-09 12:57 UTC
- `ScriptRunner.recordExecution` now checks the synchronous save result for pending approvals. If persistence fails, the run is recorded/returned as `FAILED` with `PENDING_CONFIRMATION_PERSISTENCE_FAILED` rather than falsely reporting an actionable wait state.
- Source-only; CI/build/tests not run.


## Return durable confirmation-persistence result — 2026-12-09 13:02 UTC
- Follow-up source audit found the run path was persisting the converted FAILED result if pending-confirmation storage failed, but then discarding that return value and returning the original WAITING_CONFIRMATION result. Fixed run() to return recordExecution(...), so callers see the fail-closed result.
- This is source reviewed, not compiled or executed.


## Fail-closed resume checkpoint requirement — 2026-12-09 13:03 UTC
- `approvePending` now requires a successfully parsed checkpoint before resuming. Missing/corrupt checkpoints return `RESUME_CHECKPOINT_MISSING_OR_INVALID` and preserve the pending record; the runner does not start the workflow from step zero under an approval token.
- Prevents accidental replay of earlier side effects when a resume checkpoint has been lost/corrupted. Not compiled/tested.


## Rejection persistence guard — 2026-12-09 13:04 UTC
- `rejectPending` now checks synchronous deletion success before clearing the checkpoint or recording cancellation. If removal fails, it returns false and leaves resume state intact instead of falsely reporting rejection while a stale approval remains actionable.
- Not compiled/tested.


## Sync conflict preflight — 2026-12-09 12:58 UTC
- Source commit: `a950ecce6eedd81eb9c79e6a0d3ff0f95e3da9f2`.
- Added a preflight check for equal-version divergent workflow edits before applying deletion tombstones or writing live workflow rows. This prevents a normal 409 version conflict discovered later in a batch from leaving earlier deletions applied as a side effect of a failed sync request.
- Existing conflict rechecks remain in place for concurrent changes. Full transactional guarantees under races are not claimed.
- Not compiled or tested. GitLab CI quota remains exhausted; no deployment, phone test, merge, or release.


## One-time approval consumption — 2026-12-09 12:59 UTC
- Source commit: `bf0df95fc5b6c1e7380e26aaa384d9d70910a880`.
- Closed a replay window in `approvePending`: previously the pending approval was deleted only after the resumed workflow returned, so a failed durable delete could leave an old approval actionable after a side effect. The runner now durably consumes the approval before resuming; it restores it only when the runner reports `ALREADY_RUNNING`, and fails closed if restoration itself fails.
- Source reviewed only; Android compilation and tests not run because CI quota remains exhausted. No phone test, deployment, merge, or release.


## Resume checkpoint validation — 2026-12-09 13:01 UTC
- Commits: `ff4e8717bcd7ce529f36c119a2bf44f913c8e892`, `6c39b989062dae8b8f0fafa84af657a0eccb38d2`, `d775332a16a27f29ae43f0ec7a04824f5ac09ddf`.
- Runner now rejects saved checkpoints whose embedded workflow ID differs from the requested workflow, whose top-level step index is outside the current workflow, or whose secret-derived variable set is inconsistent. Engine also independently fails closed for foreign-workflow or out-of-range checkpoints, preventing callers that bypass the runner from skipping/replaying steps.
- Added regression coverage for foreign workflow ID and impossible step index. Test is committed but has NOT been executed; no compilation claim.
- CI quota/access remains unavailable. No phone testing, deployment, merge, or release.


## Checkpoint completed-step validation — 2026-12-09 13:01 UTC
- Commits: `f60ca11313d82da354711a2596677c585222f3ca`, `54569ae360936bb27647fafeed2626df5b207fe0`.
- Checkpoint validation now verifies every recorded completed step ID belongs to the current workflow, recursively including Condition branches, Loop/Foreach bodies, and UserConfirmation branches. This prevents a malformed checkpoint from marking a real side-effect step as already completed and silently skipping it.
- Added a regression assertion for an unknown completed step ID. Test remains unexecuted due CI quota/access limits.


## Runner/engine checkpoint parity — 2026-12-09 13:02 UTC
- Commit: `0011560914dfb2693ab9994a6274dcfae61af4f1`.
- Mirrored recursive completed-step-ID validation in the runner's checkpoint loader, not only in the engine. This matters because approval is consumed before resume: an invalid checkpoint must be rejected before consuming the pending approval, so the user can still see and resolve the pending item instead of losing it on a failed resume.
- Source-level reasoning only; test/build remain unverified due skipped CI pipelines.


## Malformed checkpoint null-collection guard — 2026-12-09 13:02 UTC
- Commits: `ce6810a22dda2448ddb8648ba6864ed2b05f37da`, `ac1caeddeef899c23862d6e45d3956bd2bf2349e`.
- Engine now checks for absent/null checkpoint collections before dereferencing them, so a parseable but incomplete JSON checkpoint fails closed instead of throwing an uncontrolled null dereference. Added regression coverage using a checkpoint payload with required collections omitted.
- Test/build remain unexecuted. Latest branch head should be rechecked; no phone testing, deployment, merge, or release.


## OAuth token freshness hardening — 2026-12-09
- X and TikTok clients no longer treat an access token with missing expiry metadata and no refresh token as indefinitely valid. Such legacy sessions now fail closed and require a fresh provider login; known-fresh tokens still work, and expired tokens with refresh tokens still attempt refresh.
- Reason: missing local metadata cannot prove provider token validity. This prevents stale credentials being reported as usable indefinitely.
- Source-only change. Android compile, JVM tests, Worker tests, provider OAuth, and runtime behavior remain unverified; no CI or device test was run.


## Browser navigation proof reset — 2026-12-09
- Browser Manager no longer reuses the previous page's `proxyTransportVerified` flag to authorize navigation to a different host. Navigation is allowed only after the proxy installation is ready; each new document resets transport proof, and mutating/browser automation remains blocked until a matching CONNECT tunnel is observed for that navigation.
- DNS/URL policy checks remain defense in depth. Actual WebView proxy override behavior still needs device-level verification; this source change is not proof of runtime socket pinning.
- Source-only; no Android build, JVM tests, device test, or CI run.


## Client sync semantic-conflict preflight — 2026-12-09
- BackendClient now checks every validated remote deletion against the current local workflow/tombstone state before applying any remote deletion. A later stale-deletion conflict therefore cannot leave earlier remote deletions partially applied.
- It also detects same-version divergent local/remote workflow content before mutation instead of silently keeping whichever copy happens to be local.
- This is a source-level guard, not a full SQLite transaction across all sync writes. Persistence failures during a later write can still require recovery; no compile/test/device/CI verification was performed.


## Large pre-build hardening pass — 2026-12-09 (source-only)
- Added a client-side sync-batch identity guard: duplicate live workflow IDs, duplicate deletion tombstones, and an ID appearing in both lists are rejected before any local mutation. This prevents response ordering from deciding whether the same workflow is deleted or restored.
- Added JVM unit tests for valid disjoint IDs, duplicate live IDs, duplicate deletion IDs, and live/deletion overlap.
- This does not provide a transaction across SharedPreferences writes and does not prove sync correctness under concurrent edits.
- Verification status remains unchanged: current branch has not been compiled and the new tests have not been executed; CI quota was previously exhausted. Do not report the app as build-ready until a current-head verification pipeline succeeds.
- Browser WebView socket pinning, real local GGUF/llama.cpp inference, Cloudflare deployment/secrets, provider-side X/TikTok configuration, and a real two-device sync/vault round-trip remain unresolved external/runtime gates.


## Browser transport wording correction — 2026-12-09
- The current source does contain `PinnedWebViewProxy`: it installs an AndroidX WebView proxy override, handles HTTPS CONNECT, resolves the destination once, rejects unsafe DNS answers, and connects the upstream socket to the validated `InetAddress` object without a second DNS lookup.
- Correct status: **socket-pinning mechanism implemented in source; WebView actually using that override and end-to-end runtime behavior are not verified**. Do not describe the mechanism as absent, and do not describe runtime pinning as proven until a permitted runtime test confirms CONNECT routing.
- No phone test was run. Current-head build/tests remain unverified.


## Worker sync-batch identity guard — 2026-12-09
- Worker now rejects duplicate live IDs, duplicate tombstone IDs, and IDs listed as both live and deleted before any D1 writes. The guard is a pure exported function with four regression tests.
- This closes a server-side gap complementary to the Android client guard. It does not replace database transaction/concurrency tests, which remain required.
- No Worker tests or Android build have been run in this environment. CI pipelines are skipped due exhausted quota; no successful current-head verification is claimed.


## Compile blocker found and fixed in source — 2026-12-09
- AppNavigator's history-detail callback attempted to assign to the immutable scenarioIdToView parameter of ScreenContent. Replaced that assignment with the existing onScenarioIdChange(null) state callback.
- This was a concrete Kotlin compile blocker found by source audit. The fix is not compile-verified because current CI remains skipped; continue auditing before attempting the final build.


## Vault plaintext buffer zeroization — 2026-12-09
- VaultCrypto now wipes the temporary UTF-8 plaintext buffer after AES-GCM encryption and wipes decrypted plaintext bytes immediately after converting them to the String needed for decoding. It also wipes the encryption buffer if key derivation fails.
- This reduces plaintext lifetime in mutable byte arrays; it cannot erase immutable JVM Strings or guarantee physical-memory erasure. Existing crypto round-trip/tamper tests cover behavior, but tests have not been run on this branch.


## Vault buffer cleanup edge case — 2026-12-09
- Extended VaultCrypto encryption cleanup so the temporary plaintext byte array is wiped even if the UTF-8 byte-size bound fails or cipher/key setup throws. Existing round-trip and oversized-input tests should cover behavior, but have not been run on the current branch.


## Settings destructive-action confirmation — 2026-12-09
- Settings now asks for explicit confirmation before clearing execution history and reports whether the repository confirmed the clear operation. The action explicitly states that scenarios, secrets, schedules, and settings are preserved.
- UI source change only; Gradle compile and UI behavior are not verified.


## Vault UTF-8 size regression — 2026-12-09
- Added a regression test for multibyte input whose UTF-16 character count is below the bound but UTF-8 byte count exceeds it. This exercises the cleanup path that wipes the temporary buffer before rejecting the payload.
- Test added, not executed due current verification constraints.


## Worker stale-delete conflict guard — 2026-12-09
- Worker sync now preflights incoming tombstones against the current live script version and existing tombstone version. It does not apply an older delete over a newer live workflow, avoiding a live-script/deletion-tombstone contradiction in sync responses.
- Added four pure policy tests for stale deletes, newer tombstones, equal-version deletes, and a valid newer deletion. Tests are added but not executed.


## Worker sync response normalization — 2026-12-09
- Sync response assembly now avoids returning a workflow ID as both live and deleted if an older inconsistent row pair already exists: the newer live version wins over an older tombstone; otherwise the tombstone wins. This is defensive response normalization, not a replacement for repairing corrupt persistent rows.
- No Worker tests have been executed; current-head verification is still pending.


## Latest sync hardening — 2026-12-09
- Worker sync ignores incoming deletion tombstones that are stale relative to a newer live workflow or a newer tombstone, and normalizes response identities so the same ID is not returned as both live and deleted from legacy inconsistent rows.
- Source-only; no current-head Worker tests or Android compile/tests have run.


## Atomic local remote-deletion batch — 2026-12-09
- ScriptRepository now validates a complete remote-deletion batch under its monitor and commits all applicable removals through one SharedPreferences.Editor.commit(). A newer local workflow or a failed persistence commit aborts the batch instead of leaving earlier deletions applied.
- BackendClient now uses this batch operation after its existing full-response preflight. Source-only; no Android compile or JVM tests have run.


## Atomic client deletion batch — 2026-12-09
- BackendClient now applies validated remote deletion records through ScriptRepository.applyRemoteDeletionsAtomically. The repository validates the batch under its monitor and commits removals through a single SharedPreferences editor commit, preventing a persistence failure from applying only an initial subset.
- A duplicate annotation discovered immediately after the change was removed in commit 33ed0048. This is still source-only and uncompiled.


## Worker sync write batching — 2026-12-09
- Reworked the sync merge so deletion tombstone upserts/removals and live workflow upserts are planned after preflight and submitted in one D1 batch. This reduces partial server state if a database write fails mid-sync because D1 batch executes transactionally.
- Existing post-write checks still detect a concurrent equal-version divergent write; no concurrent integration test or Worker test has run. This is not a claim that all races are eliminated.


## Worker transactional mutation batch — 2026-12-09
- Worker sync now constructs one D1 batch for effective deletion tombstones, deletion of stale live rows, tombstone clears when a newer workflow is restored, and active workflow upserts. Conflict checks happen before this write batch; a post-write check remains for concurrent equal-version conflicts.
- D1 batch atomicity reduces partial persistence on write failures, but concurrent behavior and current-head tests remain unverified.


## Atomic local restore transition (2026-12-09)
- `ScriptRepository.saveScript()` now writes a restored workflow and removes its older deletion tombstone in the same `SharedPreferences.Editor.commit()`. Previously, separate commits could leave a newer live workflow alongside a stale tombstone if the second commit failed.
- Source-only change; current-head compilation and tests remain unverified.


## Latest continuation 2026-12-09 13:24
- Working branch advanced to `ef656ae810d3beeca8f71cfc48eed646342b8b46`.
- Atomic save/tombstone transition and AccountScreen history-deletion feedback were implemented. No pipeline was triggered because build/verification is intentionally deferred until the user authorizes it; current source remains uncompiled/unverified.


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
