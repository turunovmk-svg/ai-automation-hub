# AI Automation Hub — завершение проекта до 2027-01-01

> **Historical plan snapshot (2026-12-16).** Its branch name and CI assumptions describe an earlier workflow. Use `PROJECT_DOCS_INDEX.md` and `PROJECT_BACKLOG.md` for current branch/status; do not treat this plan as a live checklist without reconciling it first.


**Рабочая ветка:** `work/continuous-ai-automation-hub`  
**Базовое правило:** `main` не менять, не мержить и не выпускать релиз без отдельного разрешения пользователя. GitHub Actions не запускать до 2027-01-01 из-за лимита. Не собирать APK на POCO M5: устройство перегревается; не переносить сборку на слабый Windows-нетбук.

## Цель и критерии готовности

Готовность — это не просто успешный Gradle build. До запуска Actions выполнить все возможные статические проверки, закрыть подтверждённые дефекты и подготовить единственный воспроизводимый CI gate. После восстановления квоты Actions должен выполнить тесты, lint и APK-сборку. Если проверка не проходила, не называть проект готовым.

Критерии:
- Одна модель сценария для списка и визуального редактора; сохранение/повторное открытие не теряет шаги, связи, layout или настройки.
- Визуальные связи соответствуют поддерживаемой семантике исполнения; UI не обещает выполнение произвольного ребра, если движок его не исполняет.
- Выполнение, прогресс, отмена, пауза/ожидание подтверждения, возобновление, история и ошибки согласованы между UI, ScriptRunner, ScriptEngine, AndroidScriptHost и хранилищем.
- Секреты, токены, cookie, содержимое страниц и чувствительные HTTP-ответы не утекут в логи, историю, метаданные или экспорт.
- Ошибки сети, недоступные интеграции, разрешения, пустые состояния и повторные попытки обрабатываются явно и безопасно.
- Профессиональный футуристичный UI остаётся читаемым, доступным и производительным на POCO M5; эффекты не должны ломать жесты/кликабельность.
- CI запускается вручную после разрешённой даты, выполняет unit tests, lint, assembleDebug и сохраняет APK артефактом. Никаких случайных merge/release.

## План выполнения (приоритеты)

### P0 — целостность сценариев и движка
1. Пройти `ScriptDefinition`, `ScriptGraph`, `ScriptEngine`, `ScriptRunner`, `ScriptRepository`, сохранение/загрузку JSON и миграции.
2. Выбрать реальную семантику графа: либо исполнение поддерживаемого графа, либо редактирование только последовательности и вложенных Condition/Loop/Foreach. Не позволять создавать «декоративные» связи, которые не меняют выполнение.
3. Исправить модель соединений/портов, порядок узлов, ветви TRUE/FALSE, недостижимые узлы, циклы, дубликаты ID, удаление/перестановку шагов и совместимость старых сценариев.
4. Добавить unit tests для round-trip JSON, layout, портов, связей, ветвей, порядка исполнения, валидации, отмены и ошибок.

### P0 — надёжность исполнения
1. Проверить состояния запуска/завершения/ошибки/отмены/подтверждения; гарантировать очистку lock/progress в `finally`, отсутствие двойного запуска и зависших состояний.
2. Проверить сохранение истории и прогресса после перезапуска, отсутствие фиктивных процентов/успешных шагов.
3. Проверить поведение WorkManager, уникальность задач, TTL lock, восстановление после process death и остановку по отмене.
4. Проверить UI → Runner → Engine → Host → history на уровне тестов; FakeHost-only tests не считать полной интеграционной проверкой.

### P0 — безопасность
1. Повторно проверить SSRF/DNS rebinding, redirect policy, loopback/private IP, IPv4/IPv6, прокси, отмену и таймауты.
2. Проверить строгую валидацию чувствительных HTTP-заголовков, URL/query/body, secret placeholders и безопасное маскирование.
3. Проверить подтверждение перед браузерными/публикующими/разрушающими действиями, запрет несанкционированных side effects, prompt-injection boundaries и запрет утечек секретов.
4. Проверить WebView session/cookies, разрешённые origin, JS/DOM действия, прокси fail-closed и отсутствие небезопасного native bridge.
5. Проверить хранение API keys, экспорт/импорт, журналы и диагностические отчёты.

