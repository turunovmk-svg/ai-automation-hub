# AI Automation Hub — prioritized backlog

Status labels: `VERIFIED`, `PARTIAL`, `MISSING`, `UNVERIFIED`. A status may only be upgraded with evidence in `docs/REQUIREMENTS_LEDGER.md`.

## Active implementation slice — 2026-12-23

- [x] Add a Home dashboard pre-run review with safe action/effect labels, validation messages and missing secret names; disable execution when preflight blocks; add regression coverage for unsupported manual structured graphs. Exact-head CI pending.
- [x] Add reduced-motion-aware entry/telemetry/live-run transitions while preserving the operational-sheet visual system; see `docs/design/OPEN_UI_MOTION_REFERENCES.md`.
- [x] Render manual workflow edges as restrained Bézier curves and animate node/port selection without changing persisted graph coordinates; exact-head source CI is pending for `b8e53cea3882a02a6bca9f29eface64e09811dc7`.

- [x] Preserve selected output-port identity for manually created graph edges (`ScriptDefinition.connectionPorts`); retain backward compatibility for legacy `connections` JSON.
- [x] Render and list manual edges with their port IDs; allow deletion of a specific port edge without deleting another edge from the same node to the same target.
- [x] Clean port-aware edges when deleting nested/top-level steps; validate port IDs against the source node's available ports.
- [x] Add regression coverage for port-aware JSON round-trip, invalid ports and legacy edge loading. Exact-head CI passed on retry: [run 51263850561](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51263850561).
- [ ] Implement graph/runtime parity: `ScriptEngine` must follow supported explicit edges or clearly reject unsupported custom graph execution before any side effects. Account for condition and confirmation ports, loops/foreach, nested steps, checkpoint/resume, cancellation, and step limits.
- [ ] Do not mark arbitrary manual edge execution complete until a full execution design and end-to-end evidence exists.

