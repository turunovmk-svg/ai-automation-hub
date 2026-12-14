# MIGRATION FROM GITLAB — what was moved, from where, to where (2026-12-14)

Task: `AH-GITHUB-CONSOLIDATION-01`. Constraints honoured: no APK builds, no
local builds, no GitHub Actions / GitLab CI runs, no Android tests, `main`
untouched, private repo stays private, no `push --mirror`.

## 1. Git history migrated (GitLab / local-only → GitHub)

All pushes were single-ref, non-force, to **new** destination refs that did
not exist on GitHub. Existing GitHub branches were never overwritten.

| Source ref | Source SHA | GitHub destination ref | Verified |
|---|---|---|---|
| GitLab `main` | `8672e0f7fcc07821d4c77077523cb0dc6b59061c` | `archive/gitlab-main-2026-12-14` | ls-remote after push |
| GitLab `ci/gitlab-free-apk-build` | `a1d5c6e8f79237a60d14003e29ab810f95b0b47d` | `ci/gitlab-free-apk-build` | ls-remote after push |
| GitLab `design/operativnyj-list` | `69cdb2b8e479bcb85a059ccc75498bc840322520` | `design/operativnyj-list` | ls-remote after push |
| GitLab `work/recover-local-progress` | `2541985da034eddfa173c25f66412a732aa5a6e9` | `work/recover-local-progress` | ls-remote after push |
| GitLab `circleci/cloud-build-config` | `8262a7c94d06e585bc702f76f1c7ba04654959a0` | `archive/gitlab-circleci-cloud-build-config-2026-12-14` | ls-remote after push |
| hug local `master` | `61a22c89e9484ef6bbeb4be571796c7e4c8cd833` | `archive/hug-master-2026-12-14` | ls-remote after push |
| reconstruction local `feature/product-completion-100` | `fb877f3b522403e984f61de995d53576b002ec2a` | `archive/reconstruction-feature-product-completion-100-2026-12-14` | ls-remote after push |

Branches already identical on GitHub and GitLab (no action needed):
`ci/android-quality-gate` (`a3f49df8…`), `feature/product-completion-100`
(`ce6085c5…`), `fix/overhaul-116-compose-compile` (`53ff259c…`).

Local hug `work/recover-local-progress` (`77d5d4d1…`, 9 commits) is a strict
ancestor of the GitLab remote (`2541985d…`, 540 commits): verified with
`merge-base --is-ancestor`. Nothing unique to push; the remote tip was pushed.

Tags: none exist on either remote or locally — nothing to migrate.

## 2. Uncommitted changes preserved (line B)

The 10 modified tracked files from the hug working tree were **not** merged
into any mainline branch. They were applied (from the hash-verified Stage-2
patch `audit-20261214-185656/hug-reconstruction/diff-HEAD.patch`) onto a new
branch `work/consolidation-2026-12-14` based on `9bfaf7b5…`, together with:
`gradle/wrapper/gradle-wrapper.jar` (sha256 `2db75c40…`), `build-apk.sh`,
`PROJECT_STATE.md`, and the `docs/` consolidation set. See `docs/KNOWN_ISSUES.md`
for the risk analysis of the two security-sensitive hunks (HttpEngine DNS,
ScriptRunnerWorker.onStopped removal). **Do not merge this branch into
`circleci/cloud-build-config` without review.**

## 3. MiniS materials migrated to `docs/archive/`

Copied (originals left in place, verification before copy):

- `docs/archive/2026-12-07-overhaul/` — CODE-OVERHAUL-DEFECTS, CODE-OVERHAUL-REPORT,
  DIAGNOSTIC-118, GITHUB-CLEANUP-INVENTORY, GITHUB-CLEANUP-REPORT,
  HANDOFF-118-REPORT, INSTALLED_APP_AUDIT, LOCAL-STATE-REPORT (+ overhaul-01-backup/)
- `docs/archive/2026-12-06-diagnostic118/` — compile-118.log, diff-part1.txt, diff-part2.txt
- `docs/archive/2026-12-14-audit/` — Stage-2 text records per clone
  (STATE/status/diffstat/untracked/copied), bundles SHA256SUMS + heads lists,
  AH_FULL_AUDIT_MEMORY_CONSOLIDATION.md
- `docs/archive/patches/` — product-completion-100/101/102/103,
  104-backend-worktree, 105-branch, product-qa-001 patches
- `docs/archive/audit_report-2026-12-08.md`

Explicitly **not** migrated (with reason):
- `app-debug*.apk` (7 files, ~53 MB) — binaries; final copies stay in the Stage-2
  archive `final-apks/`; APKs are build artefacts, not source history
- `*.zip` source snapshots — superseded by Git history
- `newsapp-release.jks` — another project's signing key; never copy keys into Git
- `product-completion-104-branch.patch` — byte-identical duplicate of 103.patch
- MiniS daily memory journals — consolidated instead in
  `docs/archive/2026-12-14-audit/AH_FULL_AUDIT_MEMORY_CONSOLIDATION.md`;
  full journals remain in MiniS memory storage (they are not project source)
- NewsApp brief/status — different project, out of scope

## 4. Secret handling

- No tokens/keys/passwords were copied into any new commit or document.
- Pre-push scan of MiniS materials (private keys, gh*/glpat- tokens, AWS keys,
  bearer headers, password/api-key assignments): **0 hits**.
- History scan: no `BEGIN PRIVATE KEY` (pickaxe over all refs), no `.git/config`
  or keystore paths in history (only legitimate *SecretStore* source filenames).
- Two local clones store credentialed remote URLs in `.git/config` (never
  committed). Recommended follow-up: strip tokens from those configs, rotate
  the affected GitHub/GitLab tokens, and use `gh auth git-credential` /
  credential helpers. Deleting the line alone does not revoke a token.
- The transfer clone used `credential.helper = !gh auth git-credential` with a
  clean `https://github.com/...` URL — no secret written to any config.

## 5. What was NOT done

- `main` untouched (still `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`).
- Lines A and B not merged (no common ancestor; separate plan required).
- No builds, no CI runs, no tests, no APK publication.
- GitLab project and branches left intact; local clones and the Stage-2
  archive left in place until the owner confirms the migration.
