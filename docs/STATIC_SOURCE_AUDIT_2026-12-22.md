# Static source audit update — 2026-12-22

## Scope

Read-only inspection of source on `main` SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`, followed by two separate main-based draft fixes. No build, test, CI, deployment, merge, or release was run. All defect descriptions below are static-review findings and must be verified by tests. PR metadata was refreshed later on 2026-12-22; PRs #14–#21 are open, draft, unmerged and currently report mergeable=true.

## Confirmed finding A — browser manual-action guard bypass

Source: `app/src/main/java/com/minis/aiautomationhub/ui/BrowserScreen.kt`, main blob `ee3f0dee4a6db5e6efd36efa1bdce2137158e382`.

The manual Fill/Click/Submit confirmation dialog called `executeBrowserRequest(browser, ...)` directly. This bypassed the registered `BrowserAutomationCoordinator` path, which checks that the proxy is verified, binds the confirmation to the active origin, and waits for protected navigation after click/submit. A page could navigate after the dialog appeared and before the user confirmed, leaving the confirmation bound to stale page state.

Proposed fix: [PR #16](https://github.com/turunovmk-svg/ai-automation-hub/pull/16), branch `fix/browser-manual-action-confirmation-guard-2026-12-22`, head `31b5a97137b411ea7831e65072d32efc6d114047`.
- Capture origin, exact URL and page generation when the dialog opens.
- Reject if URL/origin/generation or proxy verification changes before confirmation.
- Route the approved action through `BrowserAutomationCoordinator.execute` with confirmation metadata.
- Only `BrowserScreen.kt` changed (62 lines reported by GitHub compare).
- Read-back verified. No tests/build/CI; runtime behavior unverified. PR #16 is draft and unmerged.

## Confirmed finding B — syntax-only URL validation accepts browser-special numeric hosts

Sources:
- `app/src/main/java/com/minis/aiautomationhub/script/AndroidScriptHost.kt`, main blob `fb67200819311cd611e0fbd0b468ad6993f9883`, lines 79–83: `openUrl()` calls only `UrlGuard.checkSyntax()` before launching `Intent.ACTION_VIEW`.
- `app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt`, main blob `da40b0a1a36e0b3f74652520c86ea225e2719012`, syntax path did not reject non-canonical numeric hosts.
- HTTP requests receive additional DNS/address validation in `HttpEngine`, but the `ACTION_VIEW` path does not go through that network engine.

The syntax-only path could accept numeric host spellings that browsers may interpret as IPv4 (integer, hexadecimal, octal or abbreviated forms). That is a security-policy gap for external URL opening. It is not evidence that every caller is exploitable, but it warrants a narrow fix.

Proposed fix: [PR #17](https://github.com/turunovmk-svg/ai-automation-hub/pull/17), branch `fix/p0-urlguard-noncanonical-ipv4-2026-12-22`, head `73ca6762a03b44cafec8fb78f6ca2f6e98fe4d32`.
- Reject numeric-looking hosts unless they are canonical four-part decimal IPv4.
- Apply the existing private/reserved IPv4 policy to canonical literals at syntax stage.
- Add regression cases for private/reserved literals, integer/hex/octal/abbreviated forms, invalid octets and valid public canonical IPv4.
- Only `UrlGuard.kt` and `UrlGuardTest.kt` changed (40 additions, 0 deletions reported).
- Read-back and compare verified. No tests/build/CI; behavior unverified. PR #17 is draft and unmerged.

## Confirmed finding C — missing runtime sensitive-header template policy on main

Sources:
- Main `app/src/main/java/com/minis/aiautomationhub/script/ScriptDefinition.kt`, blob `98e890ea4fa62e525cb7907b47e468ef641d7f6d`: the HTTP step resolves configured header values and passes them to the host without first enforcing a sensitive-header template policy.
- Main does not contain `HeaderSecretValidator.kt` at the candidate path; the equivalent validator exists in PR #9's broad security stack, but that PR has many overlapping changes and should not be merged wholesale.
- Main `AndroidScriptHost.kt` dispatches requests to `HttpEngine`; transport safety does not replace a policy on what credential values a workflow may store/send.

Proposed fix: [PR #18](https://github.com/turunovmk-svg/ai-automation-hub/pull/18), branch `fix/p0-sensitive-http-header-policy-2026-12-22`, HEAD `471b55a65ebf3c4f58c25d5f2e1a4644abbbc5d3` (after review refinement).
- Adds `HeaderSecretValidator` and enforces it on the stored header template before substitution/network dispatch.
- Authorization and Proxy-Authorization require a whole-value `Bearer {{secret:NAME}}` template.
- Other sensitive headers require a whole-value secret or variable placeholder.
- Adds validator unit tests and a ScriptEngine regression test asserting an unsafe Authorization header fails before the host receives the request.
- Four files changed, 116 additions, 0 deletions. Read-back and main comparison verified.
- Tests authored but not run; no build/CI. PR #18 is draft and unmerged. Compatibility/migration impact on existing workflows must be reviewed before release.

## Existing foundations reviewed (not proof of completion)

- `HttpEngine.kt` main blob `e4085bd36613cd6399ffc40243a19decd6601430`: manual redirect handling, per-hop URL syntax/address checks, DNS pinning for the validated hostname, cross-origin credential stripping, HTTPS-downgrade blocking, bounded redirects and response-size limit are present in the inspected source. Full adversarial tests and browser-proxy equivalence are not yet verified.
- `UrlGuard.kt`: blocks local/private/reserved IPv4 and several IPv6 special-use ranges after address resolution; the numeric-host syntax gap is tracked by PR #17.
- `ScriptEngine.kt` main blob `66f7233ddc2c7399604c3bbaec77e2ba941154b5`: run-step limits, cancellation, secret-taint masking and checkpoint/resume validation exist. This source review did not establish correctness for all crash/resume interleavings or nested conditions.
- `ScriptRunnerWorker.kt` main blob `d5eacb0eb6bfcf0118f313da65ecf10dfde8e5eb`: checks background-enabled setting, does not blindly retry a failed workflow, and calls cancellation from `onStopped()`. WorkManager lifecycle and lock behavior still require tests.
- `BrowserScreen.kt`: uses Android WebView, disables file/content access and mixed content, applies URL checks to navigation/subresources, requires explicit confirmation for mutating workflow actions, and asks before sending page text to an AI provider. It is not a complete autonomous browser agent; profiles, full isolation, durable observe/act/verify, file transfer and end-to-end provider behavior remain unverified.

## Confirmed finding C — background worker may use the in-memory secret store

Sources:
- `app/src/main/java/com/minis/aiautomationhub/script/AppSecrets.kt`, main blob `f308abb1b567b303e178a69c8d923b833d5e6c87`: the singleton initially delegates to `InMemorySecretStore`.
- `app/src/main/java/com/minis/aiautomationhub/MainActivity.kt`, main blob `94dc19b75d6f58c1a885374f6899e215ce331e96`: persistent `AndroidSecretStore` is installed in `MainActivity.onCreate()`.
- `app/src/main/java/com/minis/aiautomationhub/script/ScriptRunnerWorker.kt`, main blob `d5eacb0eb6bfcf0118f313da65ecf10dfde8e5eb`: `doWork()` creates and runs the workflow but did not initialize `AppSecrets`.

WorkManager can start a process after reboot/process death without launching MainActivity first. In that case, workflow secret lookups can hit the empty in-memory delegate instead of the persisted Keystore-backed store. This is a concrete background-entry-point initialization gap.

Proposed fix: [PR #19](https://github.com/turunovmk-svg/ai-automation-hub/pull/19), branch `fix/background-worker-secret-store-init-2026-12-22`, HEAD `83137763b264ebbdddb5e5894f0d2c0829833225`.
- Initialize `AppSecrets` with `AndroidSecretStore(applicationContext)` at the beginning of `ScriptRunnerWorker.doWork()`.
- Only `ScriptRunnerWorker.kt` changed (6 additions, 0 deletions).
- Read-back and main comparison confirm one changed file, one commit ahead, zero behind.
- No tests/build/CI; static review only. A later metadata refresh reports PRs #14–#21 mergeable=true; recheck before integration.

## Confirmed finding D — recursive graph cycle detection risks stack overflow

Source: `app/src/main/java/com/minis/aiautomationhub/script/ScriptGraph.kt`, main blob `f9d12bf8f7da8e94b9e41dcdc57ac9b3fe7d9738`, `ScriptGraphValidator.findCycle()` recursively traversed each edge. The execution engine allows up to 10,000 steps per run, and imported workflow JSON is allowed up to 1,000,000 characters. A long sequential graph can therefore recurse deeply enough to risk JVM stack exhaustion during validation. This is a static risk, not a reproduced crash.

Proposed fix: [PR #20](https://github.com/turunovmk-svg/ai-automation-hub/pull/20), branch `fix/graph-validator-iterative-cycle-detection-2026-12-22`, HEAD `bd395cb00ec22d578231d25a8393faec4327fed2`.
- Replaces recursive cycle detection with iterative three-state DFS using an explicit stack.
- Adds a 12,000-step sequential-graph regression test.
- Only `ScriptGraph.kt` and `ScriptGraphValidatorTest.kt` changed (48 additions, 20 deletions).
- Read-back and compare verify 2 commits ahead/0 behind main. PR is draft/unmerged; a later metadata refresh reports PRs #14–#21 mergeable=true; recheck before integration. No tests/build/CI.

## Confirmed finding D — workflow transfer parser lacks a document-level bound

Source: `app/src/main/java/com/minis/aiautomationhub/script/ScriptTransfer.kt`, main blob `966f459cd86930a8868a0ad8f3a253c87caed065`.

`ScriptDefinition.fromJsonSafe()` bounds each serialized script to 1,000,000 characters and nesting depth 64, but the wrapped import path first parses the entire transfer document into a Gson map without an outer size limit or script-count limit. A document can therefore cause substantial allocation before each entry reaches the per-script bound. The wrapper also accepted duplicate valid script IDs, making downstream persistence order-dependent. Export did not enforce matching collection/document limits. Static inspection of SettingsScreen, HomeScreen, ScenarioDetailScreen, TemplatesScreen and AppNavigator found no ScriptTransfer references; this sampled evidence does not prove there is no other entry point, so user-facing import/export integration remains unverified.

Proposed fix: [PR #21](https://github.com/turunovmk-svg/ai-automation-hub/pull/21), branch `fix/script-transfer-import-size-guard-2026-12-22`, HEAD `3000daebe09e9e7c7531a3c2d47103119764e790`.
- Limit transfer import/export to 5,000,000 characters and 500 scripts; bound aggregate export size incrementally.
- Reject duplicate IDs in import and export; validate exported scripts before including them.
- Reject deeply nested/unbalanced JSON before Gson parses the wrapper and safely skip non-object entries.
- Add ten regression tests for size/count/nesting, malformed entries, duplicate IDs and invalid/oversized export cases.
- Two files changed; read-back and compare verified, ten commits ahead/zero behind main.
- No tests/build/CI. UI handling of the new `IllegalArgumentException` messages remains unverified.

## Confirmed architecture risk E — two different Worker projects share one deployment name

Static source/config inspection found two separate Worker projects configured with the same Cloudflare Worker name, `ai-automation-hub-backend`, but different entry points, route contracts and D1 settings:

- `backend/worker/src/index.ts` serves account registration/login, script sync, encrypted vault and TikTok OAuth routes. The Android `BackendClient.kt` calls these endpoints (`/auth/login`, `/auth/sync`, `/api/v1/scripts`, `/auth/vault`, `/oauth/tiktok/...`). Its `backend/worker/wrangler.toml` still has `REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID`.
- `backend/src/index.ts` serves a separate workflow runtime API (`/workflows`, `/runs`) and its `backend/wrangler.toml` has an empty `database_id`.

This is a deployment/architecture ambiguity: deploying the wrong directory would publish a Worker that does not satisfy the Android account/sync contract, and the duplicate configured names can confuse deployment ownership. For the currently inspected Android client, `backend/worker/` is the matching API contract, but that does not prove the root backend is obsolete. Explicitly assign roles, unique names and real D1 bindings before deployment. No deployment was attempted.

## Other configuration findings retained

- Main `settings.gradle.kts` includes only `:app`; PR #3's candidate settings also includes `:llama-diagnostic`. Make a deliberate architecture decision before merging either module graph.
- Main `.github/workflows/build-llama-diagnostic.yml` expects `:llama-diagnostic:assembleDebug` and a standalone APK, inconsistent with the observed main module graph. Draft PR #15 proposes removing this workflow; do not treat that as a decision to remove local-model capability from the product.
- Main `app/build.gradle.kts` has Compose compiler extension 1.5.10 with root Kotlin plugin 1.9.22; the stale comment mentioned 1.5.14. PR #15 corrects the comment only, not the actual version.
- `gradle.properties` includes `sdk.dir=/opt/android-sdk`. Its effect on the CI/local setup is unverified; do not remove without testing the supported build environment.
- The two known main workflow runs have no step records in retrieved metadata; log download returned 404/BlobNotFound. Exact root cause remains unknown.

## Current draft PR inventory

- [#14 docs baseline and no-build plan](https://github.com/turunovmk-svg/ai-automation-hub/pull/14) — draft, unmerged.
- [#15 single-app label / diagnostic workflow configuration](https://github.com/turunovmk-svg/ai-automation-hub/pull/15) — draft, unmerged.
- [#16 manual browser action confirmation guard](https://github.com/turunovmk-svg/ai-automation-hub/pull/16) — draft, unmerged.
- [#17 non-canonical numeric IP URL guard](https://github.com/turunovmk-svg/ai-automation-hub/pull/17) — draft, unmerged.
- [#18 sensitive HTTP header template policy](https://github.com/turunovmk-svg/ai-automation-hub/pull/18) — draft, unmerged; reviewed so ordinary variables are rejected unless secret-derived.
- [#19 background persistent secret-store initialization](https://github.com/turunovmk-svg/ai-automation-hub/pull/19) — draft, unmerged; latest metadata refresh reports mergeable=true; compare shows 1 ahead/0 behind.
- [#20 iterative graph cycle detection](https://github.com/turunovmk-svg/ai-automation-hub/pull/20) — draft, unmerged; compare shows 2 ahead/0 behind; latest metadata refresh reports mergeable=true.

No source PR has been merged. No build/test/CI/deployment was run. Latest PR metadata refresh: #14–#21 open/draft/unmerged/mergeable=true. Latest metadata refresh showed PRs #14–#21 open, draft, unmerged and mergeable=true; this is only a point-in-time flag and must be refreshed before integration.

## Progress estimate

- Documentation and persistent requirements ledger: 100% for the created docs set and recorded findings.
- Branch inventory: 100% of the 40 branch names and 10 open PRs captured at first pass; full ancestry/overlap reconciliation remains 35%.
- Static configuration/source audit: approximately 42% (selected build, manifest, workflow, HTTP, URL, engine, worker, browser, secret store, graph and import/export paths reviewed; no build).
- Security/reliability fixes prepared in isolated drafts: PR #16 browser confirmation, #17 numeric IP syntax, #18 sensitive headers, #19 worker secret-store initialization, #20 iterative graph validation, #21 import/export bounds, plus config PR #15; 0% execution verification.
- Full source defect audit: approximately 29% estimate.
- Test/build/release verification: 0%, intentionally not started.

## Next actions

1. Refresh PR #14–#21 metadata and exact head/base SHAs before any integration.
2. Review the two security patches for regression-test completeness and inspect the remaining `UrlGuard` call sites.
3. Continue static audit of secret storage/key-loss handling, sensitive-header validation, workflow graph consistency, scheduling/locking/checkpoints, import/export caller UX and backend contracts.
4. Inspect PR #3/#4/#5/#8/#9/#12 patch overlap and no-common-ancestor branches; establish a minimal integration sequence.
5. Update requirements ledger with evidence and status for each feature.
6. After static review, request approval for one quota-safe CI validation pass. Do not merge, deploy or release without explicit approval.


## Follow-up static review — 2026-12-22

### PR metadata and documentation-branch history

A refresh of PR metadata reports PR #14 head `2158f9ef2816c3a14176609820096fe499ca52b1`, base `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`, current `mergeable=true`. The commit comparison reports 89 commits ahead and 0 behind, but only ten documentation files in the diff. This is not a source defect by itself, but it is an integration/provenance risk. Inspect commit ancestry and exact changed-file history before considering the documentation PR for merge. Do not merge based solely on `mergeable=true`.

### Secret-store initialization and key-loss behavior

`AppSecrets.kt` on main initializes its delegate as `InMemorySecretStore()` and replaces it only when an entry point calls `init()`. `MainActivity` initializes the persistent Android store, while PR #19 adds initialization at the start of `ScriptRunnerWorker.doWork()`. This addresses the known worker entry path but does not prove all services/receivers/other process entry points initialize it. `AndroidSecretStore.get()` catches any exception while decoding/decrypting, records the secret name in an in-memory corrupted-name set and returns null. If the Keystore key is lost or replaced, multiple values may become unreadable; persistence, user-facing recovery, key invalidation and corrupted-secret UX are not yet verified. PR #19 is draft and tests are not run.

### Sensitive header policy — static review of PR #18

`HeaderSecretValidator` checks stored header templates before substitutions. `Authorization` and `Proxy-Authorization` are restricted to a full `Bearer {{secret:NAME}}` value. Other sensitive header names require either a full secret placeholder or a variable placeholder whose variable is marked secret-derived by the execution context. A regression test asserts a hard-coded Authorization token fails before the host receives an HTTP request. These tests are authored, not run. Remaining work: audit all paths that can mark values secret-derived, existing-workflow compatibility and diagnostics; do not call the policy verified until execution tests run.

### Graph model vs semantic validator

`ScriptGraphBuilder.build()` creates nodes for top-level steps and directly materializes Condition branch children. `ScriptGraphValidator.validate()` recursively collects children of Condition, UserConfirmation and Loop structures for semantic validation. Therefore the iterative cycle-detection fix in PR #20 addresses recursive stack growth, but does not establish visual/editor parity for all nested structures. Verify unique IDs, branch ordering, edge semantics, serialization round-trip and validator/executor parity in a separate static pass and later tests.

### Import/export integration remains unverified

PR #21's candidate `ScriptTransfer.kt` adds document-size/count limits, nesting checks, strict format version validation, duplicate-ID rejection and bounded export. The code and ten test additions were read back from GitHub, but tests have not run. The sampled UI files (SettingsScreen, HomeScreen, ScenarioDetailScreen, TemplatesScreen, AppNavigator) had no `ScriptTransfer` references, and default-branch code search returned no indexed references. This does not prove no other entry point exists; locate and trace a concrete import/export UI route, file picker/content URI handling, errors and persistence before claiming the feature is user-accessible.

### Verification boundary

All observations above are static source inspections and GitHub metadata. No unit tests, Android builds, CI runs, deployments, merges or releases were performed. Updated qualitative estimates: source/config audit ~46%; full source defect audit ~32%; test/build/CI verification 0%; integration/device/release verification 0%.


## High-priority residual finding — WorkManager cancellation propagation

Static inspection of PR #23 head `89ec29e0a01831b01874d9b248f0ce94ef013cfa`:

- `ScriptRunnerWorker.doWork()` catches `CancellationException` and calls `runner.cancel(scriptId)` at lines 46–50.
- `ScriptRunner.run()` registers the per-script `AtomicBoolean`, passes only `{ cancelFlag.get() }` to `ScriptEngine.isCancelled`, and removes the running-map entry in its `finally` block.
- The cancellation catch in the worker is outside `ScriptRunner.run()`. If coroutine cancellation is only observed after the non-suspending engine execution returns, the runner's `finally` removes the map entry before the worker's catch calls `runner.cancel(scriptId)`; that late call then has no flag to set. The engine may therefore continue executing synchronous steps after WorkManager cancellation was requested.

This is a **static risk**, not a reproduced runtime failure. Do not mark cancellation as fixed merely because the illegal `onStopped` override was removed.

Recommended fix direction: make engine cancellation observe the coroutine Job's active state while retaining the explicit cancel flag, or use a supported worker-stop signal that reaches the active engine before it unwinds. Ensure cleanup ordering preserves access to the cancellation signal until execution stops. Add a deterministic regression test using a long-running/repeated step and assert no subsequent step runs after cancellation. Then run focused unit tests and the full compile/test CI on the exact commit. Do not override WorkManager's final `onStopped` method.

Status: **OPEN / P0-P1 candidate**, pending focused implementation and regression evidence.


## Follow-up finding D — cancellation signal can arrive after the runner registry entry is removed

Source inspected: PR #23 branch `fix/p0-main-kotlin-compile-2026-12-22`, `app/src/main/java/com/minis/aiautomationhub/script/ScriptRunner.kt` (pre-fix blob `80c241eaddbdad2dc37e1a3dd82efea20ac060f8`) and `ScriptRunnerWorker.kt`.

The worker catches coroutine cancellation and calls `runner.cancel(scriptId)`, but `ScriptRunner.run()` removes the running-map entry in `finally`. If the cancellation is only communicated through that later call, it can miss the active engine. The engine already checks its supplied cancellation predicate between steps, so the predicate must also observe the active coroutine Job.

Patch on PR #23:
- Source commit `3ba60d017039292b2f4d8e528270318f3e528c61`: capture `currentCoroutineContext()[Job]` and use `cancelFlag || !executionJob.isActive` in the engine cancellation predicate.
- Test commit `acd39b21aedc626a9dacc4cfb9251c4ff09b17ed`: add four tests for explicit flag, inactive job, active job and null job.
- Exact-head CI run: [51108736598](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51108736598). Backend checks passed; Android compile/unit-test step was still in progress at the last poll. Treat as **pending**, not verified.
- Residual risk: a blocking synchronous host call may not be interruptible immediately. Add a focused test or explicit bounded cancellation behavior for long HTTP/host operations; verify Worker stop and checkpoint/history outcomes.


## Live deployment vs checked-in workflow Worker — 2026-12-22

Read-only Cloudflare API inspection was performed after the earlier static audit. This adds deployed-state evidence; it does not change the production Worker or its settings.

- The deployed Worker is named `ai-automation-hub-backend`, has an active production deployment (100% traffic to version `8d45a843-e8b2-4d11-8564-b8c909e60ce0`, deployment `60871bc7-d2c2-47de-818b-a7a2ba2009e1`, created 2026-11-28), a D1 binding, and a secret binding named `API_TOKEN`. The observed environment binding is `ENVIRONMENT=production`. Secret values were not read or logged.
- Downloaded deployed Worker bundle contains a central `checkApiAuth()` called before route dispatch. Only `GET /health` is exempt; other requests require a valid `Authorization: Bearer …` token, and missing/invalid tokens return 401. The code fails closed if `API_TOKEN` is missing while `ENVIRONMENT=production`.
- Cloudflare Access is not enabled for the account (the read-only Access-applications query returned the platform's “Access is not enabled” response). Therefore, the observed application-level Bearer-token gate—not Access—is the current boundary for the deployed Worker. The Worker has a `workers.dev` hostname enabled, so do not assume the hostname is private.
- **Critical source/deployment drift remains:** checked-in `backend/src/index.ts` at PR #23 candidate SHA `79d3f97248da5ce483bcb1b2b02a52f00945108b` does not show the same central auth gate in its workflow/run routes, while the deployed bundle does. The deployed bundle also exposes a different route contract than the source reviewed in this candidate. The current deployed protection cannot be reproduced or regression-tested from this exact repository snapshot without reconciling the code and route contracts.
- The deployed Bearer token is a shared service token. It proves an unauthenticated caller is intended to be blocked, but it does not prove per-user ownership or cross-account isolation. Do not describe account-level isolation as implemented.
- Issue [#24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24) remains open. A follow-up comment records these findings. Required gates: reconcile deployed bundle with a versioned source snapshot; decide whether this API is strictly single-user/service-token scoped or needs authenticated owner-scoped access; add negative tests for missing/wrong token and data access; verify the exact deployment artifact corresponds to reviewed source. No deploy/config change was made.
- Live Worker architecture was inspected read-only at 2026-12-22 17:39 UTC. This is configuration/source inspection, not an unauthenticated HTTP penetration test or proof that every external path is protected.


## URL/SSRF follow-up — trailing-dot local hostname bypass (2026-12-22)

Static review found that local-name checks compared the URI host directly to `localhost` and suffixes such as `.local` / `.internal`. DNS treats a trailing dot as the absolute form of the same hostname, so syntax-only validation could miss forms such as `router.local.` or `localhost.`. The external-browser path performs DNS preflight and the managed browser's pinned proxy validates actual CONNECT destinations, but tightening syntax-stage policy removes a needless inconsistency.

Fix on PR #23 branch `fix/p0-main-kotlin-compile-2026-12-22`, commit `bf1b7c88f935c9d564e07945a8c5f8502783bff9`:
- `app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt`: normalize trailing dots for local-host and blocked-suffix matching.
- `app/src/test/java/com/minis/aiautomationhub/script/UrlGuardTest.kt`: add regression coverage for five local names with trailing dots.
- Exact-head GitHub Actions run [51126431281](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51126431281) passed Android compile/unit tests and backend checks. No APK/device test.
- Residual boundary: external `ACTION_VIEW` hands off to another browser, whose later DNS lookup cannot be pinned by the app. Keep this documented as TOCTOU risk; managed WebView proxy independently resolves, rejects private/reserved answers, and connects to the validated address.

## Live Worker deployment/source drift — 2026-12-22

Read-only Cloudflare API inspection confirms that the deployed `ai-automation-hub-backend` Worker has production environment, a secret binding named `API_TOKEN`, D1 binding and enabled `workers.dev`. Its downloaded bundle has a central `checkApiAuth()` before route dispatch; only `GET /health` is public, and missing/invalid Bearer token returns 401. Cloudflare Access is not enabled. The secret value was not read and no live settings changed.

The deployed bundle's auth and route contract differs from checked-in `backend/src/index.ts` on PR #23 candidate. The deployed service appears application-token protected, but this does not establish per-user isolation or reproducibility from the checked-in source. Issue #24 remains open; a follow-up comment records the evidence. Treat as a source/deployment P0 blocker until the intended Worker, route contract, auth model and negative tests are reconciled.

CircleCI still reports `backend_tests=failure` on the latest PR #23 candidate and `android_build=pending` at the last status poll; logs are not available through the current connected tools. GitHub Actions run `51126431281` passed all jobs. Do not describe CI as globally green.


## Confirmed CircleCI backend test fixture root cause — 2026-12-22

CircleCI `backend_tests` failed repeatedly on prior PR #23 heads. GitHub Actions was extended to run the same `backend/worker` test suite, exposing the exact failing test: `health endpoint only reports ready after all migrations and auth configuration are valid`, expected HTTP 200 but got 503 at `backend/worker/tests/credential-guard.test.mjs:239`.

Root cause was the **test double**, not production D1 usage. `databaseSchemaIsReady()` calls `env.DB.prepare("SELECT aad_version FROM user_vaults LIMIT 0").all()` directly; `healthyEnv` only implemented `prepare().bind().all()`, so the direct call threw and the health check correctly failed closed. The fixture now supports both direct `.all()` and bound `.all()` calls.

- Fix commit: `ffb5c42ccc4cf376188ccf12c197c6e1cf0fefeb`.
- GitHub Actions backend job [51127432782](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127432782): backend root tests and account/sync Worker tests passed, as did SQL atomicity and HTTP smoke checks.
- CircleCI `backend_tests` reports success on this SHA. CircleCI `android_build` remains pending at the last status poll.
- The GitHub Actions Android job for `ffb5c42...` was still compiling/testing at the last poll. No APK package or device test.
