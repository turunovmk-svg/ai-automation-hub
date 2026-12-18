# Static source audit follow-up — 2026-12-16

> **Historical source audit (2026-12-16).** The inspected branch was `work/continuous-ai-automation-hub`, not the active branch. Findings are historical until rechecked against current source. See `PROJECT_BACKLOG.md`.


## Scope and verified baseline

- Repository: `turunovmk-svg/ai-automation-hub`
- Working branch: `work/continuous-ai-automation-hub`
- This follow-up is a source/configuration review only. No Android build, JVM test suite, emulator, or device run was performed.
- `main` was not modified. No PR, merge, release, deployment, or APK installation was performed.

## Confirmed findings

### P0 — the configured CI workflow did not support manual verification of the active work branch

Before this change, `.github/workflows/build-apk.yml` ran only on pushes to `circleci/cloud-build-config`. A push to `work/continuous-ai-automation-hub` could not start that workflow, so the current branch had no straightforward manual path through the repository's existing build/test workflow.

**Change made:** added `workflow_dispatch` and explicit read-only repository permissions. The existing push trigger for `circleci/cloud-build-config` remains unchanged. This does not automatically start a build and does not spend CI minutes until a user manually starts the workflow from GitHub Actions and selects the work branch.

### P0 — current source state is not build/test-verified

The workflow configuration calls `./gradlew testDebugUnitTest assembleDebug --no-daemon --stacktrace`, but no successful run or status has been observed for the current source baseline. The presence of unit tests is not evidence that they pass.

### P1 — test coverage does not prove the end-to-end Android execution path

`ScriptEngineTest.kt` explicitly uses `FakeScriptHost`. It is useful for engine logic, but does not prove that the Compose button, `ScriptRunner`, Android host, persistent execution history, live progress, and cancellation work together in a real app. The current test tree contains many focused JVM tests, but no dedicated `ScriptRunnerTest.kt` was found in the repository tree at this baseline.

### P1 — external integration readiness is not equivalent to a successful integration workflow

`IntegrationChecker.checkAiEndpoint` intentionally treats HTTP 200–499 as endpoint reachability, and documents that it does not send the API key. This can confirm that a server responded, but cannot confirm that the configured model, API key, or `/chat/completions` operation works. UI wording must preserve that distinction.

### P1 — Browser Manager security remains partly runtime-dependent

The source contains a pinned-proxy path and checks for observed CONNECT tunnels before enabling browser actions. Static inspection alone cannot prove that the installed Android System WebView actually routes every relevant request through that proxy or that redirects/subresources fail closed in practice. Keep this feature unaccepted until the actual network route is tested in a controlled environment.

## Next verification order

1. Run the manual GitHub Actions workflow against this exact branch when CI quota/availability permits.
2. Fix all compile and JVM test failures before claiming build readiness.
3. Add direct tests for `ScriptRunner` duplicate-run prevention, validation failure, progress registration/cleanup, cancellation and persisted history.
4. Perform a controlled end-to-end run covering create → save → execute → progress/log/history → cancel/failure → retry.
5. Validate browser proxy routing and fail-closed behavior before accepting browser security.
6. Verify AI model/key operation separately from endpoint reachability, and verify each external provider with test credentials.

## Acceptance rule

Do not mark a feature as working solely because a class, UI element, test, or configuration exists. Record separate statuses for **source-reviewed**, **unit-tested**, **built**, **runtime-tested**, and **end-to-end verified**.


## Additional P0 execution-integrity fix — 2026-12-16

A source review found that checkpoint validation checked script ID, step index and known step IDs, but did not bind the saved state to the executable contents of that workflow. Editing a workflow while an old checkpoint remained could therefore resume against changed steps and potentially skip/repeat side effects.

**Source change on `fix/checkpoint-workflow-fingerprint-2026-12-16`:**
- Checkpoints now carry a SHA-256 fingerprint of the saved workflow identity, name, version, executable steps, and connection metadata (excluding runtime status and visual layout).
- Both `ScriptRunner.loadCheckpoint` and `ScriptEngine.execute(resumeFrom=...)` require an exact fingerprint match and unique, nonblank stable step IDs before resume.
- Old checkpoints without a fingerprint fail closed; they are not silently resumed.
- Added regression coverage for changed workflow content and legacy checkpoints without a fingerprint; updated resume fixtures to carry a matching fingerprint.

