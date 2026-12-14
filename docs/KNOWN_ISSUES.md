# KNOWN ISSUES — confirmed defects (consolidation snapshot, 2026-12-14)

## Blocking / high

1. **Two unrelated histories (A `f9580ead…` vs B `f62ea4a8…`) with no common
   ancestor.** Any merge attempt will be an unrelated-history merge with
   massive conflicts. Requires a separate reconciliation plan (line choice or
   tree-level adoption). Do not improvise.

2. **Line B HEAD has no `gradle-wrapper.jar`.** `git ls-tree 9bfaf7b5… gradle/`
   shows only `gradle-wrapper.properties`. A fresh clone of
   `circleci/cloud-build-config` (line B) cannot run `./gradlew`. The jar
   (sha256 `2db75c40782f5e8b…`, 43 583 B — byte-identical to the Stage-2
   archival copy and produced by the local Gradle 8.11.1 setup) is committed
   only on `work/consolidation-2026-12-14` pending review.

3. **Cloud CI is unavailable for billing/quota reasons (not code).**
   - GitHub Actions: every recent run on `circleci/cloud-build-config`
     fails in 3–4 s with zero steps (`no-steps`) — runner never allocated;
     consistent with an account spending limit. Workflow YAML itself is valid.
   - GitLab CI: minute quota exhausted (`ci_quota_exceeded` per PROJECT_STATUS.md);
     `.gitlab-ci.yml` correctly gates work behind
     `RUN_VERIFICATION` / `[verify]` / tag.
   No paid plans were enabled and no billing settings were changed.

## Security-sensitive uncommitted hunks (preserved, NOT merged)

On branch `work/consolidation-2026-12-14` only (10 dirty files from hug tree):

4. **HttpEngine.kt** — the diff replaces the injected `dnsResolver` +
   `addressChecker` (which validated resolved addresses, incl. redirect
   re-validation) with raw `InetAddress.getAllByName`. This looks like a
   removal of SSRF/DNS-rebinding protection. **Review before ever merging.**
5. **ScriptRunnerWorker.kt** — the diff deletes the `onStopped()` override
   that cancelled the runner. Work may leak/orphan after stop. **Review.**
6. VaultCrypto.kt hunk (+`return`) and UI hunks look benign, but all 10 files
   must be reviewed as one set before any merge decision.

## Test defects

7. **Worker B test cannot start**: `tests/credential-guard.test.mjs` imports
   `../src/index.ts`; with `node --experimental-strip-types` on this Node
   build it fails immediately with `ERR_NO_TYPESCRIPT` ("Node.js is not
   compiled with TypeScript support"). Test configuration defect; the guard
   logic itself is unverified by execution. Fix options: run via tsx/vitest
   or compile first. (Tests were not run during consolidation.)
8. Backend line A suite: **368/368 pass** (verified 2026-12-14 audit,
   `node --test tests/*.test.js` in reconstruction clone). Note: its
   `node_modules` were deleted during cleanup and are restored by `npm ci`.
9. Android compile/test status: **unknown** — local builds are prohibited by
   owner instruction for this task; last confirmed state is historical only.

## Repository hygiene

10. **Credentialed remote URLs in local `.git/config`** (hug + github clones):
    tokens embedded in `https://…@github.com/…` URLs. They were never
    committed, but clones must be treated as sensitive. Recommended: remove
    tokens from configs, switch to `gh auth git-credential`, and rotate both
    the GitHub and GitLab tokens (line removal ≠ revocation).
11. **10 modified files in hug working tree** remain uncommitted locally as
    well; the branch copy must stay the review vehicle. Reconstruction clone
    additionally has 35 dirty paths (11 modified + 24 untracked incl. recovery
    stage docs) — preserved in Stage-2 archive, not yet migrated as a branch.
12. `.kt.backup` files (ScriptDefinition/ScriptEngine) differ from current
    sources; preserved in Stage-2 archive `backup-files/`. Do not compile them.

## Explicitly not verified here

- Android UI/navigation flows, runtime behaviour (no device tests by instruction).
- Worker guard logic (see #7). Backend beyond the 368-test run.
- Whether GitHub Actions billing limit is account-wide (only repo runs observed).
