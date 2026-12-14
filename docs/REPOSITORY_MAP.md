# REPOSITORY MAP — AI Automation Hub (GitHub consolidation, 2026-12-14)

Canonical remote: `https://github.com/turunovmk-svg/ai-automation-hub` (private).
Default branch: `main` (unchanged by this consolidation).

## Source systems

| Source | Role after migration |
|---|---|
| GitHub `turunovmk-svg/ai-automation-hub` | Single canonical remote for all further work |
| GitLab `turunovmk-svg/ai-automation-hub` | Read-only history source; delete nothing; no new pushes |
| Local clones in MiniS sandbox (`/tmp/ai-automation-hub-*`, `/tmp/ai-automation-hug-reconstruction`) | Working copies + Stage-2 archive backups; do not delete until verified |
| MiniS shared storage (`/var/minis/shared`) | Source of audit documents/patches migrated under `docs/archive/` |

## Line A (root `f9580ead…`, 2026-11-21) — full backend history

| Ref | Commit | On GitHub | On GitLab | Notes |
|---|---|---|---|---|
| `main` (GitHub) | `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` | `main` (same SHA) | — | 36 commits; `gradle-wrapper.jar` present |
| `main` (GitLab) | `8672e0f7fcc07821d4c77077523cb0dc6b59061c` | `archive/gitlab-main-2026-12-14` (pushed 2026-12-14) | `main` (same SHA) | 35 commits; ancestor of GitHub main |
| `feature/product-completion-100` | `ce6085c5537e501d79a0689cd649abe4066f7f93` | `feature/product-completion-100` (same SHA) | same SHA | Already identical on both remotes |
| `fix/overhaul-116-compose-compile` | `53ff259c1ee9876b93af4a7e7b72b5a40fa3b28e` | same name (same SHA) | same SHA | Already identical |
| `ci/android-quality-gate` | `a3f49df8e3170b41d2e714030bc9b90ddf04b520` | same name (same SHA) | same SHA | Already identical |
| `ci/gitlab-free-apk-build` | `a1d5c6e8f79237a60d14003e29ab810f95b0b47d` | `ci/gitlab-free-apk-build` (pushed 2026-12-14) | `ci/gitlab-free-apk-build` | 585 commits; wrapper jar present |
| `design/operativnyj-list` | `69cdb2b8e479bcb85a059ccc75498bc840322520` | `design/operativnyj-list` (pushed 2026-12-14) | `design/operativnyj-list` | 631 commits |
| reconstruction local `feature/product-completion-100` | `fb877f3b522403e984f61de995d53576b002ec2a` | `archive/reconstruction-feature-product-completion-100-2026-12-14` (pushed 2026-12-14) | — | 57 commits; local-only tip; 35 dirty files (see §Stage-2 archive) |

## Line B (root `f62ea4a8…`, 2026-12-07) — operational line

| Ref | Commit | On GitHub | On GitLab | Notes |
|---|---|---|---|---|
| hug `circleci/cloud-build-config` | `9bfaf7b507371ec2b2161557292ab1df763e72c6` | `circleci/cloud-build-config` (same SHA) | — | 550 commits; **no `gradle-wrapper.jar` in HEAD tree** |
| GitLab `circleci/cloud-build-config` | `8262a7c94d06e585bc702f76f1c7ba04654959a0` | `archive/gitlab-circleci-cloud-build-config-2026-12-14` (pushed 2026-12-14) | `circleci/cloud-build-config` | Ancestor of hug HEAD (7 behind); also ancestor of GitLab recover |
| hug local `master` | `61a22c89e9484ef6bbeb4be571796c7e4c8cd833` | `archive/hug-master-2026-12-14` (pushed 2026-12-14) | — | 3 commits, local-only |
| hug local `work/recover-local-progress` | `77d5d4d19dffe6554cadc3e4284427f95cf5f4d7` | — (fully contained) | — | **Ancestor of GitLab remote**, not a divergent tip (verified 2026-12-14) |
| GitLab `work/recover-local-progress` | `2541985da034eddfa173c25f66412a732aa5a6e9` | `work/recover-local-progress` (pushed 2026-12-14) | `work/recover-local-progress` | 540 commits; 10 ahead of local 77d5d4d1 |

## Tags

No tags on GitHub, GitLab, or any local clone (verified 2026-12-14 via
`ls-remote refs/tags/*` and `git tag -l`). Nothing to migrate.

## Structural facts

- Lines A and B have **no common ancestor** (`merge-base` empty). They must
  not be merged without a separate plan.
- Hug HEAD tree (line B) matches GitHub `main` (line A) for Android code,
  except: no `backend/`, no `llama-diagnostic`, no wrapper jar, +8 status docs.
- GitHub `main` is a descendant of GitLab `main` (merge-base `8672e0f7…`).
- All history objects verified present in the transfer repo (`fsck` clean)
  before push; every pushed destination ref verified by `ls-remote` after push.
