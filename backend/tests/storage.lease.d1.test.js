import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { createSqliteRunStorage } from './helpers/d1-sqlite-adapter.js'

const NOW1 = '2026-01-01T10:00:00.000Z'
const NOW2 = '2026-01-01T10:00:30.000Z'
const NOW3 = '2026-01-01T10:01:00.000Z'
const NOW4 = '2026-01-01T10:02:00.000Z'

function makeRunData(overrides = {}) {
  return {
    workflowId: 'wf_1',
    workflowVersion: 1,
    workflowDefinitionSnapshot: { id: 'wf_1', name: 'Test' },
    input: { key: 'value' },
    ...overrides,
  }
}

async function createQueuedRun(storage, maxAttempts = 5, attempt = 0) {
  return storage.create({
    ...makeRunData(),
    attempt,
    maxAttempts,
  })
}

describe('D1RunStorage (real SQLite) — claimRun / completeRun / outbox', () => {
  async function storageAndRun(maxAttempts = 5) {
    const storage = await createSqliteRunStorage(D1RunStorage)
    const run = await createQueuedRun(storage, maxAttempts)
    return { storage, run }
  }

  describe('claimRun', () => {
    it('run со статусом queued успешно захватывается на реальном SQLite', async () => {
      const { storage, run } = await storageAndRun()

      const result = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)

      assert.ok(result.ok)
      assert.strictEqual(result.run.status, 'running')
      assert.strictEqual(result.run.leaseToken, 'token-A')
      assert.strictEqual(result.run.leaseUntil, NOW2)
      assert.strictEqual(result.run.attempt, 1)
      assert.strictEqual(result.run.startedAt, NOW1)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'running')
      assert.strictEqual(fetched.leaseToken, 'token-A')
      assert.strictEqual(fetched.attempt, 1)
      assert.strictEqual(fetched.startedAt, NOW1)
    })

    it('getById возвращает поля аренды и попыток (D3: SELECT/маппингlease-полей)', async () => {
      const { storage, run } = await storageAndRun()
      await storage.claimRun(run.id, 'token-A', NOW1, NOW2)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.leaseToken, 'token-A')
      assert.strictEqual(fetched.leaseUntil, NOW2)
      assert.strictEqual(fetched.attempt, 1)
      assert.strictEqual(fetched.maxAttempts, 5)
    })

    it('второй захват при действующей аренде неуспешен', async () => {
      const { storage, run } = await storageAndRun()

      const first = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(first.ok)

      const second = await storage.claimRun(run.id, 'token-B', NOW2, NOW3)
      assert.ok(!second.ok)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'running')
      assert.strictEqual(fetched.leaseToken, 'token-A')
      assert.strictEqual(fetched.attempt, 1)
    })

    it('после истечения аренды run можно повторно захватить', async () => {
      const { storage, run } = await storageAndRun()

      const first = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(first.ok)

      const second = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(second.ok)
      assert.strictEqual(second.run.attempt, 2)
      assert.strictEqual(second.run.leaseToken, 'token-B')
    })

    it('повторный захват увеличивает attempt ровно на единицу и выдаёт новый токен', async () => {
      const { storage, run } = await storageAndRun()

      await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      const again = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(again.ok)
      assert.strictEqual(again.run.attempt, 2)
      assert.notStrictEqual(again.run.leaseToken, 'token-A')
    })

    it('два конкурирующих захвата не могут одновременно получить владение (реальный SQLite)', async () => {
      const { storage, run } = await storageAndRun()

      const results = await Promise.all([
        storage.claimRun(run.id, 'token-A', NOW1, NOW2),
        storage.claimRun(run.id, 'token-B', NOW1, NOW2),
      ])

      const owners = results.filter((r) => r.ok)
      assert.strictEqual(owners.length, 1, 'должен быть ровно один владелец')
      assert.strictEqual(results.filter((r) => !r.ok).length, 1)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.attempt, 1)
    })

    it('run со статусом completed нельзя захватить повторно', async () => {
      const { storage, run } = await storageAndRun()

      await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      await storage.completeRun(run.id, 'token-A', NOW2, 'completed')

      const attempt = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(!attempt.ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'completed')
    })

    it('run со статусом failed нельзя захватить повторно', async () => {
      const { storage, run } = await storageAndRun()

      await storage.updateRun(run.id, { status: 'failed' })

      const attempt = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(!attempt.ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'failed')
    })

    it('при attempt >= max_attempts новые попытки блокируются', async () => {
      const storage = await createSqliteRunStorage(D1RunStorage)
      const run = await createQueuedRun(storage, 2, 2) // attempt == maxAttempts

      const result = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(!result.ok)
    })

    it('исчерпание попыток переводит в failed только нетерминальный run', async () => {
      const storage = await createSqliteRunStorage(D1RunStorage)

      const queued = await createQueuedRun(storage, 1, 1)
      await storage.claimRun(queued.id, 'token-A', NOW1, NOW2)
      assert.strictEqual((await storage.getById(queued.id)).status, 'failed')

      const completed = await createQueuedRun(storage, 1, 0) // attempt=0: первый claim успешен, после complete re-claim блокируется
      await storage.claimRun(completed.id, 'token-A', NOW1, NOW2)
      await storage.completeRun(completed.id, 'token-A', NOW2, 'completed')
      await storage.claimRun(completed.id, 'token-B', NOW3, NOW4)
      assert.strictEqual((await storage.getById(completed.id)).status, 'completed')
    })

    it('started_at устанавливается при первом захвате и не меняется при повторном', async () => {
      const { storage, run } = await storageAndRun()

      const first = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(first.ok)
      assert.strictEqual(first.run.startedAt, NOW1)

      const second = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(second.ok)
      assert.strictEqual(second.run.startedAt, NOW1, 'started_at не должен меняться')
    })
  })

  describe('completeRun', () => {
    async function claimed(storage, now = NOW1, leaseUntil = NOW2) {
      const run = await createQueuedRun(storage)
      const claimed = await storage.claimRun(run.id, 'token-A', now, leaseUntil)
      assert.ok(claimed.ok)
      return run
    }

    it('текущий токен завершает захваченный run', async () => {
      const { storage, run } = await storageAndRun(NOW1, NOW3)
      await storage.claimRun(run.id, 'token-A', NOW1, NOW3)

      const ok = await storage.completeRun(run.id, 'token-A', NOW3, 'completed', { result: 1 })
      assert.ok(ok)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'completed')
      assert.deepStrictEqual(fetched.output, { result: 1 })
      assert.strictEqual(fetched.finishedAt, NOW3)
    })

    it('неверный токен не позволяет завершить run', async () => {
      const { storage, run } = await storageAndRun()
      await storage.claimRun(run.id, 'token-A', NOW1, NOW3)

      const ok = await storage.completeRun(run.id, 'token-WRONG', NOW3, 'completed')
      assert.ok(!ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'running')
    })

    it('устаревший токен после повторного захвата не может завершить run', async () => {
      const { storage, run } = await storageAndRun()
      await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      await storage.claimRun(run.id, 'token-B', NOW3, NOW4)

      const ok = await storage.completeRun(run.id, 'token-A', NOW4, 'completed')
      assert.ok(!ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'running')
    })

    it('завершение после lease_until запрещено (строгая семантика)', async () => {
      const { storage, run } = await storageAndRun()
      await storage.claimRun(run.id, 'token-A', NOW1, NOW2)

      const ok = await storage.completeRun(run.id, 'token-A', NOW3, 'completed')
      assert.ok(!ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'running')
    })

    it('нельзя завершить терминальный run повторно', async () => {
      const { storage, run } = await storageAndRun()
      await storage.claimRun(run.id, 'token-A', NOW1, NOW3)
      await storage.completeRun(run.id, 'token-A', NOW3, 'completed')

      const second = await storage.completeRun(run.id, 'token-A', NOW4, 'failed')
      assert.ok(!second)
      assert.strictEqual((await storage.getById(run.id)).status, 'completed')
    })
  })

  describe('outbox', () => {
    it('createRunWithOutbox создаёт run и outbox атомарно (реальный SQLite)', async () => {
      const storage = await createSqliteRunStorage(D1RunStorage)
      const result = await storage.createRunWithOutbox(
        'key-1',
        'hash-1',
        makeRunData(),
        { queue: 'q1', payload: { a: 1 } }
      )

      assert.ok(result.created)
      const unpublished = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(unpublished.length, 1)
      assert.strictEqual(unpublished[0].runId, result.run.id)
      assert.strictEqual(unpublished[0].published, false)
      assert.deepStrictEqual(unpublished[0].payload, { queue: 'q1', payload: { a: 1 } })
    })

    it('конфликт ключа откатывает и run, и outbox (атомарность batch)', async () => {
      const storage = await createSqliteRunStorage(D1RunStorage)
      const first = await storage.createRunWithOutbox(
        'key-1',
        'hash-1',
        makeRunData(),
        { x: 1 }
      )
      const second = await storage.createRunWithOutbox(
        'key-1',
        'hash-1',
        makeRunData(),
        { x: 2 }
      )

      assert.ok(!second.created)
      const runs = await storage.listByWorkflow('wf_1')
      assert.strictEqual(runs.length, 1)
      const unpublished = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(unpublished.length, 1)
      assert.strictEqual(unpublished[0].payload.x, 1)
    })

    it('markOutboxPublished / mark уже опубликованной', async () => {
      const storage = await createSqliteRunStorage(D1RunStorage)
      const { outboxId } = await storage.createRunWithOutbox(
        'k1',
        'h1',
        makeRunData(),
        { i: 1 }
      )

      const first = await storage.markOutboxPublished(outboxId)
      assert.ok(first)
      const second = await storage.markOutboxPublished(outboxId)
      assert.ok(!second)
    })
  })
})
