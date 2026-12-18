# PROJECT_BACKLOG.md — AI Automation Hub

## Current branch checkpoint — 2026-12-18

This checkpoint supersedes older branch/status labels below where they conflict. Active implementation branch: `fix/usability-navigation-2026-12-17`. Do not merge to `main` or release without user approval. Builds, Gradle commands and tests are intentionally not run by user instruction.

- **Notes/reminders:** source added in `app/src/main/java/com/minis/aiautomationhub/ui/NotesScreen.kt` and `app/src/main/java/com/minis/aiautomationhub/script/NoteReminderWorker.kt`. Local create/edit/delete and relative-minute WorkManager reminders are implemented in source; size validation (title ≤120, body ≤12,000) and editor reset after deleting the edited note were added in this pass. Notification route handling is wired through `MainActivity.kt` / `AppNavigator.kt`. Still partial: no absolute due-date/time picker, completion/overdue state, or runtime/reboot delivery verification.
- **Browser URL helper:** `BrowserAutomation.kt` now requires an absolute HTTPS URI with a non-empty host and rejects embedded user-info and invalid/zero ports. `BrowserAutomationTest.kt` now includes malformed/credential-bearing URL cases. Tests were added but deliberately not run.
- **Shift plan audit:** `ShiftPlanRepository.kt` persists audit events for key plan transitions; `ShiftScreen.kt` displays recent events. Runtime persistence and UX remain unverified.
- **Telegram:** not implemented in this branch's tracked source. A real user-session/MTProto approach, secure session handling, channel search, deduplication and Saved Messages flow are still required; do not substitute Bot API claims.
- **Local inference:** not implemented; current AI provider path is remote OpenAI-compatible HTTP. This is not offline/on-device inference.
- **Sync/vault and social integrations:** source exists, but deployment, migrations, provider credentials/scopes, live OAuth/publication and two-device restore/conflict paths remain unverified.
- **Repository hygiene:** removed the automatic push trigger from `.github/workflows/build-apk.yml`; APK builds now require manual dispatch. CI trigger descriptions are synchronized in `README.md` and `PROJECT_DOCS_INDEX.md`. Legacy status/history sections below are explicitly labelled historical rather than current instructions.
- **Verification boundary:** this is source/static verification only. No Android build, Gradle, JVM tests, Worker tests, APK check or device test was run for this checkpoint. Never label the app complete until remaining acceptance criteria and authorized verification are satisfied.


**Дата:** 2026-12-09  
---

## Historical implementation journal (2026-12-09 and earlier)

The entries below are retained as a historical engineering journal. Their branch names, SHAs, CI states, priorities, and statements like “current” describe the historical checkpoint only. They are not the active branch status and must not override the dated checkpoint at the top of this file.

---

**Historical branch at time of journal:** `work/recover-local-progress`

## Current source-of-truth status — 2026-12-09 12:08 UTC
This section supersedes conflicting older status rows below; historical notes are retained for audit trail.

- **Browser Manager:** authenticated WebView and PinnedWebViewProxy are implemented in source. CONNECT resolves once, rejects private/reserved/mixed answers and connects to the validated address. Browser actions are confirmation-gated by origin. Runtime proxy override/socket behavior is **not verified**. Background schedules are refused for browser workflows because the authenticated WebView is screen-bound.
- **Workflow engine/editor:** visual step editing, nested conditions/loops, serialization, run/history and checkpoint flows exist in source. Android Accessibility actions are integrated with installed-app picker, foreground wait, resource-ID reporting, privacy defaults and confirmation. X text publishing is now a deterministic step with mandatory confirmation and secret-taint protection.
- **Social:** X OAuth 2.0 PKCE and text publishing, plus TikTok OAuth/OpenSDK and video publishing, exist in source. Provider registrations, scopes, credentials and live account publication are not verified. TikTok video publication is currently a UI flow, not a workflow step.
- **Sync/vault:** Worker/D1 account APIs and client-encrypted vault exist in source. Client validates full sync responses before mutation and reports persistence failures. Real deployment, migration state, two-device script sync and encrypted vault restore are not verified.
- **Local AI:** a unified Diagnostics screen exists, but native on-device GGUF/llama.cpp/LiteRT-LM inference is **not implemented**. AI workflow generation currently uses a configured OpenAI-compatible HTTP endpoint. Do not describe this as fully local AI.
- **Verification:** source-only changes are committed to this branch with [skip ci]. No build, JVM tests, Worker tests/typecheck, APK artifact verification, phone test, or two-device round trip has been run on current HEAD. No merge/release.
- **External dependencies before release:** actual Cloudflare D1 ID, migrations and secrets; X/TikTok provider app configuration and approval; a chosen/compatible on-device LLM runtime if local inference remains a release requirement; then integrated build/test and authorized runtime verification.

## P0 — критические блокеры

| # | Задача | Статус | Что требуется |
|---|---|---|---|
| P0-1 | **Browser Manager** | PARTIAL / NOT VERIFIED | Реализовать управляемый Android WebView; ручной вход пользователя; работа ИИ в авторизованной сессии; разделение чтения/записи; подтверждение перед изменяющими действиями; изоляция/очистка сессий; защита от prompt injection; URL-ограничения; UI запуска/паузы/отмены/результатов; интеграция с ToolResult, UrlGuard, AppSecrets и подтверждениями; JVM-тесты. |
| P0-2 | **Регрессии движка и тесты** | NEW TESTS ADDED / NOT VERIFIED | Pipeline #360 job `run_unit_tests` passed for SHA `9772cfc3b36780c5211b56e313cdc0638eabee5f`. Add new regression tests alongside subsequent engine/security changes. |
| P0-3 | **Бесплатная удалённая сборка APK** | QUOTA EXHAUSTED / BLOCKED | GitLab CI test task and debug APK build passed on #360; retrieve/verify artifact availability. Release packaging was canceled before completion. Pipelines #362–#364 failed at YAML creation. Pipeline #383 (ID `3173759250`, SHA `9ffa1ef38c1289bf8cd3e834e0e744a40e6904a1`) then failed both jobs before runner start with `ci_quota_exceeded`; no build/test ran. Do not launch more pipelines until quota is available or an alternative free runner is arranged. |

## P1 — стабильность и аудит

| # | Задача | Статус | Что требуется |
|---|---|---|---|
| P1-1 | Аудит второго checkout `/tmp/ai-automation-hub-reconstruction` | UNVERIFIED | Проверить изменения (ранее сообщалось о 35 изменённых и ~20 новых файлах) перед переносом. Не перезаписывать и не копировать вслепую. |
| P1-2 | Очистка диска MiniS | DEFERRED | Не требуется для текущей проверки; перед любым удалением читать `MINIS_STORAGE_AUDIT.md`. |
| P1-3 | Полный набор unit-тестов | VERIFIED PASS on #360 | Задача `testDebugUnitTest` завершилась успешно; точное число тестов не фиксировать без отчёта Gradle. |
| P1-4 | Синхронизация с GitLab | VERIFIED | Рабочая ветка GitLab является текущим источником изменений; перед каждым новым действием сверять HEAD. |

## P2 — безопасность и продуктовые функции

| # | Задача | Статус | Что требуется |
|---|---|---|---|
| P2-1 | Browser Manager → ToolResult | IMPLEMENTED IN SOURCE / TESTS PENDING | BrowserAction возвращает безопасный summary через ToolResult; страница/форма не копируются в логи и metadata. Нужны сборка и runtime-проверка. |
| P2-2 | Browser Manager → UrlGuard | PARTIAL / SECURITY BLOCKER | Проверяются URL верхнего уровня и subresource-запросы; локальные/служебные адреса блокируются. WebView не закрепляет проверенный IP на уровне сокета, поэтому DNS rebinding для браузерного трафика не закрыт. |
| P2-3 | Browser Manager → AppSecrets | PARTIAL / NOT VERIFIED | Секреты могут подставляться в значения браузерного шага, а вывод страницы маркируется как чувствительный; значения не пишутся в логи. Нужны runtime-тесты и проверка всех путей вывода. |
| P2-4 | Browser Manager → подтверждения | IMPLEMENTED IN SOURCE / TESTS PENDING | Browser workflow FILL/CLICK/SUBMIT требует явного подтверждения в Browser Manager; READ_TEXT не требует подтверждения. В сценарном шаге также есть подтверждение — сейчас возможен двойной запрос, UX нужно унифицировать после тестов. |
| P2-5 | MiniCrawl | OPTIONAL | Рассматривать только как дополнение, не замену авторизованному браузеру. |
| P2-6 | HTTP DNS rebinding hardening | IMPLEMENTED IN CODE / TESTS PENDING | HTTP uses OkHttp DNS pinning to the validated address list and manual redirect revalidation. JVM regression tests were added but cannot yet be run because GitLab CI quota is exhausted. |

## P3 — полировка

- Полная локализация — MISSING.
- Проверить полноту светлой/тёмной темы — PARTIAL.
- Проверить экспорт/импорт сценариев и тесты ScriptTransfer — PARTIAL.
- Аналитика/телеметрия — OPTIONAL.

