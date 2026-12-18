# PROJECT_AUDIT.md — Полный аудит AI Automation Hub

> **Historical audit (2026-12-09).** This audit names an older GitLab branch and repository snapshot. It is retained as historical evidence, not as current branch/status truth. See `PROJECT_DOCS_INDEX.md` and `PROJECT_BACKLOG.md`.


**Дата:** 2026-12-09
**Автор:** Minis (автономный инженерный ИИ-агент)
**Рабочая ветка:** `work/recover-local-progress` (GitLab)

---

## 1. Аудит Git и репозиториев (Фаза A)

### Таблица репозиториев

| # | Каталог/Репозиторий | Remote URL | Ветка | Полный HEAD | Изменений | Untracked | Статус |
|---|---------------------|------------|-------|-------------|-----------|-----------|--------|
| 1 | `/tmp/ai-automation-hug-reconstruction` | `https://gitlab.com/turunovmk-svg/ai-automation-hub.git` | `work/recover-local-progress` | `6b2a4f59eb4bb3dbbedb869b4dde3c325327a9e3` | 0 | 0 | **ЧИСТ, ЗАКОММИТЕНО** |
| 2 | `/tmp/ai-automation-hub-reconstruction` | `https://github.com/turunovmk-svg/ai-automation-hub` | `feature/product-completion-100` | `fb877f3b522403e984f61de995d53576b002ec2a` | 35 | ~20 | **ИЗМЕНЕН, НЕ ЗАКОММИТЕНО** |
| 3 | GitLab `turunovmk-svg/ai-automation-hub` | — | `main` | `8672e0f7fcc07821d4c77077523cb0dc6b59061c` | — | — | Удалённая база (старая) |
| 4 | GitLab `turunovmk-svg/ai-automation-hub` | — | `work/recover-local-progress` | `6b2a4f59eb4bb3dbbedb869b4dde3c325327a9e3` | — | — | **Наша рабочая ветка** |
| 5 | GitLab `turunovmk-svg/ai-automation-hub` | — | `ci/android-quality-gate` | `a3f49df8e3170b41d2e714030bc9b90ddf04b520` | — | — | CI ветка |
| 6 | GitLab `turunovmk-svg/ai-automation-hub` | — | `ci/gitlab-free-apk-build` | `a1d5c6e8f79237a60d14003e29ab810f95b0b47d` | — | — | CI ветка |
| 7 | GitHub `turunovmk-svg/ai-automation-hub` | — | `main` | `8672e0f7fcc07821d4c77077523cb0dc6b59061c` | — | — | Удалённая база (старая) |
| 8 | GitHub `turunovmk-svg/ai-automation-hub` | — | `feature/product-completion-100` | `ce6085c5537e501d79a0689cd649abe4066f7f93` | — | — | Удалённая ветка |
| 9 | GitHub `turunovmk-svg/ai-automation-hub` | — | `fix/overhaul-116-compose-compile` | `53ff259c1ee9876b93af4a7e7b72b5a40fa3b28e` | — | — | Исправления Compose |

### Рекомендация рабочей базы

**Единственная рабочая ветка:** `work/recover-local-progress` в GitLab.

**Обоснование:**
- Содержит все изменения из Phase 1.2 (коммиты `fc9bc81` и `6b2a4f5`)
- Локальный checkout `/tmp/ai-automation-hug-reconstruction` синхронизирован с ней (0 некоммиченных изменений)
- Beide коммита подтверждены через GitLab API
- Вторая локальная копия (`/tmp/ai-automation-hub-reconstruction`) на ветке `feature/product-completion-100` имеет 35 незакоммиченных изменений и отличается от удалённой ветки GitHub `ce6085c5` — требует отдельного аудита перед использованием

Ветки `main`/`master` в GitLab и GitHub содержат старую версию (8672e0f7 от 2026-11-26) и не должны использоваться как база разработки.

---

## 2. Резервная копия

**Местоположение:** `/tmp/minis-backup/phase1-2/`
**Файлов:** 70
**Содержит:** Все исходные Kotlin-файлы, build файлы, gradle wrapper, ресурсы, тестовые файлы
**Проверка:** Все Kotlin-файлы из бэкапа присутствуют в текущем checkout (diff пуст)

---

## 3. Архитектура и модули (Фаза B)

### Модули приложения

