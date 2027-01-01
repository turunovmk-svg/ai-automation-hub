# AI Automation Hub — continuity checkpoint

Last updated: 2026-12-30 (UTC)
Repository: https://github.com/turunovmk-svg/ai-automation-hub
Working branch: `fix/p0-main-kotlin-compile-2026-12-22`
PR: https://github.com/turunovmk-svg/ai-automation-hub/pull/23

## Non-negotiable boundaries
- PR #23 must remain open, Draft, and unmerged.
- Do not change `main`; required base SHA is `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Do not package/upload an APK, install on a device, run device tests, merge, release, or deploy without explicit user approval.
- Keep the app as a single Android `:app` module. Do not add a separate diagnostic app/module.
- Preserve repository history, branches, stashes, worktrees, backups, and unknown files. Never delete local originals.
- GitHub is the source of truth for remote code and CI. Do not claim access to MiniS local filesystem.

## Current verified state

- Current branch HEAD at this checkpoint: `c8b61008e5bb70e8211563c79a1180f0ecf8cd31`.
- PR #23: open, Draft, unmerged; required base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- CI run [#52748390792](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52748390792) failed Android compilation on the preceding code head because public `ScriptRunner.clearCheckpointIfIdle` exposed internal return type `CheckpointResetResult`. Backend job passed.
- Fixed in `c8b61008e5bb70e8211563c79a1180f0ecf8cd31`: made `CheckpointResetResult` public to match the public runner API. This is an API visibility correction; reset behavior and typed UI outcomes are unchanged.
- Exact-head CI [#52756667237](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52756667237) was queued and started for `c8b61008e5bb70e8211563c79a1180f0ecf8cd31`; at checkpoint update, backend passed and Android compile/JVM tests were still in progress. Do not mark the code verified until Android concludes successfully.
- APK packaging/artifact upload are not requested and must remain skipped; no device test.
- Recent reset/confirmation race guard and typed UI outcomes remain in the code: reset shares the per-workflow decision lock, reserves the execution slot, and refuses to clear checkpoints while unresolved confirmations exist.
- Browser warning still explicitly documents that proxy socket pinning does not prove WebView used the tunnel or pin the WebView socket IP.

## Latest audit batch — 2026-12-30

- Code changes: `e0e7a07c3676967bfdfbbb2a69fa8e09ed9cc3a0` (checkpoint reset guard), `07acd4cd0e9770110138bb5dac97b06583ba2a5f` (policy regression tests), `9394451aceddafa1f47621b20ec5eb644dcafc45` (typed reset outcomes), and `fb0c36cdca5e7b3b9403be973f926d3fae1b9eaa` (reset UX feedback).
- Confirmed race: checkpoint reset could interleave with approval/rejection and invalidate a checkpoint while leaving an unresolved pending-confirmation row.
- Fix: `clearCheckpointIfIdle` shares the per-workflow decision lock as approve/reject/orphan cleanup, reserves the execution slot, and refuses reset if an unresolved confirmation exists. It now returns a typed outcome so the UI distinguishes an active run, pending confirmation, and unavailable/failed secure storage.
- Added policy tests for reset denied with a pending approval and allowed without one. The UI now directs users to resolve/reject the pending confirmation before resetting.
- CI run [#52747792602](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52747792602) passed backend and Android compile/JVM unit tests on code HEAD `07acd4cd0e9770110138bb5dac97b06583ba2a5f`. The two follow-up commits `9394451` and `fb0c36c` were made after that run and do not yet have exact-head CI evidence.
- APK packaging and artifact upload were skipped; no device test. PR #23 remains open/Draft/unmerged; base SHA unchanged.
- Next: establish exact-head CI for `fb0c36c` before treating the reset UX changes as verified.

## Product and design
- Android package: `com.minis.aiautomationhub`; minSdk 26, target/compileSdk 34.
- Single free AI automation hub; user describes a task and app builds/runs a workflow.
- Design direction: dark graphite `#0A0B0C`, lime `#C6F24E`, light `#F3F0E8`; Archivo + IBM Plex Mono; no gradients or generic rounded-card-heavy UI.
- Preserve planned Persistent Mode (long-running multi-step agent with checkpoints, limits, approvals, pause/stop/resume) and Persistent Context Engine (layered, evidence-backed memory and task-state/context compilation).

