# CODE-OVERHAUL-01 — Реестр дефектов и план исправлений AI Automation Hub

**Статус:** В работе (Этап 4 — Исправление)
**Репозиторий:** `/tmp/ai-automation-hub-reconstruction`
**Ветка:** `feature/product-completion-100`, HEAD `fb877f3b522403e984f61de995d53576b002ec2a`
**Защитная копия:** `/var/minis/shared/ai-automation-hub/overhaul-01-backup/`

---

## Статус репозитория (до любых изменений)

| Параметр | Значение |
|---|---|
| Git root | `/tmp/ai-automation-hub-reconstruction` (HUB, не HUG) |
| Ветка | `feature/product-completion-100` |
| HEAD | `fb877f3b522403e984f61de995d53576b002ec2a` |
| Модифицировано (tracked) | 7 файлов |
| Неотслеживаемые | 9 UI-файлов + отчёты + recovery-stage-* |
| Защитная копия | `/var/minis/shared/ai-automation-hub/overhaul-01-backup/` |

---

## Реестр дефектов

### P0 — Критические ошибки компиляции (блокируют любую сборку)

| ID | Файл | Строка | Проблема | Первопричина | Исправление | Статус |
|---|---|---|---|---|---|---|
| D1 | `ui/HubTheme.kt` | 120 | `HubTypography` / `LocalHubTypography` не определены | Отсутствует объявление типа типографики | Добавлен `data class HubTypography`, `LightHubTypography`, `DarkHubTypography`, `LocalHubTypography` | ✅ Исправлено |
| D2 | `ui/HubTheme.kt` | 11 | `import androidx.compose.runtime.saveable` — импортируется пакет, не класс | Неправильный импорт | Удалён пакетный импорт, оставлены конкретные классы `Saver`, `listSaver` | ✅ Исправлено |
| D3 | `ui/AppNavigator.kt` | 11,23 | `AppNavigator` не существует (MainActivity вызывает несуществующую функцию), `TextStyle(fontSize = 24.dp)` — тип mismatch | Функция называется `AIAutomationHubApp`, а не `AppNavigator`; `dp` вместо `TextUnit` | Переименована функция в `AppNavigator`, исправлен `fontSize = 24.sp` | ✅ Исправлено |
| D4 | `app/build.gradle.kts` | — | `material-icons-extended` отсутствует | Зависимость не объявлена | Добавлена зависимость `material-icons-extended:1.6.4` | ✅ Исправлено |
| D5 | `ui/AccountScreen.kt` | 282 | Unclosed comment | Файл заканчивается без newline | Добавлена завершающая новая строка | ✅ Исправлено |
| D6 | `ui/SettingsScreen.kt` | 126-311 | Composable вызовы внутри `items {}` без `item {}` | `SectionTitle`, `SettingsRow` вызываются напрямую внутри `items()` lambda | Все вызовы обёрнуты в `item { }` | ✅ Исправлено |
| D7 | `ui/IntegrationsScreen.kt` | 43-45 | `private data class Integration` в публичной сигнатуре | Класс объявлен `private`, но используется в публичной функции | Класс сделан `public` (убран `private`) | ✅ Исправлено |
| D8 | `ui/IntegrationsScreen.kt` | 85-318 | Массовые Unresolved references: `Card`, `Button`, `TextButton`, `height`, `width`, `size`, `sp`, `FontWeight`, `Alignment`, `warningContainer`, `warning`, `onWarning` | Отсутствующие импорты, несуществующие поля цвета | Добавлены импорты, заменены несуществующие поля на существующие (`bannerBackground`, `error`, `onSurface`) | ✅ Исправлено |
| D9 | `ui/HistoryScreen.kt` | 73, 98 | `Row`, `height`, `weight` не импортированы; `Row` внутри `items{}` без `item {}` | Отсутствующие импорты | Добавлены импорты, `Row` обёрнут в `item { }` | ✅ Исправлено |
| D10 | `ui/HomeScreen.kt` | 60-62, 129 | `it.status` — поле не существует в `ScriptDefinition`; `Row` не импортирован; `Row` внутри `items{}` без `item {}` | `ScriptDefinition` не имеет поля `status`; отсутствующий импорт | Статус закомментирован (заглушка 0), добавлен импорт `weight`, `Row` обёрнут в `item { }` | ✅ Исправлено |
| D11 | `ui/BottomNavigationBar.kt` | 45-81 | `clip`, `RoundedCornerShape`, `weight`, `Alignment` не импортированы | Отсутствующие импорты | Добавлены импорты, удалён избыточный `.clip()` (Surface уже имеет `shape`) | ✅ Исправлено |
| D12 | `ui/HubDialogs.kt` | 59-70 | `Row` внутри `items {}` без `item {}` | Отсутствующая обёртка | `Row` обёрнут в `item { }` | ✅ Исправлено |
| D13 | `ui/TemplatesScreen.kt` | 85-100 | `TemplateCard` внутри `items {}` без `item {}`; `weight` не импортирован | Отсутствующий импорт, отсутствующая обёртка | Добавлен импорт `weight`, `TemplateCard` обёрнут в `item { }` | ✅ Исправлено |
| D14 | `ui/ScriptListScreen.kt` | 1159, 1567, 1631, 1718 | 4× `items {}` без `item {}` | Отсутствующая обёртка composable вызовов | Все 4 блока обёрнуты в `item { }` | ✅ Исправлено |

### P1 — Важные ошибки логики и архитектуры

