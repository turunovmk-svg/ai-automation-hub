# Block 1 — Full product audit and baseline

Audit date: 2027-01-01  
Repository: `turunovmk-svg/ai-automation-hub`  
Branch: `fix/p0-main-kotlin-compile-2026-12-22`  
Audited source HEAD: `0e2efbc78fbda3c75e20d6ab0b7b69e66d311741`  
PR: [#23](https://github.com/turunovmk-svg/ai-automation-hub/pull/23) — required to remain open/Draft/unmerged.  
Required `main` base SHA: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## 1. Scope and method

This is a read-only source/repository audit of the exact PR head, using the repository tree, the canonical roadmap, backlog, requirements ledger, architecture/readme, design execution plan, state checkpoint, and CI evidence. It does not claim a physical-device, deployed-service, native-inference, or real-network test.

Repository tree inventory at the audited SHA:
- 361 tracked files in the Git tree.
- 133 production Kotlin source files under `app/src/main/java/com/minis/aiautomationhub/`.
- 103 JVM test source files under `app/src/test/java/com/minis/aiautomationhub/`.
- 68 files under `backend/`.
- One Android application module: `:app`; no separate diagnostic app.
- GitHub workflows: `.github/workflows/build-apk.yml` and `.github/workflows/staging-e2e.yml`.
- Source-check workflow compiles Kotlin and runs JVM tests; APK packaging is a manual opt-in. No packaging, upload, deployment, merge, or device action was performed as part of this audit.

## 2. Exact-head verification

- GitHub Actions run [#1971](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53132599330) is associated with the audited HEAD `0e2efbc78fbda3c75e20d6ab0b7b69e66d311741` and reports success.
- This supports Android compile/JVM tests and backend CI steps executed by that workflow only. It is not proof of all end-to-end or hardware-specific behavior.
- PR #23 is open, Draft, unmerged; base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- APK packaging/upload and physical-device testing remain unperformed.

## 3. Module-level readiness matrix

Statuses: **VERIFIED** means the specific claim has direct evidence; **PARTIAL** means implementation and/or focused tests exist but acceptance is incomplete; **UNVERIFIED** means the required runtime environment or evidence is missing; **MISSING** means a required capability is not yet implemented to the stated acceptance level.

| Area | Status | Evidence present | Remaining acceptance gap |
|---|---|---|---|
| Repository/CI baseline | VERIFIED (source gate only) | Exact-head CI #1971 success; one `:app` module; build/test workflow | CI does not establish device or deployed-service behavior |
| Workflow engine and validation | PARTIAL | `ScriptEngine`, graph/preflight/fingerprint code and regression test suite | Durable iteration-aware Loop/Foreach/nested-control resume; no-replay proof for ambiguous external effects |
| Persistent Agent | PARTIAL | Persistent task models/repository/coordinator/runtime/service and policy/integration tests | End-to-end runner ↔ durable state/control round-trip; process interruption/restart and approval lifecycle; actual Android background behavior |
| AI planner and multi-agent orchestration | PARTIAL | AI provider/agent/tool registry, sub-agent orchestrator and JSON extraction tests | Evidence-backed dynamic planning, role handoff persistence, verifier/postconditions, real provider failure/recovery E2E |
| Browser Manager | PARTIAL for product-wide acceptance | Isolated profile design, URL policy, origin/page-generation-bound approval, secret-safe history, lifecycle tests | Actual WebView socket/IP pinning remains unproven; full plan-act-observe-verify and real-session integration acceptance remain outstanding |
| Android/system tools | PARTIAL | Capability service/checker, AccessibilityService and JVM policy tests | Real permission/target-app behavior, OEM differences and process-death behavior require authorized device verification |
| Backend workflow API | PARTIAL / UNVERIFIED in deployment | Checked-in Worker/API code, auth/idempotency tests, SQL checks and local HTTP smoke steps | Deployed Worker/D1/auth configuration parity and authenticated owner-scoped storage have not been independently verified; no production activation |
| Account sync and vault | PARTIAL | Vault crypto/codec, sync identity/ownership tests, Worker migrations and account/sync tests | Full authorized end-to-end verification against the intended service and conflict/recovery cases |
| MCP and external integrations | PARTIAL | MCP transport/config/catalog, connector implementations, OAuth policy tests | Each visible integration needs real authorized happy-path and failure-path evidence; do not infer connection readiness from UI/configuration |
| Local llama.cpp inference | UNVERIFIED | Local-model intent/architecture is documented | Reproducible native inference on supported hardware and resource/performance profile not demonstrated |
| Schedules and triggers | PARTIAL | WorkManager/scheduler/receiver code and policy tests | Real background scheduling, duplicate trigger prevention, reboot/force-stop/OEM behavior not device-verified |
| Secrets and permissions | PARTIAL | Keystore-backed storage paths, masking, import/export policies and regression tests | Complete per-tool/action permission matrix, secret-use inventory/rotation, hostile import/export audit and device verification |
| UI/navigation/accessibility | PARTIAL | Compose screens, design system, route tests, source-level semantics and typography/contrast tests | Screen-by-screen loading/error/empty/offline/retry audit; all narrow-width/font-scale paths; TalkBack and device verification |
| End-to-end outcome verification | PARTIAL | Preflight, result/status models and tests | Explicit postconditions/evidence per step; distinguish attempted/completed/verified/ambiguous; end-to-end failure recovery matrix |
| Release readiness | UNVERIFIED | Exact-head source CI | No full acceptance bundle; no device, native inference, or deployed-service proof; release/package actions remain gated |

## 4. Highest-risk confirmed gaps

### P0 — execution correctness and no duplicate side effects
The roadmap and requirements ledger explicitly state that Loop/Foreach continuation remains fail-closed when the checkpoint lacks an exact iteration/control-flow cursor. That safe refusal must not be loosened until checkpoint schema, serialization, cursor semantics, and multi-position interruption/resume tests are implemented together.

### P0 — production backend source/config parity (documented hard blocker)
`backend/CLOUDFLARE_READINESS.md` records prior read-only live inspection: the deployed workflow Worker secret inventory showed `API_TOKEN` but not `AUTH_SECRET`; the account issuer Worker configured in the repository was not deployed in that account; live `d1_migrations` recorded only 001–008 while migration `009_workflow_ownership.sql` was not applied; and `owner_id` was absent from live `workflows`, `workflow_runs`, and `idempotency_keys` although current source queries rely on those columns. This is a concrete runtime/schema/auth blocker, not merely missing evidence. Do not deploy, mutate live resources, invent or replace secrets, or activate production. Resolution requires explicit authorization and controlled verification against the intended account issuer, Worker bindings, D1 schema and owner-scoped requests.

### P1 — browser network guarantee
Current proxy/CONNECT evidence does not prove that the actual WebView TLS socket used the expected tunnel or that its socket IP was pinned. UI messaging and fail-closed behavior must remain honest; this cannot be marked VERIFIED from source CI.

### P1 — true local model runtime
A configured endpoint, dependency, or UI setting is not proof of native llama.cpp inference. The runtime, supported ABI/device, model loading, cancellation, memory use, and failure path remain unverified.

### P1 — Persistent Agent lifecycle
Policy and persistence components exist, but the full durable runner/control/checkpoint round-trip, process interruption recovery, and prevention of replay after ambiguous external side effects require end-to-end acceptance.

### P1 — device accessibility and Android lifecycle
Source-level Compose semantics/tests do not prove TalkBack, font scaling, 320–360 dp layout, foreground-service notifications, force-stop, or OEM background behavior.

## 5. Ordered remediation backlog

1. **Execution core:** implement iteration-aware checkpoint cursor/schema for nested conditions, Loop and Foreach; test interruption at multiple iterations, malformed checkpoint rejection, and no replay of completed/ambiguous side effects.
2. **Persistent Agent integration:** bind durable run IDs to source scenarios; prove pause/resume/stop/approval and service/restart state transitions with runtime integration tests.
3. **Backend trust boundary:** reconcile the deployed Worker, D1 schema/migrations, auth configuration, route contract, and owner-scoped access; keep production disabled until verified.
4. **Browser and tool contract:** complete plan-act-observe-verify, cancellation ownership, navigation drift handling, SSRF/redirect policy, and real-session acceptance. Preserve the explicit network pinning limitation until proven.
5. **AI planner/verifier:** validate generated workflows before side effects, maintain agent handoff state, and require evidence-based postconditions and truthful partial/ambiguous outcomes.
6. **Integrations and local AI:** test real provider/MCP/social flows with authorized credentials; verify native llama.cpp only on a supported runtime/device.
7. **UX/accessibility:** audit each route and action for real behavior, labels, loading/error/empty/retry states, narrow layouts, font scale and TalkBack.
8. **Final acceptance:** exact-head source CI; full test matrix; authorized device/service checks; requirement-by-requirement evidence and residual-risk report.

## 6. Screen/navigation observations from current source

- The existing route map documents all 17 `HubScreenRoute` values and the four-item primary dock. It is a useful route ownership baseline, but it is dated and must be reconciled against current source before Block 1 closes.
- Current `AppNavigator.kt` wires `IntegrationsScreen.onOpenSecrets` directly to `HubScreenRoute.Secrets`; the screen's add/setup entry therefore does not open an integration-specific setup flow. This is a confirmed UX ownership defect, not evidence that the integration itself is configured.
- `McpToolsScreen` currently has a real refresh path (`listConnections`/`listTools`) and a connect-server route; previous route-map notes calling refresh/detail no-ops are historical and must not be repeated as current findings. Actual end-to-end invocation still needs a complete integration test.
- A sampled source scan found several composable callback parameters with default empty lambdas in Home, History, Settings and Secrets. These defaults are not by themselves defects; Block 1 must check each call site to prove the production navigator supplies the required callbacks and no visible action silently does nothing.
- Source-level accessibility labels and semantics have received fixes, but no source scan substitutes for a screen-by-screen action inventory or TalkBack/device test.

## 7. Exit criteria for Block 1

This audit establishes the initial module-level baseline, but Block 1 is **IN PROGRESS**, not closed, until:
- every requirement in `docs/REQUIREMENTS_LEDGER.md` is reconciled to current implementation paths, an evidence link/SHA, and one status;
- every navigation destination and important screen/action/dialog has a single owner and a source-audit result;
- each unresolved item is assigned to a remediation block with explicit acceptance tests;
- the audit and index are reconciled against the resulting exact branch HEAD.

No merge, release, deployment, APK packaging/upload, installation, or device test was performed. Keep PR #23 open/Draft/unmerged and preserve the required `main` SHA.


## Reconciliation checkpoint — 2027-01-01 (follow-up audit on current PR head)

This addendum supersedes the earlier source-head reference for the current branch snapshot; it does not retroactively claim the original inventory was performed on the newer SHA.

- Current PR metadata at the start of this follow-up: head `f7ac75ec43b9a5639c47edf001268c91adb70c78`; PR #23 open, Draft, unmerged; base SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Repository tree was fetched for the current head. The branch includes `docs/PRODUCT_AUDIT_BLOCK1_2027-01-01.md`, `docs/MASTER_PRODUCT_ROADMAP.md`, `docs/REQUIREMENTS_LEDGER.md`, `docs/STATE.json`, `docs/CONTINUITY.md`, and a prior source audit. However, `docs/STATE.json` still records a checkpoint from an older head (`0e2efbc...` / later `24fd71d...`), so the state document must be reconciled after this batch and must not be treated as current-head evidence.
- The manifest confirms one Android application package `com.minis.aiautomationhub`, an AccessibilityService, and a non-exported `PersistentExecutionService`. These declarations establish registration only; they do not prove runtime behavior or OEM/process-death reliability.
- `app/build.gradle.kts` confirms a single Android application configuration (compile/target SDK 34, min SDK 26) and optional native llama.cpp build only when `llama.cpp.dir`/ `LLAMA_CPP_DIR` points to a valid source checkout. Native inference is therefore not proven by the ordinary source CI path.
- `ScriptEngine.kt` contains bounded step/loop/HTTP constants, cancellation hooks, checkpoint state, secret-derived variable tracking, in-flight step tracking, and an optional postcondition verifier. This is evidence for execution-core components, not proof of iteration-aware resumability for every nested graph or end-to-end verifier integration.
- `McpToolCatalog.kt` enumerates tools from connected MCP servers and marks its `AiTool` representation as requiring confirmation. It is a catalog/adapter boundary, not yet evidence of a unified registry for MCP, REST, browser, Android, shell and workflow execution.
- `PersistentTaskCoordinator.kt` validates lifecycle transitions and persists snapshots with expected revisions; its own source comment says it does not launch side effects. The persistent runtime contract remains explicitly PARTIAL for runner/lifecycle/device acceptance.
- New architecture specification: `docs/design/SHARED_EXECUTION_ARCHITECTURE_BLOCK2.md`, commit `6b8367178e89331daaae5f42af0126b1ef38e147`. It defines the shared task/tool contracts and acceptance tests without claiming they are already implemented.

### Current disposition

- **Block 1: IN PROGRESS.** The module-level audit and high-risk findings exist, but the complete requirement-by-requirement ledger reconciliation and current-head route/action ownership map are not yet complete. Every item must be tied to exact source/test evidence and a current status before closure.
- **Block 2: DESIGN BASELINE RECORDED; IMPLEMENTATION IN PROGRESS.** The contract is documented. Next, map every launch entrypoint to coordinator/adapter/state store/tests, then implement the narrowest shared contract seam with regression tests. Do not replace ScriptEngine or Persistent Mode wholesale before the entrypoint map is proven.
- Exact-head CI for the documentation commit(s) must pass before marking the documentation batch verified. This addendum does not assert CI success, deployed backend correctness, native inference, or device acceptance.
- PR #23 remains open/Draft/unmerged; preserve `main` base SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, deployment, APK packaging/upload, installation, or device test is authorized by this work.
