# Blocks 7–8: Terminal and Linux Workspace

Date: 2027-01-01. Single Android app, package com.minis.aiautomationhub, existing :app module only. PR #23 stays open/Draft/unmerged. Keep main at 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd. No APK upload, installation, device test, deployment or release without explicit approval.

## Block 7 — Terminal / Termux integration

### Product decision
Treat terminal support as a capability with explicit runtime backends, not as a claim that Android is a general Linux host. First discover and support an already-installed Termux through documented, user-mediated integration where available. Do not silently install packages, assume root, copy Termux binaries/libraries, or assume cross-app process access.

### Implementation sequence
1. Search current source for terminal UI, intents/deep links, Termux APIs, shell/process launchers, command execution and storage grants. Record exact callsites/tests before adding a competing implementation.
2. Define a TerminalBackend contract: capability discovery, backend identity/version, command request, working directory, environment allowlist, timeout, cancellation, bounded stdout/stderr, exit code, process/session identifier and typed failure.
3. Keep adapters separate: TermuxExternalBackend using only documented integration and user consent; optional AppPrivateProcessBackend for processes shipped and sandboxed by this app. Unsupported backends return UNAVAILABLE, never simulated success.
4. Commands carry working directory, argument vector where possible, declared read/write paths, timeout and output budget. Shell syntax from model output is high-risk: preview, explicit approval and strict limits.
5. Apply policy checks before dispatch, redact secrets and audit execution. Never put secrets in command-line arguments or logs.
6. Support cancellation and cleanup; account for Android background limits and process death. A saved session ID does not prove the external process survived.
7. Add fake-backend contract tests: unavailable integration, denied consent, invalid cwd, timeout, cancellation, huge output, non-zero exit, lost process, path escape and secret redaction.

### Block 7 acceptance
- Runtime capability is discovered and shown to the user.
- Every command has auditable origin, permission decision, bounded execution and truthful exit status.
- Tests prove no dispatch after denied permission and no fabricated success on backend loss.
- Termux behavior follows supported integration APIs; no root assumption.

## Block 8 — Linux userland and full Workspace

### Product decision
A workspace is a set of capabilities and files, not a promise of desktop Linux. Evaluate a user-installed Termux environment first. Consider bundled/proot-style userland only after architecture, storage, ABI, licensing, binary distribution, app size, updates and process lifecycle are reviewed. Proot is not a kernel, VM or root environment.

### Workspace architecture
- WorkspaceRepository: projects, roots, metadata and migrations.
- WorkspaceFileService: scoped file operations, normalized paths, symlink/escape defenses, quotas and export/import.
- RuntimeCatalog: discover available Python/Node/Git/shell/package manager and report exact version/source; each runtime is optional and capability-gated.
- ProcessSupervisor: process/session state, cancellation, timeouts, bounded logs, resource limits and recovery states.
- WorkspacePermissionPolicy: read/write scopes, explicit approval for destructive/network actions, secrets separated from ordinary files.
- WorkspaceEvidence: command, runtime version, working directory, exit status, changed-file summary and verification result; redact secrets.

### Phased delivery
1. Inventory existing file/project/editor/runtime/process code and reuse it where appropriate.
2. Ship project listing/create/open and scoped file read/write with path-security tests.
3. Add runtime discovery; missing runtimes are unavailable, with user-mediated setup instructions.
4. Add Git status/diff and safe project operations; confirm destructive operations.
5. Add Python/Node execution only through an available supported backend, with time/output/storage limits.
6. Add package management only after backend-specific trust, network and confirmation policies exist.
7. Add local services only with explicit port/bind scope, stop controls and background-lifecycle disclosure.
8. Connect AI project assistance through shared execution policy; review diffs before writes and verify tests/build output.

### Block 8 acceptance
- File APIs reject traversal, unsafe symlink escape and over-quota writes.
- Runtime availability is measured, not inferred from platform labels.
- Process termination, timeout, output caps and app/process death are tested.
- Workspace operations share audit, permission and secret-redaction policies with workflows.
- Device/OEM/background constraints remain DEVICE-GATED until approved device testing.

## Dependencies and sequence
Block 7 establishes runtime adapters and command policy; Block 8 composes them into project/file/runtime services. Blocks 2 and 6 must supply shared authorization, bounded output and audit semantics before AI can execute terminal/network operations. Persistent Mode must not promise durable terminal sessions unless the backend proves them.