## Definition of Done: Browser Manager
- [ ] Управляемый Android WebView с URL-панелью и состояниями загрузки/ошибки.
- [ ] Пользователь вручную входит на сайты; авторизованная сессия сохраняется безопасно.
- [ ] ИИ может читать текущую страницу и выполнять разрешённые действия.
- [ ] Чтение и запись разделены; запись требует подтверждения.
- [ ] Сессии изолированы по профилям и безопасно очищаются.
- [ ] Защита от prompt injection: содержимое страницы считается недоверенными данными, а не инструкциями системе.
- [ ] URL/редиректы ограничены; SSRF/DNS rebinding риски обработаны.
- [ ] UI запуска, паузы, подтверждения, отмены и просмотра результата.
- [x] Структурированный ToolResult и подтверждения подключены в исходниках; [ ] UrlGuard для WebView требует решения DNS/socket pinning; [ ] AppSecrets-пути и всё поведение нуждаются в тестах.
- [ ] JVM-тесты для правил URL, опасных действий и ключевой логики.

**Не заявлять о готовности продукта только потому, что APK компилируется. Browser Manager обязателен.**


## Update 2026-12-09 — code-first recovery pass
- Current branch `work/recover-local-progress`, latest known HEAD before grouped audit fix `a98f46ee`; subsequent grouped commit will be read from GitLab.
- Added HTTP security hardening/tests, bounded execution retries, BrowserAction workflow step and Browser Manager UI bridge, safer session clearing, destination checks, Telegram/AI probes, and truthful social API status.
- Static audit found a real compile blocker in `IntegrationsScreen.kt` (duplicate local `context` declaration); fixed before final build. Build/test status remains **UNVERIFIED** because pipeline #383 was blocked by `ci_quota_exceeded` before runner start.
- Remaining not-complete items: deployable backend + real cross-device settings/secrets sync; full X/TikTok OAuth; final UI audit; final compile/test/APK verification. Do not claim app ready until these are addressed.


## Current priority update — 2026-12-09
1. Finish static audit of Kotlin, Worker API contracts, secret handling, workflow persistence/execution, and Browser Manager.
2. Add focused regression coverage for concrete defects found during the audit.
3. Make a single final CI attempt only after implementation is complete and a usable runner exists; otherwise report the runner quota block honestly.
4. Do not mark release-ready until Worker is deployed/configured and remaining account sync/social OAuth gaps are resolved or explicitly scoped out.


## Browser SSRF policy audit — 2026-12-09
- Source-only change at HEAD `4761125c5dd67e560c1a42cb0e9313c85be10374`: WebView interception now applies URL/DNS validation to subresource requests too, rather than returning early for non-main-frame requests. This reduces private-network probing through embedded resources/fetches but is not socket-level DNS pinning.
- Status: IMPLEMENTED IN SOURCE / NOT COMPILED OR RUNTIME-VERIFIED. Keep Browser Manager P0 partial until final verification and session/prompt-injection review.


## Browser execution result correctness — 2026-12-09
- Fixed in source: missing/null/unparseable `evaluateJavascript` responses no longer look like successful actions. Invalid selectors/page-side JS errors should fail closed rather than produce a success result.
- Status: SOURCE CHANGE / NOT COMPILED OR RUNTIME-VERIFIED. Keep browser execution partial pending tests.


## Notification privacy — 2026-12-09
- [x] Remove user-controlled workflow name/prompt from background confirmation notification preview; use generic text instead.
- Status: source-only, not compile/runtime verified. CI intentionally skipped because quota remains exhausted.


## Script engine robustness — 2026-12-09
- [x] Convert unexpected exceptions in `ScriptEngine.execute` into a stable failed execution result; avoid logging raw exception messages that could include secrets.
- Status: source-only, not build/runtime verified. CI quota remains exhausted.


## Secret storage audit — 2026-12-09
- [x] Move workflow execution checkpoints from plaintext private SharedPreferences into Keystore-backed encrypted preferences; preserve synchronous checkpoint writes/removal.
- [ ] Decide and implement safe cleanup/migration for legacy plaintext checkpoint entries.
- Status: source-only, not build/runtime verified; CI quota remains exhausted.

- [x] Add safe one-time migration of old plaintext checkpoints to encrypted storage; remove plaintext entries only after encrypted persistence is confirmed.


## Secret masking across resume
- [x] Persist and restore secret-derived variable names with encrypted execution checkpoints so resumed runs retain output masking.
- [ ] Consider conservative taint inference for legacy checkpoints that predate this field.
- Status: source-only, not build/runtime verified.


## URL error confidentiality
- [x] Stop reflecting parser exception details from malformed URL inputs; add a regression test for token-like input.
- Status: source change only; tests not executed.


## HTTP error confidentiality
- [x] Redact arbitrary transport error details from workflow execution logs and error results; add regression test.
- Status: source change only; tests not executed.


## HTTP response confidentiality
- [x] Mark HTTP response bodies and extracted fields as sensitive for subsequent logs; preserve runtime values.
- Status: code and regression test committed; verification pending.


## AI provider error confidentiality
- [x] Avoid surfacing raw AI-provider error bodies and transport/parser exception messages.
- Status: committed as source-only; verification pending.


## Browser data confidentiality
- [x] Mask stored authenticated-page text in subsequent workflow logs and avoid exposing arbitrary host error messages.
- Status: source-only; automated verification pending.


## Error detail redaction
- [x] Prevent backend error bodies and malformed JSON parser messages from echoing potentially sensitive input into UI/errors.
- Status: source-only, automated verification pending.


## HTTP output confidentiality
- [x] Do not duplicate raw HTTP response bodies into ToolResult outputs; keep them in explicit, secret-tainted workflow variables only.
- Status: source-only; test/build verification pending.


## Checkpoint masking regression
- [x] Add automated coverage for secret-derived variable masking after resume/checkpoint round-trip.
- Status: source-only; tests/build not yet run.


## Consolidated code pass — 2026-12-09
- [x] Fix Routes UI run-state lifecycle: collect actual ExecutionResult, display terminal status, clear running state in finally, and keep running state until cancellation completes.
- [x] Redact import parser exception details from user-visible errors.
- [x] Expose the existing authenticated script-sync preference in Settings and persist it before starting sync.
- [x] Display a Browser Manager trust-boundary warning for untrusted page content.
- [ ] Verify all changes with a consolidated build and tests when a usable runner/quota is available.
- [ ] Still incomplete: secure WebView socket-level destination pinning; client-side encrypted cross-device settings/secrets vault; X/TikTok OAuth; deployed Worker/D1 validation; full UI/runtime audit.
- Changes are source-only; no tests/build run. Do not mark release-ready.


## Editor state consistency — 2026-12-09
- [x] Key graph layout state by scenario ID to avoid cross-scenario layout leakage.
- [x] Route explicit Save through versioned persistence and report save failure accurately.
- [x] Refresh imported scenarios and report partial persistence failures.
- Status: source-only, not compiled/tested.


## UI contract correction — 2026-12-09
- [x] Remove obsolete run callback and align sync control wording with its one-shot behavior.
- [ ] Automatic/background sync is not claimed as implemented; verify and design separately if required.
- Source-only; build/test pending.


## Static call-site audit — 2026-12-09
- [x] Remove stale `onRunScript` arguments from RoutesScreen call sites after callback removal.
- [ ] Full compile remains required; source inspection is not a substitute.


## Nested workflow editing — 2026-12-09
- [x] Replace branch/body count-only display with add/edit/delete nested-step editor for Condition, UserConfirmation, Loop and Foreach.
- [ ] Verify recursive Compose dialog behavior and all supported nested types with unit/UI tests and compile.
- Source-only; not yet compiled.


## Step catalog expansion — 2026-12-09
- [x] Expose previously hidden top-level step types via a secondary picker.
- [ ] Compile and test every step type, validation, save/reopen and execution path.
- Source-only; not yet verified.


## Mobile editor layout — 2026-12-09
- [x] Keep the extended step picker out of the crowded quick-add row.
- [ ] Verify layout at 360dp and 393dp widths during the final emulator pass.


## Recursive workflow validation — 2026-12-09
- [x] Recursively validate nested steps and duplicate IDs across all supported nested containers.
- [x] Add regression tests for nested unsafe URL, duplicate ID and invalid variable name.
- [ ] Run JVM tests/compile once a usable runner/quota is available.
- Source-only; unverified.


## HTTP credential-entry hardening — 2026-12-09
- [x] Block obvious literal credentials in HTTP body and separate query fields from the editor; allow exact placeholders.
- [x] Add regression tests for body and query credential detection.
- [ ] Run tests/build; scanner remains heuristic, not a universal secret detector.


## Credential scanner follow-up
- [x] Correct raw-regex escaping in body credential detection.
- [ ] Execute the existing regression tests when CI is available.


## Nested-step persistence — 2026-12-09
- [x] Save nested step edits recursively through all nested container types.
- [x] Add regression tests ensuring sibling branches and unrelated nested steps are preserved.
- [ ] Compile/test after implementation pass; tests remain unexecuted.


## Nested step catalog — 2026-12-09
- [x] Expose all major step families in nested branches/bodies.
- [ ] Verify deeply nested editor interaction, state retention, and phone layout during final test pass.
- Source-only; unverified.


## Import consistency review
- [x] Add BrowserOperation import required by nested step catalog.
- [ ] Final compile/test still required.


