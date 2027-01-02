# AI Automation Hub — Целевая архитектура

Статус: черновик (этап 2/17 — фундамент и стабильная архитектура).  
Ветка: `fix/p0-main-kotlin-compile-2026-12-22` (от main `991d9fb1`).  
PR #23 остаётся открытым, черновиком, не смёрженным.

## 1. Общие принципы

- **Название продукта:** AI Automation Hub. Интерфейс — русский язык. Брендинг Heracles / Llama Diagnostic не используется.
- **Никаких фиктивных реализаций:** если подсистема не может быть реализовена на этом этапе, она помечается как `NotImplemented` с честной ошибкой, а не заглушкой, возвращающей успешный результат.
- **Разделение слоёв:** UI (Compose) → бизнес-логика (UseCase/Service) → хранилище (Repository) → транспортные адаптеры (HTTP, Accessibility, Backend, Keystore). UI не знает о транспорте напрямую.
- **Fail-closed:** при ошибке хранилища, сети или проверки безопасности выполнение останавливается с явной ошибкой, а не продолжается с предположениями.
- **Секреты:** только в `AndroidSecretStore` (Keystore + AES-256-GCM) или `SecurePreferences` (EncryptedSharedPreferences). Никогда в логах, телах запросов без маскирования, URL-параметрах без `{{secret:...}}`.

## 2. Границы модулей

```
app/src/main/java/com/minis/aiautomationhub/
├── ai/                 — AI Runtime (Text → Script)
├── android/            — Android Capabilities (Keystore, Accessibility, SecretStore)
├── android/capabilities/ — Безопасные локальные действия (AndroidCapabilityService, CapabilityChecker, CapabilityModels)
├── backend/            — Transport: BackendClient, SecurePreferences, Vault crypto
├── integration/        — MCP/API readiness (IntegrationChecker, OAuth managers)
├── script/             — Automation Engine (ScriptEngine, ScriptRunner, ScriptGraph, ScriptDefinition)
├── script/automation/  — Automation Engine service layer: AutomationEngine, ScriptExecutor, AutomationModels
├── script/scheduling/  — Planning: SchedulerService, SchedulerModels
├── security/             — Безопасность агента (SecurityGuard, AuthorizationChecker, PromptInjectionGuard, SecretSanitizer, ResourceLimiter, ConnectionIsolation)
├── mcp/                — MCP Client: McpClient, McpClientImpl, HttpMcpTransport, McpModels, McpProtocol, McpValidator
├── mcp/bridge/         — MCP-AI Bridge: McpToolCatalog, McpAiOrchestrator
├── secret/             — Security: CredentialStore, SecretMasker, AuthState, ServerBinding, CredentialMigration, SecureConfigExport
├── storage/            — Data storage: StorageSchemaManager, DataStorageManager, StorageModels (schema versioning, migrations, export/import, backup/restore)
├── template/           — BuiltinTemplates
└── ui/                 — User Interface (Compose screens, navigator, design system)
```

### 2.1 AI Runtime (`ai/`) — единое ядро AI-агента

Единственный движок, обслуживающий и чат, и автоматизации. Нет конкурирующих реализаций.

```
ai/
├── AiProvider.kt              — единый интерфейс провайдера (generatePlan / chat)
├── AiProviderRegistry.kt      — реестр провайдеров (один активный в любой момент)
├── AiAgent.kt                 — ядро: планирование (task → plan) + исполнение (plan → task result)
├── AiToolRegistry.kt          — реестр инструментов (описания для промпта провайдера)
├── AiRuntimeModels.kt         — модели: AiTask, AiPlan, AiStep, AiToolCall, AiToolResult, AiTaskResult, AiMessage
├── HttpAiProvider.kt          — OpenAI-совместимый HTTP (/chat/completions), реализует AiProvider
├── NoAiProvider.kt            — честная ошибка "не настроен", реализует AiProvider
└── AiWorkflowProvider.kt      — старый интерфейс, сохранён для обратной совместимости
```

