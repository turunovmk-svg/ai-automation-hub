# Аудит консолидации репозитория — 2026-12-28

## Область
GitHub API read-only аудит refs и файлов, плюс документационные изменения в отдельной ветке. Локальное окружение MiniS недоступно из этой сессии; сведения о локальном checkout получены из его отчёта. Gradle build/test, APK packaging, merge, deployment и устройство не затрагивались.

## Защищённые refs
- main: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- backup-unique-changes / feat/browser-agent-persistent-context-engine: `108c831662aca297c61cb06c5d273d81e5927a25`.
- fix/context-engine-compile-from-108c831: `165edee0a41cfa134515ca43488bf33f4def99c3`.
- fix/audit-browser-agent-context-engine: `5c106f9fd3865a91c90df92b3b9e6eaa9528ea37`.
- PR #23: open=true, draft=true, head `8d858b45722b552542bc5a349dbbfd530709d2e9` (проверено 2026-12-28; предыдущая запись `b1801f...` устарела), base main `991d9fb1...`.

## Результат проверки происхождения compiler log
MiniS сообщил:
- команда: `./gradlew :app:compileDebugKotlin --no-daemon`;
- локальный checkout при read-only проверке: `108c831...`, branch `feat/browser-agent-persistent-context-engine`, clean;
- лог содержит, по его сводке, 59 сообщений по семи Kotlin-файлам;
- в этом checkout пять файлов из сводки не отслеживаются.

GitHub API подтвердил, что пять файлов существуют в ветке `fix/p0-main-kotlin-compile-2026-12-22` по следующим путям:
- `app/src/main/java/com/minis/aiautomationhub/ai/AiAgent.kt`;
- `app/src/main/java/com/minis/aiautomationhub/ai/AiToolRegistry.kt`;
- `app/src/main/java/com/minis/aiautomationhub/android/capabilities/CapabilityModels.kt`;
- `app/src/main/java/com/minis/aiautomationhub/android/capabilities/CapabilityChecker.kt`;
- `app/src/main/java/com/minis/aiautomationhub/ai/AiRuntimeModels.kt`.

Commit `08cdcf0c21c60d4fb287f9117a388b251bd82363` имеет сообщение `fix: batch Kotlin compilation fixes - AiAgent, HttpAiProvider, IntegrationChecker`. GitHub compare показывает, что актуальная ветка fix на 226 коммитов впереди этого коммита. Compare между `108c831...` и актуальной веткой fix показывает `diverged`, 720 commits ahead / 1 behind, merge-base `991d9fb...`.

**Интерпретация:** список путей из лога согласуется с линией `fix/p0-main-kotlin-compile-2026-12-22`, но не с checkout `108c831...`, если его состояние действительно не менялось. Точный commit, на котором запускалась компиляция, не установлен: в отчёте сказано, что в логе нет SHA/ветки, а ветка fix содержит много более поздних коммитов. Не объявлять `08cdcf0` точным источником лога без дополнительных доказательств.

## Дополнительная проверка существующего CI

Для подтверждённого PR HEAD `8d858b45722b552542bc5a349dbbfd530709d2e9` GitHub Actions run `51528657747` показывает:
- Android compile (`:app:compileDebugKotlin`) и compile тестов прошли; job упал только на `:app:testDebugUnitTest`.
- `445 tests completed, 18 failed`; в тестах `ScriptRepositoryBatchPersistenceTest` и `ScriptStoreMigrationTest` стек указывает на `MavenArtifactFetcher.java:129`, `ExecutionException` и `IOException` во время загрузки артефактов. Это отдельная проблема тестового запуска, не подтверждение 59 Kotlin compile errors из локального отчёта.
- Backend job успешен; APK packaging/upload пропущены.

Это существующий CI, не запуск из текущей сессии. Он показывает, что compiler log не соответствует состоянию PR HEAD, где Kotlin compile проходит. Точный SHA исходного локального лога по-прежнему не установлен, поэтому исходники по сводке не менялись.

## Построчная привязка пока невозможна: дополнительная статическая сверка

Сверены blob SHA на коммите `08cdcf0c21c60d4fb287f9117a388b251bd82363` и на ref `fix/p0-main-kotlin-compile-2026-12-22`:

| Исходник | Blob SHA на `08cdcf0` | Blob SHA на текущем ref fix | Статус |
|---|---|---|---|
| `AiAgent.kt` | `747f0473943140eb9ec4599ac0e4588315a57089` | `a6e6d99ec975aeadd884ada4c25a1fbba6093375` | изменён |
| `AiToolRegistry.kt` | `4ef19beff76e7dbbc1b5743a5247404613cbb2cc` | `4ef19beff76e7dbbc1b5743a5247404613cbb2cc` | идентичен |
| `CapabilityModels.kt` | `b8209f6764c15d51d5b9b1e7fc448e4547a5f0e0` | `b8209f6764c15d51d5b9b1e7fc448e4547a5f0e0` | идентичен |
| `CapabilityChecker.kt` | `dae41ac061ff838ddaaec23ea512b56c67658dc0` | `dae41ac061ff838ddaaec23ea512b56c67658dc0` | идентичен |
| `AiRuntimeModels.kt` | `666896a48042197290e242cfbfedd6ec752c453d` | `666896a48042197290e242cfbfedd6ec752c453d` | идентичен |
| `IntegrationChecker.kt` | `03e809d58416488a4f52f04f814b2a263e2c8804` | `48b0cda321ad1e89b58e224fb02f5c11d0f65670` | изменён |
| `VaultCrypto.kt` | `00d9f7593bface7bc662e3250c31ac349c484a82` | `00d9f7593bface7bc662e3250c31ac349c484a82` | идентичен |

`ScriptStep` объявлен как `sealed class` внутри `ScriptDefinition.kt` (blob `6e0b7a86ffc2be3b35619e5760a122f5fb905834` на текущем ref fix); отдельный `ScriptStep.kt` по предполагаемому пути не найден. Поэтому сообщение `ScriptStep unresolved` нельзя интерпретировать без исходного compiler output: возможны неверный импорт, несовпадающая ревизия или ошибка в другом символе/контексте.

Эта таблица подтверждает только тождество/различие файлов между двумя Git refs, не состояние компиляции. Номера строк исходного лога и SHA сборки всё ещё отсутствуют.

## Дополнительный diff-review: изменения после `08cdcf0`

GitHub compare подтверждает, что ref `fix/p0-main-kotlin-compile-2026-12-22` на 226 коммитов впереди `08cdcf0c21c60d4fb287f9117a388b251bd82363` и не отстаёт от него. Из семи проверенных файлов между этими refs изменились только `AiAgent.kt` и `IntegrationChecker.kt`; остальные пять blob SHA совпадают.

В `IntegrationChecker.kt` новая версия устраняет несколько конструкций, которые были подозрительными в старой: дублирующиеся extension `toResult()` удалены, проверка X/TikTok вынесена в безопасные функции верхнего уровня, `checkAiEndpoint()` больше не обращается к жёстко заданному `https://example.com/health`, а использует переданный `baseUrl` и секрет. Это подтверждённые изменения diff, но без точного исходного лога нельзя утверждать, что именно они исправляют конкретные 8 сообщений компилятора.

В `AiAgent.kt` видимый блок обработки неуспешного результата всё ещё использует прямой конструктор `AiTaskResult(AiTaskStatus.Failed, jobId, ...)`; в старой и текущей версиях эта конструкция совпадает. Без объявления `AiTaskResult` и исходного diagnostic line нельзя надёжно назвать её ошибкой или предлагать изменение.

## Другие подтверждённые расхождения
- Compare `108c831...` → `165edee...`: 13 commits ahead, 0 behind.
- Compare `108c831...` → `5c106f9...`: 34 commits ahead, 0 behind.
- `165edee...` и `5c106f9...` разошлись от `108c831...`.
- На `5c106f9...` отсутствуют `BrowserPauseManager.kt`, `BrowserConfirmationHandler.kt` и `BrowserPauseTest.kt`, присутствующие на `108c831...`. Не заменять backup этой веткой.
- На резервной ревизии `108c831...` присутствуют Context Engine, Browser Agent и связанные unit-тесты.
- Документационная ветка `chore/repository-consolidation` содержит изменения документации и сохраняет отдельную линию исходников; merge не выполнялся.

## Решения и следующие действия
1. Не менять исходники на основании сводной таблицы ошибок.
2. Попросить MiniS определить точный checkout/HEAD на момент запуска из shell history или иных существующих журналов и передать полный лог с номерами строк. Оригинал не удалять и не перемещать.
3. Проверить, какие из перечисленных ошибок исправлены последующими коммитами ветки fix, привязав сообщения к точным исходным строкам.
4. Сохранять Browser Agent + Context Engine и линию Kotlin fixes раздельно до анализа зависимостей.
5. Не выполнять Gradle build/test, APK, device tests, merge, deployment или release без отдельного разрешения пользователя.

## Ограничения
- Локальный лог не был открыт напрямую в этой сессии; его содержимое известно из отчёта MiniS.
- Не выполнены компиляция, unit tests, сканирование секретов или проверка устройства.
- Никакие локальные файлы, резервные копии, ветки или Git-история не удалялись.
