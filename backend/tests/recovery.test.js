import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { DatabaseSync } from 'node:sqlite'
import fs from 'node:fs'
import path from 'node:path'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { SQLiteD1Adapter } from './helpers/d1-sqlite-adapter.js'
import { recoverExpiredRuns, RECOVERY_DEDUPE_PREFIX } from '../dist/workflow/recovery.js'
import { OutboxPublisher } from '../dist/workflow/publisher.js'
import { handleQueueBatch } from '../dist/queue-consumer.js'
import { buildWorkflowRunMessage, parseQueueMessage } from '../dist/workflow/queue-message.js'

function makeD1Storage() {
  const adapter = new SQLiteD1Adapter(':memory:', false) // миграции применяет сам тест
  const migrationsDir = path.join(process.cwd(), 'migrations')
  for (const file of fs.readdirSync(migrationsDir).sort()) {
    adapter.exec(fs.readFileSync(path.join(migrationsDir, file), 'utf8'))
  }
  // seed workflow для FK workflow_runs.workflow_id
  adapter.db.prepare(
    `INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
     VALUES ('wf_1', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`
  ).run()
  adapter.db.prepare(
    `INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
     VALUES ('wf-1', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`
  ).run()

  return new D1RunStorage(adapter)
}

const SNAPSHOT = {
  id: 'wf-1', name: 'wf', version: 1,
  nodes: [{ id: 'n1', type: 'set-variable', name: 'S', config: { key: 'k', value: 'v' } }],
  connections: [],
  createdAt: '2026-01-01T00:00:00.000Z', updatedAt: '2026-01-01T00:00:00.000Z',
}

const iso = (offsetMs = 0) => new Date(Date.now() + offsetMs).toISOString()

async function makeOrphanedRun(storage, { ttlMs = 1, maxAttempts = 5, attempt = 0, status } = {}) {
  const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: SNAPSHOT, input: {} })
  // Захват выполняется первым: иначе исчерпанный (attempt >= max_attempts)
  // run был бы переведён в failed самим claimRun, и recovery не увидел бы
  // его в выборке (сканируются только running с истёкшей арендой).
  await storage.claimRun(run.id, 'dead-token', new Date().toISOString(), new Date(Date.now() + (ttlMs)).toISOString()) // аренда истечёт
  if (maxAttempts !== 5 || attempt !== 0) {
    await storage.updateRun(run.id, { maxAttempts, attempt })
  }
  if (status) await storage.updateRun(run.id, { status })
  return run
}