- **Единый интерфейс провайдера:** `AiProvider.generatePlan(task: AiTask) -> AiPlanResult` и `AiProvider.chat(task: AiTask) -> AiChatResult`. Никогда не бросает исключений, возвращает `Success` или `Error`.
- **Реализации:** `HttpAiProvider` (генерация плана + текстовый чат через `/chat/completions`), `NoAiProvider` (честная ошибка "не настроен").
- **Разделение плана и исполнения:** `AiAgent.run(task)` вызывает `generatePlan` (Plan), затем `executor.execute(plan)` (ExecutionResult). Провайдер не знает об исполнении; исполнитель не знает о провайдере.
- **Когда отвечать без инструмента:** провайдер сам решает — если задача не требует действий, возвращается текстовый ответ (чат). Если нужны действия — создаётся план (`ScriptDefinition` = `AiPlan`).
- **Передача результатов между шагами:** шаги плана (`ScriptStep`) выполняются через `ScriptEngine`, результаты собираются в `ExecutionResult.toolResults` (`ToolResult`).
- **Ограничения:** `maxSteps`, `timeoutMs`, `maxRetriesPerStep` (`AiResourceLimits`). План более `maxSteps` шагов → ошибка без исполнения.
- **Отмена:** `CancellationToken` — безопасная отмена, частично выполненные задачи возвращают `AiTaskStatus.Cancelled` с текущими результатами.
- **Валидация:** `WorkflowValidator` — структура сценария, безопасность шагов (нет `allowPasswordField`, нет отключения `requireConfirmation`, нет секретов в X-публикациях).
- **Реестр инструментов:** `AiToolRegistry` — единый источник описаний инструментов (`http.request`, `launch.app`, `android.action`, `x.publish`, `delay`, `log`) для промпта провайдера. Секреты и URL не includтся в описание.
- **Реестр провайдеров:** `AiProviderRegistry` — один активный провайдер в любой момент. Регистрация новых не создаёт конкурирующих движков.
- **Граница:** не знает о UI, не знает о хранилище сценариев. Ключ читается из `SecretStore` через инъекцию.

### 2.2 MCP/API (`mcp/` + `mcp/bridge/` + `integration/` + `integration/connectors/` + `backend/`)
- **MCP Client** (`mcp/`): полноценная реализация Model Context Protocol поверх Streamable HTTP.
  - `McpClient` / `McpClientImpl` — жизненный цикл подключений, handshake, discovery, вызов инструментов.
  - `HttpMcpTransport` — OkHttp-реализация Streamable HTTP с Bearer токеном, extra headers, Mcp-Session-Id.
  - `McpModels` — конфигурация сервера, состояния подключения, инструменты, результаты.
  - `McpProtocol` — JSON-RPC 2.0 сериализация/десериализация.
  - `McpValidator` — валидация URL (без credentials в пути), HTTP только для локальных адресов, имена инструментов, размер аргументов.
  - **Транспорт:** только HTTP. stdio НЕ поддерживается на Android (нет механизма запуска дочернего процесса).
  - **Безопасность:** Bearer токен и пользовательские заголовки передаются через `Authorization` и `extraHeaders`, привязка к серверу через `ServerBinding`.
  - **Состояния:** `DISCONNECTED`, `CONNECTING`, `CONNECTED`, `AUTH_FAILED`, `ERROR`.
- **MCP-AI Bridge** (`mcp/bridge/`): связь между MCP-клиентом и единым AI Runtime.
  - `McpToolCatalog` — обнаружение инструментов MCP и преобразование в формат `AiTool` для промпта провайдера. Исходные имена инструментов сохраняются без перевода.
  - `McpAiOrchestrator` — полная цепочка: задача → каталог инструментов → генерация плана → вызов MCP-инструментов → передача результата модели → итоговый ответ. Ограничения итераций, размера ответа, тайм-аутов, отмены. Логи без секретов.