## Run-time validation gate
- [x] Prevent starting scenarios with validator errors.
- [x] Keep validator wording compatible with the existing HTTP scheme test.
- [ ] Run full JVM tests and compile.


## Execution-boundary validation
- [x] Validate scripts at ScriptRunner entry so background/scheduled execution cannot bypass UI validation.
- [x] Record a sanitized FAILED result for invalid workflows.
- [ ] Build/test all existing runner scenarios for compatibility.


## Empty workflow sync
- [x] Distinguish a legitimate empty draft from a metadata-only response by checking presence of the full `steps` field.
- [ ] Verify sync behavior with Worker/D1 integration tests.


## Workflow version overflow
- [x] Guard editor version advancement and local conflict resolution at Int.MAX_VALUE.
- [x] Add a pure helper regression test.
- [ ] Run tests/build.


## Imported workflow credential gate
- [x] Apply URL policy and obvious credential checks in recursive validation, not only in the editor.
- [x] Add unsafe-literal vs safe-placeholder regression cases.
- [ ] Run test suite/build; regex and URI behavior remain unverified at runtime.


## Recursive credential regex review
- [x] Correct raw-string escaping for placeholder and sensitive-body regexes.
- [ ] Confirm through JVM tests once CI is available.


## URL credential validation
- [x] Block literal sensitive URL query values at execution validation, including imported workflows.
- [x] Add literal-vs-placeholder regression test.
- [ ] Run tests/build.


## Encrypted vault backend foundation
- [x] Add authenticated ciphertext-only vault API with strict payload bounds and version conflict detection.
- [x] Add D1 schema table and deployment documentation.
- [x] Add Android PBKDF2/AES-GCM codec, passphrase UI, restore validation and JVM regression tests; [ ] final Worker/runtime verification and AAD format-compatibility strategy.


## Vault cryptography
- [x] Add PBKDF2 + AES-256-GCM client-side vault codec.
- [x] Add JVM tests for round-trip, wrong passphrase and validation.
- [x] Add explicit passphrase UI and safe bundle validation/restore; [ ] integration tests and Worker/runtime verification.


## Vault bundle schema
- [x] Define an allowlisted vault bundle schema and reject unsafe/unexpected settings on restore.
- [x] Add codec regression tests.
- [ ] Integrate UI upload/restore and run tests.


## Encrypted vault UI
- [x] Add manual encrypted upload and restore controls with separate passphrase.
- [x] Confirm cloud overwrite and local restore; never persist the passphrase.
- [x] Exclude backend URL/auth token and validate bundle before applying.
- [ ] Compile/test the UI and crypto/API integration; review atomic restore behavior.


## Vault restore integration review
- [x] Apply restored theme immediately through the root navigator.
- [x] Use explicit bundle validation call.
- [ ] Final build/tests and failure-injection review for partial local restore.


## Navigator callback wiring
- [x] Pass restored-settings callback through TabletLayout, PhoneLayout and ScreenContent.
- [ ] Verify all Compose call sites at compile time.


## Vault restore failure handling
- [x] Snapshot readable local state and attempt rollback on storage failure.
- [ ] Add failure-injection tests and confirm the restore flow under device Keystore errors.


## Vault UI cleanup
- [x] Clear passphrase state when overwrite/restore confirmation is cancelled.
- [x] Document the vault migration and safe smoke-test path.
- [ ] Final compile/test and deployed D1 verification.


## Vault codec JVM portability
- [x] Use JDK Base64 for local JVM crypto tests.
- [ ] Run tests when build execution is available.


## Vault source cleanup
- [x] Remove unused state and narrow exception annotation.
- [ ] Compile/test final vault integration.


## Vault AAD binding
- [x] Bind AES-GCM ciphertext to protocol identifier and vault version.
- [x] Retain tampered-version regression test.
- [ ] Before release, version the vault crypto format and define migration if any older encrypted copies exist.


## Vault version sequencing
- [x] Require first vault version 1 and monotonic +1 updates.
- [x] Preserve idempotent exact retries and reject races.
- [ ] Test Worker/D1 behavior.


## Vault version range
- [x] Keep server/client vault version ranges consistent and reject overflow.
- [ ] Test version boundary and concurrent update behavior.


## Validator failure containment
- [x] Fail closed if graph validation throws in editor or runner.
- [ ] Add malformed-import regression and run full suite.


## Credential regex correction
- [x] Fix raw-regex escape count in recursive validator.
- [ ] Confirm with JVM tests.


## Vault passphrase bounds
- [x] Enforce 12–256 character passphrase range in UI and crypto layer.
- [x] Add oversized-passphrase regression test.
- [ ] Run JVM suite/build.


## Vault restore UX clarification
- [x] State the exact settings included in the encrypted snapshot.
- [x] Remove remaining ambiguous delete callable reference.


## Vault failure-state refresh
- [x] Refresh UI state after restore failures/rollback attempts.
- [ ] Verify with failure-injection tests.


## Current readiness gate — 2026-12-09
- [ ] Current source compile + unit tests (all recent changes are source-only; pipelines skipped).
- [ ] Worker typecheck/tests, configure real Cloudflare D1/AUTH_SECRET/HTTPS URL, apply migrations 0001–0003 and verify auth/sync/vault endpoints.
- [ ] Two-device encrypted vault test with disposable account/passphrase; verify wrong passphrase, version conflict, overwrite confirmation and rollback behavior.
- [x] Implemented Browser WebView socket-level DNS protection with PinnedWebViewProxy; [ ] verify WebView proxy override and actual socket behavior in integrated runtime tests before release.
- [ ] Implement full X/TikTok OAuth/publishing if required by release scope.
- [ ] Final UI audit at phone widths, then build/test. No phone testing, merge or release until the user approves readiness.


## Vault bundle size hardening
- [x] Bound aggregate secret bytes before serialization and reject unsupported control characters.
- [x] Add regression tests for oversize/control input.
- [ ] Run codec tests and full build.


## Vault codec syntax correction
- [x] Use a block-bodied validator with exception containment and correct Kotlin character escapes.
- [ ] Run JVM tests/build.


## Vault aggregate-size test correction
- [x] Exercise aggregate secret size across multiple individually valid values.
- [ ] Run tests.


## Worker workflow JSON resource bounds — 2026-12-09
- [x] Bound canonicalization to maximum nesting depth 64 and 50,000 JSON nodes; oversized structure is rejected by workflow validation instead of reaching persistence.
- [x] Validate workflow IDs against the same safe character family used by deletion tombstones.
- [x] Reject malformed/out-of-range explicit workflow versions instead of silently coercing them to version 1; omitted legacy version still defaults to 1.
- [ ] Add Worker runtime tests and run TypeScript checks; source change is not runtime-verified.


## Browser error disclosure hardening
- [x] Avoid displaying raw execution error text directly in Browser Manager status.
- [ ] Audit persisted execution-history errors for secret/URL leakage.


## Boot event receiver exposure — 2026-12-09
- [x] Mark the boot event receiver non-exported so third-party apps cannot directly spoof the vendor `QUICKBOOT_POWERON` action to trigger configured workflows.
- [ ] Verify system boot broadcasts still reach the non-exported receiver on supported Android versions; no device test performed.


## Sensitive-field variable-placeholder bypass
- [x] Require secret-store placeholders, not arbitrary workflow variables, for sensitive HTTP fields.
- [x] Update editor/sync/runtime validation and regression tests consistently.
- [ ] Run tests/build.


## Atomic secret-set restore — 2026-12-09
- [x] Add `SecretStore.replaceAll`; the Android Keystore-backed implementation encrypts all replacement values first and commits the complete secret set in one SharedPreferences transaction.
- [x] Route vault restore and rollback through replacement instead of repeated asynchronous per-secret writes.
- [x] Add JVM coverage for in-memory replacement semantics.
- [ ] Run tests/build and failure-injection checks; atomicity across the separate secret and settings preference files still relies on best-effort rollback.


## Vault passphrase lifecycle
- [x] Clear passphrase on failed/no-copy lookup paths.
- [ ] Verify final UI interactions in the deferred build/device test.


## Backend health status honesty — 2026-12-09
- [x] Add an explicit HTTPS `/health` probe from the Integrations screen.
- [x] Mark the backend connected only when the expected Worker service identity is returned; merely saving a URL stays unverified.
- [ ] Verify Compose compilation and run a Worker/client smoke test against a disposable deployment.


## Sensitive field name consistency
- [x] Align sensitive header/query-name sets across editor, sync and runtime validation.
- [x] Add refresh-token and access-key regression assertions.
- [ ] Run tests.


## Settings sync feedback — 2026-12-09
- [x] Make the Settings one-shot sync action await the actual backend response and show success, version-conflict, expired-session, or generic failure feedback.
- [x] Prevent duplicate taps while the sync request is running.
- [ ] Verify Compose callback types and run a sync conflict smoke test.


## Final readiness reminder
- The source implementation pass is broader, but this is not a ready release until a current build/test pass, Cloudflare deployment/migrations, two-device vault verification, WebView socket-level DNS mitigation/review, and any required X/TikTok OAuth work are complete.


## Browser WebView DNS caveat in UI — 2026-12-09
- [x] Surface the unresolved socket-level DNS-pinning limitation in Browser Manager so the existing DNS check is not mistaken for complete SSRF protection.
- [x] Replaced the WebView transport boundary with a local CONNECT proxy that connects to the exact validated InetAddress; [ ] integrated Android/WebView runtime verification remains required.


