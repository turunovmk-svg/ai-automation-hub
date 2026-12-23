# AI Automation Hub — project index

This is the compact entry point for continuing implementation. The requirements ledger is canonical for feature-level acceptance criteria; older dated entries there are historical checkpoints, not current status.

## Current development checkpoint — 2026-12-23 (refreshed after run #1000)

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Latest source-code commit: `98463b0c1eee841bd528647a2284edef88a2980c` — [commit](https://github.com/turunovmk-svg/ai-automation-hub/commit/98463b0c1eee841bd528647a2284edef88a2980c). Subsequent commits in this documentation refresh do not change application/backend source.
- PR #23 is open, draft and unmerged. `main` is unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Previous source baseline `4e3d64d1fc381b14c95f848bbc444eb91f48c778` passed exact-head GitHub Actions run [#1000](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51381207183): Android source compilation + JVM unit tests and backend checks/tests all passed. Android CI explicitly does **not** package an APK.
- New source commit `98463b0c1eee841bd528647a2284edef88a2980c` catches exceptions from secret deletion and reports failure without falsely claiming deletion. Exact-head CI for this change has not yet been observed; run #1000 predates it. No device test has been performed.
- The preceding run [#988](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51364576019) failed one nested-condition resume regression test (388 tests, 1 failed). A subsequent branch commit corrected the Foreach-resume assertion to match the safe fail-closed contract because the checkpoint format does not preserve iteration position; run #997 then passed on the newer source SHA.
- Verified behavior: resume checkpoints are bound to executable workflow fingerprints; nested side-effect completion is checkpointed before cancellation is observed; unsafe resume inside a loop fails closed instead of replaying earlier external effects. Exactly-once external delivery still cannot be guaranteed across process death between an external API completing and durable checkpoint persistence.
- Structured controls in manually connected graph execution (`Condition`, `Loop`, `Foreach`, `UserConfirmation`) remain intentionally unsupported by the graph interpreter. The safe rejection is not full graph/runtime parity.
- **Documentation defect fixed:** root `README.md` was missing despite being the first step in the canonical chain; it has now been restored. The required entry path is `README.md → PROJECT_INDEX.md → docs/REQUIREMENTS_LEDGER.md`.
- **Build/test boundary:** source-only GitHub Actions checks are permitted; no APK packaging, device tests, merge, deploy or release. Do not test on POCO M5 until separately authorized.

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

- Overall product completion: **45%** (scope estimate, not test coverage; this diagnostic does not justify a percentage increase).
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

## Latest source checkpoint — 2026-12-23

- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Candidate SHA before the current correction: `a280cf63a54b4ad74c3a0ad824e0abe73cab01c1`.
- Exact-head run #1072: backend passed; Android compile passed, but `:app:testDebugUnitTest` reported 1 failure out of 430 tests in `ModelFileNameSanitizerTest` for whitespace-only filename fallback. Fix is being applied; this SHA is not green.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged.
- No APK packaging, device testing, merge, deploy or release.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Treat the SHA in this file as the last verified source baseline when a newer batch is pending; never imply an unverified code change is green.
- First read `README.md`, then this index, then the requirements ledger; after each coherent batch update the exact SHA, CI run, known failures, user-action blockers and ordered plan here.
- Work in coherent implementation batches and verify each completed slice on its exact SHA.
- Fix real failures immediately; do not replace missing functionality with stubs or inflate readiness for documentation-only changes.
- Keep one canonical index and requirements ledger; avoid duplicate project documents and standalone Llama Diagnostic apps/workflows.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.