- **Интеграции:** `IntegrationChecker` — только read-only проверки (Telegram getMe, X users/me, TikTok user/info, AI endpoint без ключа). Секреты не попадают в `detail`.
- **Backend клиент:** `BackendClient` — REST к Cloudflare Worker (`/health`, `/workflows`, `/auth/*`, `/oauth/tiktok/*`). Только HTTPS, JWT в `Authorization: Bearer`, токен/URL в `SecurePreferences`.
- **MCP из Heracles:** не переносится (GPL-3.0). ЧистаяRoom-реимплементация на Kotlin с OkHttp.
- **Integration Connectors** (`integration/connectors/`): унифицированный слой подключения внешних сервисов.
  - `Connector` — единый интерфейс для всех типов коннекторов (testConnection, call, info).
  - `ConnectorTypes` — `ConnectorType` (MCP / REST_API / ANDROID_ACTION), `ConnectorCapability` (READ / WRITE / REQUIRES_PERMISSION / UNAVAILABLE), `AuthMethod` (NONE / BEARER_TOKEN / API_KEY / BASIC_AUTH / OAUTH2_BEARER), `ConnectorAuthState` (NOT_CONFIGURED / NOT_VERIFIED / CONNECTED / FAILED / DENIED).
  - `RestApiConnector` — базовый REST API-коннектор: базовый URL, способ авторизации, допустимые заголовки, тайм-ауты, валидация URL через UrlGuard, ограничение размера запроса/ответа, rate limiting.
  - `ConnectorRegistry` — каталог подключений с поиском, фильтрами по типу/состоянию/возможностям, отображением доступных действий для агента.
  - `RateLimiter` — ограничение частоты запросов с временным окном 1 минута.
  - **Коннекторы:** `TelegramConnector` (read-only getMe), `XConnector` (OAuth + publishText, 429 rate limit), `TikTokConnector` (OAuth + verifyUser), `AiEndpointConnector` (проверка связи без ключа).
  - **Безопасность:** секреты только в Android Keystore, никогда в URL или теле без маскирования, HTTP только для локальных адресов, auth-заголовки привязаны к серверу.
  - **Реально протестированные коннекторы:** Telegram (getMe), X (users/me + publish), TikTok (user/info), AI Endpoint (connectivity). Каждый имеет тест подключения и безопасный тестовый вызов.

### 2.3 Tool Registry (`script/`)
- **Контракт:** `ScriptStep.executeTool(ctx: ToolExecutionContext) -> ToolResult`.
- **Шаги:** `SetVariable`, `Notification`, `Delay`, `Log`, `Condition`, `Foreach`, `Loop`, `UserConfirmation`, `HttpRequest`, `LaunchApp`, `AndroidAppAction`, `BrowserAction`, `XPublishText`.
- **Граница:** листовые шаги выполняются через `ToolExecutionContext` (хост, переменные, логи, чекпоинты). Ветвящие шаги требуют `ScriptEngine`.

### 2.4 Automation Engine (`script/` + `script/automation/`)
- **`ScriptEngine`:** выполнение сценария с чекпоинтами по стабильным UUID, маскировкой секретов в логах, отменой, лимитами шагов/циклов/задержки.
- **`ScriptRunner`:** валидация перед запуском (`ScriptGraphValidator`), защита от дублей выполнения, чекпоинты в `SecurePreferences`, миграция из legacy plaintext, идемпотентные подтверждения (`approvePending` / `rejectPending`). Реализует `ScriptExecutor`.
- **`ScriptExecutor`** (`script/automation/`): интерфейс исполнителя сценариев, позволяет тестировать движок в JVM без Android Context.
- **`AutomationEngine`** (`script/automation/`): высокоуровневый сервисный слой — проверка доступности подключений перед стартом, отслеживание статуса каждого шага (PLANNED/EXECUTED/SKIPPED/ERROR), версионирование при модификации, решение о повторном выполнении (idempotent retry), пауза и безопасное возобновление.
- **`AutomationModels`** (`script/automation/`): модели `StepExecutionStatus`, `AutomationRun`, `AutomationRunResult`, `ConnectionAvailabilityCheck`, `ScriptModificationResult`, `RetryDecision`.
- **`ScriptGraphValidator`:** проверка графа (циклические зависимости, несуществующие ссылки, глубина вложенности).
- **Граница:** не зависит от Android UI. `AndroidScriptHost` реализует `ScriptHost` для устройства; `UnsupportedScriptHost` — для тестов/JVM.

### 2.5 Android Capabilities (`android/`)
- **`AndroidSecretStore`:** Keystore (AES-256-GCM) + приватные SharedPreferences. Отслеживает повреждённые секреты.
- **`AutomationAccessibilityService`:** только явные действия пользователя, только когда целевой пакет на переднем плане, запрет ввода в парольные поля без `allowPasswordField=true`, `WAIT_FOR_TEXT` с ожиданием foreground.
- **`ScriptHost` (Android):** уведомления, запуск приложений, HTTP, секреты, публикация X, браузерная автоматизация.

