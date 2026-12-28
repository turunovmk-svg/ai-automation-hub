# Карта репозитория

Пути проверены по Git tree SHA 108c831662aca297c61cb06c5d273d81e5927a25, если не указано иное.

| Путь | Назначение | Статус |
|---|---|---|
| app/src/main/java/com/minis/aiautomationhub/MainActivity.kt | Точка входа Android | Найден |
| app/src/main/java/com/minis/aiautomationhub/ui/ | Compose-экраны, навигация, дизайн-система | Найдено 20+ файлов |
| app/src/main/java/com/minis/aiautomationhub/ai/AiWorkflowProvider.kt | AI workflow provider | Найден |
| app/src/main/java/com/minis/aiautomationhub/ai/HttpAiProvider.kt | HTTP AI provider | Найден |
| app/src/main/java/com/minis/aiautomationhub/context/ContextModels.kt | Модели Context Engine | Найден |
| app/src/main/java/com/minis/aiautomationhub/context/ContextLayer.kt | Слои контекста | Найден |
| app/src/main/java/com/minis/aiautomationhub/context/ContextStore.kt | Контракт хранилища | Найден |
| app/src/main/java/com/minis/aiautomationhub/context/ContextRepository.kt | Операции уровня репозитория | Найден |
| app/src/main/java/com/minis/aiautomationhub/context/SqliteContextStore.kt | SQLite реализация хранилища | Найден |
| app/src/main/java/com/minis/aiautomationhub/context/ContextCompiler.kt | Сборка контекста под лимит | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/BrowserDetection.kt | Обнаружение CAPTCHA/MFA и подобных проверок | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/BrowserPauseManager.kt | Пауза и безопасное возобновление | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/BrowserConfirmationHandler.kt | Обработка подтверждений | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/ScriptDefinition.kt | Модель сценария | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/ScriptGraph.kt | Граф шагов | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/ScriptEngine.kt | Исполнение сценариев | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/ScriptRunner.kt | Запуск сценариев | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/HttpEngine.kt | HTTP-исполнение | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/HttpTransportPolicy.kt | Политики HTTP transport | Найден |
| app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt | Проверка URL | Найден |
| app/src/main/java/com/minis/aiautomationhub/backend/BackendClient.kt | Backend API client | Найден |
| app/src/main/java/com/minis/aiautomationhub/backend/SecurePreferences.kt | Безопасные настройки | Найден |
| app/src/main/java/com/minis/aiautomationhub/backend/VaultCrypto.kt | Криптографические операции vault | Найден; компиляционный статус не подтверждён |
| app/src/main/java/com/minis/aiautomationhub/android/AndroidSecretStore.kt | Android secret store | Найден |
| app/src/main/java/com/minis/aiautomationhub/integration/IntegrationChecker.kt | Проверки интеграций | Найден; компиляционный статус не подтверждён |
| app/src/main/java/com/minis/aiautomationhub/template/ | Шаблоны сценариев | Найдено |
| app/src/test/java/ | Kotlin unit-тесты | 39 Kotlin-файлов в ревизии |
| docs/context-engine/CONTEXT_ENGINE_ADR.md | ADR Context Engine | Найден, сохранён на исходном пути |
| BROWSER_AGENT_SUMMARY.md | Сводка Browser Agent | Найден |
| implementation_summary.md | Историческая сводка реализации | Найден; сведения о локальной ветке/HEAD внутри документа могут быть устаревшими |

## Расхождения с локальным логом
В этой ревизии отсутствуют по указанным ожидаемым путям:
- app/src/main/java/com/minis/aiautomationhub/ai/AiAgent.kt
- app/src/main/java/com/minis/aiautomationhub/ai/AiToolRegistry.kt
- app/src/main/java/com/minis/aiautomationhub/capability/CapabilityModels.kt и CapabilityChecker.kt
- app/src/main/java/com/minis/aiautomationhub/ai/AiRuntimeModels.kt

Если локальный compiler log перечисляет их, сначала установи SHA и checkout, из которого этот лог получен. Не создавай фиктивные файлы только ради совпадения отчёта.