## Recent safety changes already in HEAD
- Both WorkManager and the shared `ScriptRunner.run` execution boundary refuse implicit fresh replay when a checkpoint exists; explicit resume is required.
- If encrypted checkpoint storage is unavailable, the runner treats checkpoint state as unknown/present and blocks fresh execution rather than interpreting the failed read as an empty checkpoint store.
- Checkpoint resume fails closed for malformed, invalidated, in-flight, fingerprint-mismatched, or structurally invalid checkpoints.
- Nested foreground browser actions are rejected for background scheduling.
- SchedulerService reports `FOREGROUND_REQUIRED` instead of false success for unsupported background browser workflows.
- Nested confirmation error handling preserves parent in-flight markers so ambiguous nested execution fails closed.
- HTTP retries are bounded and status-zero retries require explicit transient transport classification; POST/PATCH require an idempotency key.

## Open audit work
1. Add focused regression coverage for concurrent approval/rejection and active-run races where a reliable test seam can be introduced without weakening the execution boundary.
2. Continue review of process-death, confirmation, scheduling, and background execution invariants.
3. Review provider/browser flows and remaining P1/P2 security/UX issues, including the known WebView actual-socket IP pinning limitation.
4. After every change, run CI on the exact HEAD and fix failures before calling the stage verified.
5. Update PR description with current SHA and latest evidence; re-verify PR is open/Draft/unmerged and base SHA is unchanged.

## Reporting rules
- Respond in Russian.
- Include heading **План следующих действий** in progress reports.
- Report exact SHA and links to CI; distinguish passed, failed, queued, and skipped checks.
- Do not invent completion percentages. If percentage is used, define measurable acceptance criteria first.
- Do not ask user or MiniS to act unless a concrete dependency makes it necessary.
- No merge/release/deploy/APK/device activity without explicit approval.


## Current checkpoint — 2026-12-30
- Current branch HEAD at checkpoint: `a5ec17cf21ce7ec021ad5f8562d646cdc7db6902`.
- Exact-head CI #52732733030 passed both backend and Android compile/JVM tests. APK/artifact/device gates remain unperformed.
- Next coherent audit batch: confirmation approval/rejection/active-run races; process-death and invalid-checkpoint recovery; browser/provider workflows; production backend owner isolation.
- Update this file, `docs/STATE.json`, and `docs/PROGRESS.md` whenever verified evidence changes. Preserve open/Draft/unmerged PR and unchanged main base SHA.

