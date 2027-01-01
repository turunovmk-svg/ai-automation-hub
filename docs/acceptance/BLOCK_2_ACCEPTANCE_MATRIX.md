# Block 2 — Stabilization and Acceptance Matrix

Date: 2027-01-01. This document is an active checklist, not a declaration that the app is production-ready.

Repository constraints: PR #23 remains open/Draft/unmerged; `main` base SHA must remain `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. Do not install an APK, merge, release, or deploy production resources without explicit approval.

## Acceptance gates

| Area | Current state | Evidence / remaining work |
|---|---|---|
| Android compile and JVM tests | PARTIAL / CI-gated | CI #53193498785 passed at `89cdafd688ad59389c6d14e903ebaf4c4d8dbfb2`. Re-run against the current documentation commit before calling this checkpoint green. |
| Backend local tests | PARTIAL / CI-gated | Type-check, build, tests, SQL idempotency check, and local Wrangler HTTP smoke tests passed in the same run. No production migration or deployment performed. |
| Workflow Termux step | IMPLEMENTED / CI-gated | Serialization, editor, creation menu, validation, AI schema, approval gate, argv dispatch, bounded output, path normalization, fail-closed retry contract. The terminal screen reports observable package/permission readiness. Real Termux/device behavior is still DEVICE-GATED. |
| Workflow recovery | PARTIAL | In-flight/ambiguous side effects fail closed. Resume from an incomplete loop/foreach checkpoint is rejected because iteration-scoped state is not persisted. Manual graphs with unsupported structured control flow are rejected. |
| Workspace / Linux userland | PARTIAL | App-private scoped file operations and user-mediated SAF text import/export exist. No live shared filesystem bridge, runtime version catalog, or bundled proot/Linux userland. Do not represent these as available. |
| Browser and Android automation | DEVICE-GATED | Source and JVM policy tests do not prove OEM/accessibility behavior. Verify permissions, focus, cancellation and actual postconditions on a device only after explicit approval. |
| Local llama.cpp | NOT VERIFIED / OPTIONAL BUILD | Native CMake build is conditional on `LLAMA_CPP_DIR`; default CI skips native compilation and does not package a native-enabled APK. The diagnostic engine has an explicit unavailable state, but a working local model is not proven. No native model is integrated as the active provider in `AiProviderRegistry`. |
| Accessibility and small-screen UI | NOT YET ACCEPTED | Run semantics/Compose regression checks for step creation/editing, confirmation states, errors, focus, labels and dynamic text. Device verification remains separate. |
| End-to-end natural-language task | NOT YET ACCEPTED | Need a deterministic integration path from user request → AI plan → validated workflow → confirmed tool execution → evidence/postcondition check. A successful tool response alone is not proof of the user goal. |
| Release readiness | BLOCKED | No APK packaging/install, no device test, no release, and no production deployment have been authorized. |

## Required close-out work

1. Re-run Android and backend CI on the latest PR head after this matrix is committed; fix all failures before proceeding.
2. Add or improve automated regression coverage for Termux step creation/edit/save/reload and for unsupported/ambiguous workflow recovery.
3. Audit the user-visible workflow and terminal screens for explicit unavailable states, confirmation text, bounded output and truthful timeout behavior.
4. Verify the native llama.cpp build path separately from the normal Android build; do not imply native inference is available in the default build.
5. Build deterministic end-to-end tests around one safe workflow and one denied/failed workflow, including verification evidence and no duplicate external side effects.
6. Record each acceptance gate as PASS, PARTIAL, DEVICE-GATED or BLOCKED with the exact SHA and test path. Never infer a pass from the existence of a class or UI control.

## First-block handoff

Core integration changes have been added, including the workflow-native Termux command step and fail-closed MCP behavior. The remaining recovery and Linux userland gaps are intentionally recorded above rather than reported as complete. This matrix is the starting point for Block 2; it does not waive the unresolved gates.
