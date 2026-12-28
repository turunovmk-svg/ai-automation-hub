# Известные проблемы и неподтверждённые сообщения

## A. Подтверждённые факты GitHub на 2026-12-28

1. Резервная ревизия `108c831662aca297c61cb06c5d273d81e5927a25` содержит Context Engine, Browser Agent и их unit-тесты.
2. На ревизиях `108c831...`, `165edee...` и `5c106f9...` не обнаружены по ожидаемым путям `AiAgent.kt`, `AiToolRegistry.kt`, `CapabilityModels.kt`, `CapabilityChecker.kt`, `AiRuntimeModels.kt`.
3. Ветка `fix/context-engine-compile-from-108c831` указывает на `165edee0a41cfa134515ca43488bf33f4def99c3`. GitHub compare показывает **13 коммитов вперёд**, не 16, относительно `108c831...`.
4. Ветка `fix/audit-browser-agent-context-engine` указывает на `5c106f9fd3865a91c90df92b3b9e6eaa9528ea37`. Она разошлась с веткой fix: общий merge-base `108c831...`; 34 коммита в сторону audit и 13 в сторону fix.
5. На audit-ветке `5c106f9...` отсутствуют `BrowserPauseManager.kt`, `BrowserConfirmationHandler.kt` и `BrowserPauseTest.kt`, присутствующие в резервной точке. Не переносить эту ветку целиком без отдельного анализа.
6. PR #23 остаётся открытым Draft; актуальный head, подтверждённый GitHub 2026-12-28, — `8d858b45722b552542bc5a349dbbfd530709d2e9`, base `main` на `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. В документах ранее фигурировал устаревший head `b1801fabb0dcd7a8aa31571453701aa870b73a00`.
7. Документационная ветка `chore/repository-consolidation` сохраняет резервную линию Browser Agent + Context Engine и содержит только отдельные документационные изменения.
8. В рамках этой работы Gradle build/test не запускались.

## B. Новый результат сверки compiler log с ветками

MiniS сообщил, что checkout, в котором запускалась команда `./gradlew :app:compileDebugKotlin --no-daemon`, был `108c831...`, но в этом checkout пяти перечисленных Kotlin-файлов нет. При этом все пять файлов реально доступны через GitHub в ветке `fix/p0-main-kotlin-compile-2026-12-22`:

| Файл | Подтверждённый GitHub blob SHA на ветке fix |
|---|---|
| `app/src/main/java/com/minis/aiautomationhub/ai/AiAgent.kt` | `a6e6d99ec975aeadd884ada4c25a1fbba6093375` |
| `app/src/main/java/com/minis/aiautomationhub/ai/AiToolRegistry.kt` | `4ef19beff76e7dbbc1b5743a5247404613cbb2cc` |
| `app/src/main/java/com/minis/aiautomationhub/android/capabilities/CapabilityModels.kt` | `b8209f6764c15d51d5b9b1e7fc448e4547a5f0e0` |
| `app/src/main/java/com/minis/aiautomationhub/android/capabilities/CapabilityChecker.kt` | `dae41ac061ff838ddaaec23ea512b56c67658dc0` |
| `app/src/main/java/com/minis/aiautomationhub/ai/AiRuntimeModels.kt` | `666896a48042197290e242cfbfedd6ec752c453d` |

Commit `08cdcf0c21c60d4fb287f9117a388b251bd82363` имеет сообщение `fix: batch Kotlin compilation fixes - AiAgent, HttpAiProvider, IntegrationChecker`. Сравнение GitHub показывает, что текущая ветка `fix/p0-main-kotlin-compile-2026-12-22` находится на **226 коммитов впереди** этого коммита. В сравнении `108c831...` с текущей веткой fix GitHub сообщает `diverged`, 720 commits ahead и 1 behind, merge-base `991d9fb...`.

