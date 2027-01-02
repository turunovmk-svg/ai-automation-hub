# Блок 2 — Единая архитектура исполнения

Дата: 2027-01-01  
Репозиторий: `turunovmk-svg/ai-automation-hub`  
Рабочая ветка: `fix/p0-main-kotlin-compile-2026-12-22`  
Исходный HEAD для аудита: `f7ac75ec43b9a5639c47edf001268c91adb70c78`  
PR #23 остаётся открытым Draft; base `main` должен оставаться `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Цель

Свести запуск задач из чата, редактора сценариев, расписаний, MCP/REST-коннекторов, Android-действий и Persistent Mode к одному проверяемому контракту исполнения. Общая архитектура не означает, что все источники должны обходить свои политики безопасности: каждый инструмент сохраняет собственные требования к разрешениям, подтверждениям, сетевым ограничениям и среде выполнения.

## Что уже обнаружено в исходниках

| Слой | Наблюдаемая реализация | Оценка |
|---|---|---|
| Исполнение сценария | `app/src/main/java/com/minis/aiautomationhub/script/ScriptEngine.kt`: лимиты шагов/циклов/HTTP, отмена, checkpoint callbacks, secret-taint, in-flight шаги и optional postcondition verifier | PARTIAL: это движок сценариев, не универсальный исполнитель всех инструментов |
| MCP-каталог | `mcp/bridge/McpToolCatalog.kt`: получение инструментов с подключённых серверов, преобразование в `AiTool`, подтверждение по умолчанию | PARTIAL: каталог/описание инструментов не является общей регистрацией и исполнением |
| Persistent Mode | `persistent/PersistentTaskCoordinator.kt`, `PersistentExecutionService` и контракт `docs/design/PERSISTENT_MODE_RUNTIME_CONTRACT.md` | PARTIAL: координатор сохраняет переходы; документированный runtime/UI/device acceptance ещё не завершён |
| Защита | `security/`, secret store, URL/SSRF-политики, подтверждения и checkpoint-валидация | PARTIAL: политики существуют на разных границах и требуют единого контракта вызова, но не удаления специализированных проверок |
| UI и точки запуска | Compose-навигация включает Home/Routes/History/Integrations и связанные экраны | PARTIAL: наличие экрана не доказывает, что каждый путь запускает один и тот же исполнитель |

Важно: названия классов и наличие исходников не считаются доказательством сквозной функциональности. Прежде чем объявлять общий слой готовым, необходимо привязать каждый UI/trigger entrypoint к конкретному execution path и тесту.

## Целевая модель

### 1. Общий жизненный цикл задания

`CREATED → VALIDATING → READY → RUNNING → VERIFYING → COMPLETED`

Допустимые боковые состояния: `WAITING_APPROVAL`, `PAUSED`, `RECOVERY_REQUIRED`, `FAILED`, `CANCELLED`, `TIMED_OUT`. Терминальные состояния нельзя возобновлять под тем же run ID. Повторный запуск создаёт новый run ID.

Каждое задание должно иметь:
- стабильный `taskId` и отдельный `runId`;
- источник запуска (`CHAT`, `WORKFLOW`, `SCHEDULE`, `MCP`, `ANDROID`, `PERSISTENT`);
- версию/отпечаток исполняемого определения;
- явные deadline, step/retry/resource budgets и cancellation scope;
- состояние, revision и checkpoint, сохраняемые до потенциального внешнего side effect;
- события журнала с редактированием секретов;
- разделённые результаты attempted/completed/verified/ambiguous;
- явные разрешения и идентификатор конкретного подтверждённого действия.

### 2. Контракт инструмента

Каждый инструмент, независимо от источника, должен предоставлять:
- уникальный стабильный ID и версию схемы;
- JSON Schema входа и ограниченный формат результата;
- capability/permission declaration и classification of side effects;
- timeout, cancellation, output-size limits и retry/idempotency policy;
- preflight validator, execution adapter и optional postcondition verifier;
- structured failure categories, безопасные diagnostics и secret redaction;
- approval requirement, привязанный к точному action snapshot, а не только к названию инструмента.

MCP/REST/Android/Browser/Shell не должны становиться «безопасными» лишь потому, что зарегистрированы в одном каталоге. Их адаптеры обязаны повторно проверять вход, capability, URL/target и подтверждение непосредственно перед выполнением.

### 3. Разделение ответственности

- **Planner/agent** предлагает план и аргументы; он не вызывает side effects напрямую.
- **Policy/preflight** валидирует схему, разрешения, лимиты, происхождение данных и необходимость подтверждения.
- **Tool registry** перечисляет только реально доступные инструменты и их актуальные capabilities.
- **Execution coordinator** выделяет run ID, сериализует конкурирующие команды, записывает состояние и управляет отменой/тайм-аутом.
- **Adapters** выполняют конкретные операции в соответствующей среде.
- **Verifier** проверяет постусловие независимо от успешного HTTP/MCP/tool response, когда это возможно.
- **Persistent repository** сохраняет состояние/ревизию; возобновление требует проверенного checkpoint.
- **UI** отображает состояние, требуемое подтверждение, доказательства и ограничение среды, но не является источником истины о статусе.

### 4. Запрет повторного side effect

Перед вызовом внешнего действия запись должна обозначить шаг как in-flight. После прерывания:
- завершённый шаг не запускается повторно автоматически;
- шаг с неоднозначным исходом переводит задание в `RECOVERY_REQUIRED`;
- повтор возможен только по политике идемпотентности или после явного решения пользователя;
- подтверждение не переносится на изменившийся URL, target, arguments, workflow fingerprint или action snapshot.