## Backend auth and health UX follow-up — 2026-12-09
- [x] Reject obvious low-entropy signing-secret configurations and equalize the missing-user login path with a dummy PBKDF2 operation.
- [x] Add a backend `/health` probe and do not show configured-but-unchecked URLs as connected.
- [x] Prevent health-check status from applying to an unsaved/changed URL.
- [x] Surface one-shot sync outcomes in Settings and prevent duplicate taps.
- [ ] Run all checks when a usable CI runner/quota is available; these are not build-verified.


## Schedule interval and UI-state hardening — 2026-12-09
- [x] Clamp corrupted or stale persisted schedule intervals to WorkManager's supported 15-minute to 7-day range before building requests.
- [x] Recreate schedule rows after toggles/interval changes so the UI reflects updated persisted preferences and schedule status.
- [x] Add JVM tests for minimum/maximum interval bounds and supported presets.
- [ ] Compile/test verification remains pending.


## Legacy encrypted-vault compatibility — 2026-12-09
- [x] Preserve restore compatibility for AES-GCM vault payloads written before version metadata became authenticated AAD; all new encryption continues to bind the version and protocol label.
- [x] Add a regression test that generates a legacy-format ciphertext and verifies restoration.
- [ ] Run tests and verify successful restore is followed by re-encryption before next upload; test remains unrun.


## WorkManager scope and vault input bounds — 2026-12-09
- [x] Tag periodic and one-shot workflow jobs so `ScheduleManager.cancelAll()` cancels only AI Automation Hub workflow jobs rather than every WorkManager job in the app.
- [x] Reset persisted schedule statuses when cancelling the app's workflow jobs.
- [x] Apply the same 12–256 character passphrase bound to vault decryption as encryption and UI validation.
- [ ] Run JVM/build tests; no verification executed.


## Cross-device provider configuration — 2026-12-09
- [x] Extend encrypted vault bundles to include AI endpoint/model/secret-name configuration and the HTTPS backend URL, while never syncing the device-specific backend auth token.
- [x] Bump the plaintext bundle format to v2 and migrate validated v1 bundles with safe defaults.
- [x] Validate endpoint schemes/hosts and reject embedded credentials, query strings and fragments before restoring settings.
- [ ] Run codec/restore tests and a two-device round trip; not verified.


## AI endpoint credential-safety validation — 2026-12-09
- [x] Validate AI provider URL syntax, scheme, host and absence of URL user-info/query/fragment before saving provider configuration.
- [x] Validate model and secret-name length/format; persist trimmed values only.
- [x] Add JVM tests for valid configuration and unsafe URLs/secret names.
- [ ] Run tests/build; not verified.


## Server-side workflow credential gate — 2026-12-09
- [x] Reject obvious literal HTTP credentials at the Worker API boundary so a modified/untrusted Android client cannot upload them to D1 despite client-side guards.
- [x] Apply checks recursively to nested steps; enforce exact secret placeholders for sensitive headers/query values and detect obvious URL/body credential fields.
- [ ] Add executable Worker unit tests and run TypeScript verification; this guard is source-only and its free-form body scan is heuristic.


## Worker credential-guard test harness — 2026-12-09
- [x] Add a dependency-free Node.js test harness for Worker-side credential rejection.
- [x] Cover sensitive headers, secret placeholders, URL/query credentials, request bodies, nested branches and malformed credential query values.
- [x] Add a separate lightweight GitLab CI job using Node 22; it does not require the Android SDK or Gradle setup.
- [ ] Run when a GitLab runner/quota is available; this commit is not a passing test result.


## Global background execution toggle — 2026-12-09
- [x] Make the Settings background switch actually pause/resume workflow jobs instead of only storing a preference.
- [x] Preserve configured per-script schedules while globally paused, then re-enqueue enabled schedules when background execution is re-enabled.
- [x] Gate WorkManager execution and boot-trigger scheduling while background execution is disabled; show an explicit PAUSED status.
- [ ] Run WorkManager tests and verify pause/resume after reboot; source-only.


## Vault restore and background scheduler reconciliation — 2026-12-09
- [x] Reconcile WorkManager jobs with restored `background_enabled` preference after vault restore; pause tagged/legacy jobs when disabled and resume saved schedules when enabled.
- [ ] Verify this path using WorkManager tests and a two-device restore.


## Global HTTP timeout setting wired to execution — 2026-12-09
- [x] Convert the formerly preference-only timeout control into a real upper bound for each HTTP request (15/30/60 seconds).
- [x] Preserve a step's shorter explicit timeout; global setting only caps longer per-step values.
- [x] Add JVM regression tests for both cap and shorter-timeout behavior.
- [ ] Run tests/build; not verified.


## Compile-blocker and restore rollback fix — 2026-12-09
- [x] Correct Kotlin import ordering in `ScheduleManager.kt` (declarations appeared before imports, which is a compile error).
- [x] Prevent a failed/rolled-back vault restore from invoking the success-side settings/scheduler reconciliation callback.
- [ ] Verify by Android unit-test/build job; not run yet.


## Real scenario detail screen — 2026-12-09
- [x] Replace demo-only hardcoded status/time/log/step content with the selected script's actual definition and persisted execution history.
- [x] Add real run-now and open-editor callbacks; display empty and missing-script states honestly.
- [x] Show the latest actual execution log, status and duration rather than invented successful runs.
- [ ] Verify Compose compilation and navigation through Android unit/build job.


## Account screen no-op navigation — 2026-12-09
- [x] Wire the account/session index rows to the real Settings screen instead of leaving their click callback empty.
- [ ] Verify navigation and Compose compilation in Android build.


## Onboarding demo behavior — 2026-12-09
- [x] Correct the welcome screen so its demo description matches the actual local variable/condition/notification workflow instead of claiming HTTP/Telegram calls.
- [x] Make “run demo” actually execute the local demo after ensuring it exists; make “open scenario” navigate to the actual scenario history/detail screen.
- [ ] Verify first-run flow and execution in Android build/runtime tests.


## Vault restore success reporting — 2026-12-09
- [x] Keep a successful vault restore marked as successful if follow-up UI/scheduler reconciliation fails; surface a separate warning instead of reporting decryption/restore failure after data was already committed.
- [ ] Failure-injection test and runtime verification remain pending.


## Browser cleartext transport policy — 2026-12-09
- [x] Browser Manager now rejects HTTP and non-HTTPS URLs for top-level navigation, subresources and typed address navigation; authenticated cookies/session data are not intentionally sent over cleartext HTTP.
- [x] Add pure URL-scheme regression tests.
- [ ] This does not solve WebView socket-level DNS pinning; the browser remains not release-secure until that transport boundary is redesigned and tested.


## First-run onboarding state fix — 2026-12-09
- [x] Fix `firstRun` as mutable Compose state; previously callbacks wrote SharedPreferences but never changed the remembered state, so the onboarding screen could remain visible after skip/demo.
- [x] Centralize idempotent demo creation and ensure “open scenario” works on a fresh install before the demo has been created.
- [x] Persist first-run completion synchronously and update Compose state for run, open and skip actions.
- [ ] Verify first-run flow and demo execution in a build/runtime test.


## Scenario detail navigation escape — 2026-12-09
- [x] Add an explicit return-to-journal action so opening a scenario detail does not trap the user on a screen whose decorative dock has no navigation callbacks.
- [ ] Verify navigation and screen state restoration in the final UI test.


## Background network constraints — 2026-12-09
- [x] Periodic schedules now recognize Open URL and Browser Manager steps as network-dependent, including when nested inside condition branches, loops, foreach, and confirmation branches.
- [x] Added unit tests for direct and nested network-dependent steps; tests not executed yet.


## Browser TLS failure handling — 2026-12-09
- [x] Explicitly cancel WebView navigation on TLS/certificate errors and surface a generic warning; no “continue anyway” bypass is offered for authenticated sessions.
- [ ] Device/browser runtime test remains pending; DNS socket pinning is still an unresolved release blocker.


## Worker authentication configuration regression tests — 2026-12-09
- [x] Exported the pure auth-secret sanity validator for unit tests and added coverage for missing/short secrets, repeated-character low entropy, padded whitespace and a valid diverse secret.
- [ ] Node Worker tests have not been executed in this environment; deployment secret must still be independently generated and configured in Cloudflare.


## Scenario detail execution feedback — 2026-12-09
- [x] Detail-screen Run now awaits the actual execution result, disables duplicate taps while running, displays the returned status and refreshes the persisted execution history/log on completion.
- [ ] Verify Compose compilation and execution-state behavior in the final build; not run yet.


## SSRF reserved-address coverage — 2026-12-09
- [x] Expanded URL guard to reject additional special-purpose IPv4 anycast ranges, ORCHIDv2 IPv6, and NAT64 destinations that embed private/reserved IPv4 addresses.
- [x] Added regression cases to `UrlGuardTest`; execution still pending.


## Android build-toolchain alignment — 2026-12-09
- [x] Align Android Gradle Plugin with the checked-in Gradle 8.11.1 wrapper (`AGP 8.9.0`), retaining Kotlin 1.9.22 and Compose compiler extension 1.5.10.
- [ ] Build remains unverified; this is compatibility alignment, not a passing build claim.