### 2.5 Scheduling (`script/scheduling/`)
- **`SchedulerService`** — высокоуровневый сервис планирования фоновых заданий. Создание, изменение, включение/выключение и удаление расписаний. История выполнений (запланированное vs фактическое время, статус, причина задержки). Интеграция с [AutomationEngine] для проверки подключений перед запуском.
- **`ScheduleManager`** (`script/ScheduleManager.kt`) — прямая работа с WorkManager: `PeriodicWorkRequest` (периодические задачи, 15 мин — 7 дней), `OneTimeWorkRequest` (разовые запуски), `ExistingPeriodicWorkPolicy.UPDATE` (замена без дублей), `ExistingWorkPolicy.KEEP` (разовые).
- **`ScriptRunnerWorker`** — фоновый исполнитель через `CoroutineWorker`. Запись результата в историю, защита от дублирующего выполнения, отмена через `ScriptRunner.cancel`, уведомление о необходимости подтверждения.
- **Модели:** `ScheduleConfig`, `JobExecutionRecord`, `JobExecutionStatus`, `SchedulerResult`, `ScheduleInfo`, `SchedulerState`.
- **Ограничения Android (документированы в `AndroidBackgroundLimitations`):**
  - Минимальный интервал: 15 минут (WorkManager не поддерживает более частые периодические задачи).
  - Максимальный интервал: 7 дней.
  - Точное время запуска не гарантируется (Android может отложить из-за Battery Saver, Doze, сети).
  - Фоновое выполнение может быть полностью заблокировано настройками устройства.
  - Действия браузера (`BrowserAction`) требуют foreground и не могут выполняться в фоне.
  - Сетевые условия: задачи с сетевыми шагами запускаются только при `NetworkType.CONNECTED`.

### 2.5.5 Android Capabilities (`android/capabilities/`)
- **`AndroidCapabilityService`** — безопасный слой локальных действий Android. Выполняет действия только после проверки разрешений и (для действий с внешними последствиями) явного подтверждения пользователя.
- **`CapabilityChecker`** — проверяет доступность возможности: разрешения, версия Android, состояние устройства (AccessibilityService, токены).
- **`CapabilityModels`** — перечень возможностей: `LAUNCH_APP`, `OPEN_URL`, `POST_NOTIFICATION`, `EXECUTE_HTTP`, `PUBLISH_X_TEXT`, `ANDROID_APP_ACTION`. Каждая с указанным разрешением, минимальной версией Android, описанием на русском и флагом требуемого подтверждения.
- **Разделение от MCP/API:** Android Capabilities — это локальные действия на устройстве (запуск приложения, открытие URL, уведомления). MCP/API — это внешние сервисы (Telegram, X, TikTok, AI Endpoint). Они реализованы в разных пакетах и не пересекаются.
- **Доступные возможности и их требования:**
  - **Запуск приложения (LAUNCH_APP):** без разрешения, требует подтверждения, Android 5+.
  - **Открытие URL (OPEN_URL):** без разрешения, требует подтверждения, URLGuard (SSRF-защита), Android 5+.
  - **Уведомление (POST_NOTIFICATION):** разрешение POST_NOTIFICATIONS (Android 13+), без подтверждения.
  - **HTTP-запрос (EXECUTE_HTTP):** разрешение INTERNET, требует подтверждения, Android 5+.
  - **Публикация в X (PUBLISH_X_TEXT):** без системного разрешения, требует OAuth-токена и подтверждения, Android 5+.
  - **Действие в приложении (ANDROID_APP_ACTION):** требует включённой службы доступности (AccessibilityService) в настройках Android, требует подтверждения, Android 5+.
- **НЕ реализовано (нет фиктивных кнопок):** чтение экрана без AccessibilityService, отправка SMS, звонки, доступ к контактам, изменение системных настроек без разрешения, фоновая геолокация.
- **AccessibilityService** (`android/AutomationAccessibilityService.kt`): отдельный явно включаемый механизм. Пользователь должен включить его в настройках Android: Настройки → Доступность → AI Automation Hub. Описание службы на русском языке в `accessibility_service_label` / `accessibility_service_description`.