## Current checkpoint — 2026-12-30 (supersedes stale CI entries above)
- Current branch HEAD at checkpoint: `e93f73a40269578bb7575dd68e0613ccf236a8dd`.
- Exact-head CI [#52757002169](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52757002169) passed both jobs: Android compile/JVM unit tests and backend type-check/build/tests/Worker tests/SQL idempotency check/HTTP smoke tests.
- APK packaging and artifact upload were skipped; no device test, deploy, release, or merge was performed.
- The compile failure caused by public `clearCheckpointIfIdle` exposing internal `CheckpointResetResult` was fixed by making the enum public in `c8b61008e5bb70e8211563c79a1180f0ecf8cd31`.
- PR #23 remains open/Draft/unmerged; base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Next batch: real transition concurrency tests; verify plaintext legacy checkpoint deletion semantics; continue checkpoint recovery, scheduling and browser/provider audit. No completion percentage until acceptance criteria are scored with evidence.


## Current checkpoint — 2026-12-30 (reservation concurrency test batch)
- Source head under verification: `20d9bb1d6dd9ad7087da3b1f561aab386cf587bb`.
- `5bcf85ae2426981409a5e2bca73b28a411ee7d45` extracts `reserveExecutionSlot`, the single atomic reservation primitive used by fresh/resumed run, approval, rejection, orphan cleanup and checkpoint reset.
- `20d9bb1d6dd9ad7087da3b1f561aab386cf587bb` adds a 32-contender regression test asserting exactly one winner for one workflow ID, plus independent-ID reservations.
- Last verified source head is `e93f73a40269578bb7575dd68e0613ccf236a8dd`, CI #52757002169 passed Android compile/JVM tests and backend checks. No CI run has appeared yet for the new source/test head; treat the latest changes as **unverified**.
- APK packaging/artifact upload remain skipped; no device test, deploy, release, or merge. PR #23 remains open/Draft/unmerged and `main` base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Next: obtain exact-head CI; extend tests to competing transitions when a reliable seam exists; audit legacy plaintext checkpoint deletion and continue process-death/browser/provider/backend deployment gates.


## Current checkpoint — 2026-12-30 (legacy checkpoint migration, exact-head CI pending)
- Source/test HEAD: `6709b0669ea151275e9ef20b35163a35f9c8ac04`.
- `3cea614da9d600ff902cdbae14468b024c637828` extracts a fail-closed legacy checkpoint migration helper. It verifies an encrypted copy is readable before attempting plaintext removal and reports failed removal; migration failures log only a generic result, not checkpoint contents or workflow IDs.
- `6709b0669ea151275e9ef20b35163a35f9c8ac04` adds tests for encrypted-write failure, plaintext-delete failure/retry, and removal only after an encrypted copy is readable.
- Exact-head CI #52759171094 is pending with zero jobs returned by GitHub API; the preceding run for `3cea614da9d600ff902cdbae14468b024c637828` has an Android job reported in progress without steps and a cancelled backend job. The migration change is UNVERIFIED until a fresh exact-head CI completes.
- The immediately preceding verified code head is `23dc823e8302743db42d7361cf35108f2510e7bc`, CI #52758396969 passed Android compile/JVM tests and backend checks/tests.
- PR #23 must remain open/Draft/unmerged. Base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, device test, deploy, release, or merge.
- Next: establish fresh exact-head CI, fix any failures; then add meaningful competing-transition tests and continue checkpoint/process-death/provider/backend-isolation audits.


## Current checkpoint — 2026-12-30 (encrypted-read failure and migration conflict hardening)
- Confirmed fresh exact-head CI [#52759878611](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52759878611) succeeded for documentation HEAD `8cc8a9f963dfc5e2370aecac37ee2a921ca0f73a`: Android compile/JVM tests and backend checks/tests/smoke tests passed. APK packaging/upload were skipped.
- Follow-up source audit found that `SecurePreferences.getString` collapses encrypted-read exceptions into the caller's default, so a failed checkpoint read could be mistaken for an absent checkpoint; migration could overwrite an unreadable or conflicting encrypted copy and delete the legacy source.
- New unverified batch adds a tri-state encrypted read result, fail-closed checkpoint existence/clear verification, and migration behavior that refuses to overwrite unreadable/conflicting encrypted data. Regression tests cover read failure, mismatched copies, and recovery-source preservation.
- This batch is NOT verified until exact-head Android and backend CI pass. Latest verified HEAD before this batch is `8cc8a9f963dfc5e2370aecac37ee2a921ca0f73a`, CI #52759878611.
- PR #23 must remain open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, device test, deploy, release, or merge.
- Next: run exact-head CI, fix failures; then add competing approval/rejection/reset tests and continue process-death, provider/browser and owner-scoped backend audits.


## Current checkpoint — 2026-12-30 (AI endpoint transport security)
- Exact-head CI #52761251541 passed on `e4ad5d9a5a7274f3afa4a59cacdbbdec1d93b3f7`: Android compile/JVM tests and backend checks/tests/smoke tests succeeded; APK packaging/upload skipped. PR #23 remains open/Draft/unmerged and base `main` is unchanged.
- Audit identified that `HttpAiProvider` sent a Bearer API key to any `http://` endpoint. Cleartext network endpoints can expose credentials.
- New unverified batch restricts AI endpoints to HTTPS, with HTTP permitted only for explicit loopback development endpoints; rejects URL userinfo/query/fragment and unsupported schemes. Adds tests for HTTPS, localhost, loopback IPs, cleartext LAN/remote endpoints, and malformed/credential-bearing URLs.
- Migration now emits a generic warning for every incomplete plaintext-to-encrypted checkpoint migration outcome, including unreadable/conflicting encrypted copies, without logging values or workflow IDs.
- The batch and docs are committed together to avoid CI cancel-in-progress invalidating the verification run. Do not treat it as verified until exact-head Android and backend CI pass.
- Restrictions unchanged: no merge, release, deploy, APK packaging/upload, install, or device testing.


## Current checkpoint — 2026-12-30 (URL validation across provider, connector and backend)

- Verified previous exact-head CI #52762476867 passed Android compile/JVM tests and backend checks/tests on parent HEAD `2c037d0f8dd010db74fee9fce28633905ca3461b`.
- Next batch tightens endpoint validation at three boundaries: AI-provider URLs reject invalid TCP ports (including HTTPS), the AI health connector rejects URL userinfo/query/fragment/opaque URLs and invalid ports before making a request, and BackendClient uses one strict HTTPS URL predicate for configuration and request-time checks.
- Added regression coverage for IPv6 loopback AI endpoints, invalid AI endpoint ports, unsafe connector URLs reaching zero HTTP requests, and backend URL scheme/credential/query/fragment/port validation.
- These source/test changes are unverified until exact-head Android compile/JVM tests and backend checks/tests pass.
- PR #23 must remain open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, device testing, deploy, release, or merge.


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


## Browser Manager reliability checkpoint — 2027-01-01

- Source/test HEAD verified by exact-head GitHub Actions run [#1926](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53122210760), commit `0fec3228d706fcf4a515eaec7e9f68aa98853083`: Android Kotlin compilation and JVM unit tests passed; backend type-check/build/tests, account-sync Worker tests, SQL idempotency check, and HTTP smoke checks passed.
- Added bounded audit-history/profile identity regression tests in `be9ce704144c7edc03e02c7f9c9788aff9cb132a`.
- Added lifecycle ownership for active browser operations in `e0c12fda3c4f353fe8d07d23211eca471acfb536`: replacing/closing a Browser Manager owner cancels in-flight child actions before its WebView is torn down. Added a regression test in `0fec3228d706fcf4a515eaec7e9f68aa98853083`.
- CI #1926 is the exact-head verification for these source/test changes. APK packaging/artifact upload were skipped by policy; no install or physical-device test was performed.
- Known security limitation remains: the local proxy's observed CONNECT does not prove that WebView's actual TLS socket used that tunnel or that its actual peer IP was pinned. This is explicitly documented; do not describe Browser Manager as providing proven end-to-end socket pinning.
- PR #23 remains open/Draft/unmerged. Base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, release, deployment, APK packaging/upload, install, or device test.
- Remaining gates: exact-head CI after this documentation checkpoint; real-device/WebView transport verification only if explicitly authorized; continue broader product roadmap gates for production backend parity/authentication, native llama.cpp inference, accessibility/TalkBack, process-death/OEM behavior, and full UI acceptance. Source CI alone does not close those gates.


## Latest audit batch — 2027-01-01 (Browser Manager field safety and proxy lifecycle)

- Source/test head before this documentation checkpoint: `65e34b7d73ca549366005d760cda1b51a8a192f8`.
- Added a second sensitive-selector check after workflow-variable resolution, plus a DOM-side guard that inspects the actual resolved form element's type, name, id, autocomplete, labels, and accessibility metadata before filling. Password, hidden/file, payment/card, PIN/OTP, token, and related sensitive fields are rejected before mutation.
- Added regression coverage for sensitive selector variants, PIN/one-time-code boundaries, and a workflow that hides a password selector behind a variable.
- Fixed process-wide WebView proxy lifecycle across profile switches: one proxy instance now survives WebView/profile replacement, and its cleanup effect is ordered after WebView teardown. This avoids a stale WebView disposal clearing a replacement profile's global proxy override.
- Profile replacement now clears the previous URL, page text, pending approval, selector/value and navigation-validation ticket before registering the new WebView. It preserves `proxyReady` because the shared process-wide proxy is not reinstalled on each profile switch; the new page must establish fresh transport proof.
- Session clearing now hides the page and clears visible field/action state even when a storage API fails; the UI reports partial failure rather than leaving authenticated page content visible or claiming a full wipe.
- UI wording now limits the claim to HTTPS/443 and explicitly states that observing CONNECT does not prove the WebView socket's actual IP.
- Exact-head CI for source/test head `65e34b7d73ca549366005d760cda1b51a8a192f8` is required before acceptance; APK packaging/upload remain skipped by policy. No device test, deployment, release, or merge was performed.
- PR #23 must remain open/Draft/unmerged; `main` base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Remaining release gates (not represented as code-complete)
1. Verify the exact final documentation HEAD in GitHub Actions (Android compile/JVM tests and backend checks/tests/HTTP smoke tests).
2. Actual WebView socket/IP pinning is not proven by the current AndroidX proxy API; the UI documents this limitation and browser automation requires observed CONNECT proof.
3. Production backend source/config parity and authenticated owner-scoped storage require authorized end-to-end staging/production verification; no deployment is performed without approval.
4. Native llama.cpp inference, OEM/process-death behavior, TalkBack/large-font accessibility, and physical-device behavior cannot be certified by JVM CI alone. Device testing and APK packaging/upload remain gated on explicit approval.

## Browser Manager completion checkpoint — 2027-01-01

- Current source/test/workflow head before this documentation checkpoint: `928ab5f2c30cde77e3e0783ea659d420223b225b`.
- Exact-head GitHub Actions run [#53124219937](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53124219937) passed both jobs: Android Kotlin compilation + JVM/unit tests (without APK packaging) and backend type-check/build/tests, account/sync Worker tests, SQL atomicity check, and local HTTP smoke tests. Do not treat this as physical-device or production-deployment evidence.
- Browser profile/session hardening: independent named WebView profiles remain fail-closed when MULTI_PROFILE is unavailable; switching owners/profiles cancels in-flight browser operations, and proxy lifecycle is ordered so a stale WebView cleanup cannot clear a replacement profile's proxy.
- Browser action safety: credential/payment/hidden/file/PIN/OTP/security-code selectors are blocked at workflow validation and the resolved DOM element is checked again before mutation. Secret placeholders, secret-derived values, and stored-secret values are rejected from automated fill.
- Approval binding: workflow write approval now carries the exact URL and page-generation snapshot, and BrowserScreen rejects the action if URL, generation, or origin changed before dispatch, including same-origin navigation. Internal browser confirmations also remain bound to their page snapshot.
- Audit/cleanup: browser result history is bounded to 100 metadata-only records; cancellation/owner teardown leaves a failure audit record without page output or exception text. Session clearing reports partial failure rather than claiming a complete wipe; it hides the page and clears visible state.
- Known browser transport limitation remains: observing the local proxy's CONNECT does not prove that WebView's actual TLS socket used that tunnel or that its peer IP was pinned. The UI documents this; do not claim proven end-to-end socket pinning.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, install, physical-device test, merge, deployment, or release was performed.
- Remaining non-code/release gates: exact-head CI after this documentation-only commit; authorized WebView/device testing; production backend Worker/D1/auth parity and owner-isolation verification; real llama.cpp inference; TalkBack/large-font/OEM/process-death validation. These are not silently marked complete.


## Continuation checkpoint — 2027-01-01 (Termux/workspace/security)

- Verified source/test HEAD: `eabe5f4def1ed5ab41761ec0af45febd0f984596`; exact-head CI #53152842298 passed Android compilation/JVM tests and backend checks/tests/HTTP smoke tests. APK packaging/upload were skipped.
- New code: `workspace/WorkspaceFileService.kt` and tests; `TermuxCommandPolicy.kt`, `TermuxExternalBackend.kt`, `TermuxCommandResultService.kt`, `TermuxCommandPolicyTest.kt`, `TermuxCommandResultTest.kt`; `ui/TerminalWorkspaceScreen.kt` plus route, manifest permission/package visibility, and strings. Termux requires the user to grant Android's `com.termux.permission.RUN_COMMAND` and enable Termux's `allow-external-apps`; the UI requires explicit confirmation for each command.
- Timeouts and caller cancellation do not stop an external Termux process; timeout status explicitly says the process may continue. App-private workspace files are intentionally not described as shared with Termux.
- SecurityGuard cancellation callback handling is serialized and retryable after callback failure. The concurrent-cancellation regression test passed exact-head CI #53153291084 on HEAD `36837c03c5ec8344fd0b01f64007c5b168165d90`; subsequent exact-head CI #53153706592 passed at `a31ca317aa921b4c881f59357f483ac78eb0111e`.
- Workflow safety correction: old run #53150500989 created APK artifact `18405783010` (18,201,094 bytes; expiry 2027-01-04) because the prior PR condition bypassed manual opt-in. In this continuation, run #53151584662 also entered the package step but was canceled before artifact upload and produced no artifact. Workflow package/upload conditions now require manual `workflow_dispatch` plus `package_debug_apk=true`. The connector has no delete-artifact action; the older artifact remains until expiry. Corrected runs have skipped packaging/upload.
- Remaining: terminal commands are not yet represented as a workflow step or AI tool; the app-private file workspace has no Termux import/export bridge; runtime discovery/Linux userland lifecycle and physical-device tests are missing. Other gates remain iteration-aware loop resume, MCP E2E, chat/agent orchestration parity, production backend parity, WebView socket pinning, llama.cpp, accessibility/OEM/process death.
- PR #23 must stay open/Draft/unmerged; base SHA stays `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. Do not merge/deploy/release/install/test a device or package an APK without explicit approval.