### 5. Интеграция с Persistent Mode

Persistent Mode — управляющий runtime над тем же execution contract, а не второй независимый исполнитель. Он может продолжать только поддерживаемые действия. Для действий, требующих видимого UI/Accessibility/browser foreground, состояние должно быть честным (`WAITING_FOR_DEVICE` либо эквивалент) вместо ложного обещания headless-выполнения. WorkManager — планировщик/триггер, не гарантия непрерывного агента.

## Последовательность реализации блока 2

1. Составить реестр существующих entrypoint-ов и адаптеров: Chat, saved workflow, schedule, MCP, browser, Android, Persistent Mode.
2. Зафиксировать интерфейсы capability/tool descriptor, invocation context, structured result/failure и verifier.
3. Сопоставить текущие ScriptEngine/MCP/Android/HTTP/browser adapters с контрактом и отметить несовместимости без массовой замены рабочих путей.
4. Добавить тесты контракта: недоступный инструмент, неверная схема, отсутствие permission, timeout/cancellation, output limit, approval snapshot drift, secret redaction, ambiguous outcome.
5. Подключать источники по одному через адаптеры; не менять поведение side effects без regression tests.
6. Провести exact-head CI для каждого крупного набора изменений.

## Критерии приёмки

- Все точки запуска ссылаются на один coordinator/contract, а не создают обходные исполнения.
- Инструмент не доступен агенту, если его capability/permission не удовлетворены.
- Подтверждение связано с точным действием и инвалидируется при изменении snapshot.
- Тайм-аут/отмена/ошибка сохраняют корректное состояние; внешние неоднозначные действия не повторяются автоматически.
- `COMPLETED` не означает `VERIFIED` без независимого evidence/postcondition.
- Логи не содержат секреты и не сохраняют неограниченные outputs.
- Тесты проверяют не только чистые policy functions, но и соединение coordinator → adapter → persistence там, где это реализуемо.
- Android background/device limitations документированы, а не скрыты за зелёным JVM CI.

## Границы текущего результата

Это спецификация целевого общего контракта и начальная карта текущих компонентов, а не заявление о завершённой унификации. На момент аудита ScriptEngine, MCP catalog и PersistentTaskCoordinator уже существуют, но имеют разные обязанности. Следующий технический шаг — построить точную таблицу entrypoint → coordinator → adapter → state store → test и затем закрывать разрывы с регрессионными тестами.

## Ограничения репозитория

Не менять `main`; не сливать PR #23; не включать deploy/production backend; не собирать/публиковать APK и не проводить установку/device tests без отдельного разрешения. Все статусы должны опираться на точный SHA и конкретные результаты CI.


## Implementation reconciliation against source at branch HEAD `a91cd9493c892324bedbed078205b33479c3280f`

The repository already contains `script/ToolExecutionContract.kt` and `ai/AiToolRegistry.kt`. The shared contract file defines capability, side-effect, retry-safety, confirmation, cancellation, timeout and output-limit metadata for `ScriptStep`; it is consumed by script preflight. The global `AiToolRegistry` maps a subset of script steps to prompt-facing `AiTool` descriptions. This is more than the initial table stated, but it still does not establish a unified executor:

- `ToolExecutionContract.forStep` is a step classifier, not a registry-wide executor contract for MCP/REST/browser/shell.
- `AiToolRegistry` stores mutable process-global state and previously returned its live `tools.keys` view. Concurrent reads/writes could race, and callers could retain a view that changes after retrieval.
- `McpToolCatalog` separately discovers remote tools and constructs prompt-facing `AiTool` descriptors; MCP calls are performed by `McpAiOrchestrator`, outside the step registry.
- `PersistentTaskRuntime` wraps `ScriptRunner` for durable task lifecycle, but AI/MCP tool orchestration remains a separate path.
- `AiTask` contains a timeout and tool allowlist, but this alone does not enforce every capability at the side-effect boundary. Enforcement must be traced per adapter.

### Block 2 gap, precisely scoped

1. Keep `ToolExecutionContract` as the workflow preflight contract; do not duplicate it with a second enum/model.
2. Make the prompt-facing registry safe under concurrent registration and lookup, return detached snapshots, and add regression tests. Implemented in source/test commits `6eeeca16bee7578ff6d2046358cf568ee4194f5e` and `a91cd9493c892324bedbed078205b33479c3280f`; exact-head CI is pending.
3. Next, introduce a stable descriptor/invocation boundary that composes (rather than replaces) existing `AiTool`, `ToolExecutionContract`, MCP descriptors and adapter-specific authorization. Add adapters one at a time, beginning with MCP/HTTP where the current code already exposes the narrowest seams.
4. Acceptance requires an end-to-end test for validation → authorization/approval → adapter execution → bounded result → durable audit; unit tests of descriptor objects alone are insufficient.

## Block 1 screen/route audit follow-up

The current `AppNavigator.kt` explicitly wires the Integrations screen's `onOpenSecrets` callback to `HubScreenRoute.Secrets`, `onOpenBrowser` to `Browser`, and `onOpenMcpTools` to `McpTools`. Thus the callback is not a no-op; the unresolved product question is whether the integration-specific add/setup action should open the generic Secrets screen or a dedicated setup flow. This must be evaluated against the actual call site and labels before marking it a defect.

The route inventory remains a partial audit: the enum/navigation destinations are present, but every visible action/dialog and callback needs a call-site trace and test. Existing callback parameters with default empty lambdas are only a risk marker, not proof of a broken production action. The exact route/action matrix is still a Block 1 exit requirement.