**Вывод:** отчёт MiniS противоречит привязке лога к checkout `108c831...`. По именам и путям файлов лог согласуется с линией `fix/p0-main-kotlin-compile-2026-12-22`, но точный SHA компиляции всё ещё не доказан: лог не содержит SHA/branch, а текущая ветка fix сильно ушла вперёд. Не считать `08cdcf0` автоматически ревизией, на которой были получены все ошибки.

## C. Сводка ошибок из переданного локального отчёта

| Файл / категория | Сообщений по отчёту MiniS | Статус |
|---|---:|---|
| `AiAgent.kt` | 23 | Файл найден в текущей GitHub-ветке fix; строки лога и точный commit не привязаны |
| `AiToolRegistry.kt` | 12 | Файл найден в текущей GitHub-ветке fix; строки лога и точный commit не привязаны |
| `CapabilityModels.kt` | 2 | Файл найден в текущей GitHub-ветке fix; строки лога и точный commit не привязаны |
| `CapabilityChecker.kt` | 2 | Файл найден в текущей GitHub-ветке fix; строки лога и точный commit не привязаны |
| `IntegrationChecker.kt` | 8 | Файл присутствует на линии fix; исходный лог не прочитан здесь напрямую |
| `VaultCrypto.kt` | 1 | Файл присутствует на линии fix; исходный лог не прочитан здесь напрямую |
| `AiRuntimeModels.kt` | 1 | Файл найден в текущей GitHub-ветке fix; строки лога и точный commit не привязаны |

Числа выше — пересказ отчёта MiniS, а не независимый пересчёт строк оригинального лога. Не утверждать, что текущая ветка fix имеет именно эти ошибки, без привязки лога к конкретному SHA.

## D. Обязательная последовательность разбора

1. Сохранить оригинальный лог на месте; ничего не удалять и не перемещать.
2. Получить полный лог с номерами строк и определить локальный checkout/HEAD на момент запуска, если эти сведения сохранились в shell history или журнале MiniS.
3. Сверить каждый путь и строку ошибки с исходником именно того SHA.
4. Проверить, какие из ошибок уже устранены более поздними коммитами ветки fix; отдельно определить ошибки, которые всё ещё воспроизводимы.
5. Только после этого подготовить минимальные исправления в изолированной ветке. Сборка/тесты — только после разрешения пользователя.

## E. Независимое свидетельство из существующего CI

Для PR HEAD `8d858b45722b552542bc5a349dbbfd530709d2e9` существует GitHub Actions run `51528657747` (Android job `159251446839`, backend job `159251450557`). В Android job:

- `:app:compileDebugKotlin` завершилась успешно;
- `:app:compileDebugUnitTestKotlin` завершилась успешно;
- `:app:testDebugUnitTest` завершилась неуспешно: 445 тестов завершено, 18 упали;
- упавшие тесты в `ScriptRepositoryBatchPersistenceTest` и `ScriptStoreMigrationTest` показывают `MavenArtifactFetcher.java:129` → `ExecutionException` → `IOException`; это согласуется с проблемой получения артефактов Robolectric во время теста, а не с ошибками компиляции из локальной сводки;
- backend job успешен, APK packaging и upload пропущены.

Это **не** доказывает, что все ошибки из исходного локального лога устранены: run относится к другому подтверждённому SHA, а сам локальный лог всё ещё не привязан к точной ревизии. Не запускать повторную сборку/тесты без разрешения пользователя.

## F. Защита данных и веток

- Не объединять автоматически ветки `108c831...`, `165edee...`, `5c106f9...` и `fix/p0-main-kotlin-compile-2026-12-22`: они отражают разные линии истории и наборы функций.
- Не создавать фиктивные `ScriptStep`, не добавлять `else` и не переписывать код по одной сводной таблице.
- Не удалять локальные оригиналы, резервные ветки, stash, worktree или историю.
- Отсутствие build artifacts/Gradle cache в Git не является само по себе дефектом.