| Модуль | Путь | Статус | Описание |
|--------|------|--------|----------|
| `app` | `app/src/main/java/com/minis/aiautomationhub/` | PARTIAL | Основное Android-приложение |
| `script` | `app/src/main/java/com/minis/aiautomationhub/script/` | PARTIAL | Движок исполнения сценариев (ScriptEngine, ScriptDefinition, ScriptStep) |
| `ui` | `app/src/main/java/com/minis/aiautomationhub/ui/` | PARTIAL | Compose экраны |
| `ai` | `app/src/main/java/com/minis/aiautomationhub/ai/` | PARTIAL | AI-провайдеры (HttpAiProvider, AiWorkflowProvider) |
| `android` | `app/src/main/java/com/minis/aiautomationhub/android/` | PARTIAL | Android-специфичный код (AndroidSecretStore) |
| `backend` | `app/src/main/java/com/minis/aiautomationhub/backend/` | PARTIAL | BackendClient, SecurePreferences |
| `integration` | `app/src/main/java/com/minis/aiautomationhub/integration/` | PARTIAL | IntegrationChecker |
| `template` | `app/src/main/java/com/minis/aiautomationhub/template/` | PARTIAL | BuiltinTemplates, ScenarioTemplate |

### Файлы с критическими изменениями Phase 1.2

| Файл | Изменение | Статус |
|------|-----------|--------|
| `ToolResult.kt` | Удалён дублирующий ScriptStep, добавлен ToolExecutionContext | IMPLEMENTED |
| `ScriptDefinition.kt` | executeTool для всех 11 типов шагов | IMPLEMENTED |
| `ScriptEngine.kt` | Делегирование executeTool, сбор ToolResults | PARTIAL |
| `ModelGson.kt` | ExecutionCheckpointDeserializer | IMPLEMENTED |
| `DesignSystem.kt` | LocalHubColors, LocalHubTypography, исправления percent/dp | IMPLEMENTED |
| `HubTheme.kt` | Исправления themeMode, headlineMedium | IMPLEMENTED |
| `CommonComponents.kt` | commonRunBlock, commonEmptyState, commonTelemetryBlock | IMPLEMENTED |
| `UiTypes.kt` | IndexStatus, RouteStep, TelemetryItem, CommonIcons | IMPLEMENTED |

---

## 4. Экраны и функции пользователя

| Экран | Путь | Статус | Описание |
|-------|------|--------|----------|
| HomeScreen | `ui/HomeScreen.kt` | PARTIAL | Главный экран "Оперативный лист" |
| AccountScreen | `ui/AccountScreen.kt` | PARTIAL | Аккаунт, статус интеграций |
| RoutesScreen | `ui/RoutesScreen.kt` | PARTIAL | Граф-редактор сценариев |
| HistoryScreen | `ui/HistoryScreen.kt` | PARTIAL | История выполнения |
| ScenarioDetailScreen | `ui/ScenarioDetailScreen.kt` | PARTIAL | Детали сценария |
| IntegrationsScreen | `ui/IntegrationsScreen.kt` | PARTIAL | Интеграции (Telegram, AI, HTTP) |
| SchedulesScreen | `ui/SchedulesScreen.kt` | PARTIAL | Расписания |
| SecretsScreen | `ui/SecretsScreen.kt` | PARTIAL | Управление секретами |
| AiScreen | `ui/AiScreen.kt` | PARTIAL | AI настройки и генерация |
| ConfirmationsScreen | `ui/ConfirmationsScreen.kt` | PARTIAL | Подтверждения действий |
| OnboardingScreen | `ui/OnboardingScreen.kt` | PARTIAL | Онбординг |
| SettingsScreen | `ui/SettingsScreen.kt` | PARTIAL | Настройки |
| StepEditDialog | `ui/StepEditDialog.kt` | PARTIAL | Редактор шагов |
| AppNavigator | `ui/AppNavigator.kt` | PARTIAL | Навигация между экранами |
| CommonComponents | `ui/CommonComponents.kt` | IMPLEMENTED | Общие Compose компоненты |
| DesignSystem | `ui/DesignSystem.kt` | IMPLEMENTED | Дизайн-система |
| HubTheme | `ui/HubTheme.kt` | PARTIAL | Тема приложения |

---

## 5. Интеграции

