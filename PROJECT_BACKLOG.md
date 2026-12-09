# PROJECT_BACKLOG.md — AI Automation Hub

**Дата:** 2026-12-09  
**Ветка:** `work/recover-local-progress`

## P0 — критические блокеры

| # | Задача | Статус | Что требуется |
|---|---|---|---|
| P0-1 | **Browser Manager** | MISSING | Реализовать управляемый Android WebView; ручной вход пользователя; работа ИИ в авторизованной сессии; разделение чтения/записи; подтверждение перед изменяющими действиями; изоляция/очистка сессий; защита от prompt injection; URL-ограничения; UI запуска/паузы/отмены/результатов; интеграция с ToolResult, UrlGuard, AppSecrets и подтверждениями; JVM-тесты. |
| P0-2 | **Регрессии движка и тесты** | VERIFIED PASS on #360 | Pipeline #360 job `run_unit_tests` passed for SHA `9772cfc3b36780c5211b56e313cdc0638eabee5f`. Add new regression tests alongside subsequent engine/security changes. |
| P0-3 | **Бесплатная удалённая сборка APK** | PARTIAL | GitLab CI test task and debug APK build passed on #360; retrieve/verify artifact availability. Release packaging was canceled before completion. CI optimization pipelines #362–#364 failed immediately with zero jobs due to YAML parsing the unquoted shell pipe on the sdkmanager license line as a block scalar. The shell commands are being made YAML-safe; validate the configuration before the next full pipeline. |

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
| P2-1 | Browser Manager → ToolResult | MISSING | Каждый браузерный шаг возвращает структурированный ToolResult. |
| P2-2 | Browser Manager → UrlGuard | MISSING | Защита URL/редиректов; блокировка локальных и служебных адресов; защита от DNS rebinding. |
| P2-3 | Browser Manager → AppSecrets | MISSING | Безопасная работа с пользовательскими секретами; не логировать их значения. |
| P2-4 | Browser Manager → подтверждения | MISSING | Требовать явное подтверждение перед отправкой форм, публикацией, удалением и другими значимыми побочными эффектами. |
| P2-5 | MiniCrawl | OPTIONAL | Рассматривать только как дополнение, не замену авторизованному браузеру. |
| P2-6 | HTTP DNS rebinding hardening | OPEN / SECURITY | Сейчас DNS проверяется перед `URL.openConnection()`, который может разрешить хост повторно. Привязать соединение к проверенному адресу или реализовать эквивалентную защиту с сохранением TLS hostname verification; добавить тесты. |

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
- [ ] Интеграция с ToolResult, UrlGuard, AppSecrets и системой подтверждений.
- [ ] JVM-тесты для правил URL, опасных действий и ключевой логики.

**Не заявлять о готовности продукта только потому, что APK компилируется. Browser Manager обязателен.**
