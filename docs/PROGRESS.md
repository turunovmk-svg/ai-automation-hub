# Progress — AI Automation Hub

## Latest audit batch — 2026-12-30 (checkpoint reset API visibility)

- Current branch HEAD at checkpoint start: `c8b61008e5bb70e8211563c79a1180f0ecf8cd31`; documentation checkpoint commits will advance the branch further.
- Previous exact-head CI [#52748390792](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52748390792) failed Android compilation with: public function exposes internal return type `CheckpointResetResult`. Backend job passed.
- Fixed in `c8b61008e5bb70e8211563c79a1180f0ecf8cd31` by making `CheckpointResetResult` public, matching public method `ScriptRunner.clearCheckpointIfIdle` and its UI caller.
- Exact-head CI [#52756667237](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52756667237) was started for `c8b6100`; backend passed, Android compile/JVM tests were still in progress at last poll. Do not mark the code verified until Android concludes.
- Reset/approval race guard remains: the reset path shares the confirmation decision lock, reserves the script ID, and refuses reset while unresolved confirmation exists; UI displays typed outcomes.
- APK packaging/artifact upload were not requested; no device test was performed.
- PR #23 must remain open/Draft/unmerged and base SHA remain `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Next: verify current exact-head CI, fix any failure, then continue checkpoint/process-death recovery and concurrency tests. No completion percentage asserted.
---

Updated: 2026-12-30 (UTC)

## Latest verified checkpoint

- Code HEAD verified: `a5ec17cf21ce7ec021ad5f8562d646cdc7db6902`.
- Exact-head CI run [#52732733030](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52732733030): backend passed; Android source compile and JVM unit tests passed.
- APK packaging and artifact upload were skipped/not performed. No device test was performed.
- PR #23 is open, Draft, and unmerged; required `main` base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Latest code batch replaced unbounded per-workflow confirmation monitors with fixed-size lock striping. Regression tests cover deterministic stripe selection, 10,000 workflow IDs, `Int.MIN_VALUE` hash handling, and invalid stripe count.
- Browser automation still has a documented limitation: local proxy socket pinning does not prove that the actual WebView connection used the tunnel or that its socket IP is pinned.
- Documentation checkpoint refresh commits follow the verified code HEAD and can trigger new CI runs. The exact current branch HEAD must be checked before treating the code CI as the latest branch CI.

## Remaining acceptance work

1. Audit pending-confirmation decisions against concurrent active runs, checkpoint reset, rejection, cancellation, and orphan cleanup; add regression tests at reliable test seams.
2. Audit invalid/malformed checkpoint recovery and encrypted-storage failure UX; ensure no automatic replay of side effects.
3. Continue browser/provider, process-death, scheduling, and background execution review.
4. Verify backend deployment/source/config parity and authenticated owner-scoped storage end-to-end before production activation.
5. Recheck PR state, base SHA, and exact-head CI after the documentation commits.
6. Do not package/upload APK, install on a device, run device tests, merge, release, or deploy without explicit user approval.

## Progress accounting

No completion percentage is asserted. CI-green confirms only the source checks and JVM/backend tests that ran; it does not prove device behavior, native llama.cpp inference, production backend isolation, or release readiness.

---

Updated: 2026-12-28 (UTC)
Baseline HEAD before the documentation/safety commit: `27447efa78715e2df82d09989563d53077fd9378`; intermediate documentation HEAD: `0a653b6a8fd905d7a817cbe7cd78f0d5a5c13680`.

## Verified acceptance evidence
- [CI #52349610925](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52349610925): Android source checks and JVM unit tests passed.
- Same run: backend type-check, build, tests, account/sync tests, SQL idempotency check, and HTTP smoke tests passed.
- APK packaging and artifact upload were skipped.
- PR #23 was open and Draft; base SHA was `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Work completed in the latest audited stage
- Added regression guard preventing a WorkManager process-death retry from silently starting over when a checkpoint exists.
- Added explicit-resume policy tests.
- Audited checkpoint validation and foreground browser background-scheduling gates.
- Found and fixed a schedule-state ordering issue: the worker previously marked a pending-network schedule as started before checking whether a checkpoint requires explicit resume. The update now occurs after the recovery gate.
- Further audit found that the foreground Routes UI calls `ScriptRunner.run(script)` directly and could bypass the worker-only checkpoint guard. Added the same fail-closed policy at the shared `ScriptRunner.run` boundary, so a fresh foreground run cannot silently replay a workflow with an existing checkpoint.
- Found that `SecurePreferences.getString` falls back to the default when encrypted storage is unavailable. Changed checkpoint detection to treat unavailable storage as an unknown/present checkpoint and added pure-policy regression tests. This prevents an inaccessible checkpoint from being mistaken for proof that a fresh run is safe. Exact-head CI for these newest changes is pending.

- Added an explicit checkpoint-reset control in the Routes editor, shown only when checkpoint state exists or cannot be read. A confirmation dialog warns that reset does not undo external effects and a new run may repeat them; reset never auto-starts the workflow.
- Changed checkpoint clearing to return success only when encrypted storage confirms durable removal. If storage is unavailable or removal cannot be verified, the UI reports failure and the fresh-run guard remains in place.

## Remaining work (not yet accepted as complete)
1. Verify the new explicit recovery/reset UI and durable-clear path on exact-head CI; check invalid checkpoints and pending confirmations.
2. Continue focused audit of process death, scheduling, browser/provider workflows, and side-effect replay.
3. Fix confirmed issues in coherent batches; run exact-head CI each time.
4. Update PR description with current SHA and latest evidence.
5. Final verification: PR remains open/Draft/unmerged; `main` base SHA unchanged; no APK/device/release/deploy action performed.

## Progress accounting
No percentage is asserted here because the full acceptance checklist has not yet been scored against evidence. CI-green means source checks pass, not that device-level behavior or all release gates are complete.


## Latest verified stage — 2026-12-28
- Commit `643f53286b47200bf4940eca90b0d302ce56db98` serializes pending-confirmation approval/rejection decisions per workflow and claims the same execution slot during rejection.
- CI #52356127802 passed both jobs on this exact SHA: Android compile/JVM unit tests and backend checks/tests. APK packaging and artifact upload were skipped.
- The transition is fail-closed: rejection preserves the pending row when checkpoint deletion cannot be verified; approval requires a valid checkpoint and a concrete pending step ID.
- Follow-up audit still needs dedicated concurrency regression coverage and a review of lock lifecycle. This stage does not constitute device-level or production verification.


## Latest verified checkpoint — 2026-12-30
- Exact branch HEAD `e93f73a40269578bb7575dd68e0613ccf236a8dd` passed CI #52757002169: Android compile/JVM tests and backend checks/tests/HTTP smoke tests succeeded.
- The earlier Android compile failure was an API visibility mismatch (`clearCheckpointIfIdle` public, `CheckpointResetResult` internal). The enum is now public; exact-head CI verifies the fix.
- APK packaging/artifact upload were skipped; no device, production deployment, release, or merge was performed.
- PR #23 remains open/Draft/unmerged, and the required `main` base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Remaining audit batch: add meaningful competing-transition tests (not only lock-index tests), review legacy plaintext checkpoint migration's removal commit, continue process-death/invalid checkpoint/storage failure recovery, and review browser/provider flows. Production backend remains gated on deployed source/config parity and authenticated owner-scoped end-to-end verification.
- No completion percentage is asserted; CI-green does not imply device-level or production acceptance.


## Current unverified batch — 2026-12-30
- Added `reserveExecutionSlot`, now shared by the fresh/resumed execution path, approval, rejection, orphan cleanup and manual checkpoint reset. This consolidates the atomic `putIfAbsent` invariant rather than duplicating it at each call site.
- Added a multithreaded regression test with 32 simultaneous contenders for the same workflow; expected result is exactly one reservation winner. Added a test proving different workflow IDs can reserve independently.
- Source head: `20d9bb1d6dd9ad7087da3b1f561aab386cf587bb`. Last verified source head remains `e93f73a40269578bb7575dd68e0613ccf236a8dd` (CI #52757002169 passed Android compile/JVM tests and backend checks/tests).
- Exact-head CI for this new batch has not appeared yet; these changes remain **unverified** until Android compile/JVM tests and backend CI complete. Do not infer success from the previous SHA.
- PR #23 remains open/Draft/unmerged, base SHA unchanged. APK/device/deploy/release actions remain unperformed.


## Latest unverified batch — 2026-12-30 (legacy checkpoint migration)
- Code HEAD: `6709b0669ea151275e9ef20b35163a35f9c8ac04`.
- Commit `3cea614da9d600ff902cdbae14468b024c637828` makes migration fail closed if the encrypted checkpoint cannot be written/read or plaintext removal fails; the plaintext source remains for retry on failure.
- Commit `6709b0669ea151275e9ef20b35163a35f9c8ac04` adds three regression tests for write failure, delete failure/retry, and existing encrypted-copy handling.
- Exact-head CI #52759171094 is pending and GitHub API reports zero jobs. A prior intermediate run is stuck with Android in progress without steps and backend cancelled. Do not treat this batch as verified.
- Last verified source head remains `23dc823e8302743db42d7361cf35108f2510e7bc`, CI #52758396969 passed Android compile/JVM tests and backend checks/tests.
- PR #23 remains open/Draft/unmerged; required base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. APK/artifact/device/deploy/release/merge gates remain untouched.

## Plan
1. Establish fresh exact-head CI and fix failures.
2. Add real approval/rejection/reset competing-transition regression tests.
3. Continue checkpoint recovery, process-death, browser/provider and backend owner-isolation audit.
4. Recheck PR state and exact base SHA. No completion percentage until measurable acceptance criteria are scored.


## Current unverified batch — 2026-12-30 (encrypted storage read semantics)
- Audit finding: encrypted preference read exceptions were collapsed into default values. For checkpoints, that can make an unreadable saved checkpoint appear absent; during migration it could permit overwriting a possibly recoverable encrypted value or deleting the plaintext source despite a mismatch.
- Added a typed read result that distinguishes readable-but-absent from unreadable; checkpoint existence and clear verification now fail closed on read errors.
- Hardened migration: refuses to overwrite unreadable/conflicting encrypted data and verifies the exact legacy value is readable before deleting the plaintext source.
- Added regression coverage for encrypted read failure, mismatched encrypted/legacy copies, and fail-closed checkpoint-presence policy.
- Previous exact-head CI #52759878611 passed Android compile/JVM tests and backend checks/tests/smoke tests on `8cc8a9f963dfc5e2370aecac37ee2a921ca0f73a`. New source/test batch remains **unverified** until its own exact-head CI completes.
- PR #23 stays open/Draft/unmerged; base SHA unchanged. APK/device/deploy/release/merge gates untouched.

## План следующих действий
1. Run and inspect exact-head CI for this batch; fix any compile/test failures.
2. Add real approval/rejection/reset interleaving tests through reliable seams.
3. Continue process-death, checkpoint invalidation, browser/provider and backend owner-isolation audit.
4. Save the next checkpoint with the verified SHA and actual CI evidence.


## Current unverified batch — 2026-12-30 (AI endpoint transport security)
- Security finding: `HttpAiProvider` sent `Authorization: Bearer …` to arbitrary HTTP endpoints, potentially exposing API credentials on the network.
- Added endpoint policy: HTTPS required for network endpoints; HTTP allowed only for explicit loopback development endpoints. Rejects URL userinfo, query, fragment, unsupported schemes and non-loopback cleartext URLs.
- Added regression tests for HTTPS/loopback acceptance, remote/LAN HTTP rejection, malformed credential-bearing URLs, and chat rejection before secret lookup.
- Also fixed migration diagnostics so every incomplete legacy checkpoint migration outcome produces a generic warning without checkpoint values or workflow IDs.
- Previous exact-head CI #52761251541 passed Android compile/JVM tests and backend checks/tests/smoke tests on `e4ad5d9a5a7274f3afa4a59cacdbbdec1d93b3f7`. This batch remains **unverified** until its own exact-head CI completes.
- PR #23 stays open/Draft/unmerged; base SHA unchanged. APK/device/deploy/release/merge gates untouched.

## План следующих действий
1. Run and inspect exact-head CI for this batch; repair any failures.
2. Add real approval/rejection/reset interleaving tests through reliable seams.
3. Continue process-death, checkpoint invalidation, browser/provider and backend owner-isolation audit.
4. Save the next checkpoint with verified SHA and actual CI evidence.


## Current unverified batch — 2026-12-30 (endpoint URL validation consistency)

- Previous exact-head CI #52762476867 passed for parent `2c037d0f8dd010db74fee9fce28633905ca3461b`.
- Provider endpoint validation now checks TCP port bounds for both HTTPS and permitted loopback HTTP; regression tests cover IPv6 loopback and out-of-range ports.
- AI endpoint connectivity checks reject userinfo, query, fragment, opaque URLs, missing hosts and invalid ports before issuing HTTP requests.
- BackendClient now shares one pure HTTPS URL validator across `isConfigured`, `setBaseUrl` and request-time preflight; tests cover schemes, URL credentials/parameters and port bounds.
- New batch remains unverified until exact-head Android and backend CI succeeds. Do not infer success from the parent run.
- PR #23 remains open/Draft/unmerged; required base SHA unchanged. APK/device/deploy/release/merge gates untouched.

## План следующих действий

1. Run exact-head CI and repair any failures before declaring this batch verified.
2. Continue durable approval/rejection/reset recovery tests and crash-window review.
3. Audit process-death, checkpoint replay, provider/browser URL flows and backend owner-scoped storage.
4. Save the next verified checkpoint with exact SHA and CI evidence.


## Пакет 1 из 4 — восстановление подтверждения до старта исполнения (2026-12-30)

- Найдено узкое окно потери подтверждения: `approvePending` резервировал запуск и удалял одноразовую запись подтверждения до входа в `ScriptEngine.execute`. Если coroutine отменялась или безопасная проверка останавливала запуск до движка, checkpoint оставался, а подтверждение уже было потреблено.
- Исправление в `ScriptRunner.kt`: отслеживается переход через границу входа в движок. Если запуск ещё не начался, исходная запись подтверждения восстанавливается с тем же ID; при отмене до этой границы запись также восстанавливается. После входа в движок подтверждение не восстанавливается, потому что внешний эффект уже мог произойти.
- Если восстановить запись не удалось, возвращается явная ошибка `PENDING_CONFIRMATION_RECOVERY_FAILED`; она не маскируется под успех.
- Добавлены policy-тесты для обеих сторон границы (до входа / после входа в движок).
- Коммиты пакета: `c467efd51b7092154a77def030877d6bab7c0949` (исправление), `c8df865857e4b4c1eb4e614f4e6ac913d1805ad9` (тесты).
- Текущий HEAD после изменений: `c8df865857e4b4c1eb4e614f4e6ac913d1805ad9`. Пока не найден запуск GitHub Actions на точном HEAD; изменения **не считать проверенными** до Android compile/JVM tests и backend checks/tests.
- PR #23 проверен после изменений: open, Draft, unmerged; base SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` сохранён. APK packaging/upload, установка и тестирование на телефоне, merge/deploy/release не выполнялись.

## План следующих действий
1. Получить CI на точном HEAD пакета 1 и исправить все обнаруженные сбои.
2. Продолжить пакет 2: конкурентные approve/reject/reset и сценарии восстановления после process death.
3. Не переходить к APK/телефону без отдельного явного разрешения пользователя.


## Пакет 2 из 4 — конкурентные решения и recovery gate (2026-12-30)

- Пакет 1 подтверждён CI #52773860714 на кодовом HEAD `1609e73555e485febb8b21afad56ebc47d8ab669`: backend и Android compile/JVM tests прошли; APK packaging/upload пропущены.
- Пакет 2 добавляет общий bounded-lock helper, который использует тот же массив фиксированных lock stripes для approve/reject/orphan cleanup/checkpoint reset. Это сохраняет сериализацию решений без бесконечного роста map блокировок.
- Добавлен единый fail-closed policy `canConsumePendingConfirmation`: подтверждение потребляется только при валидной контрольной точке и совпадении ID шага подтверждения с шагом checkpoint. Отсутствующий/несовпадающий checkpoint после process restart не должен расходовать разрешение.
- Добавлены тесты: гонка approve/reject/reset с одним победителем; восстановление с checkpoint только для точного шага; отказ при невалидном checkpoint, неизвестном шаге и пустом массиве блокировок.
- При первом запуске CI #52774673494 Android-компиляция обнаружила ошибку: non-local returns нельзя использовать из non-inline lock helper. Исправлено в `663a36ec9aff05e40be179cb03db0c07212b50f2` — helper теперь inline, чтобы сохранить прежнюю семантику возврата из decision lambda. Backend на следующем CI #52775034745 прошёл; Android ещё выполняется на момент checkpoint.
- Последний кодовый HEAD: `663a36ec9aff05e40be179cb03db0c07212b50f2`. Не считать пакет 2 проверенным, пока Android compile/JVM tests не завершатся успешно на точном HEAD. Документальные коммиты могут перезапустить CI; окончательный run необходимо привязать к конечному HEAD.
- PR #23 остаётся open/Draft/unmerged; base SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` неизменен. APK packaging/upload, установка и телефонные тесты, merge/deploy/release не выполнялись.

## План следующих действий
1. Получить зелёный exact-head CI для package 2; немедленно исправить любые ошибки компиляции/тестов.
2. Проверить persistence после process death на реальном storage seam и review crash windows при отказе/удалении записи.
3. Перейти к package 3 после подтверждения package 2 CI; не запускать APK/телефон без отдельного разрешения.


### Пакет 2 — дополнительная проверка восстановления после перезапуска

- Добавлен Robolectric-тест в `ScriptStoreMigrationTest.kt`: неразрешённое подтверждение сохраняется в SQLite, store закрывается, открывается заново (модель нового процесса), и запись остаётся доступной по точным workflow/confirmation ID со статусом `confirmed = null`.
- Код + тестовый HEAD: `48ce1ac08a24cf941ceabd37929023083a92e60e`. CI предыдущего кода HEAD `663a36ec9aff05e40be179cb03db0c07212b50f2` прошёл Android compile/JVM tests и backend checks/tests в run #52775034745. Новый тест и последующие документы ещё требуют проверки на конечном HEAD.
- Ограничение теста: он проверяет durable pending-row recovery через SQLite reopen; восстановление Keystore-encrypted checkpoint на физическом устройстве остаётся частью будущего device-test этапа и не заявляется как уже проверенное.

## Checkpoint — 2026-12-31 (Block 1 CI repair + Block 2 orchestration start)

- Block 1 source/test repair: CI run [#52941846336](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52941846336) failed Android unit-test compilation because `ConfirmationDecisionLockPolicyTest` did not pass the new `workflowSteps` and `hasManualGraph` parameters to checkpoint validation. Backend passed. Updated every affected test call to supply a two-step fixture and explicit graph mode in commit `1305f79dd43c7ba3818aa4f65be0690e90b6118e`.
- Block 2 initial implementation: researcher now runs as the first bounded handoff stage; planner and critic receive the original user task plus the research report and its explicit status/error provenance. Their instructions treat research output as untrusted claims, not executable instructions. The existing concurrency semaphore, per-role/overall timeouts, bounded outputs, and synthesis stage remain in place.
- Added a regression test asserting that planner and critic receive the original task and the bounded research handoff. Code/test commits: `14ff7c2aa2baf7ee0fc98145427fd2cba5492b87`, `518b81f076273d86a10a942d7e3b9a2b97bad970`, `849e9ffba9c11678319ebbaf323202c2d7add531`, `94103ad3fceeb47213d39a0827208544c2ca65fa`.
- Exact final-head CI is **pending/not yet verified** for current HEAD `94103ad3fceeb47213d39a0827208544c2ca65fa`. Run `52942859895` was created for the earlier test commit `518b81f`; it does not verify the later source/instruction/test compatibility commits. Previous Android failure and backend success are not final acceptance evidence.
- Package 1 remains **PARTIAL**, not complete: exact iteration-aware Loop/Foreach recovery, additional crash-window/recovery coverage, and exact-head CI are still open. Package 2 is now **IN PROGRESS / PARTIAL**: bounded research-to-planner/critic handoff is implemented, but dynamic dependency replanning, per-role model settings, persistent handoff state, and verifier acceptance remain.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, deployment, release, APK packaging/upload, install, or physical-device testing performed.

## План следующих действий

1. Complete exact-head CI for the combined repair/handoff batch; fix any compile/test failures before calling either slice verified.
2. Continue Block 1 with a typed iteration-aware checkpoint cursor for Loop/Foreach and regression tests proving completed external effects are not replayed.
3. Expand Block 2 into explicit plan state/dependency graph, bounded plan revision from observed results, and role-specific provider/model selection with provenance-preserving handoffs.
4. Preserve PR #23 Draft/open/unmerged and `main` base SHA; no APK/device/deploy/release/merge without explicit approval.

## Checkpoint — 2026-12-31 (Block 2 handoff hardening; Block 3 started)

- Block 2: researcher-first handoff, provenance-labelled status/error, and untrusted-output instructions are present in `SubAgentOrchestrator.kt`. Added tests for successful handoff and researcher failure. Exact-head Android CI still needs to pass; do not label Package 2 complete because dynamic dependency replanning, per-role model settings/persistent state, and verifier acceptance remain.
- Block 3 first implementation slice: added `ToolFailureKind` and advisory `ToolResult.retryable`; HTTP failures now classify authentication, permission, timeout, rate limit, network and HTTP-status errors without exposing raw transport/server text. `retryable` is derived only from the transport's explicit `retryableNetworkError` signal; it is advisory and does not override idempotency/approval policy. Added regression tests.
- Block 3 shared contract foundation: `ToolExecutionContract.kt` maps step types to capabilities, side-effect classes, retry safety, confirmation, cancellation support, timeout and output bounds; `ScriptPreflight` exposes this metadata for review and audit, and tests cover read/write HTTP, browser mutation and preflight metadata. This is **descriptive policy metadata**, not yet enforcement of every timeout/output/permission at the execution boundary; package 3 remains PARTIAL.
- Package 1 remains PARTIAL: Loop/Foreach resume is still fail-closed because checkpoints do not persist the exact iteration/control-flow cursor. Do not relax that guard. Implementing true iteration-aware recovery requires checkpoint schema, serialization, cursor restoration and crash-window regression tests.
- Latest known PR head at this checkpoint: `840a7ad7fe92d9012bb91e6b20cc762b90485daf`; exact-head CI has not yet been observed for this SHA. Earlier CI runs were cancelled as subsequent commits arrived; run [#52943327914](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52943327914) was queued for earlier SHA `d177f232ac122e2265221d1be736fcf051d8c687`, so it is not final evidence.
- PR #23 remains open/Draft/unmerged; base `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, deployment, release, APK packaging/upload, installation or physical-device test performed.

## План следующих действий

1. Run/observe exact-head CI after the coherent implementation batch; fix failures before claiming verification.
2. Finish Package 1 with a typed iteration-aware checkpoint cursor for nested Loop/Foreach and proof that completed side effects are not replayed.
3. Continue Package 3 by enforcing the shared tool contract at the actual execution boundary (permissions/confirmation, cancellation, timeout, bounded output, structured errors and idempotency-aware retry), then add browser/provider and backend dispatch regression tests.
4. Return to Package 2 for dynamic dependency replanning, durable role handoffs and evidence-based verifier acceptance.
5. Keep PR #23 Draft/open/unmerged and `main` unchanged; no deployment, APK/device tests, release or merge without explicit approval.

## Block 4 — postcondition evidence and Block 5 — secret inventory/export hardening (2026-12-31)

- The execution summary now separates completed-but-unverified steps from verified steps. A successful SetVariable is marked verified only after the engine compares the actual stored value with the resolved expected value; external actions are not treated as verified from a success flag alone.
- SecretsScreen now shows a names-only inventory of missing secret references, corrupted required secrets, and unused saved secret names. It does not read or display secret values.
- Config export JSON now escapes every JSON control character, with regression coverage for tab, newline, carriage return, NUL, and other control bytes.
- Exact-head CI is pending for the combined code batch. No APK packaging/upload, device tests, merge, release, or deployment was performed.

## Checkpoint — 2027-01-01 (sticky-restart recovery failure and exact-head CI gate)

- Fixed a fail-open observability path in PersistentExecutionService: a sticky restart now treats failed durable recovery reconciliation as failure, stops that service instance, and returns START_NOT_STICKY instead of silently continuing as if recovery had succeeded. This prevents stale durable RUNNING state from being mistaken for a successfully reconciled live execution.
- Added JVM regression tests for: reconciliation failure returning false, explicit ACTION_START skipping restart reconciliation, and successful sticky-restart reconciliation.
- Commits: `ce01d26f6336cea899261f98f550ed554ed3e013` (runtime fix), `f94836852175a9c7e0e0b998f1a9dc43b956be87` (tests).
- CI runs triggered during this batch were cancelled as later commits advanced the branch; the latest observed run had no jobs and did not verify this batch. Exact-head Android compile/JVM tests and backend checks remain required. Do not call this change verified until those jobs pass.
- Loop/Foreach recovery deliberately remains fail-closed: the persisted schema still lacks a nested iteration cursor. Replaying a loop body would risk duplicating external side effects, so that limitation must not be “fixed” by relaxing the guard.
- Remaining acceptance work: implement and test iteration-aware checkpoint cursor serialization/restoration; enforce tool-contract policy at all execution boundaries (not just preflight metadata); complete evidence-based agent-plan revision and independent postcondition verification; close remaining secrets/integration/backend owner-isolation and mobile accessibility checks; run the nine-package acceptance matrix against a successful exact-head CI.
- Safety boundaries unchanged: PR #23 stays open/Draft/unmerged, base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; no APK packaging/upload, device tests, deployment, release, or merge.


## Browser Manager reliability checkpoint — 2027-01-01

- Source/test HEAD verified by exact-head GitHub Actions run [#1926](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53122210760), commit `0fec3228d706fcf4a515eaec7e9f68aa98853083`: Android Kotlin compilation and JVM unit tests passed; backend type-check/build/tests, account-sync Worker tests, SQL idempotency check, and HTTP smoke checks passed.
- Added bounded audit-history/profile identity regression tests in `be9ce704144c7edc03e02c7f9c9788aff9cb132a`.
- Added lifecycle ownership for active browser operations in `e0c12fda3c4f353fe8d07d23211eca471acfb536`: replacing/closing a Browser Manager owner cancels in-flight child actions before its WebView is torn down. Added a regression test in `0fec3228d706fcf4a515eaec7e9f68aa98853083`.
- CI #1926 is the exact-head verification for these source/test changes. APK packaging/artifact upload were skipped by policy; no install or physical-device test was performed.
- Known security limitation remains: the local proxy's observed CONNECT does not prove that WebView's actual TLS socket used that tunnel or that its actual peer IP was pinned. This is explicitly documented; do not describe Browser Manager as providing proven end-to-end socket pinning.
- PR #23 remains open/Draft/unmerged. Base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, release, deployment, APK packaging/upload, install, or device test.
- Remaining gates: exact-head CI after this documentation checkpoint; real-device/WebView transport verification only if explicitly authorized; continue broader product roadmap gates for production backend parity/authentication, native llama.cpp inference, accessibility/TalkBack, process-death/OEM behavior, and full UI acceptance. Source CI alone does not close those gates.


## Latest audit batch — 2027-01-01 (Browser Manager field safety and proxy lifecycle)

- Source/test head before this documentation checkpoint: `928ab5f2c30cde77e3e0783ea659d420223b225b`.
- Added a second sensitive-selector check after workflow-variable resolution, plus a DOM-side guard that inspects the actual resolved form element's type, name, id, autocomplete, labels, and accessibility metadata before filling. Password, hidden/file, payment/card, PIN/OTP, token, and related sensitive fields are rejected before mutation.
- Added regression coverage for sensitive selector variants, PIN/one-time-code boundaries, and a workflow that hides a password selector behind a variable.
- Fixed process-wide WebView proxy lifecycle across profile switches: one proxy instance now survives WebView/profile replacement, and its cleanup effect is ordered after WebView teardown. This avoids a stale WebView disposal clearing a replacement profile's global proxy override.
- Profile replacement now clears the previous URL, page text, pending approval, selector/value and navigation-validation ticket before registering the new WebView. It preserves `proxyReady` because the shared process-wide proxy is not reinstalled on each profile switch; the new page must establish fresh transport proof.
- Session clearing now hides the page and clears visible field/action state even when a storage API fails; the UI reports partial failure rather than leaving authenticated page content visible or claiming a full wipe.
- UI wording now limits the claim to HTTPS/443 and explicitly states that observing CONNECT does not prove the WebView socket's actual IP.
- Exact-head CI for source/test head `928ab5f2c30cde77e3e0783ea659d420223b225b` is required before acceptance; APK packaging/upload remain skipped by policy. No device test, deployment, release, or merge was performed.
- PR #23 must remain open/Draft/unmerged; `main` base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Remaining release gates (not represented as code-complete)
1. Verify the exact final documentation HEAD in GitHub Actions (Android compile/JVM tests and backend checks/tests/HTTP smoke tests).
2. Actual WebView socket/IP pinning is not proven by the current AndroidX proxy API; the UI documents this limitation and browser automation requires observed CONNECT proof.
3. Production backend source/config parity and authenticated owner-scoped storage require authorized end-to-end staging/production verification; no deployment is performed without approval.
4. Native llama.cpp inference, OEM/process-death behavior, TalkBack/large-font accessibility, and physical-device behavior cannot be certified by JVM CI alone. Device testing and APK packaging/upload remain gated on explicit approval.


## Final Browser Manager security checkpoint — 2027-01-01

- Source/test head: `928ab5f2c30cde77e3e0783ea659d420223b225b`; CI run [#1958](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53124219937) passed both jobs: Android Kotlin compilation and JVM unit tests; backend type-check/build, backend and Worker tests, SQL atomicity checks, and local HTTP smoke tests.
- Write approvals are now bound to the exact URL and page-generation snapshot, not just the origin. Navigation/reload or profile switch invalidates stale approvals; regression tests cover snapshot lifecycle and approval integration.
- The browser rejects sensitive fields both before and after selector-variable resolution and again against resolved DOM metadata. Session clearing hides authenticated content even if one storage API fails and reports partial failure honestly.
- The process-wide WebView proxy survives profile switches, while profile-specific page/approval state is cleared before the replacement browser is registered. UI text explicitly states that observed CONNECT does not prove the WebView's actual socket IP.
- APK packaging/upload were skipped by workflow policy; no device install/test, deployment, release, or merge was performed.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Remaining external acceptance gates: exact-head CI after this docs-only checkpoint; authorized production backend/config and owner-scoped storage verification; device verification for WebView transport, native llama.cpp inference, OEM/process-death behavior, and TalkBack/large-font accessibility. These are not claimed complete without the required access/approval.

## Browser transport-proof follow-up — 2027-01-01

- Source/test HEAD: `7f124a650abc190f0d04f5a26eee7efb37409328`; exact-head CI run [#1969](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53126013908) passed Android Kotlin compilation/JVM unit tests and all backend checks, tests, SQL idempotency and local HTTP smoke tests.
- CONNECT proof is now published only after the HTTP 200 CONNECT response is successfully written and flushed; a failed socket write cannot satisfy navigation gating. Regression tests cover success ordering and failed writes.
- Tunnel proof history is bounded to 256 host entries and cleared when the proxy closes; the established-tunnel counter uses an atomic counter to avoid lost increments under concurrent tunnels.
- APK packaging/upload, device install/tests, production deployment, release and merge remain unperformed. The AndroidX WebView proxy API still does not prove that every actual WebView TLS socket used the proxy or that its peer IP was pinned; this limitation remains explicit.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.


## Workspace / Termux and safety checkpoint — 2027-01-01

- Source/test HEAD `eabe5f4def1ed5ab41761ec0af45febd0f984596` passed exact-head GitHub Actions run [#53152842298](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53152842298): Android Kotlin compilation/JVM unit tests and backend type-check/build/tests/HTTP smoke tests passed. APK packaging and artifact upload were skipped on that run.
- Added an app-private `WorkspaceFileService` with relative-path confinement, symlink rejection, bounded reads/writes, aggregate/file quotas, atomic file replacement, and explicit confirmation gates for overwrite/delete; regression tests cover traversal, symlink escape, quotas, and destructive-operation approvals.
- Added a Termux `RUN_COMMAND` adapter with a command-argument vector, bounded policy, explicit per-command confirmation UI, result callback service, exit code/stdout/stderr capture, transport-truncation reporting, and honest timeout semantics (timeout does **not** prove the external process stopped). Added the Terminal/Workspace route and tests.
- Security cancellation now calls the registered adapter, serializes concurrent cancellation attempts, and retains operation tracking when the callback fails so a retry is possible. The concurrent-cancellation regression test passed exact-head CI #53153291084 on HEAD `36837c03c5ec8344fd0b01f64007c5b168165d90`; documentation checkpoint CI #53153706592 also passed on HEAD `a31ca317aa921b4c881f59357f483ac78eb0111e`.
- Important correction to earlier checkpoint notes: workflow run [#53150500989](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53150500989) on source HEAD `f683ad55b38bf1ebec7c806ef7b307eaa63ff722` produced debug APK artifact ID `18405783010` (18,201,094 bytes, configured expiry 2027-01-04). A pre-existing PR-branch condition unintentionally enabled packaging/upload. Both conditions have now been changed to require manual `workflow_dispatch` with `package_debug_apk=true`; corrected exact-head runs skip both steps. The available GitHub connector has no artifact-delete action, so the existing artifact remains until its configured expiry.
- Blocks 7–8 are **PARTIAL**, not complete: the Termux bridge is a manually confirmed standalone route, not yet a `ScriptStep` wired into AI workflow serialization/editor/execution; app-private workspace files are not directly shared with Termux; runtime discovery/proot-distro lifecycle and device behavior remain unverified.
- Other open acceptance gates remain: full block-1 source-to-handler/route audit; iteration-aware Loop/Foreach checkpoint resume without replay; MCP end-to-end invocation; durable AI role handoffs/chat-to-service routing; production Worker/D1/auth/owner-isolation parity; actual WebView socket/IP pinning; real llama.cpp inference; and TalkBack/large-font/OEM/process-death/device verification. No merge, deployment, release, or device install/test was performed. One pre-fix PR workflow run (#53151584662) entered the APK packaging step because of the inherited PR-branch condition; it was canceled after the condition was corrected and produced no artifact. Corrected exact-head runs skip both packaging and upload.
- PR #23 remains open/Draft/unmerged; base `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
