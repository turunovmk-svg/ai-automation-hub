# Branch and PR reconciliation — 2026-12-22

## Scope and limitations

Read-only inspection through the connected GitHub repository API. No build, test, deployment, merge, branch deletion, or source mutation was performed during this inventory. This is a first-pass reconciliation of all branch names and open PR topology, not a complete per-commit audit of all 40 branch histories.

Repository: turunovmk-svg/ai-automation-hub  
Observed main: 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd  
Documentation branch: docs/project-memory-and-no-build-plan-2026-12-22  
Documentation branch HEAD at start of this review: f3215d70faf6917d136097643c7adc5f0a0718b5

## Branch inventory

GitHub returned **40 branches** on the first page (per_page=100), covering all currently listed branches in that response. This is a first-pass classification:

| Branch | HEAD SHA (short) | First-pass classification |
|---|---|---|
| main | 991d9fb1de1b | Current baseline; main build workflows failed on this SHA |
| docs/project-memory-and-no-build-plan-2026-12-22 | f3215d70faf6 | Documentation-only; 6 commits ahead of main at initial compare, no commits behind |
| fix/overhaul-116-compose-compile | 53ff259c1ee9 | Large integration candidate; PR #3 is 250 commits ahead and 1 behind main; do not merge wholesale without ancestry/file audit |
| fix/integrate-security-on-mainline-2026-12-16 | 15e227ead5db | Security/HTTP/logging/checkpoint stack; 60 commits ahead of main; needs dependency and overlap audit |
| fix/urlguard-ipv6-literal-ssrf-2026-12-16 | 776b19b6e263 | Security stack head; PR #9 is stacked on the IPv4 URL-guard branch, 86 commits ahead of that base |
| fix/urlguard-literal-ip-ssrf-2026-12-16 | 60ec32235050 | Narrow URLGuard IPv4-literal change; PR #8 is 5 commits ahead of main |
| fix/https-open-url-credential-guard-mainline-2026-12-16 | e5251c0995a9 | Mainline credential-guard branch; PR #7 is 7 commits ahead of main |
| fix/https-open-url-credential-guard-2026-12-16 | 1966d780d465 | Credential-guard branch stacked on PR #5 branch; PR #6 is 2 commits ahead of its base |
| fix/ci-gates-consolidated-app-2026-12-16 | d65f7b970191 | CI gate/app consolidation candidate; PR #5 is 12 commits ahead of main |
| fix/backend-deployment-config-2026-12-16 | b708775f5a8c | Backend deployment/config branch; PR #12 is stacked on the IPv6 URLGuard branch, with 22 commits ahead and 1 behind its base |
| ci/android-quality-gate | a3f49df8e317 | PR #1; 2 commits ahead and 1 behind main |
| fix/p0-ssrf-stop-2026-12-14 | 97296f055225 | Prior P0 SSRF fix branch; compare with later URLGuard branches |
| fix/header-rules-final-verification | 7f1fd70f6055 | Sensitive-header verification candidate; reported test evidence is branch-specific |
| fix/consistent-sensitive-header-rules | 5177de28eec8 | Header-policy candidate; compare against final verification branch before choosing |
| fix/strict-sensitive-header-validation | f2c7c310d4f4 | Header-policy candidate; overlaps with other header branches likely; exact ancestry not mapped |
| fix/runtime-sensitive-header-validation-2026-12-16 | ebba85d64736 | Runtime header-policy candidate |
| fix/runtime-sensitive-header-validation-security-stack-2026-12-16 | fbb8a924a2cf | Header-policy candidate stacked on security work; audit dependencies before integration |
| fix/header-rules-validation-gaps | 923c557bdf20 | Header-policy candidate; overlap/ancestry not mapped |
| fix/routes-screen-compile-recovery-2026-12-16 | 611688c5bf06 | UI compile-recovery candidate |
| fix/usability-navigation-2026-12-17 | d3221e44ae53 | Navigation/UI candidate; inspect against PR #3 before selecting |
| fix/graph-validator-connections-cycle-2026-12-16 | df2123ea448e | Graph validation candidate |
| fix/checkpoint-workflow-fingerprint-2026-12-16 | f67a9378e949 | Workflow checkpoint identity/recovery candidate |
| fix/full-source-audit-2026-12-16 | a09532ed2823 | Source-audit branch; audit its contents and ancestry before relying on its conclusions |
| fix/live-experience-mode-refresh-2026-12-16 | 4c8f1bb68d73 | UX/experience candidate |
| fix/backend-dual-worker-production-2026-12-16 | 52502eb219a4 | Backend production/worker candidate |
| ah-cloudflare-reconciliation | 9dd139154891 | Backend reconciliation candidate |
| recovery/live-queue-worker-source-2026-12-16 | b1f52afb5ae4 | Backend recovery candidate |
| recovery/restore-live-queue-worker-source-2026-12-16 | e11214ebb60b | Backend recovery candidate; compare with preceding recovery branch |
| work/consolidation-2026-12-14 | 9b3da13e771c | Consolidation candidate; source snapshot/ancestry not yet verified |
| work/continuous-ai-automation-hub | 3655f288dbe5 | Work branch; inspect for user work and current relevance before mutation |
| work/recover-local-progress | 2541985da034 | Recovery branch; not equivalent to any local/MiniS working tree |
| feature/product-completion-100 | ce6085c5537e | Historical completion claim; claim is not evidence of current integrated readiness |
| archive/reconstruction-feature-product-completion-100-2026-12-14 | fb877f3b5224 | Archived reconstruction snapshot; preserve |
| archive/gitlab-circleci-cloud-build-config-2026-12-14 | 8262a7c94d06 | Archived CI configuration; preserve |
| archive/gitlab-main-2026-12-14 | 8672e0f7fcc0 | Archived main snapshot; preserve |
| archive/hug-master-2026-12-14 | 61a22c89e948 | Archived historical snapshot; preserve |
| ci/gitlab-free-apk-build | a1d5c6e8f792 | Alternative CI candidate; verify service availability/quota before use |
| circleci/cloud-build-config | 9bfaf7b50737 | CI config branch; not proof CircleCI/Cloud Build access or quota |
| design/operativnyj-list | 69cdb2b8e479 | Design branch; keep separate until source integration is reconciled |
| quality/quality-gates-2026-12-15 | ac010b7e54e0 | Quality-gate candidate; inspect against PR #5 before selecting |