## P0 — establish a trustworthy baseline (no build)
- [ ] Inventory all branches, open/closed PRs, commit ancestry, and branch stacking.
- [ ] Verify repository root, branch, HEAD, and dirty-tree status in the actual working environment before local edits.
- [ ] Identify the intended consolidated Android app and backend source snapshots; do not infer from branch names.
- [ ] Build the requirements ledger with exact file paths, SHAs, evidence, and status.
- [ ] Audit Gradle/plugin/Kotlin/Compose/JDK compatibility, manifests, namespaces, application IDs, module inclusion, wrapper files, and dependency versions.
- [ ] Audit CI workflows and determine why the latest known main-branch APK/backend workflows failed; inspect logs before proposing a fix.
- [ ] Reconcile the two Worker projects (`backend/` and `backend/worker/`) that share a configured name but expose different APIs; assign canonical roles/names and verify D1 bindings before deployment.
- [ ] Inventory tests and map each known defect to a regression test.
- [ ] Review ScriptTransfer import/export bounds, duplicate IDs and UI error handling (draft PR #21; tests authored, not run).
- [ ] Inspect current diffs and protect all unrelated/uncommitted user work.

## P0 — static code and security review (no build)
- [ ] HTTP engine: URL parsing, DNS resolution/pinning, redirects, timeouts, response limits, cancellation, retry/idempotency, error redaction.
- [ ] Browser: WebView lifecycle, cookie/profile isolation, safe navigation, origin-bound consent, DOM changes, fill/submit guards, prompt injection, proxy lifecycle.
- [ ] Workflow engine: validator/runtime parity, step limits, variable substitution, conditions/loops, checkpoints, cancellation, duplicate execution, lock expiry.
- [ ] Secrets: Android Keystore/AES-GCM, storage lifecycle, backup/export, logs, crash messages, provider key handling.
- [ ] Android accessibility: runtime consent, sensitive text tainting, password/file/hidden-field restrictions, imported-workflow validation.
- [ ] Backend: auth/authorization, D1 migrations, atomic leases, idempotency, outbox, queue retries, payload limits, deployment config, secret bindings.
- [ ] UI/graph: graph connections/cycles, edit/save round-trip, validator parity with runtime, navigation, empty/error/loading states, accessibility and small-screen layout.
- [ ] Integrations: provider configuration, Telegram auth/search/save/deduplication, X/TikTok platform/API constraints and safe error paths.

## P1 — repair in small reviewable changes
- [ ] Fix only confirmed defects, each with a focused regression test where feasible.
- [ ] Keep source fixes separate from formatting and unrelated refactors.
- [ ] Re-review each diff for security regressions and compatibility with stacked branches.
- [ ] Record static checks and their exact commands/results; do not call them tests if they were only source inspections.

## Active UX/accessibility implementation — 2026-12-31
- [x] Add spoken labels to settings switches and per-scenario schedule toggles. Source change is in the current PR; exact-head CI and TalkBack/device verification are still required.
- [ ] Complete source review for account/integrations/connections, permissions/secrets/confirmations, templates/settings/MCP/diagnostics/scenario detail; fix confirmed state/semantics defects and add regression tests.
- [ ] Run Compose semantics, font-scale/narrow-width and TalkBack/device checks only after explicit device-test authorization.

## P1 — no-build readiness gate
- [ ] All P0 items have an explicit status and evidence.
- [ ] No unresolved source-level compile blockers found by review; note that only an actual compiler can finally confirm compilation.
- [ ] Test suite is mapped and test fixes are ready.
- [ ] CI quota/provider is confirmed and a quota-safe first build plan exists.
- [ ] User explicitly authorizes build/test execution.

## P2 — after authorization only
- [ ] Run the first CI build and full tests on the exact reviewed SHA.
- [ ] Diagnose failures from logs; fix and repeat.
- [ ] Device/install/update/migration and end-to-end validation.
- [ ] Release candidate, signing, release notes, limitations, and rollback plan.

## P3 — after stable release baseline
- [ ] Complete autonomous browser plan-act-observe-verify-recover loop.
- [ ] Confirm local-model integration and device performance.
- [ ] Complete account sync/restore and supported social/Telegram flows.
- [ ] Finish UX polish with beginner/expert review and screenshot/UI validation.

## P1 — value-first user capabilities (proposals; not implemented/verified)

Only start these after the P0 safety and reliability gates. These are prioritized by user value and failure reduction, not by feature count.

1. **Preflight / dry-run preview** — before execution, show a plain-language plan, missing inputs/secrets, permissions, external destinations and which steps can write data. Dry-run must not make network or device changes; mark simulated results clearly and never present them as a real successful run.
2. **Explain-and-fix validation** — each blocking issue links to the exact step, explains why it is unsafe or incomplete, and offers a narrowly scoped suggested fix with a diff/preview. Never auto-apply a fix to a workflow without user confirmation.
3. **Failure recovery and safe replay** — show the exact failed step, redacted cause and next action. Resume from a checkpoint only when state is available; rerun earlier steps only with explicit user choice and a warning for non-idempotent effects (posting, sending, purchasing, deleting).
4. **Workflow backup and portability** — one-tap export/import with schema version, size/depth limits, duplicate-ID handling and validation; never include provider keys, cookies, session tokens or secret values in exports. Provide a clear restore preview before replacing an existing workflow.
5. **Run notifications with actionable diagnostics** — optional notifications for failed/completed scheduled workflows, with no secrets or sensitive response bodies; tap opens the exact run/step and a retry/cancel decision.
6. **Secret-use inventory and rotation helper** — list which workflows reference each named secret, flag missing/unused references, and guide rotation without ever revealing the stored value.
7. **Reusable subflows only if needed** — allow one tested workflow to be called from another with explicit inputs/outputs and bounded nesting. Defer until core editor, persistence, cancellation and debugging are reliable; otherwise this adds complexity without immediate user value.

### Acceptance bar for these proposals

- Every capability has an explicit status in `docs/REQUIREMENTS_LEDGER.md` and tests before being called implemented.
- No fake success: simulated/dry-run output is visibly distinct from actual execution.
- Secrets and authenticated browser sessions never appear in exports, logs or notifications.
- Retry/replay explains duplicate side-effect risk and respects confirmation gates.
- Do not add subscriptions or paid APIs without asking first; AI remains optional for deterministic workflows.



## Continuity rule — Package 2 onward (2026-12-30)

- This file is the durable prioritized feature backlog; do not silently drop deferred functions while changing UX/navigation. Before each package, reconcile work against `docs/REQUIREMENTS_LEDGER.md`, `docs/design/REDESIGN_EXECUTION_PLAN.md`, and `docs/design/DESIGN_MASTER_BRIEF.md`.
- Deferred value-first capabilities remain tracked here: dry-run/preflight clarity, explain-and-fix validation with preview, safe failure recovery/replay, secure workflow import/export, actionable run notifications, secret-use inventory/rotation helper, and reusable subflows only after core runtime reliability.
- Broader gaps remain: durable backend dispatch/outbox/idempotency, graph/runtime parity including loop/foreach checkpoint recovery, autonomous browser plan-act-observe-verify, provider/social integrations, persistent context engine, true local llama.cpp inference, account sync/restore, and accessibility/device verification. Status is governed by evidence in the requirements ledger.


## Package 3 — UX and accessibility audit (2026-12-31)

- [ ] Review every Compose screen for loading/error/empty/retry/cancel/confirmation/offline/partial-result states; track screen-level evidence in `docs/UX_ACCESSIBILITY_AUDIT.md`.
- [ ] Fix confirmed dead or misleading controls and ensure all clickable surfaces expose semantic roles and meaningful labels.
- [x] Add one-second History refresh while tasks are RUNNING/PAUSE_REQUESTED, scoped to Lifecycle RESUMED; exact-head CI is the gate. Device behavior remains unverified.
- [ ] Add narrow-width/font-scale and state-transition regression tests where the behavior can be tested without device access.
- [x] Introduce durable per-run IDs with source-script mapping; runner checkpoints and pending confirmations deliberately remain keyed to source script IDs. History actions resolve the saved scenario via `sourceScriptId`. Exact-head CI pending.
- [ ] Add runtime integration tests for pause/stop races, approval continuation, exceptions, and ambiguous side-effect recovery; current coordinator tests alone are insufficient.
- [ ] Audit navigation across Home, AI, Routes, History, Management, Account, Integrations, Browser, Permissions, Secrets, Confirmations, Schedules, Templates, Settings, MCP, Diagnostics, and Scenario Detail.
- [ ] Keep TalkBack/device checks explicitly unverified until authorized device validation; no APK packaging or installation without approval.


## Persistent Mode + UX audit — 2026-12-31 continuation

- [x] Allow a pause request to resolve to COMPLETED when the runner wins the final-step cancellation race; add a lifecycle policy regression test. Exact-head CI pending.
- [x] Make journal polling eligibility a named/tested predicate; stop polling for non-running states and cover every localized persistent-state label. Exact-head CI pending.
- [ ] Add true runtime integration tests for pause/stop races, approval continuation, cancellation exceptions and ambiguous side-effect recovery; coordinator/policy tests alone are insufficient. Approval exceptions now fail closed to RECOVERY_REQUIRED in source; exact-head CI and runtime-level regression coverage remain pending.
- [x] Persist unique run IDs with explicit source-script mapping; preserve source-keyed runner checkpoints and approvals and block concurrent/repeated execution while unresolved state exists. Runtime integration tests remain open.
- [ ] Review all screens individually for accessibility labels, loading/error/empty/retry behavior and responsive overflow. Source scan is not TalkBack/device proof.
- [ ] Device/TalkBack/large-font checks remain unrun until separately authorized; no APK or installation.


- [x] Add foreground-service protection for explicitly accepted Persistent Mode work, manifest permissions/type, state-aware shutdown, and policy tests. Exact-head CI required; Android may still terminate/force-stop the process, so startup recovery remains fail-closed.


- [x] Pre-device-test hardening: do not run process-restart reconciliation for an explicit foreground-service start; restart the service before Persistent Mode resume/approval continuation; add a policy regression test. Pending exact-head CI.


## Canonical product roadmap

The full feature roadmap, ordered implementation packages, acceptance criteria, preserved ideas, and current evidence snapshot live in [docs/MASTER_PRODUCT_ROADMAP.md](docs/MASTER_PRODUCT_ROADMAP.md). This file remains the actionable issue/backlog register; do not delete deferred ideas merely because a package is temporarily out of scope. Before starting a package, reconcile its acceptance criteria with the requirements ledger and relevant design specs.


## Package 1 — reliable execution core (active)
- [x] Reject impossible checkpoint completion sets that could skip earlier sequential steps or claim impossible nested/repeated-body progress; add regression tests.
- [ ] Implement durable run IDs and source-scenario mapping without checkpoint/approval collisions.
- [ ] Add iteration-aware Loop/Foreach and nested-control checkpoint cursor; keep current fail-closed behavior until full resume tests pass.
- [ ] Add pause/stop/approval/process-interruption runtime integration tests and explicit ambiguous-side-effect recovery.
- [ ] Verify exact-head CI; do not package APK or run device tests without explicit approval.
