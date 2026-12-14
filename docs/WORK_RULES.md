# WORK RULES — how we work from now on (2026-12-14)

## Canonical remote

- GitHub `https://github.com/turunovmk-svg/ai-automation-hub` (private) is the
  single canonical remote. All new work goes there.
- GitLab is read-only history. Do not push to GitLab, do not delete the GitLab
  project or its branches.
- Keep the repository private. Never publish APKs or documents publicly.

## Branches

- `main` is never edited directly and never merged into without a separate,
  explicit decision. As of consolidation it stays at
  `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Line A branches (`feature/product-completion-100`,
  `fix/overhaul-116-compose-compile`, `ci/gitlab-free-apk-build`,
  `design/operativnyj-list`, `ci/android-quality-gate`) and line B branches
  (`circleci/cloud-build-config`, `work/recover-local-progress`) are preserved
  as-is. The two lines have no common ancestor — **never merge A↔B without a
  written reconciliation plan**.
- `archive/*` branches are immutable snapshots (exact source SHAs listed in
  `docs/REPOSITORY_MAP.md`). Do not commit on top of them.
- New work: create a dedicated branch from the agreed base; commits only there.

## Recommended working branch (proposal, not yet switched)

- Base for operational work: **`circleci/cloud-build-config`** (line B,
  `9bfaf7b5…`) — it is the line the hug working tree, status docs and the
  consolidation branch are built on, and local defensive changes already sit
  on top of it in `work/consolidation-2026-12-14`.
- Before line B can be built from a fresh clone, `gradle-wrapper.jar` must be
  reviewed and landed (currently only on the consolidation branch).
- Line A remains the richer backend history (`backend/` D1 engine, 368 tests,
  `llama-diagnostic`). If the backend is needed, adopt it by explicit plan —
  do not silently graft histories.

## Builds and CI

- No builds/CI were run during consolidation (owner instruction). Keep it so
  unless a task explicitly asks for a build.
- Cloud CI is currently blocked by quota/billing, not code (GitHub Actions
  runs die with zero steps; GitLab minutes exhausted). Do not enable paid
  plans or change billing without explicit owner approval.
- APKs are artefacts: never commit them as the sole copy; the durable copies
  from the audit live outside Git (Stage-2 archive `final-apks/`).

## Secrets

- Never commit tokens, passwords, API keys, keystores or `.git/config` files.
- Never embed credentials in remote URLs. Use credential helpers
  (`gh auth git-credential` for GitHub) so remotes stay clean.
- If a token was ever written into a clone config, treat it as compromised:
  rotate it at the provider; deleting the line is not revocation.
- Before pushing migrated material, scan for private keys / token patterns.

## Data safety

- Before deleting any clone/copy: verify a bundle or remote ref exists, check
  hashes, and keep the Stage-2 archive
  (`/var/minis/shared/ai-automation-hub/audit-20261214-185656/`) until the
  owner confirms the migration is accepted.
- No `git push --mirror` over the existing repository. Push single refs to
  new names; never force-push existing branches.
- Preserve original SHAs, messages and authorship when archiving branches.

## Phone / runtime limits

- The phone is RAM-limited: avoid heavy local toolchains unless a task
  explicitly requires them. Prefer Git/file operations over builds.
- No phone (instrumented) tests until the app is ready and the owner agrees.