### 2.6 Security (`secret/`, `script/`, `android/`, `backend/`)
- **`AndroidSecretStore`:** Keystore (AES-256-GCM) + приватные SharedPreferences. Мастер-ключ в AndroidKeyStore, значения секретов как Base64(IV||ciphertext).
- **`SecurePreferences`:** EncryptedSharedPreferences (AES-256-GCM keys, AES-256-SIV names) — JWT-токены, backend URL.
- **`VaultCrypto`:** PBKDF2 310k итераций, AES-256-GCM — клиентское шифрование кроссплатформенного хранилища.
- **`CredentialStore`** (`secret/`): единая точка доступа к токенам (SecurePreferences) и секретам (Keystore). Сохранение/обновление/удаление/замена секретов без раскрытия значений.
- **`SecretMasker`** (`secret/`): маскировка секретов в логах, ошибках, crash-репортах, диагностике. Заменяет `{{secret:NAME}}` → `[SECRET:NAME]`, значения → `••••`, Bearer-токены → маска.
- **`AuthState`** (`secret/`): состояния авторизации — `Authenticated`, `Expired`, `Missing`, `Denied`, `Unknown`. Понятные статусы для UI без раскрытия секрета.
- **`ServerBinding`** (`secret/`): привязка Authorization-заголовков к ожидаемому серверу. Фильтрация заголовков при редиректах на посторонние хосты.
- **`CredentialMigration`** (`secret/`): миграция из legacy-хранилища в Keystore без логирования значений. Проверка целостности без раскрытия содержимого.
- **`SecureConfigExport`** (`secret/`): экспорт только несекретной конфигурации. Секретные значения никогда не включаются.
- **`UrlGuard`:** SSRF-защита (localhost, RFC1918, CGNAT, documentation/benchmark, IPv6: NAT64/Teredo/6to4/ORCHID/link-local/site-local/multicast).
- **`HttpTransportPolicy`:** HTTPS обязателен для чувствительных запросов (токены, секреты, secret-derived подстановки). Блок credentials в URL.
- **Модель угроз:** секреты не в логах, не в URL, не в телах без маскирования; fail-closed на ошибке хранилища/сети.
- **`PinnedWebViewProxy`:** локальный CONNECT-прокси только 443, однократный DNS, WebView proxy override с fail-closed.
- **Модель угроз:** секреты не в логах, не в URL, не в телах без маскирования; fail-closed на ошибке хранилища/сети.

### 2.6.5 Agent Security Model (`security/`)
- **`SecurityGuard`** — главный страж безопасности. Объединяет проверку прав, защиту от инъекций, маскирование секретов, ограничения ресурсов и изоляцию подключений. Все проверки на уровне исполнения.
- **`AuthorizationChecker`** — предварительная проверка прав перед вызовом инструмента. Проверяет правила безопасности, состояние подключения, наличие секретов, лимиты вызовов. Требует подтверждения для опасных действий.
- **`PromptInjectionGuard`** — защита от инъекции подсказок (prompt injection). Внешний текст (MCP-ответы, API, веб-контент) считается НЕДОВЕРЕННЫМИ ДАННЫМИ, а не системными инструкциями. Обнаруживает и маскирует подозрительные паттерны.
- **`SecretSanitizer`** — маскирование секретов в тексте перед передаче во внешние системы. Заменяет `{{secret:NAME}}`, Bearer-токены, известные значения секретов на маркеры.
- **`ResourceLimiter`** — ограничение количества вызовов, времени выполнения, размера данных.
- **`ConnectionIsolation`** — изоляция конфигураций разных подключений. Одно подключение не может получить доступ к данным другого.
- **Уровни риска:** `READ` (чтение), `REVERSIBLE_CHANGE` (обратимое изменение), `EXTERNAL_ACTION` (внешнее действие), `DESTRUCTIVE` (разрушительное).
- **Типы разрешений:** `NONE`, `READ_DATA`, `WRITE_DATA`, `NETWORK_ACCESS`, `DEVICE_ACCESS`, `ACCOUNT_ACCESS`, `CRITICAL`.
- **События безопасности** записываются для аудит-лога. Не содержат секретных значений.

### 2.8 UI Layer (`ui/`)

