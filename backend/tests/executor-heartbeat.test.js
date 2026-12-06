import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { WorkflowExecutor } from '../dist/workflow/executor.js'
import { buildWorkflowRunMessage } from '../dist/workflow/queue-message.js'

const delaySnapshot = (ms) => ({
  id: 'wf-1', name: 'slow', version: 1,
  nodes: [{ id: 'd1', type: 'delay', name: 'wait', config: { delayMs: ms } }],
  connections: [],
  createdAt: '2026-01-01T00:00:00.000Z',
  updatedAt: '2026-01-01T00:00:00.000Z',
})

const fastSnapshot = {
  id: 'wf-1', name: 'fast', version: 1,
  nodes: [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
  connections: [],
  createdAt: '2026-01-01T00:00:00.000Z',
  updatedAt: '2026-01-01T00:00:00.000Z',
}

// Обёртка: считает renewLease и может форсировать отказ
class CountingStorage extends InMemoryRunStorage {
  constructor(failRenew = false) {
    super()
    this.renewCalls = 0
    this.failRenew = failRenew
  }
  async renewLease(runId, leaseToken, now, ttlMs) {
    this.renewCalls++
    if (this.failRenew) return false
    return super.renewLease(runId, leaseToken, now, ttlMs)
  }
}

async function makeRun(storage, snapshot) {
  return storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: snapshot, input: {} })
}

describe('Executor heartbeat', () => {
  it('workflow дольше первоначального TTL завершается успешно благодаря heartbeat', async () => {
    const storage = new CountingStorage()
    const run = await makeRun(storage, delaySnapshot(300)) // 300ms выполнения
    const executor = new WorkflowExecutor({
      runStorage: storage,
      leaseTtlMs: 120,          // аренда 120ms < 300ms выполнения
      heartbeatIntervalMs: 20,  // heartbeat каждые 20ms продлевает аренду
    })

    const result = await executor.execute(buildWorkflowRunMessage(run.id, 'wf-1'))
    assert.strictEqual(result.outcome, 'completed', `ожидался completed, получено ${result.outcome}: ${result.reason}`)
    assert.strictEqual(result.status, 'completed')
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'completed')
    assert.ok(after.output, 'output сохранён')
    assert.ok(storage.renewCalls >= 2, `heartbeat вызывал renewLease (${storage.renewCalls} раз)`)
  })

  it('heartbeat-ошибка (renewLease=false) → потеря владения, результат НЕ сохраняется', async () => {
    const storage = new CountingStorage(true) // renew всегда false
    const run = await makeRun(storage, fastSnapshot)
    const executor = new WorkflowExecutor({
      runStorage: storage,
      leaseTtlMs: 60_000,
      heartbeatIntervalMs: 5,
    })

    const result = await executor.execute(buildWorkflowRunMessage(run.id, 'wf-1'))
    assert.strictEqual(result.outcome, 'skipped-claim')
    assert.match(result.reason || '', /lease lost/)
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'running', 'run не завершён чужим успехом')
    assert.strictEqual(after.output, undefined, 'output не записан после потери аренды')
  })

  it('heartbeat останавливается после завершения workflow (нет фоновых задач)', async () => {
    const storage = new CountingStorage()
    const run = await makeRun(storage, fastSnapshot)
    const executor = new WorkflowExecutor({
      runStorage: storage, leaseTtlMs: 60_000, heartbeatIntervalMs: 5,
    })
    await executor.execute(buildWorkflowRunMessage(run.id, 'wf-1'))
    const callsAtEnd = storage.renewCalls
    await new Promise((r) => setTimeout(r, 30)) // ждём дольше интервала
    assert.strictEqual(storage.renewCalls, callsAtEnd, 'после завершения heartbeat не вызывается')
  })

  it('старый executor не записывает результат после того, как другой получил владение', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeRun(storage, delaySnapshot(80))

    // executor1: короткая аренда, без heartbeat — аренда истечёт во время выполнения
    const ex1 = new WorkflowExecutor({ runStorage: storage, leaseTtlMs: 1, heartbeatEnabled: false })
    const p1 = ex1.execute(buildWorkflowRunMessage(run.id, 'wf-1'))

    // Пока ex1 выполняет delay(80ms), "executor2" перехватывает и завершает run
    await new Promise((r) => setTimeout(r, 20))
    const c2 = await storage.claimRun(run.id, 'tok2', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
    assert.ok(c2.ok, 're-claim после истечения аренды')
    await storage.completeRun(run.id, 'tok2', new Date().toISOString(), 'completed', { winner: 'ex2' })

    const r1 = await p1
    assert.strictEqual(r1.outcome, 'skipped-claim', 'старый executor не завершил run')
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'completed')
    assert.deepStrictEqual(after.output, { winner: 'ex2' }, 'результат нового владельца не перезаписан')
  })

  it('без heartbeat длительный workflow теряет аренду (контрольный негатив)', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeRun(storage, delaySnapshot(80))
    const executor = new WorkflowExecutor({
      runStorage: storage, leaseTtlMs: 1, heartbeatEnabled: false,
    })
    const result = await executor.execute(buildWorkflowRunMessage(run.id, 'wf-1'))
    assert.strictEqual(result.outcome, 'skipped-claim', 'без heartbeat аренда истекла, completeRun отклонён')
    assert.strictEqual((await storage.getById(run.id)).status, 'running')
  })
})