### P1 — визуальный редактор и UX
1. Довести футуристичный canvas: сетка, лёгкое свечение, типизированные блоки, плавные связи, выделение, состояния выполнения/ошибки, панель свойств, мини-карта/навигация где это безопасно для узкого экрана.
2. Проверить координаты dp/px, масштаб/панорамирование, перетаскивание, касание портов, сохранение layout, ориентацию и узкие экраны.
3. Обеспечить список шагов и визуальную схему как два представления одной модели.
4. Убрать ложные состояния, битые/пустые экраны, JSON-ошибки редактора, неправильные названия интеграций, дублирующие CTA и неработающие кнопки.
5. Добавить понятные empty/loading/error/success states, подтверждение опасных действий, отмену и доступные touch targets.

### P1 — интеграции и AI
1. Проследить реальные вызовы провайдеров: API key, HTTP status, parsing, timeout, streaming/response, ошибки auth/rate limit; connectivity ping не считать доказательством рабочего AI-вызова.
2. Проверить browser agent plan-act-observe-verify, подтверждение действий и восстановление после ошибки.
3. Проверить Telegram/social интеграции на реальные разрешения, лимиты, дубликаты и безопасное хранение сессий; отключённые/не реализованные функции обозначать честно.
4. Проверить настройки провайдера, тест соединения, отсутствие ключа, переключение между провайдерами и импорт/экспорт без потери секретов.

### P1 — качество и release readiness
1. Проверить Gradle/AGP/Kotlin/Compose зависимости, manifest permissions, min/target SDK, ProGuard/R8, packaging и workflow YAML.
2. Убедиться, что CI использует JDK/SDK и кэш корректно, не выдаёт ложный success и сохраняет артефакт.
3. Проверить unit tests на соответствие текущему исходному коду; исключить устаревший Gradle cache как объяснение расхождений.
4. Подготовить smoke checklist: первый запуск, разрешения, onboarding, создание/редактирование/сохранение сценария, dry-run, execution, cancellation, history, settings/provider, network errors, restart.
5. Документировать все известные ограничения. Не считать функцию завершённой, если нет реализации или теста.

## Рабочий протокол

- Каждый дефект: воспроизведение по исходникам/тесту → минимальное исправление → тест или объяснение, почему тест нельзя выполнить → аудит связанного пути.
- После изменения проверять diff и вызывающие места, не делать массовых рискованных переписываний.
- Добавлять регрессионные тесты к каждому исправлению модели/движка/безопасности.
- Работать только в `work/continuous-ai-automation-hub`; сохранять изменения коммитами и вести журнал.
- До 2027-01-01 не запускать GitHub Actions и не делать сборку на телефоне. Не заявлять о runtime-работоспособности без выполнения сборки и тестов.
- После восстановления квоты: запустить CI; исправлять все ошибки до зелёного статуса; затем пользователь запускает APK на POCO M5 и сообщает фактические результаты. Не мержить в `main` без отдельного согласия.

## Текущая известная блокирующая проблема

Исходный код показывает, что `ScriptGraphBuilder` визуализирует `ScriptDefinition.connections`, а `ScriptEngine.executeSteps` проходит по `steps` и вложенным ветвям. Произвольная ручная связь пока не доказана как исполняемая. Это нужно решить на уровне модели и тестов, прежде чем называть граф полноценным визуальным конструктором.

## Статус на 2026-12-16

В рабочей ветке уже есть первые изменения дизайна canvas: техническая точечная сетка, мягкий двухслойный акцент линий, скруглённые градиентные блоки, акцентные цвета типов узлов, адаптивный переключатель списка/схемы. Это source-only; build/tests/device rendering не запускались. Не объявлять приложение готовым на основании этих изменений.


## Progress log — 2026-12-16 (continued)

### Completed in source (not yet built/tested)
- Added `reorderTopLevelStepAfter`: connecting two ordinary top-level steps now reorders the executable `ScriptDefinition.steps` sequence rather than adding a decorative edge.
- The visual editor rejects unsupported connection gestures from TRUE/FALSE condition ports and rejects attempts to connect nested branch children as if they were top-level steps. Branches must be configured in the Condition block editor.
- `ScriptGraphBuilder` no longer draws arbitrary legacy `connections` metadata as if the engine executed it. The old connection-management UI was removed to avoid presenting non-executable legacy links as real workflow behavior.
- Added regression tests for wire-driven reorder, derived edge order, actual ScriptEngine notification execution order, and rejection of unsupported branch/nested-node connections.
- Source changes are committed on `work/continuous-ai-automation-hub`. These tests have **not** been run because the current CI/build restriction remains in force.