describe('recoverExpiredRuns (in-memory)', () => {
  it('обнаруживает run с истёкшей арендой и создаёт recovery-сообщение в outbox', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1 })
    await new Promise((r) => setTimeout(r, 10))

    const res = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(res.scanned, 1)
    assert.strictEqual(res.enqueued, 1)

    const outbox = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(outbox.length, 1)
    const parsed = parseQueueMessage(outbox[0].payload)
    assert.ok(parsed.ok)
    assert.strictEqual(parsed.message.runId, run.id)
    assert.strictEqual(parsed.message.type, 'workflow-run')
    // run остаётся running (не терминальный), attempt не сброшен
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'running')
    assert.strictEqual(after.attempt, 1)
  })

  it('повторный recovery не создаёт дубли (идемпотентность по dedupe_key)', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1 })
    await new Promise((r) => setTimeout(r, 10))

    await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    const r3 = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(r2.enqueued, 0, 'второй проход не добавил')
    assert.strictEqual(r3.enqueued, 0)
    assert.strictEqual(r2.skipped, 1)
    const outbox = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(outbox.length, 1, 'в outbox ровно одно recovery-сообщение')
  })

  it('активная аренда НЕ попадает в recovery', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 60_000 }) // аренда ещё жива
    const res = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(res.scanned, 0)
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 0)
  })

  it('терминальный run НЕ попадает в recovery', async () => {
    const storage = new InMemoryRunStorage()
    // Завершаем run, пока аренда ещё действует: strict-lease запрещает
    // завершение после lease_until, поэтому терминальный статус ставится
    // ДО истечения аренды — иначе run остался бы running и был бы просканирован.
    const run = await makeOrphanedRun(storage, { ttlMs: 60_000 })
    await storage.completeRun(run.id, 'dead-token', iso(), 'completed', { done: true })
    const res = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(res.scanned, 0)
    assert.strictEqual((await storage.getById(run.id)).status, 'completed')
  })

  it('run с исчерпанными max_attempts становится failed, сообщение не создаётся', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1, maxAttempts: 1, attempt: 1 })
    await new Promise((r) => setTimeout(r, 10))

    const res = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(res.failed, 1)
    assert.strictEqual(res.enqueued, 0)
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'failed', 'исчерпавший попытки run → failed')
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 0)
  })

  it('восстановленное сообщение проходит через существующий Queue consumer и завершает run', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1 })
    await new Promise((r) => setTimeout(r, 10))

    await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    // Публикуем outbox в "очередь" (массив тел)
    const queueBodies = []
    const publisher = new OutboxPublisher(storage, async (payload) => { queueBodies.push(payload) })
    await publisher.publishBatch(10)
    assert.strictEqual(queueBodies.length, 1)

    // Прогоняем через consumer как batch
    const fakeMsg = { body: queueBodies[0], attempts: 1, acked: false, retried: false, ack() { this.acked = true }, retry() { this.retried = true } }
    const outcomes = await handleQueueBatch({ messages: [fakeMsg] }, { runStorage: storage })
    assert.strictEqual(outcomes[0].action, 'ack')
    assert.strictEqual(outcomes[0].result.outcome, 'completed')
    assert.ok(fakeMsg.acked)
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'completed')
    assert.strictEqual(after.attempt, 2, 're-claim увеличил attempt')
  })

  it('сбой публикации outbox не теряет запись восстановления', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1 })
    await new Promise((r) => setTimeout(r, 10))
    await recoverExpiredRuns({ runStorage: storage, now: () => iso() })

    // Publisher с падающей отправкой
    const publisher = new OutboxPublisher(storage, async () => { throw new Error('queue down') })
    const res = await publisher.publishBatch(10)
    assert.strictEqual(res.published, 0)
    assert.strictEqual(res.errored, 1)
    // Запись осталась неопубликованной
    const outbox = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(outbox.length, 1, 'запись восстановления на месте')
    assert.strictEqual(outbox[0].publishAttempts, 1)
  })

  it('два конкурентных recovery не теряют сообщение и не раздувают outbox', async () => {
    const storage = new InMemoryRunStorage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1 })
    await new Promise((r) => setTimeout(r, 10))

    const [a, b] = await Promise.all([
      recoverExpiredRuns({ runStorage: storage, now: () => iso() }),
      recoverExpiredRuns({ runStorage: storage, now: () => iso() }),
    ])
    const totalEnqueued = a.enqueued + b.enqueued
    assert.strictEqual(totalEnqueued, 1, 'ровно одно сообщение создано между двумя вызовами')
    const outbox = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(outbox.length, 1)
  })
})

describe('recoverExpiredRuns (D1, реальный SQLite)', () => {
  it('на SQLite: истёкшая аренда → outbox сообщение, дедупликация работает', async () => {
    const storage = makeD1Storage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1 })
    await new Promise((r) => setTimeout(r, 10))

    const r1 = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(r1.scanned, 1)
    assert.strictEqual(r1.enqueued, 1)

    const r2 = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(r2.enqueued, 0, 'повторный recovery на SQLite не дублирует (UNIQUE dedupe_key)')

    const outbox = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(outbox.length, 1)
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'running')
    assert.strictEqual(after.attempt, 1)
  })

  it('на SQLite: max_attempts исчерпан → failed, без сообщения', async () => {
    const storage = makeD1Storage()
    const run = await makeOrphanedRun(storage, { ttlMs: 1, maxAttempts: 1, attempt: 1 })
    await new Promise((r) => setTimeout(r, 10))
    const res = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(res.failed, 1)
    assert.strictEqual((await storage.getById(run.id)).status, 'failed')
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 0)
  })

  it('на SQLite: активная аренда и терминальный run не сканируются', async () => {
    const storage = makeD1Storage()
    await makeOrphanedRun(storage, { ttlMs: 60_000 }) // активная
    // Завершаем, пока аренда действует (strict-lease).
    const done = await makeOrphanedRun(storage, { ttlMs: 60_000 })
    await storage.completeRun(done.id, 'dead-token', iso(), 'completed')
    const res = await recoverExpiredRuns({ runStorage: storage, now: () => iso() })
    assert.strictEqual(res.scanned, 0)
  })
})