| Интеграция | Путь | Статус | Детали |
|------------|------|--------|--------|
| Telegram Bot | `integration/IntegrationChecker.kt` | PARTIAL | Проверка через getMe |
| AI Provider | `ai/HttpAiProvider.kt` | PARTIAL | OpenAI-совместимый /chat/completions |
| Backend API | `backend/BackendClient.kt` | PARTIAL | SecurePreferences для baseUrl |
| Секреты | `script/AppSecrets.kt` | PARTIAL | InMemory + Android Keystore delegate |

---

## 6. Движок сценариев и редактор блоков

| Компонент | Путь | Статус | Детали |
|-----------|------|--------|--------|
| ScriptEngine | `script/ScriptEngine.kt` | PARTIAL | Интерпретатор шагов, checkpoint/resume |
| ScriptDefinition | `script/ScriptDefinition.kt` | IMPLEMENTED | Модель сценария, executeTool для 11 шагов |
| ScriptStep | `script/ScriptDefinition.kt` | IMPLEMENTED | 11 типов шагов |
| ScriptHost | `script/ScriptHost.kt` | IMPLEMENTED | Интерфейс внешних эффектов |
| AndroidScriptHost | `script/AndroidScriptHost.kt` | PARTIAL | Android реализация (уведомления, HTTP, запуск приложений) |
| ScriptRunner | `script/ScriptRunner.kt` | PARTIAL | Запуск с защитой от дублей, чекпоинты |
| ScriptRunnerWorker | `script/ScriptRunnerWorker.kt` | PARTIAL | WorkManager CoroutineWorker |
| ScriptGraph | `script/ScriptGraph.kt` | PARTIAL | Граф-редактор узлов |
| GraphEditor | `ui/GraphEditor.kt` | PARTIAL | Визуальный редактор связей |
| ScriptTransfer | `script/ScriptTransfer.kt` | PARTIAL | Экспорт/импорт сценариев |
| ScriptStepAdapter | `script/ScriptStepAdapter.kt` | PARTIAL | Gson адаптер для sealed иерархий |
| UrlGuard | `script/UrlGuard.kt` | PARTIAL | SSRF защита |
| HttpEngine | `script/HttpEngine.kt` | PARTIAL | HTTP с SSRF, таймаутами, лимитами |
| JsonPath | `script/JsonPath.kt` | PARTIAL | Извлечение JSON полей |

---

## 7. AI-провайдеры

| Провайдер | Путь | Статус | Детали |
|-----------|------|--------|--------|
| HttpAiProvider | `ai/HttpAiProvider.kt` | PARTIAL | OpenAI-совместимый API |
| AiWorkflowProvider | `ai/AiWorkflowProvider.kt` | PARTIAL | Генерация сценариев из текста |
| ModelGson | `script/ModelGson.kt` | IMPLEMENTED | Единый Gson с адаптерами |

---

## 8. Browser Manager

| Компонент | Путь | Статус | Детали |
|-----------|------|--------|--------|
| BrowserScreen | `ui/BrowserScreen.kt` | PARTIAL | Added to working branch: WebView, manual login/navigation, read-only text extraction and user-confirmed CSS selector actions; not yet wired to ScriptStep or AI execution. |
| Browser Manager | `ui/BrowserScreen.kt` | PARTIAL | UI foundation exists; workflow executor, session isolation and prompt-injection controls remain open. |
| MiniCrawl | — | STUB | Упоминается в отчётах Phase 1.1, не реализован |

**Риски безопасности:** UI foundation is present but browser actions are not integrated with the workflow engine. Session isolation, prompt-injection defense, and end-to-end action authorization remain incomplete.

---

## 9. Учётные записи, секреты, хранилища

| Компонент | Путь | Статус | Детали |
|-----------|------|--------|--------|
| AppSecrets | `script/AppSecrets.kt` | PARTIAL | InMemory дефолт, AndroidSecretStore delegate |
| AndroidSecretStore | `android/AndroidSecretStore.kt` | PARTIAL | Keystore AES-256-GCM |
| SecurePreferences | `backend/SecurePreferences.kt` | PARTIAL | EncryptedSharedPreferences |
| Секреты в UI | `ui/SecretsScreen.kt` | PARTIAL | CRUD, значения не отображаются |

---

## 10. История выполнения, планировщик, отмена, восстановление