### Remaining critical work
- Inspect GraphEditor gestures and layout persistence end-to-end, including node drag + connection port hit testing + save/reopen.
- Inspect script create/edit/delete flows and nested Condition/Loop/Foreach editing for data loss or stale state.
- Audit ScriptRunner/ScriptEngine cancellation, resume/checkpoints, history persistence, lock cleanup, WorkManager behavior, and UI progress synchronization.
- Re-audit HTTP/browser security, secrets/log masking, provider integration, onboarding, settings, empty/error states, Gradle/workflow configuration.
- After these source audits and fixes, run CI only after the user-authorized date; then resolve all failures before declaring ready.

- Fixed a source-detected graph transform mismatch: node positions were not scaled in the same coordinate space as canvas wires; pan was also treated as dp in one path. Nodes and wires now use dp positions scaled by zoom and pixel pan offsets. A missing local density variable in the node composable was caught and fixed during the follow-up source inspection.
- Removed the old professional-mode list of arbitrary legacy connections and its delete handler; those links were not runtime edges and could mislead users.
- Current latest graph-related commit at time of this note: `fa92e60a60608ddc3c4608c4292b1dd2e7b8bed8`.

- Corrected another source-audit issue in `IntegrationChecker`: an unauthenticated HTTP 200–499 response from the AI base URL was previously labelled `CONNECTED`, even though no API key or model request was tested. It now reports `NOT_VERIFIED` for reachability-only responses and explicitly says credentials/model are not verified; added status-class regression tests. The authenticated provider/model call remains a separate P1 task.
- Latest additional commit: `13ce174f4644929ac5ee6ca28fce73b75bdfb5ca`.

- Updated the Integrations screen to display the AI endpoint probe's caveat instead of hiding it behind a generic "not verified" label.
- Latest integration-status UI commit: `2d169019c4e801431a3d5f0d461eb6494e43dcab`.

- Runner/history source audit found `recordExecution` ignored the Boolean result from durable history persistence. It now returns an explicit failure status if history cannot be committed and warns that external side effects may already have happened, preventing a silent false-success. Rejected confirmation history no longer copies the raw prompt into the execution log, reducing the chance of page-derived or sensitive text being retained.
- Graph audit found a missing control-flow path after a Condition: branch exits did not reconnect to the next top-level step, and empty branches had no continuation edge. The graph builder now connects each non-empty branch's final step to the next step and routes empty TRUE/FALSE branches directly onward. Added a regression test for both cases.
- Latest relevant commits: `86fc75a32e08dad6ecc1487ece34938326bc056f` (history safety), `d131460696bca779a494415f051d4acf968df8f9` (condition exits), `0ada2e7077f063d54e6b468343ce13fcf98336ee` (condition continuation test).

- CI workflow hardened: manual build gate now runs `testDebugUnitTest lintDebug assembleDebug` and treats a missing APK artifact as an error instead of a warning. Workflow remains unrun due to the user's CI quota/date constraint.

- Execution history retention now validates record IDs and commits the new record plus deletion of oldest valid records atomically. The old implementation performed multiple asynchronous removals and could ignore failures or overcount malformed history entries.
- Successful script execution now checks that its durable checkpoint was actually removed. If cleanup fails, the result is explicitly marked as a failure with a warning not to resume automatically, because the workflow's external side effects may already have occurred. This prevents a stale checkpoint from being silently left behind as if cleanup succeeded.
- These changes are source-reviewed only; unit tests and compilation remain pending until the approved CI window.

- Critical resume-safety fix: `ScriptRunner.run(resume=true)` previously loaded a checkpoint if available but otherwise passed null to the engine, which could interpret the request as a fresh execution. It now fails closed and records `RESUME_CHECKPOINT_MISSING_OR_INVALID` without executing steps when the checkpoint is absent or invalid. This prevents accidental replay of earlier external side effects. Source reviewed; compilation/tests remain pending.

