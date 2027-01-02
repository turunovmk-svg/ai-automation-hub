# Block 2 — Stabilization and Acceptance Matrix

Last reviewed: 2027-01-02. This is an active acceptance checklist, not a declaration that the app is production-ready.

## Repository and CI evidence

- Repository: `turunovmk-svg/ai-automation-hub`.
- PR #23 remains open, Draft, and unmerged.
- Protected base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Current PR head: `3e0d1a6bc56cba1ea3bf822e994b8c996bebd2a6`.
- Exact-head GitHub Actions run [#53276811746](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53276811746) completed successfully on that SHA: Android compile/JVM unit tests and backend checks both passed.
- Android job ran `:app:compileDebugKotlin :app:testDebugUnitTest`; backend type-check/build/tests, account/sync Worker tests, SQL idempotency checks, and local Wrangler HTTP security-gate smoke tests passed.
- Android job intentionally ran compile and JVM tests only. APK packaging and artifact upload were skipped; no install/device test, merge, release, or production deployment was performed.

## Acceptance gates

| Area | Current state | Evidence / remaining work |
|---|---|---|
| Android compile and JVM tests | PASS — source/host tests | CI #53276811746, SHA `3e0d1a6bc56cba1ea3bf822e994b8c996bebd2a6`; command `:app:compileDebugKotlin :app:testDebugUnitTest`. No APK packaging. |
| Backend validation | PASS | Same exact-head CI run: backend type-check/build/tests, account/sync Worker tests, SQL idempotency/atomicity checks, and local Wrangler HTTP smoke tests passed. No production migration/deployment. |
| MCP tool error handling | PASS — regression-covered | `app/src/test/java/com/minis/aiautomationhub/mcp/bridge/McpAiOrchestratorE2ETest.kt`: tool-level `isError=true` fails closed, remote error text containing a token/private URL is not exposed, and an error result is not retried as a new external call. Approval denial asserts zero remote calls. |
| MCP prompt/catalog boundaries | PASS — regression-covered | `app/src/test/java/com/minis/aiautomationhub/mcp/bridge/McpToolCatalogPolicyTest.kt`: remote control whitespace cannot forge additional prompt lines; catalog size and metadata are bounded. |
| Workflow postcondition evidence | PASS for deterministic JVM cases | `app/src/test/java/com/minis/aiautomationhub/script/ScriptEngineTest.kt`: independent verification is recorded only when observed; a rejected notification creates no side effect; successful notification is independently verified exactly once. This does not establish device-level postconditions. |
| Termux workflow step | IMPLEMENTED / DEVICE-GATED | Serialization, editor, creation menu, validation, AI schema, approval gate, argv dispatch, bounded output, path normalization, and fail-closed retry policy are covered by source/tests. Terminal UI reports only observable package/permission readiness. Actual Termux execution remains unverified on a device. |
| Workflow recovery | PARTIAL — fail-closed | In-flight/ambiguous side effects fail closed. Tests in `ScriptEngineTest.kt` verify incomplete Loop/Foreach resume is rejected without replaying body effects. True iteration-aware resume is **not implemented** because the durable checkpoint does not yet persist a nested control-flow/iteration stack. Manual graphs with unsupported structured control flow are rejected. |
| Workspace / Linux userland | PARTIAL | App-private scoped file operations and user-mediated SAF text import/export exist. No live shared filesystem bridge, automatic sync, bundled proot/Linux userland, or runtime version catalog. Do not represent these as available. |
| Browser and Android automation | DEVICE-GATED | Source/JVM policy tests do not prove OEM/accessibility behavior. Permissions, focus, cancellation, and actual postconditions require explicit device-test approval. |
| Local llama.cpp | OPTIONAL BUILD / NOT VERIFIED | Native CMake build is conditional on `LLAMA_CPP_DIR`; default CI skips native compilation and does not package a native-enabled APK. No working local model is proven and no native model is wired as the active provider in `AiProviderRegistry`. |
| Full natural-language goal to verified outcome | PARTIAL | MCP E2E tests cover tool discovery, approval, execution, error handling, and result handling. Script-engine tests cover independent postcondition evidence. The complete cross-component path from arbitrary user goal through validated workflow to independently verified device outcome is not yet accepted. |
| Accessibility and small-screen UI | NOT YET ACCEPTED | Compose/device regression coverage is still required for step creation/edit/save/reload, confirmation states, errors, focus, labels, and dynamic text. |
| Release readiness | BLOCKED | No APK packaging/install, device test, release, merge, or production deployment has been authorized. |

## Remaining work in block 2

1. Implement durable iteration-scoped checkpoint state before enabling resume inside incomplete Loop/Foreach; until then, retain the current fail-closed behavior.
2. Extend Termux step UI regression tests to cover create/edit/save/reload and keep device execution separately gated.
3. Add/maintain deterministic safe, denied, and failed workflow tests with independent verification and duplicate-side-effect assertions.
4. Verify the optional native llama.cpp build with an explicitly supplied `LLAMA_CPP_DIR`; do not infer native inference availability from the default CI.
5. Obtain explicit approval before browser/accessibility/device tests, APK packaging/install, or release-related operations.
6. Record every acceptance claim against a specific commit and test path; do not infer completion from the existence of a class or UI control.

## Scope boundary

The current code validation is green, but this is not production acceptance. Iteration-aware resume, full device-level verification, bundled Linux userland, active local llama.cpp inference, and the end-to-end real-device goal/postcondition path remain open gates. Keep PR #23 open/Draft/unmerged and preserve the base SHA above.
