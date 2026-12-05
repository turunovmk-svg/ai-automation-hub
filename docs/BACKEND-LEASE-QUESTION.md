# Backend: вопрос по контракту lease API (PRODUCT-COMPLETION-103, п. 7)

## Факты (найдено в коде и тестах)

- Интерфейс `RunStorage` (src/workflow/storage.ts:165): `claimRun(runId, leaseToken, ttlMs: number)`,
  но его же doc-комментарий говорит «lease_until = leaseUntil» (абсолютное время) — интерфейс внутренне противоречив.
- Обе реализации используют абсолютное время:
  - `InMemoryRunStorage.claimRun(runId, leaseToken, now: string, leaseUntil: string)` (storage.ts:419)
  - `D1RunStorage.claimRun(runId, leaseToken, now: string, leaseUntil: string)` (d1-storage.ts, атомарный SQL-claim)
- Продакшн-вызов: `src/workflow/executor.ts:101` — `claimRun(runId, leaseToken, this.leaseTtlMs)` (3 аргумента, TTL).
- Тесты разделены: `storage.lease.d1.test.js` — 4 аргумента (NOW1, NOW2, абсолютные);
  `storage.renew-lease.test.js` — 3 аргумента (ttlMs).
- `renewLease` везде TTL-семантика (`lease_until = now + ttlMs`) — последовательна.
- Остальные tsc-ошибки (22 шт.): `Env.API_TOKEN` нет в типе Env (index.ts:629),
  `idempotencyStoreSet` не определён (index.ts:711) — тоже часть WIP.

## Варианты

**A. Абсолютный контракт** `claimRun(runId, leaseToken, now, leaseUntil)`:
+ соответствует обеим реализациям, doc-комментарию интерфейса и D1 lease-тестам;
+ точное управление истечением lease (важно для D1 SQL `lease_until < now`);
− executor.ts и renew-lease.test.js нужно перевести на 4 аргумента.

**B. TTL-контракт** `claimRun(runId, leaseToken, ttlMs)` (как сейчас в интерфейсе и executor):
+ минимум изменений в вызывающем коде;
− обе реализации уже ушли на абсолютное время; D1-тесты упадут; расхождение останется.

## Вопрос (один, с последствиями)

Какой контракт lease считать итоговым для `claimRun` — **A (абсолютный now/leaseUntil)** или **B (ttlMs)**?

При выборе A: обновлю интерфейс, executor.ts и renew-lease тесты под 4 аргумента, затем снимутся ошибки типов claimRun.
Пока контракт не выбран — backend не трогаю (WIP пользователя), т.к. исправление без решения изменило бы архитектуру наугад.