## Android backup boundary — 2026-12-09
- [x] Disable OS-managed app backup so local automation definitions, execution history and preference files are not silently copied outside the app's explicit encrypted vault flow.
- [ ] Verify backup/restore behavior on supported Android versions; this does not replace device testing.


## 2026-12-09 implementation follow-up (source-only)
- [x] Keep Browser Manager TLS failure visible after a cancelled certificate navigation.
- [x] Add X/TikTok read-only OAuth-token verification and visible check controls; do not confuse saved tokens with verified connectivity.
- [x] Make public Worker health fail closed when AUTH_SECRET is invalid or required D1 migrations/tables are missing; add mocked regression tests.
- [x] Socket-level DNS pinning is implemented in PinnedWebViewProxy; [ ] P0 runtime verification remains open because no Android build/device test has run.
- [x] X PKCE/text publishing and TikTok OpenSDK/video publishing are implemented in source; [ ] provider app registration/approval, credentials and runtime account tests remain external prerequisites.
- [ ] Worker health and social token checks are not run against a deployed service. No current-HEAD Android build/JVM tests/Worker tests have run due CI quota exhaustion.


## Uninterrupted completion follow-up — 2026-12-09
- [x] Fail closed instead of syncing a partial workflow snapshot if serialization fails.
- [x] Bound backend client request bodies before upload.
- [x] Bind Browser Manager destructive workflow approval to the exact HTTPS origin; reject a changed origin before execution.
- [x] Add regression tests for active browser origin and sanitized social integration failures.
- [x] Clarify the difference between disabled plaintext export and encrypted cross-device transfer.
- [x] P0 implementation: pin WebView network destinations through PinnedWebViewProxy; [ ] verify in integrated Android/WebView tests.
- [ ] P0: run an integrated Android build + JVM suite and Worker test/typecheck when CI capacity is available; current code is source-only.
- [ ] P1: deploy Cloudflare Worker with real D1 ID, apply migrations and verify account/vault/script round trips on two devices.
- [x] Implement provider-authorized X/TikTok OAuth and publishing flows in source; [ ] register provider apps, configure credentials/scopes and verify live publication.


## Editor state consistency follow-up — 2026-12-09
- [x] Reload latest persisted script by ID rather than trust stale parent state.
- [x] Propagate versioned editor changes to AppNavigator and use the shared persistence path for step edits.
- [x] Add tests for successful and malformed X/TikTok user-token response bodies.
- [ ] Still required: compile and run all regression suites at one integrated HEAD before release.


## Dual-mode UX foundation — 2026-12-09
- Added a persisted Simple/Professional interface mode in Settings.
- Simple mode opens the workflow editor in the step-list view, explains how to add/configure steps, and hides graph connections, the extended step picker, and clipboard import/export controls.
- Professional mode retains graph/list switching, connections, extended step types, and import/export.
- Both modes use the same underlying scenario and execution engine; no duplicate app or workflow model.
- Source-only change. Android compile, tests, screen-height/layout checks and usability pass remain unrun. This is a first UX foundation, not the complete beginner/pro workflow.


## First-run mode choice — 2026-12-09
- First-run onboarding now lets the user choose Simple or Professional mode and persists the choice to the same settings key consumed by Settings and RoutesScreen.
- This keeps one app/workflow engine and makes the two user paths explicit from first launch.
- Source-only. Layout and interaction need compile/runtime/usability verification; no build run by design pending user's permission.


## Browser socket-level destination pinning architecture — 2026-12-09
- Added AndroidX WebKit ProxyController dependency and a local loopback HTTPS CONNECT proxy. Each CONNECT request resolves the target once, rejects mixed/private/reserved DNS answers, and opens the socket to the validated InetAddress directly; TLS remains end-to-end.
- WebView navigation controls remain disabled until the proxy override is installed. If proxy override is unsupported or setup fails, the browser fails closed rather than silently falling back to direct WebView networking.
- Proxy accepts only HTTPS CONNECT on port 443, bounds request headers, applies connect timeouts, and does not inspect/decrypt TLS.
- Source-only architecture. Requires security review, compile/API verification, proxy protocol tests, WebView integration tests, DNS-rebinding tests, cleanup/connection-leak tests, and runtime validation before this can be considered resolved. Do not claim verified socket pinning until those pass.


## Pinned proxy lifecycle hardening — 2026-12-09
- Removed the per-request header timeout after a successful CONNECT, bounded active client sockets, and close all tracked sockets during teardown to avoid idle tunnel disconnects and leaked connections.
- Source-only correction; proxy protocol tests and runtime browser traffic must verify behavior before this is considered resolved.


## Pinned proxy static review — 2026-12-09
- Corrected CONNECT authority parsing to use a block-bodied Kotlin function so early rejection returns are legal Kotlin syntax.
- This source review is not a substitute for the permission-gated Android build and proxy integration tests.


## Onboarding small-screen overflow — 2026-12-09
- Enabled vertical scrolling only for the onboarding sheet so the new mode selector and demo controls remain reachable on short phones without nesting scroll behavior into screens that contain LazyColumn.
- Source-only; validate at 360dp/393dp during final UI pass.


## Task-first home screen — 2026-12-09
- In Simple mode, Home now explains the product in non-technical language and exposes direct actions to describe a task to AI or start from a template; the AI action is wired to the existing AI workflow route.
- Professional mode keeps the operational dashboard framing.
- Source-only; must verify that AI preview/approval flows into a saved runnable workflow, plus small-screen layout and navigation, before calling the beginner path complete.


## AI screen novice path and error confidentiality — 2026-12-09
- In Simple mode, provider setup is tucked behind an explicit setup action; generation is disabled until endpoint, model, and key are configured. The screen explicitly explains that a built-in local inference engine is not yet connected rather than implying offline AI exists.
- Provider/transport exceptions now show a generic actionable error instead of reflecting raw exception text into the UI.
- Source-only; validate Compose structure, preview/save behavior, and settings persistence during permission-gated build/tests.


## AI secret-name normalization — 2026-12-09
- The AI generation path now uses the trimmed secret identifier consistently for the preflight check and provider construction, matching the value persisted in settings.
- Source-only; no tests/build run.


## Browser proxy override cancellation race — 2026-12-09
- If the Compose effect is cancelled while WebView's asynchronous proxy installation is still pending, the completion callback now clears the override again, preventing a late callback from leaving a stale proxy configuration after teardown.
- Source-only; lifecycle race requires runtime verification.


## Home screen small-phone reachability — 2026-12-09
- Made the Home sheet vertically scrollable so the new Simple-mode task actions do not push existing scenario/history content below the viewport on short devices.
- Source-only; verify no nested scrolling/layout regressions at 360dp and 393dp.


## Shared screen layout and bottom navigation — 2026-12-09
- Corrected the shared sheet sizing: screens with a dock now use the remaining Column height instead of consuming the whole viewport and pushing the dock off-screen. Only the standalone vertically scrolling AI and Browser screens opt out of weighted sizing.
- Kept scrollable content enabled for onboarding and Home so the dock remains visible while the sheet itself can scroll.
- Source-only; compile and visual checks are still required to validate all call sites and screen sizes.


## Scrollability audit for long screens — 2026-12-09
- Enabled sheet-level scrolling for long non-LazyColumn screens (confirmations, integrations, schedules, secrets, settings, scenario detail) after reserving the shared bottom-dock height. Screens that already use bounded LazyColumn retain their own list scrolling.
- Source-only; verify nested scrolling and bottom-dock placement across every route in the final UI pass.


## Browser proxy teardown ordering — 2026-12-09
- Consolidated proxy cleanup with BrowserScreen teardown so WebView loading is stopped and the WebView is destroyed before the process-wide proxy override is cleared. Cancellation during pending installation still uses the proxy's cancellation cleanup.
- Source-only; lifecycle must be verified with navigation/disposal runtime tests.


## CONNECT response framing correction — 2026-12-09
- Corrected the proxy's successful CONNECT response to emit actual CRLF header delimiters rather than literal backslash-r/backslash-n characters.
- Source-only; proxy handshake must be exercised by integration tests.


## Browser executor proxy readiness gate — 2026-12-09
- Browser workflow actions now fail closed until the pinned local proxy has been installed, so a workflow cannot use the WebView coordinator during proxy startup/failure.
- Source-only; verify the coroutine/UI state capture and browser startup ordering in integration tests.


## Pinned proxy authority regression coverage — 2026-12-09
- Extracted the HTTPS CONNECT authority parser into a pure helper and added JVM tests for DNS names, IPv6 literals, malformed authorities, userinfo, path/query injection, invalid ports, and rejection of non-443 ports.
- Tests are source-only and have not run; actual proxy socket/WebView integration remains unverified.


## IPv6 CONNECT host normalization — 2026-12-09
- Normalize IPv6 brackets from the parsed CONNECT authority before policy checks and direct socket resolution; formatting re-adds brackets only when constructing a URL for UrlGuard. This keeps the pure parser's host result stable for tests.
- Source-only; JVM tests remain unexecuted.