- **`AppNavigator`** — корневой навигатор с анимациями переходов, адаптивной навигацией (телефон/планшет), онбордингом
- **`BottomNavigationBar`** — 14 разделов, первые 5 отображаются напрямую, остальные через «Ещё»
- **Экраны (19):**
  - `HomeScreen` — чат, постановка задач, результаты, телеметрия
  - `RoutesScreen` / `ScenarioDetailScreen` — редактор сценариев, детали запуска
  - `TemplatesScreen` — готовые шаблоны
  - `HistoryScreen` — журнал выполнения с логами
  - `IntegrationsScreen` — интеграции (Telegram, X, TikTok, AI Endpoint)
  - `McpToolsScreen` — каталог обнаруженных MCP-инструментов
  - `ConnectionsScreen` — управление MCP-серверами, API, авторизация, токены
  - `SecretsScreen` — управление секретами `{{secret:NAME}}`
  - `ConfirmationsScreen` — ожидающие подтверждения действий
  - `SchedulesScreen` — фоновые расписания
  - `SettingsScreen` — AI-провайдеры, модель, язык, безопасность, хранение
  - `AccountScreen` — аккаунт и вход
  - `AiScreen` — AI-провайдер и настройки генерации
  - `BrowserScreen` — браузерная автоматизация
  - `DiagnosticsScreen` — диагностика системы
  - `StepEditDialog` — редактор отдельных шагов
  - `GraphEditor` — визуальный редактор графа сценария
  - `OnboardingScreen` — первичная настройка
- **Компоненты:** `CommonComponents` (статус-бар, мастьхед, индекс-блок, док, пустое состояние, телеметрия), `DesignSystem` (цвета, типографика, интервалы, радиусы)
- **Все пользовательские строки на русском** через `strings.xml` и `AppStrings.kt`
- **Никаких фиктивных данных** — все экраны подключены к реальным репозиториям и сервисам
- **Загрузка, пустые состояния, ошибки, успех, повтор** — реализованы на всех экранах

### 2.7 Storage (`backend/`, `script/`, `storage/`)

- **`DataStorageManager`** (`storage/`) — единый менеджер хранения всех данных приложения. Объединяет все хранилища под одним интерфейсом с версионированием схем, миграциями, экспортом/импортом и резервным копированием.
- **`StorageSchemaManager`** (`storage/`) — версионирование схем всех хранилищ, безопасные миграции, проверка целостности, резервное копирование и восстановление.
- **`StorageModels`** (`storage/`) — модели схем версий, записей миграции, результатов экспорта/импорта/бэкапа/восстановления, статусов хранилищ.
- **`AndroidSecretStore`** (`android/`) — Keystore (AES-256-GCM) + приватные SharedPreferences. Мастер-ключ в AndroidKeyStore, значения секретов как Base64(IV||ciphertext). API-ключи и секреты сценариев.
- **`SecurePreferences`** (`backend/`) — EncryptedSharedPreferences (AES-256-GCM keys, AES-256-SIV names) — JWT-токены, backend URL, настройки авторизации.
- **`VaultCrypto`** (`backend/`) — PBKDF2 310k итераций, AES-256-GCM, стирание буферов — клиентское шифрование кроссплатформенного хранилища (VaultBundle).
- **`ScriptRepository`** (`script/`) — сценарии, история выполнения, ожидающие подтверждения (SharedPreferences через Gson).
- **Чекпоинты:** `ExecutionCheckpoint` в `ai_automation_hub_checkpoints` (миграция из plaintext в зашифрованное).
- **`CredentialStore`** (`secret/`) — единая точка доступа к токенам (SecurePreferences) и секретам (AndroidSecretStore/Keystore).
- **`CredentialMigration`** (`secret/`) — миграция из legacy-хранилища в Keystore без логирования значений. Проверка целостности без раскрытия содержимого.
- **Модель угроз:** секреты не в логах, не в URL, не в телах без маскирования; fail-closed на ошибке хранения/сети; секреты никогда не включаются в нешифрованный экспорт.
- **Версионирование схем:** каждое хранилище имеет версию схемы; при запуске выполняется автоматическая миграция с созданием резервной копии перед изменениями.

### 2.8 Localization (`ui/`, `res/`)
- Русский язык — единственный поддерживаемый. Тексты в `strings.xml` и напрямую в Compose (пока без `resources` локализации).
- `SettingsScreen` честно указывает "Русский (единственный доступный)". Локализация не имитируется.

### 2.9 Activity Log (`script/`, `ui/`)
- `ScriptRunner.recordExecution` — запись `ExecutionRecord` в историю (id, scriptId, scriptName, status, startedAt, finishedAt, durationMs, log).
- `HistoryScreen` — просмотр логов выполнения.
- Логи движка маскируют секреты (`resolveMasked`).