- Confirmation rejection is now fail-closed: durable checkpoint removal must succeed before the pending confirmation is deleted. If checkpoint cleanup fails, the pending action remains visible and rejection reports failure; if pending deletion fails after checkpoint removal, approval cannot resume because the checkpoint is gone.
- General execution logs no longer copy the full confirmation prompt. Prompts may contain page-derived or secret-derived text; the prompt remains only in the dedicated pending-confirmation record required by the approval UI.


### Дополнительный проход — подтверждения и WorkManager (2026-12-16)

- Исправлено: после одноразового потребления подтверждения `approvePending()` восстанавливает его только при явных ошибках, доказывающих, что выполнение не дошло до шагов с внешними эффектами: `ALREADY_RUNNING`, `VALIDATION_FAILED`, `RESUME_CHECKPOINT_MISSING_OR_INVALID`. Если сохранение подтверждения не удалось, возвращается явная ошибка; произвольные ошибки и отмена не вызывают автоматического восстановления разрешения, чтобы не допустить повтор side effect.
- Проверено по исходнику: `ScriptRunnerWorker` не выполняет автоматический retry всего сценария после ошибки; `CancellationException` пробрасывается в WorkManager, а подтверждения в фоне не обходятся скрытно.
- Оставшийся риск: pending confirmation и checkpoint хранятся в разных SharedPreferences и не могут быть потреблены одной атомарной транзакцией. При сбое процесса между удалением pending и стартом resume возможна потеря подтверждения. Текущая защита не повторяет действие автоматически, но полное решение требует единого атомарного журнала состояния/транзакционного хранилища или recovery-протокола с уникальным approval token.
- Статус: исходники просмотрены; build/unit tests не запускались. Этот пункт нельзя считать runtime-проверенным.

### Дополнительный проход — результат валидации и восстановление подтверждения (2026-12-16)

- Исправлено в `ScriptRunner.run()`: ошибка валидации раньше вызывала `recordExecution()`, но затем возвращался исходный результат, скрывая отказ сохранения истории. Теперь возвращается результат `recordExecution()`, включая `EXECUTION_HISTORY_PERSISTENCE_FAILED`, если запись не удалось сохранить.
- Проверено по исходникам: шаги с требованием подтверждения сохраняют контрольную точку до выдачи `ConfirmationRequiredException`; checkpoint содержит текущий индекс и список уже завершённых шагов, а возобновление пропускает завершённые шаги по ID. Публикация в X, чувствительные Android-действия и изменяющие состояние Browser actions также требуют подтверждения до выполнения.
- Ограничение остаётся: разрешение и checkpoint находятся в отдельных записях SharedPreferences. Без единого атомарного журнала остаётся окно потери разрешения при аварийном завершении процесса; автоматическое повторение разрешения намеренно не делается.
- Структурный блокер веток подтверждён повторным GitHub compare: `main` и `work/continuous-ai-automation-hub` не имеют общего предка. Никакой merge/rebase/reset не выполнялся. Перед выпуском нужно определить безопасный способ переноса/сверки истории; `main` остаётся нетронутой.
- Проверки только по исходникам. GitHub Actions, Gradle, unit tests, lint, APK и устройство не запускались согласно ограничению до 2027-01-01.

### Дополнительный проход — целостность ключей хранилища (2026-12-16)

- Перед записью сценариев, истории выполнения, триггеров и ожидающих подтверждений добавлена проверка ID: только ограниченный набор символов и длина 1–128. Это не даёт создавать произвольные/чрезмерно длинные ключи SharedPreferences через данные модели.
- При чтении сценариев (включая поиск по ID), истории, триггеров, ожидающих подтверждений и tombstones проверяется совпадение ID внутри JSON с ID в ключе хранилища; повреждённые и несогласованные записи не возвращаются как действительные объекты.
- Удаления/изменения tombstone и применение одиночного удалённого tombstone также проверяют ID; версия удалённого tombstone должна быть положительной.
- Проверка только по исходникам. Unit tests, lint, Gradle и устройство не запускались. Требуется регрессионная проверка обратной совместимости на сохранённых данных, особенно старых ID, перед выпуском.

### Дополнительный проход — строгая проверка tombstones синхронизации (2026-12-16)

