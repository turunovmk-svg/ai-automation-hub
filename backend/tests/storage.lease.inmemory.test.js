import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'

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

describe('InMemoryRunStorage — claimRun / completeRun / outbox', () => {
  describe('claimRun', () => {
    it('run со статусом queued успешно захватывается', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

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
    })

    it('второй захват при действующей аренде неуспешен, состояние не меняется', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      const first = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(first.ok)

      const second = await storage.claimRun(run.id, 'token-B', NOW2, NOW3)
      assert.ok(!second.ok)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'running')
      assert.strictEqual(fetched.leaseToken, 'token-A')
      assert.strictEqual(fetched.attempt, 1)
      assert.strictEqual(fetched.startedAt, NOW1)
    })

    it('после истечения аренды run можно повторно захватить', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      const first = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(first.ok)

      const second = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(second.ok)
      assert.strictEqual(second.run.status, 'running')
      assert.strictEqual(second.run.leaseToken, 'token-B')
      assert.strictEqual(second.run.leaseUntil, NOW4)
      assert.strictEqual(second.run.attempt, 2)
    })

    it('повторный захват увеличивает attempt ровно на единицу и выдаёт новый токен', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      const again = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(again.ok)
      assert.strictEqual(again.run.attempt, 2)
      assert.notStrictEqual(again.run.leaseToken, 'token-A')
    })

    it('два конкурирующих захвата не могут одновременно получить владение', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      const results = await Promise.all([
        storage.claimRun(run.id, 'token-A', NOW1, NOW2),
        storage.claimRun(run.id, 'token-B', NOW1, NOW2),
      ])

      const owners = results.filter((r) => r.ok)
      assert.strictEqual(owners.length, 1, 'должен быть ровно один владелец')
      assert.strictEqual(owners[0].run.attempt, 1)
      assert.strictEqual(
        results.filter((r) => !r.ok).length,
        1,
        'второй конкурент должен получить ok:false'
      )

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.attempt, 1)
    })

    it('run со статусом completed нельзя захватить повторно', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      const claimed = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(claimed.ok)
      await storage.completeRun(run.id, 'token-A', NOW2, 'completed', { ok: true })

      const attempt = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(!attempt.ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'completed')
    })

    it('run со статусом failed нельзя захватить повторно', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      await storage.updateRun(run.id, { status: 'failed' })

      const attempt = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(!attempt.ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'failed')
    })

    it('при attempt >= max_attempts новые попытки блокируются', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage, 2, 2) // attempt == maxAttempts

      const result = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(!result.ok)
      assert.strictEqual(result.run, undefined)
    })

    it('исчерпание попыток переводит в failed только нетерминальный run', async () => {
      const storage = new InMemoryRunStorage()

      // queued run с attempt == max_attempts → failed
      const queued = await createQueuedRun(storage, 1, 1)
      const r1 = await storage.claimRun(queued.id, 'token-A', NOW1, NOW2)
      assert.ok(!r1.ok)
      assert.strictEqual((await storage.getById(queued.id)).status, 'failed')

      // completed run с attempt == max_attempts остаётся completed (не перезаписывается)
      const completed = await createQueuedRun(storage, 1, 0) // attempt=0: первый claim успешен, после complete re-claim блокируется
      const claimed = await storage.claimRun(completed.id, 'token-A', NOW1, NOW2)
      assert.ok(claimed.ok)
      await storage.completeRun(completed.id, 'token-A', NOW2, 'completed')

      const r2 = await storage.claimRun(completed.id, 'token-B', NOW3, NOW4)
      assert.ok(!r2.ok)
      assert.strictEqual((await storage.getById(completed.id)).status, 'completed')

      // failed run остаётся failed
      const failedRun = await createQueuedRun(storage, 1, 1)
      await storage.updateRun(failedRun.id, { status: 'failed', attempt: 1 })
      const r3 = await storage.claimRun(failedRun.id, 'token-B', NOW3, NOW4)
      assert.ok(!r3.ok)
      assert.strictEqual((await storage.getById(failedRun.id)).status, 'failed')
    })

    it('started_at устанавливается при первом захвате и не меняется при повторном', async () => {
      const storage = new InMemoryRunStorage()
      const run = await createQueuedRun(storage)

      const first = await storage.claimRun(run.id, 'token-A', NOW1, NOW2)
      assert.ok(first.ok)
      assert.strictEqual(first.run.startedAt, NOW1)

      const second = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(second.ok)
      assert.strictEqual(second.run.startedAt, NOW1, 'started_at не должен меняться')
    })
  })

  describe('completeRun', () => {
    async function claimedRun(storage, now = NOW1, leaseUntil = NOW2) {
      const run = await createQueuedRun(storage)
      const claimed = await storage.claimRun(run.id, 'token-A', now, leaseUntil)
      assert.ok(claimed.ok)
      return run
    }

    it('текущий токен позволяет завершить захваченный run', async () => {
      const storage = new InMemoryRunStorage()
      const run = await claimedRun(storage, NOW1, NOW3)

      const ok = await storage.completeRun(run.id, 'token-A', NOW3, 'completed', { result: 1 })

      assert.ok(ok)
      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'completed')
      assert.deepStrictEqual(fetched.output, { result: 1 })
      assert.strictEqual(fetched.finishedAt, NOW3)
    })

    it('неверный токен не позволяет изменить результат', async () => {
      const storage = new InMemoryRunStorage()
      const run = await claimedRun(storage, NOW1, NOW3)

      const ok = await storage.completeRun(run.id, 'token-WRONG', NOW3, 'completed', { x: 1 })
      assert.ok(!ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'running')
      assert.strictEqual((await storage.getById(run.id)).output, undefined)
    })

    it('устаревший токен после повторного захвата не может завершить run', async () => {
      const storage = new InMemoryRunStorage()
      const run = await claimedRun(storage, NOW1, NOW2)

      const reclaimed = await storage.claimRun(run.id, 'token-B', NOW3, NOW4)
      assert.ok(reclaimed.ok)

      const ok = await storage.completeRun(run.id, 'token-A', NOW4, 'completed')
      assert.ok(!ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'running')
      assert.strictEqual((await storage.getById(run.id)).leaseToken, 'token-B')
    })

    it('завершение после lease_until запрещено (строгая семантика аренды)', async () => {
      const storage = new InMemoryRunStorage()
      const run = await claimedRun(storage, NOW1, NOW2) // аренда истекла к NOW3

      const ok = await storage.completeRun(run.id, 'token-A', NOW3, 'completed')
      assert.ok(!ok)
      assert.strictEqual((await storage.getById(run.id)).status, 'running')
    })

    it('нельзя завершить терминальный run повторно или изменить его терминальный статус', async () => {
      const storage = new InMemoryRunStorage()
      const run = await claimedRun(storage, NOW1, NOW3)

      const first = await storage.completeRun(run.id, 'token-A', NOW3, 'completed')
      assert.ok(first)
      assert.strictEqual((await storage.getById(run.id)).status, 'completed')

      const second = await storage.completeRun(run.id, 'token-A', NOW4, 'failed', { code: 'x' })
      assert.ok(!second)
      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'completed')
      assert.strictEqual(fetched.error, undefined)
    })

    it('корректно сохраняет output, error, статус и временные метки', async () => {
      const storage = new InMemoryRunStorage()
      const run = await claimedRun(storage, NOW1, NOW3)
      const error = { code: 'ERR_NODE', message: 'boom', retryable: false }

      const ok = await storage.completeRun(run.id, 'token-A', NOW3, 'failed', undefined, error)
      assert.ok(ok)

      const fetched = await storage.getById(run.id)
      assert.strictEqual(fetched.status, 'failed')
      assert.deepStrictEqual(fetched.output, undefined)
      assert.deepStrictEqual(fetched.error, error)
      assert.strictEqual(fetched.finishedAt, NOW3)
    })
  })

  describe('outbox и createRunWithOutbox', () => {
    it('создаёт run и неопубликованную запись outbox одной операцией', async () => {
      const storage = new InMemoryRunStorage()
      const result = await storage.createRunWithOutbox(
        'key-1',
        'hash-1',
        makeRunData(),
        { queue: 'q1', payload: { a: 1 } }
      )

      assert.ok(result.created)
      assert.strictEqual(result.run.status, 'queued')
      assert.ok(result.outboxId)

      const unpublished = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(unpublished.length, 1)
      assert.strictEqual(unpublished[0].id, result.outboxId)
      assert.strictEqual(unpublished[0].runId, result.run.id)
      assert.strictEqual(unpublished[0].published, false)
      assert.strictEqual(unpublished[0].publishAttempts, 0)
      assert.deepStrictEqual(unpublished[0].payload, { queue: 'q1', payload: { a: 1 } })
    })

    it('повтор с тем же ключом не создаёт второй run и не добавляет запись outbox', async () => {
      const storage = new InMemoryRunStorage()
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
      const unpublished = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(unpublished.length, 1)
      assert.strictEqual(unpublished[0].payload.x, 1)
    })

    it('listUnpublishedOutbox возвращает только неопубликованные и соблюдает лимит', async () => {
      const storage = new InMemoryRunStorage()
      await storage.createRunWithOutbox('k1', 'h1', makeRunData(), { i: 1 })
      await storage.createRunWithOutbox('k2', 'h2', makeRunData(), { i: 2 })
      await storage.createRunWithOutbox('k3', 'h3', makeRunData(), { i: 3 })

      const all = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(all.length, 3)

      const limited = await storage.listUnpublishedOutbox(2)
      assert.strictEqual(limited.length, 2)

      const marked = await storage.markOutboxPublished(all[0].id)
      assert.ok(marked)
      const again = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(again.length, 2)
    })

    it('incrementPublishAttempts и markOutboxPublished работают корректно', async () => {
      const storage = new InMemoryRunStorage()
      const { outboxId } = await storage.createRunWithOutbox('k1', 'h1', makeRunData(), { i: 1 })

      await storage.incrementPublishAttempts(outboxId)
      await storage.incrementPublishAttempts(outboxId)
      const before = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(before[0].publishAttempts, 2)

      const marked = await storage.markOutboxPublished(outboxId)
      assert.ok(marked)
      const after = await storage.listUnpublishedOutbox(10)
      assert.strictEqual(after.length, 0)

      const repeated = await storage.markOutboxPublished(outboxId)
      assert.ok(!repeated, 'повторная отметка уже опубликованной записи не проходит')
    })
  })
})