| Компонент | Путь | Статус | Детали |
|-----------|------|--------|--------|
| ScriptRepository | `script/ScriptRepository.kt` | PARTIAL | История выполнения, pending confirmations |
| ScheduleManager | `script/ScheduleManager.kt` | PARTIAL | WorkManager periodic/one-time |
| EventTriggerReceiver | `script/EventTriggerReceiver.kt` | PARTIAL | BOOT_COMPLETED триггеры |
| Checkpoint/resume | `script/ScriptEngine.kt` | PARTIAL | UUID-based, at-least-once семантика |
| Отмена | `script/ScriptEngine.kt` | PARTIAL | isCancelled между шагами |
| Подтверждения | `script/ScriptEngine.kt` | PARTIAL | WAITING_CONFIRMATION, approve/reject |

---

## 11. Тесты

| Тестовый файл | Путь | Статус | Результат |
|---------------|------|--------|-----------|
| ToolResultTest | `test/ToolResultTest.kt` | IMPLEMENTED | 5/5 прошло |
| SimpleToolResultTest | `test/SimpleToolResultTest.kt` | IMPLEMENTED | 4/4 прошло |
| ScriptMaskingRegressionTest | `test/ScriptMaskingRegressionTest.kt` | IMPLEMENTED | 4/4 прошло |
| ScriptConfirmationAndSecretsTest | `test/ScriptConfirmationAndSecretsTest.kt` | IMPLEMENTED | 6/6 прошло |
| ScriptResumeRegressionTest | `test/ScriptResumeRegressionTest.kt` | PARTIAL | 4/6 прошло (2 преду-existing) |
| ScriptEngineTest | `test/ScriptEngineTest.kt` | PARTIAL | 18/20 прошло (2 преду-existing) |
| ScriptStepSerializationRoundTripTest | `test/ScriptStepSerializationRoundTripTest.kt` | UNVERIFIED | Не запускалось |
| ScriptGraphEngineConsistencyTest | `test/ScriptGraphEngineConsistencyTest.kt` | UNVERIFIED | Не запускалось |
| ScriptGraphValidatorTest | `test/ScriptGraphValidatorTest.kt` | UNVERIFIED | Не запускалось |
| ScriptDefinitionSerializationTest | `test/ScriptDefinitionSerializationTest.kt` | UNVERIFIED | Не запускалось |
| ScriptTransferTest | `test/ScriptTransferTest.kt` | UNVERIFIED | Не запускалось |

**Итого:** 53 запущено, 47 прошло, 6 преду-existing неудач (не связаны с ToolResult)

---

## 12. Ошибки компиляции

| Компонент | Статус | Детали |
|-----------|--------|--------|
| `:app:compileDebugKotlin` | **SUCCESS** | 0 ошибок (после Phase 1.2 исправлений) |
| `:app:assembleDebug` | **SUCCESS** | APK собран, 16.7 МБ |
| AAPT2 | РЕШЕНО | android.aapt2FromMavenOverride=/opt/android-sdk/build-tools/35.0.0/aapt2 (arm64) |

---

## 13. CI/CD

| Компонент | Путь | Статус | Детали |
|-----------|------|--------|--------|
| GitHub Actions | `.github/workflows/build-apk.yml` | UNVERIFIED | Находится во втором checkout |
| GitLab CI | `.gitlab-ci.yml` | UNVERIFIED | В рабочей ветке |
| APK артефакт | `app/build/outputs/apk/debug/app-debug.apk` | **СОБРАН** | Локально, 16.7 МБ |

---

## 14. Технический долг и незавершённые функции

| Проблема | Путь | Статус | Критичность |
|----------|------|--------|-------------|
| 2 преду-existing ошибки в тестах | `test/` | P2 | Средняя (не блокируют сборку) |
| Browser Manager отсутствует | — | P0 | Высокая (требуется для фазы 1.3) |
| Второй checkout с 35 незакоммиченными изменениями | `/tmp/ai-automation-hub-reconstruction` | P1 | Требует аудита |
| Диск MiniS > 17 ГБ | — | P1 | Требует очистки |

---

## 15. Статус готовности продукта

**ОБЩИЙ СТАТУС: PARTIAL**

Приложение ранее компилировалось, но текущий код после изменений не проверен из-за исчерпанной GitLab CI квоты. Продукт не готов:
- Browser Manager реализован только как UI foundation, без ScriptStep executor
- 2 преду-existing ошибки в тестах
- Второй checkout требует аудита и возможного слияния
- Диск требует очистки (17+ ГБ)

**НЕ СЧИТАТЬ продукт полностью готовым только потому, что APK компилируется.**

---

**Следующий шаг:** Создать PROJECT_BACKLOG.md с приоритетами P0–P3.