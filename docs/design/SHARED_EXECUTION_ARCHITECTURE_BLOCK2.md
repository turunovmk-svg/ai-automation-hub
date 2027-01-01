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