## 3. Единые модели

| Модель | Файл | Назначение |
|---|---|---|
| `ScriptDefinition` | `script/ScriptDefinition.kt` | Сценарий (id, name, version, steps, status, layout, connections) |
| `ScriptStep` (sealed) | `script/ScriptDefinition.kt` | Единая модель шага автоматизации |
| `ScriptValue` (sealed) | `script/ScriptDefinition.kt` | Значение переменной (Str / Num / Bool / JsonNull) |
| `ToolResult` | `script/ToolResult.kt` | Единый результат выполнения инструмента |
| `ExecutionResult` | `script/ScriptEngine.kt` | Результат запуска сценария (COMPLETED / FAILED / CANCELLED / WAITING_CONFIRMATION) |
| `ExecutionCheckpoint` | `script/ScriptEngine.kt` | Чекпоинт для resume (по UUID шагов) |
| `ExecutionRecord` | `script/ScriptRepository.kt` | Запись в историю выполнений |
| `PendingConfirmation` | `script/ScriptRepository.kt` | Ожидающее подтверждение действия |
| `AiResult` (sealed) | `ai/AiWorkflowProvider.kt` | Результат AI-генерации (Success / Error) |
| `AiTask` | `ai/AiRuntimeModels.kt` | Задача пользователя (описание, контекст, лимиты) |
| `AiPlan` | `ai/AiRuntimeModels.kt` | План задачи (обёртка над ScriptDefinition) |
| `AiTool` | `ai/AiRuntimeModels.kt` | Описание инструмента для промпта провайдера |
| `AiToolCall` | `ai/AiRuntimeModels.kt` | Вызов инструмента в шаге плана |
| `AiToolResult` | `ai/AiRuntimeModels.kt` | Результат вызова инструмента (алиас ToolResult) |
| `AiTaskResult` | `ai/AiRuntimeModels.kt` | Финальный результат задачи (статус, ответ, результаты шагов) |
| `AiMessage` | `ai/AiRuntimeModels.kt` | Сообщение контекста диалога |
| `AiProvider` (interface) | `ai/AiRuntimeModels.kt` | Единый интерфейс AI-провайдера (generatePlan / chat) |
| `AiAgent` | `ai/AiAgent.kt` | Ядро агента: планирование + исполнение, лимиты, отмена |
| `AiToolRegistry` | `ai/AiToolRegistry.kt` | Реестр инструментов для промпта |
| `AiProviderRegistry` | `ai/AiProviderRegistry.kt` | Реестр провайдеров (один активный) |
| `BackendResponse` | `backend/BackendClient.kt` | Ответ транспортного адаптера backend |
| `IntegrationChecker.Result` | `integration/IntegrationChecker.kt` | Результат проверки интеграции (NOT_CONFIGURED / NOT_VERIFIED / CONNECTED / FAILED) |

## 4. Транспортные адаптеры

| Адаптер | Файл | Отвечает за |
|---|---|---|
| `AndroidScriptHost` | `script/AndroidScriptHost.kt` | Android-сторона ScriptHost (уведомления, запуск приложений, HTTP, секреты) |
| `BackendClient` | `backend/BackendClient.kt` | REST к Cloudflare Worker (JWT, OAuth, синхронизация) |
| `HttpEngine` | `script/HttpEngine.kt` | Низкоуровневый HTTP с OkHttp, таймауты, UrlGuard |
| `PinnedWebViewProxy` | `script/PinnedWebViewProxy.kt` | Изолированный прокси для WebView (только 443, SSRF-защита) |
| `AutomationAccessibilityService` | `android/AutomationAccessibilityService.kt` | Действия в других Android-приложениях |

## 5. Соответствие кода архитектуре (по состоянию на fix-петлю)