## IPv6 socket-resolution consistency — 2026-12-09
- Proxy DNS resolution now uses the normalized CONNECT authority host rather than the URI parser's host field, which may retain IPv6 brackets on some runtimes. The URL guard still validates the constructed HTTPS URL before DNS resolution.
- Source-only; verify with the JVM policy tests and WebView integration tests.


## X OAuth callback wiring — 2026-12-09
- Registered the exact custom-scheme callback in AndroidManifest and wired both cold-start and onNewIntent callback delivery to the PKCE token exchange handler. The result is shown as a safe user-facing toast; provider response bodies are not surfaced.
- X app must be configured as a public/native OAuth 2.0 client with callback `aiautomationhub://oauth/x` and the requested scopes. No client secret is embedded in the app.
- Source-only; callback routing, token exchange and publishing require Android build and provider-credential runtime tests.


## X native OAuth and text publishing UI — 2026-12-09
- Added an X OAuth 2.0 PKCE public-client flow, state verification, token/refresh-token storage in Keystore-backed secrets, access-token refresh, and bounded text-post publishing via X API. User publication requires an explicit confirmation dialog.
- Added X Client ID setup, OAuth launch, text composer, publish action, callback-result refresh on resume, and safe status messaging.
- Requires X developer-console registration of `aiautomationhub://oauth/x` and requested scopes. Source-only; compile, provider OAuth callback, token refresh, post publishing, revoked scopes, and failure tests remain pending. TikTok OAuth/publishing is still not implemented.


## X token refresh and publication response validation — 2026-12-09
- The X connection check now attempts a refresh when a refresh token is available. A successful publish response must contain a numeric post ID before the UI reports success.
- Source-only; provider API contract and refresh/revocation paths remain to be verified with a configured X app.


## Telegram template correctness — 2026-12-09
- Fixed the built-in Telegram template: it previously wrapped the configured message as if it were a variable name and hand-built an unescaped form body. It now stores the user text in a workflow variable and passes it through HttpRequest query fields so the HTTP engine encodes it.
- Added a JVM regression test for non-ASCII text and reserved query characters. Not run.


## X OAuth pure-policy regression tests — 2026-12-09
- Extracted PKCE S256 challenge, constant-time state comparison and Client ID/post bounds into pure helpers. Added an RFC 7636 known-vector test and boundary tests for state and post text.
- Tests are source-only and unrun.


## OAuth callback replay guard — 2026-12-09
- MainActivity now consumes the X callback URI immediately and rejects oversized callback URIs, preventing Activity recreation from replaying a one-time authorization code.
- Source-only; deep-link lifecycle test remains pending.


## TikTok OAuth backend exchange — 2026-12-09
- Added authenticated PKCE initiation, server-side code exchange with TikTok's client secret kept in Worker secrets, encrypted one-time token claim (AES-GCM), one-time state validation, and refresh proxy endpoints.
- Added migration 0004 for short-lived state/claim records, updated schema readiness and Worker docs, and added config/PKCE tests. These tests have not run.
- Deployment requires D1 migration 0004 plus TIKTOK_CLIENT_KEY, TIKTOK_CLIENT_SECRET and the exact HTTPS TIKTOK_REDIRECT_URI registered with TikTok. This does not implement TikTok video/photo publishing yet; it only provides OAuth/token lifecycle groundwork.


## TikTok PKCE verifier protection and rate limiting — 2026-12-09
- The TikTok PKCE verifier is now encrypted with AES-GCM before being stored in D1, bound to the user and state via additional authenticated data. Start and callback endpoints also use the Worker IP rate limiter.
- Migration 0004/schema and Worker queries updated together. Source-only; migration/test execution remains pending.


## TikTok Android PKCE client wiring — 2026-12-09
- Added BackendClient calls for authenticated start, one-time claim and refresh, plus an Android TikTokOAuthManager that stores state/verifier securely, validates the returned authorization URL and callback state, claims tokens over authenticated HTTPS, and stores access/rotating refresh tokens in the device secret store.
- The actual callback URI is configured on the Worker, not hardcoded in the app; replace the illustrative constant in UI copy with the runtime backend-configured URI before final release. Source-only; no build or OAuth runtime test.


## TikTok OAuth callback and integrations UI — 2026-12-09
- Added the TikTok custom-scheme claim callback route to AndroidManifest/MainActivity, and an integrations UI action that starts the authenticated Worker-backed PKCE flow. On resume, the screen refreshes token status; connection checks attempt server-side refresh first.
- TikTok callback HTTPS URI is configured in Cloudflare Worker secrets and must exactly match TikTok Developer Portal. This flow requires a Hub backend account; local-only scenarios remain independent. TikTok video/photo publishing is still open.


## TikTok video publishing UI and FILE_UPLOAD flow — 2026-12-09
- Added creator-info/privacy-option loading, video file selection, caption, AI-generated label, explicit confirmation, TikTok FILE_UPLOAD initialization, chunked binary upload through an HTTPS/domain-allowlisted DNS-pinned OkHttp client, and bounded publish-status polling.
- Video files are staged to cache with a 512 MiB cap and deleted afterward; upload URLs are not logged and redirects are disabled. The UI displays creator privacy choices and defaults to SELF_ONLY when available.
- Source-only; must verify API schema, upload chunk contract, media metadata handling, privacy options, token refresh, and real TikTok app approval in tests. This flow cannot be considered working until tested with an approved developer app.


## TikTok upload URL/chunk policy tests — 2026-12-09
- Extracted pure validation for TikTok upload URLs and chunk planning; added tests rejecting non-HTTPS, lookalike domains, credentials, nonstandard ports and loopback targets, plus chunk bounds.
- Tests are unrun; actual TikTok upload contract still needs configured-app integration validation.


## TikTok callback endpoint validation — 2026-12-09
- Worker configuration now requires the exact HTTPS callback path with no custom port/query/fragment, and the callback request's origin/path must match the configured redirect URI. The Android client also rejects unexpected auth URL ports/fragments.
- Source-only; verify with configured Worker and provider redirect registration.


## TikTok callback setup guidance — 2026-12-09
- Integrations UI now derives and displays the HTTPS callback URI from the configured backend URL, so the user can register the exact same value in TikTok Developer Portal and set it as the Worker secret.
- Source-only; verify the backend base URL is the Worker root URL and matches the deployed callback host.


## Cross-device vault metadata and compatibility — 2026-12-09
- Bumped encrypted vault bundle format to v3 with migration paths from v1 and v2. Added Simple/Professional mode, X Client ID, and X/TikTok token-expiry metadata to the encrypted allowlist so device restore preserves UI mode and token-refresh behavior.
- Restore validates mode/timestamp fields and writes metadata through encrypted preferences. Added v2 migration and invalid-metadata tests. Tests are unrun; compatibility with real old vault backups must be confirmed in final verification.


## Account-to-vault discoverability — 2026-12-09
- Added a direct account-screen entry to encrypted settings/secret transfer and explained that workflow sync and vault transfer are separate, with a dedicated vault passphrase.
- Source-only; verify navigation and scroll layout in final UI pass.


## Account screen transfer CTA reachability — 2026-12-09
- Enabled sheet scrolling on Account so the encrypted vault transfer CTA remains reachable on short devices.
- Source-only; visual verification remains pending.


## TikTok deployment instructions — 2026-12-09
- Corrected Worker deployment docs to explain the two-pass deployment needed to discover the HTTPS host, register the exact TikTok callback, set all three TikTok secrets, and redeploy. This configuration remains a user-side deployment prerequisite; no credentials or database ID are hardcoded.


## TikTok OAuth configuration hardening — 2026-12-09
- Reject obvious placeholder values for TikTok client credentials and require the exact callback route, with regression tests for both cases.
- Tests remain unrun.


## TikTok OpenSDK native result exchange — 2026-12-09
- Worker start now returns the configured Client Key and exact HTTPS redirect URI to the authenticated app; added a one-time authenticated code-exchange endpoint for native OpenSDK results, using the encrypted server-side PKCE verifier and keeping the TikTok client secret in Worker secrets.
- This supplements the browser callback/claim fallback. Official Android OpenSDK integration is being wired next; provider setup and runtime tests remain pending.


## Official TikTok OpenSDK dependency — 2026-12-09
- Added the official Bytedance AwemeOpenSDK Maven repository, TikTok OpenSDK core/auth 2.2.0 dependencies, and Android 11+ package visibility declarations for TikTok app package variants.
- This is source wiring only; dependency resolution and compatibility with current AGP/Kotlin must be confirmed by the first permitted build.


## TikTok OpenSDK Activity-result integration — 2026-12-09
- Replaced direct browser launching with the official OpenSDK AuthApi/AuthRequest flow and wired native authorization results through MainActivity. Chrome Custom Tabs fallback continues to use the Worker callback/claim path.
- Added the Bytedance Maven repository to project dependency resolution (not only buildscript repositories).
- Source-only; SDK resolution, package signature registration, TikTok app-to-app callback, ChromeTab fallback and OAuth exchange are all pending build/runtime verification.


## Android Accessibility executor foundation — 2026-12-09
- Added a user-enabled AccessibilityService and a new AndroidAppAction step model with package-bound actions (click text/view ID, set/read text, wait for text, scroll, Back), output variables, bounded timeouts and foreground confirmation by default. Password fields are blocked unless explicitly enabled in the step.
- The service rejects actions when the selected package is not the active foreground package and never interprets screen content as commands. Step serialization/editor/validation integration is still in progress; this is not yet a usable end-to-end workflow feature.
- Source-only; service lifecycle and device tests remain pending.


