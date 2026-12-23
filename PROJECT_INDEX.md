# AI Automation Hub — project index

This is the compact entry point for continuing implementation. For feature-level acceptance criteria, use `docs/REQUIREMENTS_LEDGER.md`; do not treat historical checkpoints below in the ledger as current status.

## Current source checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`
- Active branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Current source HEAD: `05b08fd587526c8c6a546e0bf7dcfb700b1c754c`
- PR #23: open, draft, unmerged. `main` remains unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head GitHub Actions run [#926](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51323161573) passed both Android compile/unit tests (no APK packaging) and backend checks on HEAD `05b08fd587526c8c6a546e0bf7dcfb700b1c754c`.
- No merge, deployment, release, APK packaging, or device testing has occurred.

## What is implemented in the current candidate

- Transactional SQLite-backed script storage with first-open migration from legacy preferences and a recovery copy; repository batch writes/deletes are transactional.
- Workflow execution checkpoints use a stable SHA-256 fingerprint of executable workflow content. Presentation-only changes do not invalidate a checkpoint; executable changes fail closed before replaying side effects.
- Connected flat-leaf graph execution has deterministic topological order, cycle checks, a preflight execution-step budget, and checkpoint-aware resume. A 2,048-node fan-out regression test covers deterministic ordering.
- Structured graph nodes (`Condition`, `Loop`, `Foreach`, `UserConfirmation`) are not yet supported by the manual connected-graph executor; do not claim full editor/runtime parity.
- Graph editor supports pan/pinch, center/fit/reset controls and persisted node positions. The fit-to-viewport transform is now isolated in a JVM-testable helper; tests cover empty layouts, invalid coordinates, bounds and minimum zoom.
- P0 containment: the generic workflow/run API returns 503 for production configuration even if the D1 binding is accidentally missing, and whenever D1 is bound outside explicit development mode; an unverified bearer token cannot bypass it. This prevents exposure but is not the final fix; the API remains intentionally unavailable in persistent mode until verified identity and owner-scoped storage are implemented and tested. Track the full fix in [Issue #24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24).

## Canonical documents

1. Requirements, evidence and status: [`docs/REQUIREMENTS_LEDGER.md`](docs/REQUIREMENTS_LEDGER.md)
2. Prioritized implementation backlog: [`BACKLOG.md`](BACKLOG.md)
3. Product goals and non-negotiable constraints: [`GOALS.md`](GOALS.md)
4. Contributor/agent rules: [`AGENTS.md`](AGENTS.md)
5. Beginner/pro UX audit: [`docs/UX_AUDIT_2026-12-22.md`](docs/UX_AUDIT_2026-12-22.md)
6. Static source audit: [`docs/STATIC_SOURCE_AUDIT_2026-12-22.md`](docs/STATIC_SOURCE_AUDIT_2026-12-22.md)
7. Branch reconciliation: [`docs/BRANCH_RECONCILIATION_2026-12-22.md`](docs/BRANCH_RECONCILIATION_2026-12-22.md)
8. No-build readiness gates: [`docs/NO_BUILD_READINESS_PLAN.md`](docs/NO_BUILD_READINESS_PLAN.md)

## Backend deployment warning

There are two separate Cloudflare Worker projects with different route contracts and D1 configurations. Their configured names are now distinct to prevent accidental deployment collisions:

- `backend/worker/` implements account, sync, vault and TikTok OAuth routes used by Android `BackendClient`. Its D1 database ID is still a placeholder.
- `backend/` implements the separate workflow/run API under the explicitly provisional name `ai-automation-hub-workflow-api-prototype`. Its D1 database ID is empty; do not deploy it before issue #24 is resolved.

Do not deploy either Worker until their intended roles, identity trust model, owner isolation, migration history and route contract are reconciled. The Android client visibly uses the account/sync Worker contract; that does not prove the generic workflow API is obsolete.

## Readiness estimate

- Overall product completion: **39%** (scope estimate, not test coverage).
- Remaining work: **61%**.
- Full-product engineering estimate: **155–275 hours**, approximately **6–12 weeks**. This is an estimate, not a delivery guarantee.
- APK/device/release readiness remains **0%**; no phone action is required from the user yet.

## Ordered next actions

1. Complete P0 backend authorization as one cohesive change: use the account Worker’s verified HS256 JWT contract and user lookup; add owner identity to workflow/run/idempotency persistence; scope list/get/update/create/run/step/idempotency paths by authenticated owner; keep legacy ownerless rows inaccessible; add missing/expired/forged-token and cross-owner HTTP tests. Do not remove the current 503 containment until all checks pass.
2. Validate graph fit/center/pan behavior against extreme, corrupt and restored layouts; preserve accessible touch targets.
3. Continue editor/runtime parity and structured graph semantics; add tests before enabling any new node type.
4. Continue process-death/reboot recovery, cancellation, idempotency, lease/lock and persistence-failure tests.
5. Audit URL/SSRF/redirect/WebView subresource boundaries and the complete secret/header lifecycle.
6. Implement managed AI browser plan→act→observe→verify with profile isolation and explicit confirmation for high-impact actions.
7. Implement provider profiles/environment-secret references, permissioned skills and remote HTTPS MCP only behind deterministic policy gates.
8. Verify Telegram Saved Messages search/deduplication and X/TikTok integration scope.
9. Reconcile open PRs patch-by-patch; keep this PR draft and `main` untouched.
10. Only after automated gates pass, ask the user separately for permission to package an APK or test on the POCO M5.

## Mandatory continuation routine

- Start from the latest GitHub branch HEAD, not an old local copy.
- Check the exact-head CI run before layering more source changes; fix real failures rather than adding stubs.
- Make coherent implementation batches, preserve existing APIs/data compatibility, and add regression tests for bugs.
- Keep the repository tidy: one canonical index, one requirements ledger, and no duplicate standalone diagnostic app/workflow.
- Report exact branch/SHA, CI evidence, current readiness %, remaining-work %, realistic time estimate, user actions needed, and a prioritized plan ending with the exact heading **План следующих действий**.
- Never merge to `main`, deploy/release, package APKs or run POCO M5 device tests without explicit approval.

### Backend ownership migration checkpoint

- Added migration `006_workflow_ownership.sql` with nullable `owner_id` columns for workflows, runs, and idempotency records plus owner-oriented indexes.
- Existing rows deliberately remain `NULL`; migration does not guess or silently assign ownership. They must remain inaccessible to the public API until an explicit audited recovery policy exists.
- This migration is a schema prerequisite only, **not** completion of authorization. The production fail-closed 503 gate remains mandatory until JWT verification is wired into the generic API and every public storage operation is owner-scoped and tested.