## Evidence caveat
The existence of ScriptEngine, MCP adapters, persistence classes or a file editor does not prove that terminal, Termux bridge or a complete Linux userland is operational. Mark discovered features VERIFIED, PARTIAL, MISSING or DEVICE-GATED with source and test paths. Do not report Blocks 1–8 complete until exit criteria and exact-head CI pass.

## План следующих действий
1. Close blocks 1–2 with source-to-handler traceability and shared execution policy/audit tests.
2. Close blocks 3–4 with provider/agent failure tests and real chat-to-service handlers.
3. Close block 5 with graph validation and iteration-aware checkpoint/resume tests; do not replay ambiguous side effects.
4. Close block 6 with connector capability matrix and URL/credential/approval contract tests.
5. Start block 7 by auditing current terminal/Termux source paths and implementing a backend contract only where it fills a proven gap.
6. Start block 8 by inventorying workspace/file/runtime services and hardening path/process boundaries before adding runtimes.
7. Run exact-head GitHub Actions after coherent source changes; keep PR Draft and main unchanged.


## Code checkpoint — partial implementation, 2027-01-01

- Added `app/src/main/java/com/minis/aiautomationhub/workspace/WorkspaceFileService.kt` and `WorkspaceFileServiceTest.kt`: scoped relative paths, canonical confinement, symlink rejection, per-file/aggregate quotas, atomic writes, and explicit approval for overwrite/delete.
- Added `TermuxCommandPolicy.kt`, `TermuxExternalBackend.kt`, and `TermuxCommandResultService.kt`, plus policy/result tests. The `RUN_COMMAND` adapter requires explicit user approval and Android's Termux permission. Result output is bounded and transport truncation is surfaced. A timeout is explicitly **not** treated as process cancellation.
- Added a Terminal/Workspace navigation route and UI for private app workspace files plus manually confirmed Termux commands. App-private files are **not** directly accessible from Termux; no shared import/export bridge is implemented.
- Exact-head CI #53153706592 passed at HEAD `a31ca317aa921b4c881f59357f483ac78eb0111e`, including the concurrent-cancellation regression test and backend checks; APK package/upload steps were skipped.
- Workflow correction detail: run #53151584662 entered the package step under the inherited PR condition but was canceled before artifact upload; no artifact was produced by that run. A separate earlier run had already left artifact `18405783010`, which expires 2027-01-04.
- **Block 7 status: PARTIAL — workflow integration now exists.** `ScriptStep.TermuxCommand` is wired through JSON serialization, editor/top-level step creation, graph validation, AI workflow schema and ingestion validation, preflight, `ScriptHost`, and `AndroidScriptHost`. It requires in-app confirmation, sends an argv list rather than a shell-concatenated command, rejects secret-derived arguments, resolves the symbolic Termux prefix/home to absolute paths, bounds output, and reports that timeout does not prove process termination. The terminal UI now reports whether Termux and the RUN_COMMAND permission are observable; it explicitly does not claim to inspect Termux's hidden allow-external-apps toggle. Tests cover serialization, validation, approval gating, output redaction, path resolution, readiness gating and pending-result capacity. Runtime version reporting, external-process cancellation, durable cross-process audit evidence and device validation remain open.
- **Block 8 status: PARTIAL.** App-private scoped file operations plus user-mediated, bounded UTF-8 import/export through Android's Storage Access Framework are implemented. A user can select a shared file to import into the private workspace or export a workspace file to a directory accessible to Termux; this is not a live shared filesystem bridge. Runtime catalog, Linux userland/proot lifecycle, automatic file synchronization, process supervision and workflow-shared audit/permission semantics are not complete.
- **Execution Core caveat:** loop/foreach resume remains fail-closed when a checkpoint lacks iteration-scoped state. This prevents replay of ambiguous side effects but is not a full iteration-aware resume implementation. Manual graph + structured control flow also remains explicitly rejected rather than silently flattened.
- Exact-head CI #53193498785 passed at HEAD `89cdafd688ad59389c6d14e903ebaf4c4d8dbfb2`: Android Kotlin compilation and JVM unit tests passed; backend type-check, build, tests, SQL idempotency check and local Wrangler HTTP smoke tests passed. APK package/upload steps were skipped.
- Prior plan and acceptance gates below remain in force. Do not claim Blocks 1–8 or all 12 blocks complete until remaining requirements and exact-head tests are verified.