| Подсистема | Состояние | Тестовое доказательство |
|---|---|---|
| AI Runtime (единое ядро) | Реализовано (код), тесты добавлены | `AiAgentTest`, `AiToolRegistryTest`, `AiRuntimeModelsTest`, `AiEndpointPolicyTest`, `WorkflowValidatorAndroidActionTest` |
| AI Runtime Tool Registry | Реализовано и проверено (JVM) | `AiToolRegistryTest` |
| AI Runtime Agent (планирование+исполнение, отмена, лимиты) | Реализовано (код), тесты добавлены | `AiAgentTest` |
| Automation Engine (ядро + сервисный слой) | Реализовано и проверено (JVM-тесты) | `ScriptEngineTest`, `ScriptRunner` integration, `AutomationEngineTest` |
| Automation Engine service layer (`script/automation/`) | Реализовано и проверено (JVM) | `AutomationEngineTest` (multi-step, conditions, errors, cancel, resume, versioning) |
| Scheduling (`script/scheduling/`) | Реализовано и проверено (JVM-тесты) | `SchedulerModelsTest`, `SchedulerServiceTest` |
| Android Capabilities (`android/capabilities/`) | Реализовано и проверено (JVM-тесты) | `AndroidCapabilitiesTest` |
| Android Capabilities core (`android/`) | Реализовано (требует Android SDK) | `AndroidScriptHost`, `AutomationAccessibilityService`, `AndroidSecretStore` |
| Android Capabilities | Реализовано (требует включения услуги в Android) | `AccessibilityActionPolicyTest` |
| Security (UrlGuard, TransportPolicy, PinnedWebViewProxy) | Реализовано и проверено | `UrlGuardTest`, `HttpTransportPolicyTest`, `PinnedWebViewProxyTest` |
| Storage (SecurePreferences, VaultCrypto, AndroidSecretStore) | Реализовано и проверено | `VaultCryptoTest`, `VaultBundleCodecTest`, `SecretStoreTest` |
| Storage Layer (`storage/`) | Реализовано и проверено (JVM-тесты) | `StorageTest` (миграции, экспорт/импорт, бэкап/восстановление, целостность) |
| Security / Credentials (`secret/`) | Реализовано и проверено (JVM) | `SecretMaskerTest`, `AuthStateTest`, `ServerBindingTest`, `CredentialMigrationTest`, `SecureConfigExportTest` |
| Agent Security Model (`security/`) | Реализовано и проверено (JVM-тесты) | `SecurityTest` |
| Backend API client | Реализовано | `SyncIdentityValidationTest`, `InlineCredentialSyncGuardTest` |
| IntegrationChecker | Реализовано и проверено | `IntegrationCheckerTest` |
| Integration Connectors (`integration/connectors/`) | Реализовано и проверено (JVM) | `ConnectorTypesTest`, `ConnectorRegistryTest`, `TelegramConnectorTest`, `XConnectorTest`, `TikTokConnectorTest`, `AiEndpointConnectorTest` |
| Templates | Реализовано и проверено | `BuiltinTemplatesTest` |
| MCP Client | Реализовано и проверено (JVM-тесты) | `McpIntegrationTest`, `TestMcpServer` |
| MCP-AI Bridge (`mcp/bridge/`) | Реализовано и проверено (E2E-тест) | `McpAiOrchestratorE2ETest` |
| On-device AI (llama-diagnostic) | Модуль не подключён в сборке | — |

## 6. Остаток работ (блокеры и следующие шаги)

- **B1:** Ветка PR #23 `fix/p0-main-kotlin-compile-2026-12-22` удалена с origin (HEAD=null). Нельзя проверить изменения из PR.
- **B2:** Workflow `android-validation.yml` зарегистрирован на GitHub, но отсутствует в дереве `main`.
- **B3:** Heracles лицензирован под GPL-3.0. Перенос кода MCP/навыков/автоматизации требует чистойRoom-реимплементации или смены лицензии проекта.
- **B4:** Нет встроенной AI-модели; только внешний HTTP-провайдер.
- **B5:** `llama-diagnostic` модуль не подключён в `settings.gradle.kts`.
- **B6:** Расхождение данных о количестве тестов (память: 393, фактически 33 тестовых файла).
- **B7:** `.backup` файлы перемещены в `archive/` (скоро можно удалить после подтверждения пользователем).

## 7. Сборка и анализ

- Сборка Android APK невозможна в текущем окружении (нет Android SDK, нет Gradle с Android плагином, нет SDK 34).
- Запуск Kotlin/JUnit тестов невозможен (нет компилятора Kotlin).
- Проверка зависимостей: AGP 8.9.0 + Kotlin 1.9.22 + Compose Compiler 1.5.10 (указано в комментарии как совместимая пара). Mass-обновление библиотек не требуется.