## Android accessibility step serialization, validation and editor — 2026-12-09
- Wired AndroidAppAction into JSON serialization/deserialization, graph labels/validation, scenario summaries and the professional step picker/editor. The editor exposes operation, package, selector, text, output variable, timeout, confirmation and password-field opt-in.
- End-to-end workflow step is now represented in the app model; compile, JSON round-trip, confirmation/checkpoint behavior and real AccessibilityService execution still need tests.


## Android action serialization regression and UI labels — 2026-12-09
- Added AndroidAppAction JSON round-trip coverage and a readable label in the route editor. The editor and adapter use the same operation wire names and preserve the default-confirmation/password flags.
- Test not run.


## Offline Android action schedule policy — 2026-12-09
- Added a policy regression asserting that local AccessibilityService steps do not require network connectivity; HTTP/browser steps still do.
- Test not run.


## Accessibility permission onboarding — 2026-12-09
- Added a Settings entry that opens Android Accessibility settings, detects whether the Hub service is enabled on resume, and explains the foreground-package safety rule.
- Source-only; verify status refresh and Settings navigation on Android after build approval.


## AI workflow safety for Android actions — 2026-12-09
- Extended the OpenAI-compatible workflow prompt with browser and Android action schemas. AI is instructed to use only user-supplied package names, retain confirmations, and never enable password-field entry.
- WorkflowValidator now recursively rejects AI-generated Android steps that disable confirmation or enable password input, including nested branches/loops/confirmation branches. Added regression tests; tests are unrun.


## Accessibility output privacy control — 2026-12-09
- Android action output is treated as sensitive by default, preventing text read from another app from being sent to external HTTP steps unless a professional user explicitly changes the setting. AI-generated scenarios are forbidden from disabling this protection.
- Serialization/editor and AI validator tests updated. Tests remain unrun.


## Android app picker for accessibility actions — 2026-12-09
- Added an installed-app picker with search by display name/package so users need not know package IDs. Manifest declares the launcher-intent query required by Android package visibility.
- Source-only; verify app list, system apps, search and nested dialog layout in final build.


## Accessibility step foreground timing — 2026-12-09
- Android accessibility steps now wait up to the configured timeout for the target package to become foreground before executing. Retries occur only before an action, so a click/text write is never repeated after success; WAIT_FOR_TEXT additionally waits for the element.
- Added operation wire-name stability tests. No tests/build run yet.


## Integration capability copy correction — 2026-12-09
- Removed stale copy claiming OAuth login is not implemented. The screen now describes the implemented X PKCE/text publishing and TikTok OpenSDK/video publishing flows, plus their provider approval and backend configuration requirements.
- This is a UI truthfulness fix; real provider credentials and production account/device verification are still external release prerequisites.


## Social account disconnect controls — 2026-12-09
- Added explicit, confirmation-gated local token deletion for X and TikTok, including refresh tokens, expiries, and pending OAuth metadata. UI clearly distinguishes local deletion from revoking provider-side app permissions.
- Source-only; compile and exercise the dialogs after the integrated implementation pass.


## Step summary exhaustive branch — 2026-12-09
- Added AndroidAppAction to AiScreen's sealed-step summary mapping. Static source audit found this branch was missed while wiring the new step type; compile is still intentionally deferred until the integrated pass is complete.


## Schedule UI network requirement parity — 2026-12-09
- Aligned the Schedules screen's network-dependency summary with ScheduleManager: browser and URL-opening steps are network-dependent, including nested branches/loops; local Android accessibility steps remain offline-capable.
- Compile and UI behavior not yet verified.


## Browser DNS rebinding regression coverage — 2026-12-09
- Added regression coverage that any private/reserved address in a mixed DNS answer rejects the entire destination, plus malformed/multi-target CONNECT authority cases. This verifies the fail-closed policy expected by the socket-pinning proxy.
- Tests remain unrun pending the user's later build/test authorization.


## Accessibility node lifecycle — 2026-12-09
- Added explicit recycling of AccessibilityNodeInfo roots, search results and parent traversal nodes on all normal/early-return paths to avoid retaining UI-tree snapshots during repeated automation.
- Runtime behavior and Android API compatibility still need build/device verification; phone tests remain deferred.


## Android action graph validation regression — 2026-12-09
- Added JVM tests for valid Android accessibility steps and rejection of invalid target package, timeout and missing selector. This complements JSON round-trip and AI-generated-step safety coverage.


## Sync remote payload and local persistence hardening — 2026-12-09
- Sync now refuses incomplete/unsafe remote workflow payloads, parses definitions through the null-safe parser, and reports local persistence failures instead of returning success. A remote deletion conflicting with a newer local workflow now fails closed and preserves local data.
- Requires regression tests and final two-device/Worker verification; tests are unrun.


## Validate complete sync response before applying changes — 2026-12-09
- Reworked Android sync to validate every remote script and deletion record before mutating local state. Missing arrays, malformed identities/versions, incomplete workflow definitions and inline credentials now reject the response before deletion/import processing begins.
- Local writes can still fail mid-application because Android SharedPreferences and D1 are not a distributed transaction; failures are surfaced and local data is preserved wherever the individual operation permits. Tests remain unrun.


## Expired backend session handling — 2026-12-09
- Any authenticated backend request returning HTTP 401 now clears the stale encrypted session token. The UI can require a fresh login instead of leaving the device in a false authenticated state.
- Runtime and UI state refresh still require final tests.


## Beginner-mode Android automation entry point — 2026-12-09
- Simple mode now exposes a direct “Управлять другим приложением” action that opens the configured Android accessibility step editor and installed-app picker, with plain-language safety guidance. The professional mode retains the full step catalog.
- Verify layout and actual AccessibilityService behavior after build authorization.


## Beginner-friendly Android operation labels — 2026-12-09
- Replaced machine wire names in the Android action dropdown with plain Russian action labels; persisted wire names remain unchanged for compatibility.


## Context-aware Android selector fields — 2026-12-09
- The step editor now changes selector guidance based on the chosen action, explains full Android resource IDs, and hides the irrelevant selector for Back navigation. This reduces the guesswork for first-time users.


## Accessibility resource-ID discovery — 2026-12-09
- Enabled Android's `flagReportViewIds` in the AccessibilityService configuration. Without this flag, ID-based click/read/text-entry actions may receive no view IDs from target apps.
- Must be verified against representative apps on a device after the final build is approved.


## Accessibility event minimization — 2026-12-09
- Reduced the service's subscribed event types to window-state changes only. The service does not interpret accessibility events as commands and polls the active tree only for explicit user-configured actions, reducing unnecessary screen-content event delivery.


## Browser workflow scheduling safety — 2026-12-09
- Disabled background scheduling for workflows containing BrowserAction, because the current authenticated WebView and pinned proxy are owned by the visible Browser Manager and do not exist in a headless WorkManager worker. Legacy enabled schedules containing browser steps are cancelled on opening Schedules. UI explains that these scenarios must be launched from Browser Manager.
- This is an explicit safe limitation, not background browser support; a future persistent foreground-browser architecture would be required to enable scheduled browser execution.


## X publishing as a deterministic workflow step — 2026-12-09
- Added `x-publish-text` to the script model and JSON adapter. It validates 1–280 Unicode code points, refuses secret placeholders in post text, always requests a user confirmation, then calls the native X OAuth/publishing integration. A run fails if the provider does not confirm creation.
- Editor, AI prompt, graph labels, summaries, and tests still need wiring before this feature is considered complete. No build/test run.


## X publishing step editor and AI wiring — 2026-12-09
- Added the X post step to the beginner/professional step menus, Russian editor and summaries, and AI workflow schema. AI-generated posts are rejected if empty/over 280 code points or containing secret placeholders. Every execution still prompts for confirmation.
- Added JSON, graph-validator and AI-validator regression tests; none run.


## X post secret-taint protection — 2026-12-09
- X publishing now compares resolved and masked text before confirmation/publication, rejecting both direct secret placeholders and secret-derived variables so a workflow cannot exfiltrate credentials in a social post.


## X publishing scheduling network constraints — 2026-12-09
- X text publishing is now marked as network-dependent in both WorkManager constraint selection and the Schedules screen summary. Added a regression assertion for X publishing steps.


## Scheduler-level guard for foreground browser sessions — 2026-12-09
- Enforced the Browser Manager limitation in ScheduleManager itself: both periodic and one-time background requests containing BrowserAction are refused and marked PAUSED because the authenticated WebView exists only while the browser screen is active. One-time background workflows now also receive CONNECTED network constraints when their steps need network.
- This prevents a caller from bypassing the UI guard and queuing unsupported headless browser actions.


## Workflow validation in unified diagnostics — 2026-12-09
- Diagnostics now validates every saved workflow locally and reports the number with structural errors, without exposing workflow names/content or uploading them. This gives both novice and professional users an actionable health signal.


## Server-side social post secret guard — 2026-12-09
- Worker sync validation now rejects X publishing steps containing direct secret placeholders, matching the Android editor/engine guard. Added Worker regression coverage.