- Найден риск рассогласованного удаления: `saveScript()` принимал версию tombstone без проверки, что ID внутри JSON совпадает с ID ключа, а некорректная версия могла трактоваться как отсутствие версии. Это позволяло сохранить старый сценарий рядом с действующим tombstone.
- Исправлено: единый парсер принимает tombstone только при совпадении ID и положительной целочисленной версии в диапазоне Int; повреждённый tombstone теперь блокирует небезопасную запись/удаление, а сценарий с версией не выше tombstone не сохраняется.
- Ужесточены `applyRemoteDeletion()`, `advanceDeletionTombstone()` и `getDeletionTombstones()`: некорректные записи больше не используются как версия 1 и не отправляются на sync.
- Добавлен регрессионный тест `DeletionTombstonePolicyTest.kt` на совпадение ID, malformed JSON, отсутствующую/отрицательную/нулевую/дробную/переполненную версию и недопустимый ID.
- Коммиты: `6bf037c16579608190fbeec62e92eedf1d73a7ef` (исправление), `2888d499836618249f4b5419acc9ccdd456f7e49` (тест).
- Тесты и сборка не запускались; исправление проверено только чтением исходников и добавлением регрессионного теста. Следующий шаг — проверить обработку версий при синхронизации целиком и затем проверить checkpoint/approval crash recovery.

### Дополнительный проход — утечка чувствительных заголовков при redirect (2026-12-16)

- Найден P0 security gap в `HttpEngine.stripSensitiveHeadersOnCrossOriginRedirect()`: отдельный ручной список удалял Authorization/Cookie и часть ключей, но пропускал допустимые чувствительные имена вроде `X-Access-Key`, `access-key` и `X_Api_Key`.
- Исправлено: удаление заголовков при смене origin использует общий `HeaderSecretValidator.isSensitiveHeaderName()`; обычные заголовки вроде Accept и Content-Type сохраняются, `Host` всегда удаляется.
- Расширен `HttpEngineTest.kt`: регрессия покрывает X-Access-Key, access-key, X_Api_Key и X-Auth-Token наряду с Authorization/Cookie.
- Коммиты: `5c7b6a20f249cb227fbfaa086a27efd932de93c8` (исправление), `37af865a0ad12012cbd7ed96d3743debc27835ad` (тест).
- Тесты/сборка не запускались. Далее проверить redirect-политику и общий перечень чувствительных заголовков на согласованность с URL/query/body guard.

- Дополнительная проверка обнаружила вариацию `X_Access_Key`: общий валидатор ещё различал дефисы и подчёркивания. Имена чувствительных заголовков теперь нормализуются по обоим разделителям до проверки; тест расширен вариантом с подчёркиваниями.
- Дополнительные коммиты: `7c7f53cf4289e99354e54a3d5a79a7c26f98c401` (нормализация имён), `c7853917673e820f555f1be909a4fe8cd5480f46` (тест).

### Дополнительный проход — IPv4-mapped IPv6 SSRF-проверка (2026-12-16)

- В `UrlGuard.isBlockedAddress()` обнаружен крайний случай: при IPv4-mapped IPv6 адресах проверка делегировалась `isBlockedIpv4()`, но там не были перечислены 127.0.0.0/8 и 169.254.0.0/16. Прямые IPv4 адреса дополнительно отсекаются JDK-флагами, но встроенный IPv4 путь не должен на них полагаться.
- Исправлено: `isBlockedIpv4()` теперь явно блокирует loopback 127/8 и link-local 169.254/16; добавлен тест с вручную сформированными IPv4-mapped IPv6 адресами для loopback, link-local и private ranges.
- Коммиты: `5c90eff6801d81164564a1d4c02878fe96e75ff4` (исправление), `d99771522d97d0849c7c47f634a7d8de6e77e8b3` (тест).
- Unit tests/Gradle/CI не запускались. Далее требуется аудит остальных специальных IPv4/IPv6 диапазонов и затем полноценный прогон UrlGuard/HttpEngine тестов в разрешённое окно.

- Для стабильности JVM-теста убрана зависимость от возможности конкретной JDK создать объект `Inet6Address` с mapped-формой (некоторые JDK нормализуют/отклоняют её); IPv4 range helper сделан `internal` и тестируется напрямую для 127/8, 169.254/16, private и public адресов. Коммиты: `57a05a9ab7ba98bfd1f21891ec163d9729c173c4`, `d85ded58c184fceb9f059559ae65d54552dd23c8`.

