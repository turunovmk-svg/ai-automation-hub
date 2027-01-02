# Engineering checkpoint: blocks 1–6

Date: 2027-01-01  
Repository: `turunovmk-svg/ai-automation-hub`  
Target branch: `fix/p0-main-kotlin-compile-2026-12-22`  
PR: #23 (must remain open, Draft and unmerged)  
Base `main` SHA invariant: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`

This checkpoint is an evidence map and implementation gate. A class existing is not evidence that the end-to-end product path works. Do not mark a block complete without its exit criteria and exact-head CI.

## Block 1 — product/source audit

| Area | Source evidence | What is established | Open acceptance gap |
|---|---|---|---|
| Android product boundary | `settings.gradle.kts`, `app/build.gradle.kts`, `AndroidManifest.xml` | One `:app` Android application; package `com.minis.aiautomationhub`; min SDK 26, target/compile SDK 34 | Device/OEM behavior and optional native inference need separate verification |
| Navigation | `ui/AppNavigator.kt`, `ui/HubScreenRoute` definitions and screen callbacks | Compose routes are explicitly wired, including Integrations → Secrets/Browser/MCP Tools | Inventory every visible action, dialog, default callback and resulting side effect; add tests where practical |
| Workflow execution | `script/ScriptEngine.kt`, `ScriptRunner`, `ToolExecutionContract.kt` | Bounded execution, preflight and checkpoint/safety mechanisms exist | Map all launchers to the actual runner, persistence, verifier and tests |
| AI tools | `ai/AiToolRegistry.kt`, `ai/AiAgent.kt` | Prompt-facing tool descriptions and plan execution path exist | A prompt descriptor is not authorization or execution; trace enforcement at each adapter |
| Multi-agent | `ai/SubAgentOrchestrator.kt` | Role-separated bounded research/planning/critique/synthesis exists | Prove provider handoffs, cancellation/failure behavior, grounding and result-verification semantics |
| MCP and connectors | `mcp/`, `integration/connectors/`, `McpAiOrchestrator` | Separate MCP and connector implementations exist | Verify their actual caller paths and shared approval/audit boundary |
| Persistent Mode | `persistent/`, `docs/design/PERSISTENT_MODE_RUNTIME_CONTRACT.md` | Coordinator/persistence/runtime components exist | Coordinator is not itself a side-effect runner; process death, foreground-only actions and device acceptance remain open |
| Linux/Termux workspace | source tree and requirements ledger | No claim of a complete Linux/Termux environment is supported by this audit | Identify existing implementation (if any), licensing/runtime constraints and actual user-visible path before designing Block 8 |

### Route/action audit method

For each screen action record: screen → callback → route/handler → service/repository → side effect → permission/approval → state persistence → test. Classify each row as `VERIFIED`, `PARTIAL`, `MISSING`, or `DEVICE-GATED`. Empty default lambdas are a risk indicator only; confirm the production call site before calling them defects. Route registration alone is not a working feature.

### Block 1 exit criteria

- Every registered route and every visible primary action has an owner/handler row.
- Requirements ledger entries for blocks 1–6 cite source/test paths and exact verification state.
- No feature is promoted to VERIFIED from class/file presence alone.
- Known device-only and production-backend gates are explicitly separated from CI-verifiable work.

## Block 2 — shared execution architecture

### Existing pieces and boundaries

| Component | Responsibility | Do not assume |
|---|---|---|
| `ToolExecutionContract` | Classifies script steps by capability, side effect, retry safety and confirmation requirement | It does not execute MCP/REST/browser/Android tools by itself |
| `AiToolRegistry` | Thread-safe prompt-facing descriptors and lookups; snapshots are detached | Registration in the prompt registry does not grant permissions |
| `ScriptEngine` / `ScriptRunner` | Workflow execution, limits, checkpoints and execution outcomes | Not every AI/MCP entrypoint necessarily routes through it |
| `McpToolCatalog` / `McpAiOrchestrator` | Discovers and invokes remote MCP tools with MCP-specific confirmation | A separate path is not unified merely because it emits `AiTool` descriptors |
| `PersistentTaskCoordinator` / runtime | Durable lifecycle/state and runner integration | State coordination alone does not prove safe resumption after process death |

### Target invocation boundary

`request → resolve descriptor → validate arguments → check capability/permission → bind approval to immutable action snapshot → persist in-flight intent → adapter → bounded/redacted result → verify postcondition → persist terminal state/evidence`

The common layer must compose existing specialized policy; it must not weaken SSRF, browser, Android, secret, or external-publish controls. A timeout after an external side effect is potentially ambiguous and must not trigger automatic replay unless the operation has proven idempotency.

### Block 2 exit criteria

- An entrypoint matrix exists for chat, saved workflow, schedule, MCP, browser, Android and Persistent Mode.
- A shared invocation context/result/failure model is adopted at a narrow seam; existing adapters are migrated incrementally.
- Tests cover permission denied, stale approval snapshot, cancellation/timeout, bounded output, redaction, ambiguous side effects and persistence failure.
- At least one end-to-end test demonstrates validation → authorization/approval → adapter → bounded result → durable audit.
- Exact-head Android and backend CI pass before the block is marked complete.

## Block 3 — AI providers and agent system

Existing source: `AiAgent.kt`, `AiProviderRegistry.kt`, `AiRuntimeModels.kt`, `HttpAiProvider.kt`, `SubAgentOrchestrator.kt`.

Implementation work:
1. Trace provider selection and model configuration from UI/preferences to the actual provider instance.
2. Test that missing provider/credentials, malformed plans, empty plans, oversized plans, timeouts and cancellation produce explicit outcomes without pretending execution succeeded.
3. Preserve sub-agent budgets and provenance-labelled handoffs; bound every provider response before it enters another prompt.
4. Ensure only the execution/policy layer can perform side effects; planning and critic agents have no implicit tool authority.
5. Separate “plan generated”, “actions attempted”, “execution completed” and “postcondition verified” in task results/UI.

Exit criteria: provider routing tests plus agent failure/handoff tests pass; no false success if an executor is missing or a postcondition is unverified.

## Block 4 — chat as the application control plane

Implementation work:
1. Trace the current chat UI submission into provider/agent execution and response rendering.
2. Define typed intents for configuration/status queries versus actions; never infer permission from natural-language confidence.
3. Route supported commands to the same repositories/services used by existing screens: providers, integrations, workflow, schedules, secrets, Android permissions, persistent tasks and diagnostics.
4. For unsupported or permission-gated requests, explain the missing capability and give the actual settings/approval path.
5. Add tests for intent-to-handler mapping, denied permission, missing connector, destructive confirmation, and honest reporting after partial failure.

Exit criteria: chat commands mutate/read real app state through existing services; no UI-only simulated success; risky actions preserve the existing confirmation policies.

## Block 5 — workflow engine

Existing source to audit first: `script/ScriptEngine.kt`, `ScriptRunner`, graph editor, scenario repository and backend workflow engine.

Implementation work:
1. Build a parity matrix for graph nodes, IF/ELSE, Loop/Foreach, variables/dataflow, retries, timeout, cancellation, parallelism, versions and dry-run.
2. Prioritize iteration-aware Loop/Foreach checkpoint recovery and prove that completed side effects are not replayed after interruption.
3. Preserve connection identity for converging conditional edges and validate the whole graph before the first side effect.
4. Define retry behavior by operation idempotency; do not retry external writes by default.
5. Unify editor, chat-generated plans and schedules through the same validation/execution semantics.
6. Add tests for nested graph limits, checkpoint fingerprints, changed definitions, ambiguous in-flight steps, cancellation and true/false paths converging to one node.

Exit criteria: workflow semantics are documented and tested across nested control flow; recovery does not silently replay ambiguous external effects.

## Block 6 — MCP/REST integrations and connectors

Existing source to audit: `mcp/`, `integration/connectors/`, `McpAiOrchestrator`, URL/SSRF guards, OAuth managers and secret store.

Implementation work:
1. Create a connector capability matrix: setup/authentication, health check, available operations, read/write side effects, required scopes, rate/size/time limits and verification method.
2. Use the shared invocation boundary from Block 2 without bypassing per-connector validation.
3. Validate destination URLs at configuration and request time; revalidate redirects and strip credentials across origins.
4. Keep OAuth tokens/secrets in protected storage, redact logs, and ensure prompts/untrusted remote content cannot override policy or exfiltrate credentials.
5. Bind approvals for external writes to the exact destination, operation and payload snapshot.
6. Add contract tests for disconnected/expired credentials, invalid URL/redirect, denied scopes, HTTP errors, timeouts, bounded responses, rate limits and ambiguous write outcomes.
7. Keep production backend activation blocked until deployed Worker/D1/auth configuration and owner isolation are independently verified.

Exit criteria: each advertised connector has a truthful support status and contract tests; no production activation or credential-bearing request can bypass the security boundary.

## Current state and verification

- The latest inspected PR head before this checkpoint was `3cda0d7d8b84b24b594142a82ae4046bad741ddc`.
- GitHub Actions run `53149563641` was `in_progress` for that head at inspection time; it is not a passing result.
- PR #23 must remain open/Draft/unmerged. Keep base `main` at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No merge, deployment, release, APK packaging/upload, installation or device testing is performed by this checkpoint.
- This document does not claim Blocks 1–6 complete. It records measurable exit criteria and the implementation order so future progress cannot be overstated.

## План следующих действий

1. Complete the route/action owner map and ledger reconciliation for Block 1.
2. Implement the smallest shared invocation seam with end-to-end tests for Block 2.
3. Close provider/handoff/verification gaps for Block 3 and wire real chat handlers for Block 4.
4. Begin Block 5 with Loop/Foreach checkpoint-resume correctness.
5. Begin Block 6 with a connector capability matrix and shared policy-bound invocation adapters.
6. Check exact-head CI after each coherent source batch; never infer success from a parent SHA.
