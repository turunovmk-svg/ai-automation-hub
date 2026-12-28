# Архитектура AI Automation Hub

Этот документ описывает структуру, подтверждённую деревом исходников на резервной ревизии 108c831662aca297c61cb06c5d273d81e5927a25. Он не заменяет подробный ADR.

## Android app
Единый Android-модуль: :app. Основные build-файлы: settings.gradle.kts, build.gradle.kts, app/build.gradle.kts. Точка входа приложения: app/src/main/java/com/minis/aiautomationhub/MainActivity.kt.

## Основные подсистемы
- UI / навигация — ui/: экраны Compose, навигация, дизайн-система и редактор графов.
- AI providers — ai/AiWorkflowProvider.kt, ai/HttpAiProvider.kt.
- Сценарии и исполнение — script/: определения сценариев, граф, engine/runner, HTTP transport, URL guards, browser automation, подтверждения и паузы.
- Persistent Context Engine — context/: модели, шесть слоёв контекста, хранилище, repository и compiler с подбором контекста под бюджет.
- Backend и хранилище секретов — backend/, android/AndroidSecretStore.kt, script/AppSecrets.kt.
- Интеграции — integration/: OAuth, проверка и публикация для поддерживаемых интеграций.
- Шаблоны — template/: встроенные шаблоны и модель сценария.

## Поток Context Engine
1. Типы записей и ошибки определены в context/ContextModels.kt.
2. Границы слоёв описаны в context/ContextLayer.kt.
3. Контракт хранилища находится в context/ContextStore.kt, SQLite реализация — в context/SqliteContextStore.kt.
4. context/ContextRepository.kt предоставляет операции уровня репозитория.
5. context/ContextCompiler.kt выбирает и ранжирует контекст с учётом релевантности и лимита токенов.
6. Архитектурные предпосылки и ограничения зафиксированы в docs/context-engine/CONTEXT_ENGINE_ADR.md.

## Безопасность Browser Agent
- script/BrowserDetection.kt обнаруживает страницы, требующие участия человека.
- script/BrowserPauseManager.kt отвечает за паузу и проверку состояния перед продолжением.
- script/BrowserConfirmationHandler.kt связывает подтверждение с действием и состоянием страницы.
- script/HttpTransportPolicy.kt, HttpEngine.kt, UrlGuard.kt и PinnedWebViewProxy.kt относятся к сетевому исполнению и ограничениям.

## Тесты
Unit-тесты расположены в app/src/test/java/ и повторяют пакеты исходников. Наличие тестов не доказывает их прохождение: для этого нужен подтверждённый результат CI или разрешённый запуск.

## Не включено в подтверждённую карту
В дереве ревизии 108c831... не обнаружены AiAgent.kt, AiToolRegistry.kt, CapabilityModels.kt, CapabilityChecker.kt и AiRuntimeModels.kt по ожидаемым путям. Не считать эти компоненты частью этой ревизии без проверки другой ветки/коммита.