### Дополнительный проход — варианты имён credential query при облачной синхронизации (2026-12-16)

- Найден обход синхронизационного фильтра: query guard распознавал часть имён с дефисами и подчёркиваниями, но не все эквивалентные варианты `access_key`, `x_access_key`, `x_api_key`. В результате буквальное значение могло пройти локальный фильтр перед отправкой в backend.
- Исправлено: имя query-параметра нормализуется заменой дефисов на подчёркивания перед сравнением; безопасные placeholder-значения сохраняют прежнюю проверку.
- Добавлен тест для `access_key`, `x_access_key`, `x-access-key`, `x_api_key` и безопасного secret placeholder.
- Коммиты: `7276a17871664c5927e69b0608ec9c1b9f2409bf` (исправление), `e0f55667703e7af46058719428e6c37dac9c9a69` (тест).
- Unit tests и сборка не запускались. Следующий шаг — проверить соответствие нормализации query, headers и body на всех путях до backend sync.


### Дополнительный проход — идентичность шагов и доверие к AI-генерации (2026-12-16, продолжение)

- `ScriptEngine.execute()` теперь отклоняет сценарий с повторяющимися или пустыми ID до запуска первого действия, а не только при попытке resume. Иначе разные side effects могли иметь один ID и отображаться как одно завершённое действие.
- Добавлен JVM-регрессионный тест на дублирование ID во вложенной ветке Condition и отсутствие побочных эффектов при отказе.
- `WorkflowValidator.validate()` теперь дополнительно запускает общий `ScriptGraphValidator` для AI-ответа и отклоняет ошибки структуры/графа/учётных данных, включая буквальные credentials в URL, дубли ID и циклы; предупреждения сами по себе генерацию не блокируют.
- Добавлены регрессионные тесты AI-валидатора на буквальный API key в query, цикл в `connections` и повторяющийся ID вложенных шагов.
- Изменения записаны в ветку `fix/graph-validator-connections-cycle-2026-12-16`: `be78248791b07526d85fb8b28665edad58cfd037`, `399bf13a9085920c7ebb070c1049ebadd6a8e8b0`, `fd8964233542d40ade4a042a0cc22fa37e1000bf`, `2d41890d7c54086faaa1566f7eee7d909995cc5b`.
- Проверки Gradle/JVM/lint/APK и устройства намеренно не запускались из-за ограничения квоты до 2027-01-01. Тесты добавлены, но их компиляция и прохождение пока не подтверждены.


### Дополнительная защита восстановления вложенных веток

- Расширена fail-closed проверка контрольных точек: теперь она блокирует восстановление не только внутри незавершённых Loop/Foreach, но и внутри незавершённых Condition/UserConfirmation. В прежней схеме чекпоинта нет точного курсора вложенной ветки; повторное выполнение могло повторить внешние действия, а пропуск по ID — потерять действия.
- Добавлены JVM-тесты для Condition и UserConfirmation. Сохранён совместимый helper для существующих тестов циклов.
- Код и тесты находятся в рабочей ветке. Сборка и тесты по-прежнему не запускались, поэтому результат компиляции не подтверждён.


### Идентификаторы шагов и восстановление — дополнительное усиление

- Общий валидатор теперь отклоняет пустые, чрезмерно длинные и содержащие небезопасные символы ID шага; это закрывает случай, когда визуальный редактор/AI сохраняет шаг, который движок не может надёжно отслеживать.
- Добавлены тесты валидатора на пустой/невалидный ID и AI-валидатора на пустой ID.
- Контрольные точки внутри незавершённых Condition и UserConfirmation теперь также завершаются безопасным отказом; восстановление по старой схеме пока не имеет точного курсора вложенной ветки.
- Ветка содержит код и тесты, но без запуска Gradle нельзя заявлять, что они скомпилированы или прошли.

### Согласованность визуального графа и движка

