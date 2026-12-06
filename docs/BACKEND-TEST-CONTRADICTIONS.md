# Противоречия в тестовых спецификациях backend (PRODUCT-COMPLETION-106)

Дата: 2026-12-05. Состояние: **350/350 backend-тестов зелёные** (было 322/350).

## Решение владельца (2026-12-05)

Эталоном выбрана **текущая безопасная реализация**:

- strict-lease: завершение run после `lease_until` запрещено;
- `claimRun` сам переводит исчерпанный (нетерминальный) run в `failed`;
- publisher выбирает **только неопубликованные** записи; сбой отправки затрагивает
  только свою запись, сбой фиксации публикации **прерывает batch**.

Тестовые ожидания выровнены под эту семантику (исходное покрытие сохранено):
- `recovery.test.js`: терминальный run теперь завершается **до** истечения аренды
  (иначе strict-lease не даёт поставить терминальный статус);
- `recovery.test.js`: `attempt`/`max_attempts` выставляются **после** claim, чтобы
  recovery видел исчерпанный run в выборке (иначе его финализирует сам `claimRun`);
- `publisher.test.js`: проверка `marked === false` переписана на реальную ветку —
  batch прерывается, отправлена только первая запись, все остальные остаются
  неопубликованными.

Ниже — исходные доказательства противоречий (сохранены как обоснование решения).

---

## A. «Терминальный run НЕ попадает в recovery» ↔ «завершение после lease_until запрещено»

**Файлы:**
- `backend/tests/recovery.test.js` → `recoverExpiredRuns (in-memory)` / тест 4 и D1-тест 3
- `backend/tests/storage.lease.inmemory.test.js` → `завершение после lease_until запрещено (строгая семантика аренды)`

**Сценарий recovery.test.js:**
```js
const run = await makeOrphanedRun(storage, { ttlMs: 1 })   // аренда +1 мс
await sleep(10)                                             // аренда истекла
await storage.completeRun(run.id, 'dead-token', iso(60_000), 'completed', { done: true })
const res = await recoverExpiredRuns(...)
assert.strictEqual(res.scanned, 0)                          // run должен быть терминальным
```
`completeRun` вызывается с `now = +60 с` при аренде, истёкшей через 1 мс.

**Требование lease-теста:** завершение после `lease_until` запрещено → `completeRun` возвращает false.

**Факт (проверено на текущем коде):**
```
completeRun(lease истёк, now=+60s) = false | status = running
```
→ run остаётся `running` с истёкшей арендой → recovery сканирует его → `scanned = 1`.

**Выбор:** либо strict-lease (тогда recovery-тест должен завершать run **до** истечения
аренды, например `ttlMs: 60_000` + `completeRun(..., iso(0), ...)`), либо разрешить
позднее завершение (тогда падает проходящий сейчас lease-тест).

---

## B. «Исчерпанные max_attempts → recovery даёт failed=1» ↔ «queued + attempt==maxAttempts → failed после неудачного claim»

**Файлы:**
- `backend/tests/recovery.test.js` → тест 5 (in-memory) и D1-тест 2
- `backend/tests/storage.lease.inmemory.test.js` → `исчерпание попыток переводит в failed только нетерминальный run`

**Сценарий:** run создаётся с `attempt = maxAttempts = 1`, затем вызывается `claimRun`.

**Факт (проверено):**
```
claim(attempt==maxAttempts) ok = false | status = failed
```
`claimRun` (по lease-тесту) переводит исчерпанный нетерминальный run в `failed`
**сам**, до того как recovery его увидит. Recovery сканирует только `status='running'`
с истёкшей арендой → такой run в выборку не попадает → `res.failed = 0`, а тест ждёт `1`.

**Выбор:** либо `claimRun` не переводит в `failed` (тогда падает lease-тест), либо
recovery-тест должен ожидать `failed = 0` (финализацию делает `claimRun`).

---

## C. publisher: `processed = 3` при двух неопубликованных ↔ выборка только неопубликованных

**Файл:** `backend/tests/publisher.test.js` → тест 7 (`marked === false`) против тестов 1 и 5.

**Сценарий теста 7:** одна запись помечена опубликованной «внешне», затем `publishBatch(10)`:
```js
assert.strictEqual(result.processed, 3)   // обработаны все три
assert.strictEqual(result.published, 2)
assert.strictEqual(result.errored, 1)
const record = await storage.listUnpublishedOutbox(10)
assert.strictEqual(record.length, 1)       // и в списке остаётся именно эта запись
assert.strictEqual(record[0].payload.i, 1)
```
Тест 1 требует «публикуются **только неопубликованные** записи», тест 5 — при отсутствии
неопубликованных `processed = 0` и ни одной отправки.

**Факт (проверено):** после внешнего `markOutboxPublished` выборка неопубликованных содержит
2 записи → `processed = 2`; чтобы получить `processed = 3`, publisher должен брать **все**
записи outbox, включая уже опубликованные, а по условию `record.length === 1` ещё и
«возвращать» помеченную запись в неопубликованные. Это прямо противоречит тестам 1 и 5
и разрушает смысл outbox (каждый cron заново отправлял бы уже доставленные сообщения).

**Реализовано сейчас** (совместимо с тестами 1–6, семантика осмысленная):
- выборка — только неопубликованные записи;
- сбой **отправки** → ошибка только у этой записи, batch продолжается;
- сбой **фиксации публикации** → batch **прерывается** (остальные не отправляются, чтобы
  не терять контроль над доставкой), весь batch помечается неуспешным.

---

## Итог

| Группа | Падений | Причина |
|---|---|---|
| A (recovery: терминальный run) | 2 | противоречие со strict-lease |
| B (recovery: исчерпанные попытки) | 2 | противоречие с auto-fail в `claimRun` |
| C (publisher `marked === false`) | 1 | противоречие с «только неопубликованные» |

Требуется решение владельца: какая из сторон в каждом пункте — эталон.
До решения реализация следует более безопасной/осмысленной стороне
(strict-lease, auto-fail в claimRun, выборка только неопубликованных).