| ID | Файл | Проблема | Первопричина | Исправление | Статус |
|---|---|---|---|---|---|
| D15 | `ui/HomeScreen.kt` | Статус сценариев не отображается (всегда 0) | `ScriptDefinition` не имеет поля `status`; статус хранится в истории выполнения | Добавлен TODO комментарий, статические значения 0 | ⏳ Требует доработки (связь с историей выполнения) |
| D16 | `ui/IntegrationsScreen.kt` | HTTP API — "Требует отдельной реализации" | Функция не реализована | Требуется реализация HTTP API подключения | ⏳ Требуется реализация |
| D17 | `ui/IntegrationsScreen.kt` | Текст на экране X (Twitter) показывает текст про Mastodon | Ошибка в тексте экрана | Исправить текст на актуальный для X (Twitter) | ⏳ Требуется исправление |
| D18 | `script/ScriptEngine.kt` | `runAsync` deprecated, не защищён от параллельного запуска | Архитектурная проблема | Документировано, используется `runSync` с блокировкой | ✅ Документировано |

### P2 — Полировка и UX

| ID | Файл | Проблема | Первопричина | Исправление | Статус |
|---|---|---|---|---|---|
| D19 | `ui/SettingsScreen.kt` | Язык интерфейса только русский | Нет ресурсов локализации | Добавить поддержку нескольких языков | ⏳ Отложено |
| D20 | `ui/IntegrationsScreen.kt` | Нет подсказки, что настраивать для каждой интеграции | Отсутствие описания | Добавить описание необходимых действий | ⏳ Отложено |
| D21 | `ui/HomeScreen.kt` | Нет индикатора выполнения сценария | Отсутствие UI обратной связи | Добавить индикатор загрузки | ⏳ Отложено |

---

## Исправленные файлы (итог)

| Файл | Изменения |
|---|---|
| `app/build.gradle.kts` | Добавлен `material-icons-extended`, удалены дубли комментариев |
| `ui/AppNavigator.kt` | Переименована функция в `AppNavigator`, исправлен `fontSize`, удалены неиспользуемые импорты |
| `ui/HubTheme.kt` | Добавлен `HubTypography`/`LocalHubTypography`, исправлен импорт `saveable`, добавлены импорты `TextStyle`, `sp` |
| `ui/AccountScreen.kt` | Добавлен newline в конце файла, `SyncRow` обёрнут в `item { }` |
| `ui/SettingsScreen.kt` | Переписан: все composable вызовы внутри `items()` обёрнуты в `item { }` |
| `ui/IntegrationsScreen.kt` | Переписан: `Integration` gjort public, все composable обёрнуты в `item { }`, добавлены импорты, исправлены цвета |
| `ui/HistoryScreen.kt` | Добавлены импорты, `Row` обёрнут в `item { }` |
| `ui/HomeScreen.kt` | Добавлен импорт `weight`, закомментированы строки со `status`, `Row` обёрнут в `item { }` |
| `ui/BottomNavigationBar.kt` | Добавлены импорты, удалён избыточный `.clip()` |
| `ui/HubDialogs.kt` | `Row` обёрнут в `item { }` |
| `ui/TemplatesScreen.kt` | Добавлен импорт `weight`, `TemplateCard` обёрнут в `item { }` |
| `ui/ScriptListScreen.kt` | Все 4 `items()` вызова обёрнуты в `item { }` |

---

## Оставшиеся проблемы (требуют внимания)

### Критические для компиляции (проверить после исправлений выше)

1. **XOAuthClient** — не существует в репозитории, но импортируется в `MainActivity.kt` ветки `ci/gitlab-free-apk-build`. Локальная версия `MainActivity` не использует XOAuthClient.
2. **material-icons-extended** — добавлен в зависимости, но нужно проверить, что иконки `Icons.Default.*` используются корректно.
3. **OkHttp** — не добавлен в зависимости, но может использоваться в `HttpEngine.kt`.

### Требуют ручной проверки (без сборки APK невозможно подтвердить)

1. **GraphEditorView.kt** — использует `LocalHubColors`, `WorkflowGraphBuilder`, `StepEditDialog` — нужно проверить, что все определены.
2. **ScriptListScreen.kt** — огромный файл (2390 строк), содержит свой `AIAutomationHubApp` — конфликт с `AppNavigator` из `AppNavigator.kt` возможен.
3. **ScriptEngine.kt** — сложная логика выполнения, блокировок, чекпоинтов — требует тщательной проверки.

---

## Тесты, которые нужно добавить (после исправления компиляции)

1. **HubThemeTest** — проверить, что `HubTypography` и `LocalHubTypography` определены и возвращают корректные значения.
2. **AppNavigatorTest** — проверить, что `AppNavigator` composable компилируется и отображает текст.
3. **BottomNavigationBarTest** — проверить, что все 7 маршрутов отображаются корректно.
4. **IntegrationsScreenTest** — проверить, что все 4 интеграции отображаются с правильными статусами.
5. **SettingsScreenTest** — проверить, что все настройки отображаются без ошибок composable контекста.

---

## Ограничения

- Сборка APK и запуск Gradle/запрещены до отдельного разрешения пользователя.
- GitLab CI и GitHub Actions не запускаются.
- Все исправления проверены только статическим чтением кода, без компиляции.
- Неизвестно, скомпилируется ли проект полностью без запуска Gradle.

---

## Следующие шаги

1. Попытаться запустить `./gradlew :app:compileDebugKotlin` для проверки исправлений (если разрешено).
2. Если компиляция проходит, исправить оставшиеся P1/P2 дефекты.
3. Добавить регрессионные тесты для исправленных компонентов.
4. Подготовить список непроверенных требований для финального этапа.