- Валидатор теперь отклоняет произвольные connections, если соответствующее ребро отсутствует в структурном графе, который реально исполняет ScriptEngine. Раньше редактор/AI могли сохранить связь, которую движок проигнорирует, создавая ложное впечатление исполняемого маршрута.
- Добавлен регрессионный тест на недопустимое обратное ребро между двумя шагами.
- Визуальные ветви и последовательности по-прежнему задаются структурой шагов (Condition, Loop, Foreach, UserConfirmation); свободный произвольный DAG-исполнитель пока не реализован.

### Ограничение сложности AI-сценариев

- Перед сохранением AI-сценарий теперь ограничивается 100 шагами суммарно и глубиной вложенности 5; лимиты применяются рекурсивно к Condition, Loop, Foreach и UserConfirmation, а не только к верхнему уровню.
- Добавлены регрессионные тесты на 101 шаг и чрезмерную вложенность.
- Эти проверки добавлены в код, но пока не скомпилированы/не исполнены из-за запрета на расход CI-квоты до 2027-01-01.

### Парсер JSON-ответов AI

- Исправлен извлекатель JSON-объекта из ответа модели: фигурные скобки внутри строк, в том числе шаблоны переменных вида {{token}}, больше не влияют на подсчёт вложенности. Ранее это могло обрезать ответ посреди корректной строки.
- Добавлен регрессионный тест на шаблонные фигурные скобки внутри строки.

- Усилена проверка движка: выполнение отклоняет не только пустые/повторяющиеся ID, но и ID с недопустимыми символами или длиной свыше 128. Добавлен тест, что такой сценарий останавливается до уведомления/побочного действия. Код ошибки унифицирован как INVALID_STEP_IDENTITIES.

- Дополнена защита AI-сценариев: генератор отклоняет секретные плейсхолдеры в CSS-селекторах/значениях браузерных действий и ограничивает их длину. Это не позволяет модели автоматически подставить API-ключ приложения в авторизованную веб-сессию. Добавлен тест.

### Browser Manager: ограниченный AI plan–act–observe–verify

- Добавлен отдельный режим AI-агента в Browser Manager: до 8 последовательных шагов, повторный анализ наблюдаемого текста страницы после каждого действия, явный ответ `done` для завершения, остановка при ошибке/смене страницы/отказе пользователя.
- Каждое изменение поля, нажатие и отправка формы требуют отдельного подтверждения; перед выполнением агент повторно сверяет origin, полный URL и поколение документа с состоянием на момент подтверждения. После действия ждёт подтверждённую защищённую навигацию и повторно читает страницу.
- AI получает URL с маскированными query-параметрами; видимый текст страницы отправляется только после явного согласия. Добавлен парсерный тест на `done`.
- Интеграция добавлена в BrowserScreen, но не собрана и не проверена на устройстве; до успешного Gradle-прогона нельзя считать её подтверждённо работающей.

### CI quota protection

- CircleCI workflow now defaults to disabled and only runs when the pipeline parameter `run_verification=true` is explicitly supplied. This closes the previously ungated CircleCI path that could start Android/backend jobs on a regular push. GitHub Actions remains pull-request/manual only; GitLab CI remains explicitly gated.


- Дополнительное усиление AI-агента: перед признанием `done` и перед каждым действием повторно читается текущий видимый текст страницы. Если текст изменился без смены URL (например, AJAX-обновление), агент обновляет наблюдение и повторно запрашивает план; после трёх последовательных пересмотров из-за меняющегося содержимого он останавливается. После успешного действия счётчик пересмотров сбрасывается. Это закрывает часть гонок между анализом модели и динамическим DOM, но не заменяет проверку конкретного элемента непосредственно в момент выполнения и не является подтверждением компиляции.
- Диалог подтверждения AI-браузера теперь показывает краткое объяснение модели и, для операции fill, предварительный просмотр значения (до 200 символов), чтобы пользователь мог осознанно проверить ввод перед разрешением. Для submit/click подтверждение остаётся обязательным; приложение не может гарантировать смысл действия только по CSS-селектору.
- Устранено окно между проверкой согласия и выполнением AI-действия: подтверждение теперь привязано к origin, полному URL и поколению документа и повторно проверяется непосредственно перед вызовом действия. Это снижает риск исполнения старого одобренного действия после навигации/замены документа; компиляция не подтверждена.
- Кнопка остановки AI-запроса теперь сообщает, что запрос прерван и уже выполненные браузерные действия автоматически не откатываются; это избегает ложного обещания отмены внешних эффектов.