## Open PRs and topology

The open-PR API returned 10 PRs:

| PR | Head → base | Current status / key finding |
|---|---|---|
| [#14](https://github.com/turunovmk-svg/ai-automation-hub/pull/14) | docs branch → main | Draft, open, not merged. Current compare says 38 commits ahead, 0 behind; 10 documentation/project-governance files changed. Current fetched metadata says mergeable=true. |
| [#12](https://github.com/turunovmk-svg/ai-automation-hub/pull/12) | backend deployment → IPv6 URLGuard | Draft, stacked, diverged (22 ahead / 1 behind its base). Must not be evaluated as an isolated mainline patch. |
| [#9](https://github.com/turunovmk-svg/ai-automation-hub/pull/9) | IPv6 URLGuard → IPv4 URLGuard | Draft, 86 commits ahead of its base. Large security stack; reconcile before integration. |
| [#8](https://github.com/turunovmk-svg/ai-automation-hub/pull/8) | IPv4 URLGuard → main | Draft, 5 commits ahead; focused file scope in UrlGuard and tests. |
| [#7](https://github.com/turunovmk-svg/ai-automation-hub/pull/7) | HTTPS credential guard mainline → main | Draft, 7 commits ahead; changes app backend client, Worker, workflow config and tests. |
| [#6](https://github.com/turunovmk-svg/ai-automation-hub/pull/6) | HTTPS credential guard → CI gate branch | Draft, 2 commits ahead of stacked base. |
| [#5](https://github.com/turunovmk-svg/ai-automation-hub/pull/5) | CI gates/consolidated app → main | Draft, 12 commits ahead; changes workflow, manifest, runner/schedule, URLGuard and tests; removes the separate diagnostic workflow. |
| [#4](https://github.com/turunovmk-svg/ai-automation-hub/pull/4) | security integration → main | Draft, 60 commits ahead; overlaps core HTTP/engine/runner/security files. |
| [#3](https://github.com/turunovmk-svg/ai-automation-hub/pull/3) | Compose compile overhaul → main | Open, not draft; 250 commits ahead and 1 behind main. Very broad integration candidate; highest reconciliation risk. |
| [#1](https://github.com/turunovmk-svg/ai-automation-hub/pull/1) | Android quality gate → main | Open, not draft; 2 ahead / 1 behind. Workflow-only patch but needs comparison with PR #5 workflow edits. |

**Do not merge all PRs.** Several PRs are intentionally stacked on feature branches, and PRs #3/#4/#9 contain broad overlapping changes. First identify a coherent base, then select commits or rebuild a minimal stack with tests prepared. Keep all branches and archives intact.

## Static observations from exact source snapshots

### Main branch (991d9fb1de1b…)

- settings.gradle.kts contains only include(":app"); it does not include a :llama-diagnostic module in the observed main snapshot.
- app/build.gradle.kts uses namespace/applicationId com.minis.aiautomationhub, minSdk 26, targetSdk 34, Compose UI 1.6.4, Material3 1.2.1, and Compose compiler extension 1.5.10. A nearby comment mentions 1.5.14, so comment and configured value are inconsistent; verify plugin/compiler compatibility and correct the stale comment or configuration during source-fix phase.
- Root build.gradle.kts declares AGP 8.9.0 and Kotlin Gradle plugin 1.9.22; wrapper uses Gradle 8.11.1. Static version compatibility still needs authoritative validation; no Gradle command was run.
- gradle.properties contains sdk.dir=/opt/android-sdk. This is unusual in a shared Gradle properties file and should be checked for whether it is actually consumed; avoid changing it until intended use and CI behavior are understood.
- app/src/main/AndroidManifest.xml sets application label to “Llama Diagnostic · AI Hub”, conflicting with the requirement that AI Automation Hub be the single user-facing product. This is a confirmed branding/configuration mismatch, not proof of a compilation failure.
- Main .github/workflows/build-apk.yml runs backend and Android jobs. Observed failed jobs finished within seconds and report no step records. Log download endpoint currently returns 404/BlobNotFound. The precise failure cause is therefore **unverified**; do not claim quota, SDK, Gradle, or code failure.

### Candidate branches

- PR #8 adds syntax-stage rejection of private/reserved canonical IPv4 literals in UrlGuard.kt plus tests. This closes cases not visibly rejected in main's validateUrl path before DNS resolution. Do not copy only this patch without checking the later IPv6/SSRF stack and runtime call sites.
- PR #5 changes CI gate behavior and removes .github/workflows/build-llama-diagnostic.yml, aligning with the one-app direction, but must be reconciled with PR #3's :llama-diagnostic module inclusion and the actual need for that module.
- PR #3 settings includes both :app and :llama-diagnostic, while main includes only :app. This is a direct module-graph divergence requiring a deliberate product/build decision; do not resolve by blindly adding/removing the module.
- PR #9 changes a wide security surface: AI provider, accessibility service, browser automation, HTTP engine/policy, proxy, workflow definition, URL guard, browser UI and multiple tests. It is not a narrow patch and should be treated as a dependency stack.
- PR #12 adds a substantial backend/live-worker-recovery tree and modifies Worker config. Deployment and end-to-end status remain unverified; do not deploy as part of repository cleanup.

## CI failure evidence

Runs on main SHA 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd:

- [Run 48332147316 — Build Llama Diagnostic Debug APK](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/48332147316): failed; job build-llama-diagnostic ID 148403252177.
- [Run 48332147111 — Build Debug APK and Test Backend](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/48332147111): failed; backend job ID 148403253714; Android job ID 148403254275.

Both jobs have empty step arrays in GitHub job metadata. The logs endpoint returned 404/BlobNotFound in this inspection, so root cause could not be extracted. No rerun was triggered.

## Commit ancestry warning discovered during follow-up comparisons

Comparisons against main returned “No common ancestor” for several important branches, including:
- fix/p0-ssrf-stop-2026-12-14
- fix/header-rules-final-verification
- fix/consistent-sensitive-header-rules
- fix/strict-sensitive-header-validation
- fix/header-rules-validation-gaps
- fix/runtime-sensitive-header-validation-2026-12-16
- fix/full-source-audit-2026-12-16
- fix/graph-validator-connections-cycle-2026-12-16
- fix/checkpoint-workflow-fingerprint-2026-12-16
- fix/routes-screen-compile-recovery-2026-12-16
- fix/usability-navigation-2026-12-17
- ah-cloudflare-reconciliation
- work/consolidation-2026-12-14
- work/continuous-ai-automation-hub

Other branches do compare cleanly to main (for example fix/backend-dual-worker-production-2026-12-16 and recovery/live-queue-worker-source-2026-12-16), while PR-specific comparisons can work when comparing a stacked head to its declared feature base. This suggests the repository contains multiple history families, not one simple linear branch stack. It is a high-risk integration constraint: do not merge or cherry-pick by branch name or test report alone. For no-common-ancestor branches, inspect commit parents, trees, file-level patches and source provenance, then manually port only reviewed changes onto a clean main-based branch. This finding is based on GitHub compare API responses; it does not identify why those histories diverged.

## Source/configuration patch prepared after this inventory

A separate draft PR was created from main, without merging or running a build:

- PR [#15](https://github.com/turunovmk-svg/ai-automation-hub/pull/15)
- Branch: fix/p0-single-app-ci-config-2026-12-22
- HEAD: fe1b989ec8a473652ba1554878c79387086175f0
- Base: main at 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd
- Current fetched PR metadata: open, draft=true, merged=false, mergeable=true.
- Files changed: .github/workflows/build-llama-diagnostic.yml (removed), app/build.gradle.kts, app/src/main/AndroidManifest.xml, app/src/main/res/values/strings.xml.

Patch intent:
1. Remove a standalone workflow that invokes :llama-diagnostic:assembleDebug and expects llama-diagnostic-debug.apk, even though the inspected main settings includes only :app. The candidate module in PR #3 is configured as an Android library, not a separate app module; the current workflow's APK expectation is inconsistent with that configuration.
2. Change the launcher label from “Llama Diagnostic · AI Hub” to the single product name “AI Automation Hub”.
3. Correct the stale Compose compiler comment to describe the existing 1.5.10 setting alongside root Kotlin plugin 1.9.22; no version was changed.

Review of PR #15 confirms these four changed paths. No build/test/CI/deploy/merge was performed, so this patch is statically reviewed only. Its removal of the separate workflow should be checked against the final decision about whether/how a local-model library is integrated into the single app. PR #15 remains draft and unmerged.

## Progress estimate after follow-up

These are evidence-based work estimates, not test coverage:
- Documentation/requirements baseline: 100% for the six initial documents plus reconciliation and ledger updates on the documentation branch.
- Branch-name and open-PR inventory: 100% of the 40 names and 10 open PRs returned by the GitHub API captured; 35% of full branch reconciliation because ancestry and file-level overlap remain incomplete.
- Static build/config audit: 25%; Gradle/settings/manifest/workflow/UrlGuard and selected candidate snapshots reviewed, no compiler run.
- Confirmed narrow config repair: prepared in draft PR #15 and read back from GitHub; 100% of the stated patch scope, 0% compile/test verification.
- Full source defect audit: 10–15% estimate; critical subsystems still require systematic review.
- Build/release validation: 0%, intentionally not started.

## Additional source audit and draft fixes — 2026-12-22

The follow-up static audit is documented in [`docs/STATIC_SOURCE_AUDIT_2026-12-22.md`](STATIC_SOURCE_AUDIT_2026-12-22.md).

- PR [#16](https://github.com/turunovmk-svg/ai-automation-hub/pull/16), branch `fix/browser-manual-action-confirmation-guard-2026-12-22`, HEAD `31b5a97137b411ea7831e65072d32efc6d114047`: manual Fill/Click/Submit confirmation previously invoked the browser executor directly, bypassing the coordinator guard. The patch captures origin, URL and page generation, rejects stale state, and routes through the coordinator. One file changed. Draft/unmerged; no tests/build.
- PR [#18](https://github.com/turunovmk-svg/ai-automation-hub/pull/18), branch `fix/p0-sensitive-http-header-policy-2026-12-22`, HEAD `471b55a65ebf3c4f58c25d5f2e1a4644abbbc5d3`: main's HTTP step had no runtime sensitive-header template enforcement before substitution. Adds validator and tests enforcing Bearer secret placeholders for Authorization/Proxy-Authorization and whole-value placeholders for other sensitive headers. Four files changed; tests authored but not run; draft/unmerged.
- PR [#17](https://github.com/turunovmk-svg/ai-automation-hub/pull/17), branch `fix/p0-urlguard-noncanonical-ipv4-2026-12-22`, HEAD `73ca6762a03b44cafec8fb78f6ca2f6e98fe4d32`: `AndroidScriptHost.openUrl()` uses syntax-only validation before ACTION_VIEW, so browser-special numeric IP host forms were not covered by the DNS checks in HttpEngine. The patch rejects non-canonical numeric hosts and applies existing private/reserved address policy to canonical IPv4 literals, with regression cases. Two files changed. Draft/unmerged; no tests/build.
- Latest metadata recheck: PRs #14–#21 are open/draft/unmerged/mergeable=true. PR #14 has 38 commits ahead, 0 behind and changes 10 documentation/project-governance files. Recheck exact heads/bases before integration.
- Current estimated progress: documentation and ledger updates 100%; branch-name inventory 100% but ancestry/overlap reconciliation 35%; static configuration/source review ~30%; full source audit ~20%; execution verification (tests/build/CI) 0%.

## Latest source branch — bounded import/export document

[PR #21](https://github.com/turunovmk-svg/ai-automation-hub/pull/21), branch `fix/script-transfer-import-size-guard-2026-12-22`, HEAD `3000daebe09e9e7c7531a3c2d47103119764e790`, proposes limits in `ScriptTransfer.kt` and tests in `ScriptTransferTest.kt`. The wrapper import previously had no overall document size/count limit, and duplicate valid IDs were accepted. The draft caps transfer documents at 5,000,000 characters and 500 scripts, rejects duplicate IDs, and incrementally bounds aggregate export size, validates exported scripts/IDs, safely skips malformed non-object entries, rejects deeply nested wrapper JSON and strictly validates format versions. Ten regression tests are authored, not run. Compare: 13 commits ahead/0 behind, only two files changed. Read-back verified; tests/build/CI not run. The inspected SettingsScreen, HomeScreen, ScenarioDetailScreen, TemplatesScreen and AppNavigator do not reference ScriptTransfer. A user-facing entry point was not found in those screens; audit remaining UI paths before claiming the feature is integrated.

## Further audit — persistent secrets, execution and backend configuration

A second backend architecture ambiguity is now confirmed: `backend/wrangler.toml` and `backend/worker/wrangler.toml` both configure the Worker name `ai-automation-hub-backend`, but their entry points and APIs differ. The Android `BackendClient.kt` calls account/sync/vault/TikTok routes in `backend/worker/src/index.ts`; `backend/src/index.ts` exposes a separate `/workflows` and `/runs` workflow-runtime API. The root config has an empty D1 database ID; the worker config has a placeholder. Assign canonical roles and unique deployment names before deployment. No deployment was attempted.

A new draft fix is available: [PR #19](https://github.com/turunovmk-svg/ai-automation-hub/pull/19). Main initializes the Keystore-backed secret store in `MainActivity.onCreate()`, but `AppSecrets` defaults to an in-memory store and `ScriptRunnerWorker.doWork()` had no initialization. A WorkManager process started without MainActivity could therefore fail to resolve saved secrets. PR #19 initializes the persistent store before worker execution. It is draft/unmerged; compare reports one commit ahead and zero behind, and latest metadata reports mergeable=true.

Additional static observations:
- `ScriptRunner` already uses a concurrent map/atomic cancellation flag, checkpoint validation bound to script ID and known step IDs, and fails closed when checkpoint persistence fails. These are present foundations; crash/race behavior remains untested.
- `ScheduleManager` bounds intervals to 15 minutes–7 days, uses unique WorkManager jobs, and pauses jobs when background execution is disabled. Device reboot, cancellation, and concurrent edit behavior remain untested.
- `ScriptGraphValidator` traverses nested condition/confirmation/loop steps for semantic validation, while the visual graph builder explicitly materializes top-level steps and Condition branch children. Need a dedicated consistency pass for nested node rendering, IDs and execution order before claiming graph/editor parity.
- `backend/worker/wrangler.toml` contains the literal placeholder `REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID`. Deployment cannot be considered configured until the real account/database binding is supplied and health/auth/sync contracts are tested. Do not deploy or replace the placeholder with a guessed ID.
- `AndroidSecretStore` uses Android Keystore AES-GCM and records failed decryptions as corrupted names; existing tests cover replaceAll basics but do not establish key-loss recovery UX, import/export boundaries or all corrupted-data cases.

Updated estimate after this pass: static source/config audit ~42%; full source audit ~29%; no test/build/CI execution (0%). Latest metadata refresh: PR #14 mergeability flag has fluctuated despite zero commits behind; PRs #15–#21 most recently reported mergeable=true. Refresh exact heads/bases and investigate #14 before integration.

## Further audit — iterative graph validation

A fourth confirmed static risk is recorded in [`docs/STATIC_SOURCE_AUDIT_2026-12-22.md`](STATIC_SOURCE_AUDIT_2026-12-22.md): `ScriptGraphValidator.findCycle()` used recursive DFS although the workflow engine permits up to 10,000 steps and imported JSON up to 1,000,000 characters. A long linear graph risks JVM stack exhaustion during validation.

Draft PR [#20](https://github.com/turunovmk-svg/ai-automation-hub/pull/20), branch `fix/graph-validator-iterative-cycle-detection-2026-12-22`, HEAD `bd395cb00ec22d578231d25a8393faec4327fed2), replaces recursive DFS with iterative three-state traversal and adds a 12,000-step regression test. Compare confirms two commits ahead/zero behind main and only two files changed. Latest metadata reports mergeable=true. No tests/build/CI.

## Next reconciliation steps

1. Refresh PR #14–#21 exact head/base SHAs and statuses, then read PR #3/#4/#5/#8/#9/#12 patches/comments and build an exact ancestry/dependency DAG.
2. Compare candidate file contents for Gradle/module graph, manifests, workflow runner, graph validator, HTTP/SSRF, browser safety and backend migrations.
3. Pick the smallest safe integration sequence; identify duplicate/superseded fixes without deleting any branch.
4. Review import UI handling for PR #21 errors and update requirements ledger with exact selected branch/file/test evidence.
5. Fix only confirmed issues on a separate source branch, one bounded patch at a time; add regression tests and perform static review.
6. Only after source review is complete and the user authorizes it, run the first CI build/test pass. No merge, deployment, or release without explicit approval.


## Refreshed metadata and integration warning — 2026-12-22

GitHub metadata refresh:

- PR #14: live head is available from current PR metadata (avoid recording a self-invalidating SHA), base `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`, open/draft/unmerged, `mergeable=true`. Compare reports 89 commits ahead, 0 behind, and the final diff is ten documentation files. The history length is unexpectedly high for the diff scope. Before any merge, inspect commit parent chain, commit/file provenance and whether any source changes were carried then reverted. Do not rebase, force-push or merge without approval.
- PR #15 head `fe1b989ec8a473652ba1554878c79387086175f0`: 5 commits, 4 files changed, 3 additions/104 deletions; draft/unmerged.
- PR #16 head `31b5a97137b411ea7831e65072d32efc6d114047`: 1 commit, 1 file changed; draft/unmerged.
- PR #17 head `73ca6762a03b44cafec8fb78f6ca2f6e98fe4d32`: 2 commits, 2 files changed; draft/unmerged.
- PR #18 head `471b55a65ebf3c4f58c25d5f2e1a4644abbbc5d3`: 7 commits, 4 files changed; draft/unmerged.
- PR #19 head `83137763b264ebbdddb5e5894f0d2c0829833225`: 1 commit, 1 file changed; draft/unmerged.
- PR #20 head `bd395cb00ec22d578231d25a8393faec4327fed2`: 2 commits, 2 files changed; draft/unmerged.
- PR #21 head `3000daebe09e9e7c7531a3c2d47103119764e790`: 13 commits, 2 files changed; draft/unmerged. Consider commit-history cleanup only after tests and explicit authorization; no history rewrite has been performed.
- Older open PRs include #1, #3–#9 and #12. Their overlapping security/backend/Gradle changes still require a dependency DAG and exact patch review. No PR was merged in this work.

Static review additions: PR #18 enforces sensitive header templates before substitution, but taint paths and compatibility remain unverified; PR #19 covers the Worker entry point but not all non-Activity entry points or key-loss recovery; PR #20's iterative cycle detection does not establish graph-rendering parity for nested UserConfirmation/Loop children; PR #21 has no confirmed user-facing import/export route in the sampled UI. All tests remain authored/not run.


## Branch ancestry and overlap matrix — refreshed 2026-12-22

This is a static GitHub metadata comparison, not a merge recommendation. Commit counts are history counts, not proof that all commits contribute unique final code.

| PR | Observed base / head relationship | Changed scope / overlap | Integration decision |
|---|---|---|---|
| #1 | Base is old SHA `8672e0f7fcc07821d4c77077523cb0dc6b59061c`; 2 commits; mergeable=false | Only `.github/workflows/build-apk.yml`; overlaps #3/#4/#5/#7/#15 CI configuration | Treat as an old CI-only candidate; compare final workflow contents, do not merge as-is. |
| #3 | Base SHA `8672e0f7fcc07821d4c77077523cb0dc6b59061c`; 250 commits; compare main→head is diverged, 250 ahead/1 behind, merge base is that old SHA | 143-file-scale consolidated snapshot: Android module graph, app sources, tests, backend, browser runner, Gradle, workflows and docs. It overlaps most later focused PRs. | **Do not merge wholesale.** Use only as a source reference; port individually reviewed changes onto clean branches from current main. |
| #4 | Main-based; 60 commits, 13 files | HTTP engine, URL guard, ScriptEngine/Runner, logging, workflow CI; overlaps #5/#8/#9/#17/#18 | Audit final file diff and tests; do not assume commit count equals independent changes. |
| #5 | Main-based; 12 commits, 10 files | CI workflows, manifest/label, ScheduleManager, ScriptRunnerWorker, UrlGuard, SettingsScreen; overlaps #4/#15/#17/#19 | Review its unique schedule/UI changes separately from overlapping CI/URL/worker changes. |
| #6 | Based on #5 head `d65f7b970191d5b0b009fab16974cdef88a2a77b`; 2 commits | Backend `backend/worker/src/index.ts` and credential-guard tests; rejects inline credentials in HTTPS as well as HTTP `open-url` routes. | Its backend guard overlaps #7; compare semantics before choosing one. |
| #7 | Main-based; 7 commits, 5 files | Adds Android `BackendClient.kt` sync guard/test plus the backend worker guard/test and CI workflow; overlaps #6 on backend files and #1/#4/#5 on CI | Broader main-based candidate than #6, but still static/unverified. Preserve only after reviewing backend/app policy parity. |
| #8 | Main-based; 5 commits, 2 files | URL literal/private IPv4 policy in `UrlGuard.kt` and tests; overlaps #4/#5/#9/#17 | #17 is a narrow follow-up for non-canonical numeric IPv4 forms, not a replacement for every #8/#9 safeguard. |
| #9 | Based on #8 head `60ec322350508f2d140f8b116cd375af5a25b530`; 86 commits, 22 files | Broad browser, AI, accessibility, HTTP/URL and header-secret protections. Its changed files overlap #16/#17/#18 and earlier #4/#8. | Do not merge as one large patch until decomposed; preserve security behavior when porting focused fixes. |
| #12 | PR base metadata points to #9 head `776b19b6e263732ca7defccc86adcc599ea5a403`; 22 commits, 16 files. Explicit compare #9-head→#12-head is **diverged: 22 ahead/1 behind**, merge base `e21241c19f33e168d0c367885bc64aee6465949d`. | Backend live-worker recovery snapshot, D1/config files; depends on #9 branch history but does not currently descend cleanly from its reported head. | Resolve exact parent/branch drift and validate recovered backend source/config before considering integration or deployment. |
| #14 | Documentation branch; at the latest compare before this consolidated update, 95 ahead/0 behind and 10 files changed; current mergeability flag true | Root index, ledger, audit, reconciliation and other project docs only in final diff | Keep as draft. The high history count is not a code-content issue by itself, but history provenance needs review; no merge approval. |
| #15–#21 | Main-based focused draft PRs; each is separate and currently reports mergeable=true | #16 overlaps #9 BrowserScreen; #17 overlaps #4/#5/#8/#9 UrlGuard; #18 overlaps #9 HeaderSecretValidator/ScriptDefinition; #19 overlaps #3/#5 ScriptRunnerWorker; #20 overlaps graph code in #3; #21 overlaps ScriptTransfer in #3 | Prefer focused review/porting after ancestry and source compatibility are established. Tests are authored, not run. |

### Practical integration sequence (not yet authorized for merge)

1. Establish a clean source baseline from current main and record exact main SHA.
2. Treat #1/#3 as old-base references only; no wholesale merge.
3. Reconcile the #4/#5/#8 main-based diffs by final-file semantics, not commit count; identify unique schedule/CI changes.
4. Compare #6 and #7's backend credential guard; avoid applying both copies blindly.
5. Decompose #9's broad security patch and retain protections while reviewing focused #16/#17/#18.
6. Resolve #12's one-commit divergence from its declared #9 base; no deployment until backend roles, D1 bindings, migrations and API contracts are validated.
7. Review #15 and #19–#21 as separate main-based patches; add UI entry/error handling for #21 and graph/editor parity tests for #20.
8. Only after static review is complete and the user authorizes it, run one quota-safe remote CI pass against the exact reviewed SHA. No merge, deployment, release, branch rewrite or destructive cleanup without explicit approval.



### Documentation branch commit-count correction

The six per-file documentation writes made during this session created six separate commits on PR #14, increasing its compare count from 89 to 95 despite changing only the same ten documentation files. Subsequent multi-file updates were bundled into two commits, but the branch history remains inflated (96 ahead before this note). This was a process inefficiency and must be disclosed rather than hidden. No force-push, rebase, squash, branch deletion or merge has been performed. Before integration, inspect commit ancestry and decide with the user whether to retain the history or prepare a clean replacement branch with explicit approval.


## PR #15 vs PR #23 Android source divergence — 2026-12-22

A direct file comparison was performed on the ten Kotlin files named in run `51106975153`. All ten have different blob SHAs between PR #15 (`fix/p0-single-app-ci-config-2026-12-22`) and PR #23 (`fix/p0-main-kotlin-compile-2026-12-22`). The differences are narrow and directly correspond to compiler errors:

| File | PR #15 snapshot | PR #23 snapshot / compiler fix |
|---|---|---|
| `backend/VaultCrypto.kt` | `try {` without returning the result | `return try {` |
| `integration/IntegrationChecker.kt` | nullable id checked with `!id.isNullOrBlank()` | `id?.isNotBlank() == true` |
| `integration/TikTokPublisher.kt` | SAM-style `Dns { ... }` | explicit `object : Dns { override fun lookup(...) }` |
| `script/HttpEngine.kt` | SAM-style `Dns { ... }` and mismatched resolver variable | explicit `Dns.lookup(hostname)`, consistent resolver/checking |
| `script/ScriptRunnerWorker.kt` | direct runner call and override of final `onStopped` | catch `CancellationException`, call `runner.cancel(scriptId)`, rethrow; no final-method override |
| `ui/AiScreen.kt` | `when` omitted `BrowserAction` | adds `ScriptStep.BrowserAction` branch |
| `ui/BrowserScreen.kt` | missing imports for confirmation helpers | imports `confirmationPrompt` and `requiresExplicitConfirmation` |
| `ui/HomeScreen.kt` | missing `Color` import | adds `androidx.compose.ui.graphics.Color` |
| `ui/IntegrationsScreen.kt` | missing `Uri` import and repository initialization | adds `Uri`, `ScriptRepository` import and repository instance |
| `ui/StepEditDialog.kt` | references nonexistent `typography.titleSmall` | uses existing `typography.bodyMedium` |

Evidence: PR #15 run `51106975153` failed at `:app:compileDebugKotlin`; PR #23 run `51106887621` passed `:app:compileDebugKotlin :app:testDebugUnitTest`. Both runs' backend jobs passed.

**Decision:** do not copy these ten source changes into PR #15 automatically. They are already present in PR #23, which is the source-fix branch. Keep PR #15's purpose limited to CI/workflow cleanup and treat its red Android status as an integration-order dependency. Before integration, review exact PR base/head SHAs and the intended merge order; no merge is authorized. After PR #23 is approved and integrated, refresh/re-run PR #15 against the updated base (or rebase it only with explicit authorization and a reviewed diff).

This comparison resolves the immediate reason for the different CI results; it does not resolve remaining runtime/security findings or establish main-branch health.


## Follow-up compare: PR #15 vs PR #23 — 2026-12-22 late pass

Compared exact heads:
- PR #15 head: `b692345e6d2cfe9a45b212fc6fde8f161f9849e0`
- PR #23 head at comparison: `acd39b21aedc626a9dacc4cfb9251c4ff09b17ed`
- GitHub compare result: `diverged`, 17 commits ahead / 9 behind, merge base `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

The compare initially reported 17 changed files, including the workflow, compiler-related source files, credential-sync regression test, and new cancellation regression test. Follow-up commit `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` additionally changes `app/src/main/AndroidManifest.xml` to the correct product label, so the current PR #23 diff includes this branding fix. This confirms PR #15 and PR #23 are not safe to stack by simply merging one into the other; their heads are diverged despite sharing main as merge base. PR #23 contains source fixes and now has an exact-head CI run in progress (run [51108736598](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51108736598)). PR #15's Android job failed on its own head in run [51106975153](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51106975153).

**Integration decision:** PR #23 passed Android compile/unit tests and backend checks on SHA `acd39b21aedc626a9dacc4cfb9251c4ff09b17ed` in run [51108736598](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51108736598). Its follow-up commit `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` ports the required product-label correction directly into the candidate manifest (`AI Automation Hub`). Exact-head CI for this follow-up must be confirmed. Keep both PRs draft/unmerged until this succeeds and the diff is reviewed. Do not merge PR #15 first, do not merge the two divergent heads blindly, and do not treat a green PR #23 run as evidence that main is green.


## Exact-head CI result refresh — 2026-12-22

- The latest PR #23 head `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` is verified by workflow run [51109365022](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51109365022): Android compile + unit tests passed; backend type-check/build/tests/SQL idempotency and Wrangler HTTP smoke tests passed. No APK was packaged.
- Current compare `main...fix/p0-main-kotlin-compile-2026-12-22`: **18 ahead / 0 behind**, base `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Current compare from PR #23 head to PR #15 head: **diverged; PR #15 is 9 ahead and 18 behind**, merge base is main. The two branches must not be blindly stacked or merged. PR #23 contains source compiler fixes; PR #15 is intended for workflow cleanup but its historical Android run failed against its own divergent source snapshot.
- No merge, rebase, force-push, deployment, APK packaging or device test was performed. Any future integration should use a reviewed patch-level plan and explicit authorization.

### Remaining reconciliation work

1. Refresh the actual PR metadata (head/base, draft, mergeability, CI status) before any integration decision.
2. Build a dependency/overlap matrix for PRs #3–#9 and #12–#23, distinguishing independent fixes from stacked snapshots and no-common-ancestor branches.
3. Prefer reviewed cherry-pick/patch-port planning only after exact source diffs are inspected; do not rewrite PR #14's inflated history without explicit approval.
4. Continue static review of PR #16–#21 and record the exact evidence and unverified limitations in the canonical requirements ledger.
5. Keep main unchanged until the user explicitly authorizes a merge plan.

Current scope estimate: ancestry/overlap reconciliation **45%**; static source/config audit **55%**; full defect/security audit **38%**; overall project **32%**. See the canonical ledger for the full remaining plan and time estimate.


## CI workflow correction and rate-limit diagnosis — 2026-12-22

- PR #21 Android run `51109936546` failed during Gradle dependency resolution due Maven Central HTTP 429 Too Many Requests; backend passed. Treat as infrastructure/rate limiting, not as a source compilation result.
- CI guard commit on PR #21: `7d57dd7f18602f760118ce556b886d60823e4761`; removes the separate Llama Diagnostic workflow and changes the main workflow to compile + unit tests without APK packaging.
- Same workflow correction on docs branch: `4d8cc8e553f32bee3913192eaee9eb5422aa1f08`; run `51110730223` was queued when recorded.
- Neither branch correction is marked verified until exact-head CI completes. Default branch remains unchanged and may continue triggering old workflows for open PRs until a user-authorized merge.
- PR #23 remains the last verified compile/unit-test candidate at `631bf03e773a80dbcc9aae0a597bd5236e5b28a9`, run `51109365022` success.

Remaining reconciliation actions: (1) inspect exact-head runs for both workflow corrections and the bounded-export fix; (2) diagnose rate limits without repeated immediate retries; (3) inspect PR #15/#23 ancestry and produce a reviewed integration plan; (4) continue security/runtime/UI/browser/integration audit; (5) keep main unchanged pending explicit authorization. Overall product estimate 32%; P0 work 2–5 working days, controlled APK MVP 1–2 weeks, full product 6–12 weeks / 160–280 engineering hours.


## Source-base correction — 2026-12-22

- PR #21 head `0d4ceb6305fdb044d6e750f9250841e4413fb1dc` fails Kotlin compilation in unrelated files (run `51110023408`, Android job `157827621770`). Do not use that full branch as the integration source.
- The Maven Central HTTP 429 failure belonged to documentation branch run `51109936546`, not the PR #21 export branch.
- Bounded export was ported selectively to PR #23 compile-fix candidate as `c9fbcee7355f558a4ba1ecbca203366bef50f5ab`, only changing `ScriptTransfer.kt` and `ScriptTransferTest.kt`. Exact-head CI is pending/unconfirmed; the prior passing SHA is `631bf03e773a80dbcc9aae0a597bd5236e5b28a9`.
- Docs branch workflow adds paths-ignore filters for docs/index/workflow-only changes; the docs branch is not a source-of-truth Android build candidate.
- Continue to avoid blind merge/rebase/force-push. Main remains unchanged.


## Latest candidate update — 2026-12-22

- PR #23 source candidate: d11d6ea2a6724359310d6250435dea88497cfa9c, parent c9fbcee7355f558a4ba1ecbca203366bef50f5ab.
- Selectively added PR #17's non-canonical numeric IPv4 guard and tests to PR #23's known compile/test source base; also added syntax-stage IPv6 literal validation for private/reserved IPv6 destinations in callers that do not reach HttpEngine DNS validation.
- Changed only app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt and app/src/test/java/com/minis/aiautomationhub/script/UrlGuardTest.kt.
- Prior exact-head run 51111105829 passed on parent SHA c9fbcee. No run currently exists for d11d6ea. New patch is not verified. Diagnose workflow trigger or obtain one authorized remote run before treating the candidate as green.
- PR #23 remains draft/unmerged; main last confirmed SHA 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd. Do not integrate PR #17 wholesale or copy divergent PR #21 source.
- Overall product estimate 32%; P0 candidate reconciliation/fixes 2–5 working days, controlled APK MVP 1–2 weeks, full product 6–12 weeks / 160–280 engineering hours.


## Exact-head CI and UX audit update — 2026-12-22

- Candidate PR #23 head `d11d6ea2a6724359310d6250435dea88497cfa9c` passed workflow run `51111870989`: Android compile/unit tests and backend type-check/build/tests/SQL atomicity/HTTP smoke checks. No APK package/device test.
- Numeric IPv4 and syntax-stage private IPv6 URL guard changes are verified on this exact SHA within the above CI scope.
- UX audit created at `docs/UX_AUDIT_2026-12-22.md`, covering beginner/pro scorecard, source findings and acceptance gates. Provisional scores: beginner 2/5, professional 3/5, visual identity 4/5; source-only, not user testing.
- Top UX source issues: Home stale script/mode state, silent template-save failure, blank workflow creation, graph port discoverability/touch targets, and safety around placeholder steps. Fix before claiming comfort for both audiences.
- Overall product estimate 33%; P0 2–5 working days, controlled APK MVP 1–2 weeks, full product 6–12 weeks / 160–280 engineering hours. Main remains unchanged; no merge/deployment/release.


## UI correctness follow-up — 2026-12-22

- New candidate commit 81c47df01fd47b77e0667d2ed6b6a938f622a7c3 (parent d11d6ea2a6724359310d6250435dea88497cfa9c) changes HomeScreen.kt and TemplatesScreen.kt only.
- Home refreshes persisted scripts, experience mode and execution history when the lifecycle owner resumes.
- Template save failure is now surfaced in the parameter dialog without dismissing it, preserving the user's entered parameters.
- Exact-head Actions run is not yet associated with 81c47df01fd47b77e0667d2ed6b6a938f622a7c3. Parent SHA passed run 51111870989; do not generalize it to the UI commit.
- PR #23 remains draft/unmerged; main unchanged. Overall product estimate 33%; P0 2–5 working days, controlled APK MVP 1–2 weeks, full product 6–12 weeks / 160–280 engineering hours.


## File-level reconciliation follow-up — 2026-12-22 (verified PR #23 head `79d3f97248da5ce483bcb1b2b02a52f00945108b`)

### Selective port status
- **PR #15:** removed obsolete standalone Llama Diagnostic APK workflow; CI compiles/tests the one app without packaging APK.
- **PR #16:** manual browser writes now snapshot secure origin, URL, page generation, selector/value and re-check the same page/proxy before acting. Upstream fill-value preview was intentionally not copied, so values stay hidden in the confirmation dialog.
- **PR #17:** non-canonical numeric IPv4 guard is already present in PR #23, with syntax-stage rejection for alternate integer/octal/hex/abbreviated/trailing-dot spellings.
- **PR #18:** runtime sensitive-header policy is selectively ported in `HeaderSecretValidator.kt`, `ScriptDefinition.kt` and tests. Authorization/proxy authorization require the exact Bearer secret placeholder; other sensitive headers require a whole-value secret or secret-derived variable.
- **PR #19:** background Worker initializes the persistent Android Keystore-backed secret store before script lookup/execution.
- **PR #20:** recursive cycle detection replaced with iterative three-state DFS; regression test validates a 12,000-step sequence without recursive stack growth.
- **PR #21:** import/export limits and malformed-document guards selectively adapted; no full divergent snapshot imported.
- Cross-origin redirect handling strips custom credential-bearing headers. Sync guard detects custom auth/key/session/credential headers but explicitly does not classify `Idempotency-Key` as a credential.

### Exact verification and branch guardrails
- Current PR #23 head `79d3f97248da5ce483bcb1b2b02a52f00945108b`, exact-head run [51121595233](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51121595233): Android compile/unit tests and backend checks passed.
- Docs PR #14 head `b80753e6e0009c5db14fdcef35e34e3b40619d32` run [51119426443](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51119426443) failed Android compile against its old `main`-based source tree; backend passed. It does not represent the current PR #23 source candidate. Main remains unverified by the candidate CI and unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- PR #23 remains draft/unmerged. No APK packaging, device testing, deployment or release.

### Next reconciliation / verification steps
1. Continue URL/SSRF and external-browser boundary review.
2. Finish sensitive-header/secret lifecycle and cancellation/background-worker tests.
3. Reconcile remaining branches by individual file/patch evidence only; no blind cherry-pick, merge, force-push or destructive branch action.
4. Keep `PROJECT_INDEX.md`, `docs/REQUIREMENTS_LEDGER.md`, this reconciliation file and the UX audit as the canonical project map.
