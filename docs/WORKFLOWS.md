# AI Automation Hub — формат workflow и справка по шагам

Версия документа: 1.0 (соответствует приложению v1.0.0).

## Общий формат сценария

Сценарий (workflow) — это JSON-документ:

```json
{
  "id": "my-scenario",
  "name": "Моё имя",
  "version": 1,
  "steps": [ ... ]
}
```

Ограничения: размер JSON ≤ 64 KiB, шагов верхнего уровня ≤ 1000, глубина вложенности ≤ 10, длина строки ≤ 10 000 символов.

## Типы значений

| type | value |
|---|---|
| `"null"` | — |
| `"boolean"` | `true` / `false` |
| `"number"` | число (double) |
| `"string"` | строка; `{{имя}}` внутри строки — ссылка на переменную |

## Шаги

### set-variable
```json
{ "type": "set-variable", "key": "x", "value": { "type": "number", "value": 5 } }
```
Имя переменной: `[a-zA-Z_][a-zA-Z0-9_]*`.

### delay
```json
{ "type": "delay", "ms": 5000 }
```
0…60000 мс.

### condition
```json
{
  "type": "condition",
  "left": { "type": "string", "value": "{{x}}" },
  "operator": ">=",
  "right": { "type": "number", "value": 10 },
  "onTrue": [ ...шаги... ],
  "onFalse": [ ...шаги... ]
}
```
Операторы: `==`, `!=`, `<`, `<=`, `>`, `>=`, `contains`, `startsWith`, `endsWith`.

### notification
```json
{ "type": "notification", "title": "Готово", "message": "x = {{x}}" }
```
Показывает системное уведомление (нужно разрешение POST_NOTIFICATIONS на Android 13+; приложение запрашивает его при старте). В title/message поддерживаются подстановки `{{переменная}}`.

### user-confirmation
```json
{
  "type": "user-confirmation", "prompt": "Продолжить?",
  "onConfirm": [ ... ], "onCancel": [ ... ]
}
```
Только для запуска из UI (в фоне/по расписанию шаг отклоняется).

### launch-app
```json
{ "type": "launch-app", "packageName": "com.android.settings" }
```
Запускает приложение по имени пакета.

### http-request
```json
{
  "type": "http-request",
  "method": "POST",
  "url": "https://api.telegram.org/bot{{secret:telegramBotToken}}/sendMessage",
  "headers": { "Content-Type": "application/json" },
  "query": { "chat_id": "{{chatId}}" },
  "body": "{\"text\":\"{{message}}\"}",
  "timeoutMs": 15000,
  "maxRetries": 2,
  "retryDelayMs": 1000,
  "allowUnsafeRetry": false,
  "storeResponseAs": "response",
  "storeStatusAs": "status",
  "extract": { "messageId": "result.message_id" },
  "failOnHttpError": true
}
```

- method: GET, POST, PUT, PATCH, DELETE, HEAD.
- Подстановки в url/headers/query/body: `{{переменная}}` и `{{secret:имя}}` (секреты из экрана «Секреты», значения не логируются).
- Безопасность (SSRF): только http/https, без credentials в URL, блокируются loopback/private/link-local/CGNAT/metadata-адреса (проверка после DNS), редиректы перепроверяются (макс. 3), ответ обрезается до 2 MiB, таймаут 1…120 с.
- Повторы: только при транспортной ошибке, либо при HTTP ≥ 500 для безопасных методов (GET/HEAD); для POST/PATCH требуется `allowUnsafeRetry: true`.
- `extract` — извлечение полей JSON-ответа в переменные по пути `a.b.0.c`.
- При `failOnHttpError: true` (по умолчанию) статус ≥ 400 завершает сценарий ошибкой; иначе ответ и статус сохраняются в переменные.

### loop
```json
{ "type": "loop", "count": 5, "body": [ ...шаги... ] }
```
1…1000 итераций, остановка по отмене.

### foreach
```json
{ "type": "foreach", "listVariable": "items", "itemVariable": "item", "body": [ ... ] }
```
Перебирает JSON-массив из переменной; текущий элемент — в `itemVariable`. До 1000 элементов.

## Секреты

Экран «Секреты»: имена + значения API-ключей/токенов. Хранение — AES-256-GCM, мастер-ключ в Android Keystore. Значения не отображаются в UI и не попадают в логи/историю. В сценариях: `{{secret:имя}}`.

## Экспорт / импорт

Кнопка «Экспорт» кладёт в буфер обмена документ:
```json
{ "app": "ai-automation-hub", "version": 1, "exportedAt": ..., "scripts": [ ... ] }
```
«Импорт» принимает этот документ или одиночный сценарий; при конфликте id назначается новый (`imp-…`), существующие сценарии не перезаписываются.

## Триггеры и ограничения Android

- Ручной запуск из UI (с подтверждениями, если нужны).
- Фоновый запуск через WorkManager и расписания (интервал/ежедневно) — с блокировкой от дублей (SQLite lease, TTL + heartbeat).
- Ограничения ОС: Doze/ économия батареи могут задерживать фоновые задачи; после перезагрузки расписания восстанавливаются при старте приложения; дол Goaживущие процессы не гарантируются — это ограничение Android, а не приложения.
