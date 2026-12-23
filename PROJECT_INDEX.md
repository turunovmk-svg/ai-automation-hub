# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest source commit in the active batch: `39a2b26136acb4cf27e5985f3b821df76ee0a3ad`.
- PR #23 remains open/draft/unmerged. `main` remains unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Latest confirmed completed CI is run [#51359299112](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51359299112), successful on the earlier source checkpoint `5ad7436992ba69b434b0b5be66109f8fb0ec3091). Run [#51359832296](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51359832296) had backend successful and Android source compile/unit tests still in progress when last checked; it does **not** verify the latest source commit listed above.
- Latest source changes after that CI checkpoint: bounded/scrollable template-parameter dialog; asynchronous scenario persistence with duplicate-submit prevention and visible saving/error states; validation of template-generated variable identifiers with unit tests; ellipsis for long shared mastheads; removed duplicate “Маршруты” entry from overflow navigation; CI remains configured for source compile/unit tests only and has no APK packaging step.
- **Do not package an APK or test on the POCO M5 until development reaches the agreed readiness gate and the user separately authorizes real-device testing.** Do not merge, deploy or release. No merge/deployment/release/device test has occurred.

## Implemented in the current candidate

- Transactional SQLite-backed script storage, first-open migration from legacy preferences and recovery copy; repository batch writes/deletes are transactional.
- Workflow execution checkpoints use a stable SHA-256 fingerprint of executable workflow content. Presentation-only changes do not invalidate a checkpoint; executable changes fail closed before replaying side effects.
- Connected flat-leaf graph execution has deterministic topological order, cycle checks, a preflight execution-step budget and checkpoint-aware resume. Structured manual-graph nodes (`Condition`, `Loop`, `Foreach`, `UserConfirmation`) are not yet supported by the manual connected-graph executor; do not claim full editor/runtime parity.
- Graph editor supports pan/pinch, center/fit/reset controls and persisted node positions; fit-to-viewport geometry is isolated in a JVM-testable helper.
- Template discovery now supports text search over template names, descriptions and parameter labels, plus `Все / Новичкам / Профи` audience filters. HTTP GET and Telegram templates are marked advanced; filter behavior has unit tests.
- The generic workflow/run API now validates HS256 bearer JWTs, checks that the subject still exists in the `users` table, and propagates the authenticated owner into workflow/run reads, writes, steps and idempotency handling.
- D1 and in-memory storage now support owner-scoped access. Migration `backend/migrations/006_workflow_ownership.sql` adds owner columns/indexes. Existing ownerless rows remain inaccessible to authenticated users; no ownership is guessed or silently assigned.
- Missing workflow API auth configuration still fails closed with HTTP 503. Invalid/missing bearer tokens are rejected, and tests cover token validation and cross-owner access.

## Deployment boundary and required user action

- `backend/worker/` implements account, sync, vault and TikTok OAuth routes used by Android `BackendClient`.
- `backend/` implements the separate workflow/run API. Its Wrangler configuration now declares the migrations directory and uses the account Worker’s D1 database name, but `database_id` is intentionally empty.
- The account/sync Worker still has a placeholder D1 database ID. Before production activation, the same actual D1 database ID must be configured for the workflow API so its `users` table and workflow tables share one database, and `AUTH_SECRET` must be set as a Cloudflare secret with the same signing value used by the account Worker.
- **Do not deploy either Worker yet.** Those Cloudflare settings require explicit configuration and approval; no secrets should be sent in chat. Issue [#24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24) remains open until configuration, role reconciliation and production-path verification are complete.

## Canonical documents

1. Requirements, evidence and status: [`docs/REQUIREMENTS_LEDGER.md`](docs/REQUIREMENTS_LEDGER.md)
2. Prioritized implementation backlog: [`BACKLOG.md`](BACKLOG.md)
3. Product goals and constraints: [`GOALS.md`](GOALS.md)
4. Contributor/agent rules: [`AGENTS.md`](AGENTS.md)
5. Beginner/pro UX audit: [`docs/UX_AUDIT_2026-12-22.md`](docs/UX_AUDIT_2026-12-22.md)
6. Static source audit: [`docs/STATIC_SOURCE_AUDIT_2026-12-22.md`](docs/STATIC_SOURCE_AUDIT_2026-12-22.md)
7. Branch reconciliation: [`docs/BRANCH_RECONCILIATION_2026-12-22.md`](docs/BRANCH_RECONCILIATION_2026-12-22.md)
8. No-build readiness gates: [`docs/NO_BUILD_READINESS_PLAN.md`](docs/NO_BUILD_READINESS_PLAN.md)

## Readiness estimate

- Overall product completion: **45%** (scope estimate, not test coverage).
- Remaining product work: **55%**.
- Remaining engineering estimate: approximately **140–250 hours / 6–11 weeks**. This is a planning estimate, not a delivery guarantee.
- APK/device/release readiness remains **0%**; the user has not authorized packaging, deployment or device testing.

## План следующих действий

1. Ask for the actual Cloudflare D1 database ID only when ready to activate the backend; do not request secret values in chat. Configure the same D1 ID for the account and workflow Workers and set `AUTH_SECRET` as a Worker secret.
2. Verify authenticated workflow CRUD/run/step/idempotency flows against the shared D1 schema in a controlled non-production environment; add D1-backed cross-account tests and preserve fail-closed behavior.
3. Continue editor/runtime parity for structured graph nodes, nested execution, cancellation and process-death recovery.
4. Test scheduling, run locks/leases, retries, idempotency and persistence failures across process death/reboot.
5. Audit URL/SSRF/redirect/WebView subresource boundaries and the complete secret/header lifecycle.
6. Implement the managed AI browser plan→act→observe→verify loop with profile isolation and explicit approval for high-impact actions.
7. Add provider profiles, environment-secret references, versioned skills and remote HTTPS MCP behind deterministic permission gates.
8. Continue Telegram/X/TikTok integration tests and reconcile remaining PRs patch-by-patch.
9. Only after automated gates pass, ask separately for permission to package an APK or test on POCO M5.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
