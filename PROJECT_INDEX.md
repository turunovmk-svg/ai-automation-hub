# AI Automation Hub — project index

This file is the entry point for project work. Start here instead of searching chat history.

## Canonical documents

1. **Requirements and implementation status:** [docs/REQUIREMENTS_LEDGER.md](docs/REQUIREMENTS_LEDGER.md) — authoritative requirement → source/branch/SHA → evidence → status mapping.
2. **Current source findings:** [docs/STATIC_SOURCE_AUDIT_2026-12-22.md](docs/STATIC_SOURCE_AUDIT_2026-12-22.md).
3. **Branches, PRs and integration order:** [docs/BRANCH_RECONCILIATION_2026-12-22.md](docs/BRANCH_RECONCILIATION_2026-12-22.md).
4. **No-build readiness gate:** [docs/NO_BUILD_READINESS_PLAN.md](docs/NO_BUILD_READINESS_PLAN.md).
5. **Prioritized tasks:** [BACKLOG.md](BACKLOG.md).
6. **Product goals and constraints:** [GOALS.md](GOALS.md).
7. **Repository working rules:** [AGENTS.md](AGENTS.md).

## Repository baseline

- Repository: `turunovmk-svg/ai-automation-hub`
- Last confirmed main SHA: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`
- Product: one user-facing Android app, AI Automation Hub. Llama Diagnostic is not a separate user-facing app.
- Build/test/CI: not run during the current static-review work.
- No PR has been merged as part of this work. Do not merge, deploy or release without explicit user approval.
- Do not build locally on the user's POCO M5; it has previously overheated/glitched during local builds. Prefer a controlled remote/free CI run only after user authorization.

## Backend layout warning

There are two separate Cloudflare Worker projects with the same configured Worker name, `ai-automation-hub-backend`, but different route contracts and D1 configuration:

- `backend/worker/` implements the account/sync/vault/TikTok API used by Android `BackendClient` (`/auth/login`, `/auth/sync`, `/api/v1/scripts`, `/auth/vault`, `/oauth/tiktok/...`). Its `database_id` is still a placeholder.
- `backend/` implements a separate workflow/runtime API (`/workflows`, `/runs`) and its `backend/wrangler.toml` has an empty `database_id`.

Do not deploy either project until the intended roles and names are explicitly reconciled. For the current Android account/sync client, `backend/worker/` is the matching contract, but that does not prove the separate backend is obsolete.

## Current draft PRs

| PR | Purpose | State |
|---|---|---|
| [#14](https://github.com/turunovmk-svg/ai-automation-hub/pull/14) | Project documentation and no-build plan | Open, draft |
| [#15](https://github.com/turunovmk-svg/ai-automation-hub/pull/15) | Single-app label / diagnostic workflow configuration | Open, draft |
| [#16](https://github.com/turunovmk-svg/ai-automation-hub/pull/16) | Browser manual-action confirmation guard | Open, draft |
| [#17](https://github.com/turunovmk-svg/ai-automation-hub/pull/17) | Non-canonical numeric IP URL guard | Open, draft |
| [#18](https://github.com/turunovmk-svg/ai-automation-hub/pull/18) | Sensitive HTTP header policy | Open, draft |
| [#19](https://github.com/turunovmk-svg/ai-automation-hub/pull/19) | Initialize persistent secret store in background worker | Open, draft |
| [#20](https://github.com/turunovmk-svg/ai-automation-hub/pull/20) | Iterative graph cycle detection | Open, draft |
| [#21](https://github.com/turunovmk-svg/ai-automation-hub/pull/21) | Bound workflow import/export size and duplicate IDs | Open, draft |

At the last status check, PRs #14–#21 were open, draft and unmerged. PR #14's mergeability flag has fluctuated between true and false while compare has shown zero commits behind; the cause is unknown. PRs #15–#21 most recently reported mergeable=true. Recheck before integration and do not merge #14 until its metadata/branch state is understood.

## Progress snapshot (2026-12-22)

- Documentation/requirements ledger: 100% of the current documentation set exists; keep it synchronized with code changes.
- Branch inventory: 100% of the first-pass branch/PR list; full ancestry and patch-overlap reconciliation: 35%.
- Static source/config audit: approximately 42%.
- Full source defect audit: approximately 29%.
- Build/test/CI verification: 0%.
- Integrated app/device/release verification: 0%.

These are phase estimates, not proof of app readiness.

## Mandatory continuation routine

1. Read this index, then the requirements ledger and latest audit/reconciliation.
2. Refresh main SHA, all open PR states/heads/bases and compare results.
3. Continue from the highest-priority unverified item in the ledger; do not repeat completed inventory without reason.
4. Keep changes isolated on main-based branches; one focused change per PR where practical.
5. After each change, read back the files, compare against main, record exact SHAs, test status and unknowns.
6. Update the ledger, audit and reconciliation documents; remove duplicate/stale entries and keep this index accurate.
7. Do not claim tests/builds ran unless tool evidence confirms them.
8. End every user report with **План следующих действий**, full remaining plan and explicit phase percentages.