## Cancellation-aware X publishing — 2026-12-09
- Wired workflow cancellation through the X publishing host into HttpEngine's cancellation-aware request path. Cancellation is checked before sending and can cancel the in-flight HTTP call; an already accepted post cannot be undone, so the workflow never automatically retries uncertain publication results.


## Diagnostics one-tap accessibility setup — 2026-12-09
- When diagnostics finds Accessibility disabled, it now offers a direct action to Android's accessibility settings, reducing setup friction for beginners.


## Open URL credential leakage prevention — 2026-12-09
- OpenUrl now rejects direct/secret-derived substitutions and sensitive credential query parameters regardless of HTTP/HTTPS. HTTPS alone does not make credentials in browser URLs safe because they may enter history, logs or Referer headers.
- Added policy tests; not run.


## Page-aware AI browser assistance — 2026-12-09
- Added a user-consented page-aware AI action suggester in Browser Manager. It sends the task, HTTPS URL and capped visible page text only after an explicit dialog; page content is treated as untrusted. AI returns one validated CSS action suggestion, fills the selector/value fields, and never executes the action automatically. Existing click/fill/submit confirmation remains mandatory.
- Uses configured OpenAI-compatible endpoint and existing secret storage. No request/test/build run; ensure user-visible page data handling and prompt-injection defenses are validated before release.


## Consolidated source audit follow-up — 2026-12-09 12:33 UTC
- Fixed the invalid return type in Browser Manager navigation guard and wired the missing required execution callback into both adaptive layout calls.
- Commit IDs: `7e20ed2a0fc864e9f11ccdcff45840f110207128`, `a4bb0e89823fce8813f0b8f61afa0569a7b0dcad`.
- Verification remains pending. These source changes were not compiled or tested because the known GitLab CI quota is exhausted. Do not treat them as verified or release-ready.


## Consolidated remaining gates — 2026-12-09
- [x] Fix BrowserScreen navigation callback return type and wire the missing adaptive-layout `onRunScript` callback.
- [x] Prevent stale historical CONNECT observations from satisfying later Browser Manager navigation verification; accept only a recent CONNECT or an active tunnel. Add policy regression coverage.
- [ ] Obtain one current-HEAD Android compile + JVM test run and one Worker test/typecheck run. Latest attempted GitLab pipeline `3174844908` failed before runners started with `ci_quota_exceeded`; it is not a code/test result.
- [ ] Integrate a genuine on-device GGUF/llama.cpp runtime or explicitly revise the offline-inference requirement. Current diagnostics correctly says this runtime is absent; a remote HTTP AI provider is not local inference.
- [ ] Configure and deploy Cloudflare Worker/D1, apply migrations, set a strong `AUTH_SECRET` and TikTok secrets, and verify health/auth/sync/vault against the deployed service.
- [ ] Register/approve X and TikTok developer apps, configure redirect URIs/scopes, and verify real OAuth and publication with disposable/test content.
- [ ] Perform two-device workflow sync and encrypted-vault restore/conflict/recovery verification.
- [ ] After code and external setup gates are closed, run one consolidated verification pass; do not phone-test, merge or release before approval.


## CI quota conservation
- [x] Gate GitLab verification behind `RUN_VERIFICATION=true` (tags remain enabled) to avoid wasting pipeline attempts during implementation.
- [ ] At final verification stage, explicitly start one pipeline with `RUN_VERIFICATION=true`; wait for Android JVM tests, APK build and Worker tests before declaring build readiness.

---

## User requirements ledger — recovered from project context

**Purpose:** prevent previously discussed requirements from disappearing between sessions. This ledger records requested outcomes separately from implementation evidence. A feature is not complete merely because a screen, model, API stub, or partial source implementation exists.

**Verification policy:** do not run Gradle, builds, or tests until the user explicitly asks. Do not merge into main or release without approval. Keep the unified app; do not restore a separate Llama Diagnostic app/module. Report exact paths, commit SHA, what was verified, and what remains unverified.

| ID | Requirement | Current evidence/status | Acceptance criteria before calling it done |
|---|---|---|---|
| UR-01 | Unified AI Automation Hub, including diagnostics | Partial; source has a unified app and diagnostics screen, but full navigation and dead-end audit remain | One installable app; no duplicate diagnostic app; all visible routes work and all buttons have real outcomes |
| UR-02 | AI browser agent using a user-authorized, manually logged-in browser session | Partial / runtime unverified; WebView and proxy-related source exists | Agent can plan, navigate, observe, click and fill forms in the authorized session; read/write actions are separated; risky writes require confirmation; session/profile handling, prompt-injection defenses, URL policy and SSRF controls are verified; secrets and sensitive page data never enter logs |
| UR-03 | Natural-language request to visual workflow | Partial; workflow editor/engine source exists | User request produces an editable graph of typed blocks; graph validates, serializes and reloads; user can inspect and change every step; deterministic steps run without requiring AI at each step |
| UR-04 | Visual workflow editor suitable for beginners and advanced users | Partial / UX unverified | Clear block connections, configuration, validation errors, empty/loading/error/success states, execution progress, logs and history; no decorative or inert controls |
| UR-05 | Reliable workflow execution, schedules, history, cancellation and recovery | Partial; persistence, locks, history and scheduling source exists | Correct state transitions, duplicate-run protection, cancellation, checkpoint/recovery behavior, visible errors and consistent persistence are verified |
| UR-06 | Notes with a timer / timed reminders | PARTIAL — source implementation added on this branch; runtime delivery and persistence not verified | User can create/edit/delete a note, set a due time or timer, receive a reliable notification, inspect completed/overdue items, and retain data across restart; permissions and failure states are handled. Current source supports local create/edit/delete and relative-minute reminders; due-date/time picker, completed/overdue states, runtime notification verification and reboot behavior remain open. Workflow schedules do not count as this feature |
| UR-07 | Telegram search across subscribed channels by word or meaning and save matches to Saved Messages | NOT IMPLEMENTED in the inspected branch tree: no Telegram-named source, dependency, or integration files found among 200 tracked paths | Requires an authorized Telegram user-session/MTProto client (Bot API alone does not provide user Saved Messages behavior), secure login/session storage, channel search, keyword/meaning matching, deduplication, result context, explicit save-to-Saved-Messages action, and safe error/session handling. Do not mark implemented until these are present and verified |
| UR-08 | X/Twitter and TikTok integrations | PARTIAL / live account behavior unverified; source components and OAuth/publication paths are described in backlog | Provider configuration, scopes, OAuth, token refresh, errors and real test publication are verified; supported actions are available as workflow steps where promised; TikTok video publishing must not be represented as a workflow step if it remains only a UI flow |
| UR-09 | AI through a configured provider or a genuinely local model | PARTIAL; OpenAI-compatible HTTP endpoint exists; true on-device GGUF/llama.cpp/LiteRT-LM inference is not implemented per current backlog | Provider mode handles configuration, secrets, errors and model responses; local mode runs inference on-device without a remote inference call and clearly reports device/runtime constraints |
| UR-10 | Account, settings, credentials and workflow sync to another phone | PARTIAL / deployment and round-trip unverified; Worker/D1 and client-encrypted vault source exists | Deployed service and migrations verified; secure authentication; encrypted vault backup/restore; two-device sync, conflicts, recovery and persistence errors verified end-to-end |
| UR-11 | Professional, polished UI with visible automation actions | PARTIAL / visual runtime review outstanding | Consistent design system; legible advanced and beginner flows; action-by-action progress; clear confirmations and errors; responsive layouts; no fake progress or false success |
| UR-12 | Free-first and phone-oriented workflow | Constraint, not a feature claim | Prefer free tiers and avoid mandatory paid services where feasible; do not require local phone builds; clearly identify unavoidable external credentials, quotas or hosting dependencies |
| UR-13 | Project memory and continuity | PARTIAL; this ledger is a tracking artifact, not implementation of a runtime memory system | Maintain architecture, decisions, requirements, P0–P3 backlog and evidence/checkpoints; distinguish requested, implemented, verified and blocked; never infer completion from plans |
| UR-14 | Future research candidates: Personal OS, UI/UX Pro Max, Firecrawl and Microsoft AI Agents for Beginners | FUTURE CANDIDATES, not confirmed release requirements | Evaluate separately after core functionality and the user’s existing requirements are addressed; do not silently substitute research for implementation |

### Immediate implementation priority
1. Audit the actual current branch source and navigation against UR-01 to UR-13; correct stale backlog statements when source evidence contradicts them.
2. Implement or explicitly scope the missing Notes + Timer feature (UR-06), because it was specifically requested and is not satisfied by workflow scheduling.
3. Audit Telegram capability and identify the real implementation gap (UR-07).
4. Continue browser-agent safety and observe/act/verify loop, then workflow execution and integration reliability.
5. Keep local inference and sync/deployment gaps visible; do not call the product complete until acceptance criteria and authorized verification are satisfied.

### Status vocabulary
- **NOT VERIFIED:** evidence is absent or insufficient; do not assume implemented.
- **PARTIAL:** some source implementation exists, but one or more acceptance criteria are missing or unverified.
- **BLOCKED:** a named external dependency or explicit decision prevents completion.
- **VERIFIED:** acceptance criteria have supporting source/runtime evidence recorded with paths, revision, and verification method.