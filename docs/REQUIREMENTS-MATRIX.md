# Матрица требований AI Automation Hub (PRODUCT-COMPLETION-103)

Статусы: VERIFIED_IMPLEMENTED / PARTIAL / MISSING / NOT_VERIFIED / BLOCKED.
"VERIFIED_IMPLEMENTED" означает: реализовано И покрыто автоматическими тестами (JVM/mock). Рендеринг на устройстве — отдельный финальный этап (нет эмулятора в окружении).

## 4.1 Движок

| Требование | Статус | Доказательство |
|---|---|---|
| Детерминированное выполнение без AI | VERIFIED_IMPLEMENTED | 249 JVM-тестов; ядро не зависит от сети/AI |
| Визуальный редактор (в т.ч. вложенный) | VERIFIED_IMPLEMENTED | StepTreeEditor рекурсивный + графовый вид (WorkflowGraph/GraphEditorView, единая каноническая модель), валидация графа перед сохранением; round-trip тест исполняет идентично; WorkflowGraphTest/OpsTest (11 тестов). PARTIAL-оговорка: нет свободного canvas с pan/zoom/drag-drop — граф идёт списком узлов с соединениями (пригодно для экрана телефона) |
| Text→workflow с превью | VERIFIED_IMPLEMENTED | AiProviderTest (mock-сервер): успех/ошибки/валидация/согласие |
| Последовательности, условия, циклы, переменные | VERIFIED_IMPLEMENTED | ScriptEngineTest, CheckpointResumeTest |
| Тайм-ауты, отмена, повторы, ошибки | VERIFIED_IMPLEMENTED | HttpEngine (timeout/cancel/limit), ScriptCancellationTest |
| Расписания, события, фон | VERIFIED_IMPLEMENTED (логика) | TriggerSpec tests, EventTriggerReceiver; Doze — ограничение ОС, задокументировано |
| История, статусы, диагностика | VERIFIED_IMPLEMENTED | история в БД (лимит 1000), статусы incl. WAITING_CONFIRMATION |
| Checkpoint/resume, защита от дублей | VERIFIED_IMPLEMENTED | CheckpointResumeTest (без повтора шагов), lock-тесты |
| Шаблоны, импорт/экспорт, версионирование | VERIFIED_IMPLEMENTED | ScriptTransferTest, TemplateRendererTest; version=1 в формате |
| Валидация до запуска | VERIFIED_IMPLEMENTED | парсер отклоняет невалидное; редактор валидирует перед сохранением |
| Защита от бесконечных циклов/ресурсов | VERIFIED_IMPLEMENTED | MAX_LOOP_ITERATIONS=1000, лимит ответа 2 MiB, таймауты, глубина вложенности ≤10 |
| Подтверждения на переднем плане и в фоне | VERIFIED_IMPLEMENTED | PendingConfirmationEngineTest (диалог approve/cancel; фон — WAITING + resume) |

## 4.2 Браузерная автоматизация

| Требование | Статус |
|---|---|
| Открыть URL | VERIFIED_IMPLEMENTED — шаг `open-url` (системный браузер, SSRF-проверка scheme), OpenUrlStepTest |
| Headless WebView-исполнитель (загрузка, клики, извлечение) | **NOT IMPLEMENTED — BLOCKED**: требует foreground-сервис с WebView + проверку на устройстве; нет эмулятора в этом окружении |
| Удалённый agent-browser Runner (очередь, lease, изоляция) | **BLOCKED**: требует задеплоенный backend/VPS; push/deploy запрещены без разрешения |

## 4.3 Аккаунты и синхронизация между телефонами

**BLOCKED**: требует работающий задеплоенный backend (сейчас WIP пользователя, см. BACKEND-LEASE-QUESTION.md) + решение по E2E-шифрованию секретов. Приложение полностью работает локально без аккаунта (режим offline — основной).

## 4.4 Локальный AI (llama.cpp/GGUF)

**BLOCKED в этом окружении**: нет NDK/llama.cpp в проекте, скачивание моделей запрещено без необходимости, производительность на Poco M5 не измерена. Внешний AI-провайдер (опциональный) — VERIFIED_IMPLEMENTED (тесты с mock). Фиктивного локального AI нет.

## 4.5 Управление Android-приложениями

| Требование | Статус |
|---|---|
| Запуск приложения | VERIFIED_IMPLEMENTED — `launch-app` через PackageManager |
| Открыть URL | VERIFIED_IMPLEMENTED — `open-url` |
| A11y/Shizuku: тапы и ввод изнутри приложения | **NOT IMPLEMENTED — BLOCKED**: требует собственного AccessibilityService + разрешение пользователя в системных настройках; высокорисковые действия — с подтверждением |

## 4.6 Интеграции

| Интеграция | Статус |
|---|---|
| HTTP/API | VERIFIED_IMPLEMENTED — HttpEngine + mock-тесты (redirects, SSRF, лимиты, cancel, маскирование) |
| Telegram | VERIFIED_IMPLEMENTED (контракт) — TelegramContractTest vs mock: путь /bot<token>/sendMessage, тело, message_id, ошибка 400, секрет не в логах. Реальная отправка NOT_VERIFIED (нет тестового токена) |
| X/TikTok | MISSING — не заявлены в продуктовом интерфейсе v1 |

## 5. UX/UI

| Требование | Статус |
|---|---|
| Единая цветовая система, светлая/тёмная темы | VERIFIED_IMPLEMENTED (код) — HubTheme + LocalHubColors, все экраны переведены на тему; рендеринг NOT_VERIFIED (нет эмулятора) |
| Онбординг, пустое состояние, демо-сценарий | VERIFIED_IMPLEMENTED (код) |
| Переполнение/обрезка, большие JSON | VERIFIED_IMPLEMENTED (код) — ellipsis, скролл; рендеринг NOT_VERIFIED |
| Скриншот/UI-тесты рендеринга | NOT_VERIFIED — нет эмулятора; lint не является визуальным тестом |

## Обновление PRODUCT-COMPLETION-105

- Backend lease: **VERIFIED_IMPLEMENTED** — единый контракт `claimRun(runId, leaseToken, now, leaseUntil)`; tsc 0 ошибок; heartbeat реализован (5/5), terminal-guard (8/8), лимит тела 413; тесты 102/137 → 322/350. Остаток 28 — WIP-фичи владельца (task74 cooldown, publisher at-least-once, idempotency fault-injection, recovery edge cases).
- Графовый редактор: VERIFIED_IMPLEMENTED (см. выше), рендеринг на устройстве — NOT_VERIFIED.
- CI: workflow_dispatch run 47516454296 SUCCESS на ci/android-quality-gate@a3f49df; проверка feature-ветки HEAD 32ea991 требует push (запрошено разрешение).