**Verification:** files were read back from GitHub after the edits. Android build and JVM tests have **not** run; this remains source-reviewed, not unit-tested or build-verified. The fix is isolated on the named working branch; `main`, deployment and release were not touched.


## Additional user-facing reliability fixes — 2026-12-16

- `HistoryScreen.kt`: execution history and scenario list were initialized once with `remember { mutableStateOf(...)}` and had no lifecycle refresh. If the destination remained composed while a run completed elsewhere, the Journal could show stale history. It now refreshes both collections on `Lifecycle.Event.ON_RESUME` and unregisters its observer on disposal.
- `IntegrationsScreen.kt`: the generic `HTTP API / Webhook` capability and an empty event-trigger list were shown with green `IndexStatus.Ok` despite not proving an external endpoint was connected or any trigger was configured. They now show a warning state; event triggers become green only when at least one is configured.

These changes were read back from GitHub. They have not been compiled or exercised on-device. They are isolated on this working branch; no merge, deployment, or production data changes were made.


## Regression-fixture consistency follow-up — 2026-12-16

A repository-wide source scan of all 36 Kotlin unit-test files found checkpoint constructors in `ScriptEngineTest.kt`, `ScriptResumeRegressionTest.kt`, and `ScriptConfirmationAndSecretsTest.kt`. The fixtures that intentionally test a valid resume now include a matching workflow fingerprint. Fixtures testing invalid IDs/positions retain the intended invalid condition while carrying the correct fingerprint, and malformed/incomplete checkpoint tests verify defaults without bypassing the new workflow binding.

This was a source-level scan/read-back only. No JVM test task or Android build has been run, so compilation and runtime behavior remain unverified.


## Backend compatibility probe — 2026-12-16

MiniS's read-only production report documented a live Worker response shaped as `{"status":"ok","service":"ai-automation-hub-backend","version":"1.0.0"}`, while this repository's Worker contract returns `{"success":true,"service":"ai-automation-hub-backend","version":1}`. Previously the Android Integrations screen checked only the service name, so the legacy/different production Worker could be marked green despite not matching the app's expected API contract.

**Fix on this branch:**
- Added `isCompatibleBackendHealth`, requiring HTTP 200, `success: true`, the expected service name, and numeric API version `1`.
- Integrations now distinguishes a Worker that responds but has an incompatible health contract from a compatible backend.
- Added `BackendHealthContractTest` for the expected contract, the reported legacy response, failed health, malformed JSON, coercible string/number fields, and fractional API versions.
- Tightened JSON type validation: `success` must be a JSON boolean, `service` a JSON string, and `version` a JSON number mathematically equal to 1 (not a truncated fractional value).

**Evidence status:** source and test files were read back from GitHub. JVM tests and Android build have not been run, so tests are added but not executed. No Cloudflare changes, deploy, main-branch changes or merge.


## Account onboarding diagnostic — 2026-12-16

The production report also records `POST /auth/register` returning `401 Unauthorized` without a bearer token, while the repository's documented contract is unauthenticated registration returning a token. The Account screen previously displayed only a generic login error. It now reports the specific registration/authentication contract mismatch for HTTP 401, without retrying, creating accounts, or sending additional requests. This is a UI diagnostic, not a server-side repair.


## Checkpoint hardening follow-up — 2026-12-16

A second review found that hashing only `script.steps` did not bind a checkpoint to the full saved workflow snapshot. The fingerprint now covers workflow ID, name, version, executable steps, and connection metadata. Resume also rejects workflows with duplicate or blank stable step IDs, because a set of completed IDs cannot unambiguously represent progress when IDs collide.

Added regression coverage for workflow rename/version/ID/connection changes and duplicate step IDs. The changes are committed on `fix/checkpoint-workflow-fingerprint-2026-12-16`; they have not been compiled or executed. The earlier MiniS report's claim that several credential checks were still duplicated does not match the current branch content: `BackendClient.hasLiteralSensitiveBodyCredential` and `ScriptGraphValidator.hasLiteralCredentialInBody` both delegate to `HeaderSecretValidator.hasInlineSensitiveBodyCredential`, and the query guard calls `isSafeSensitiveHeaderValue`. This discrepancy should be resolved against the exact branch SHA when MiniS reports findings.
