import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { DatabaseSync } from 'node:sqlite'
import fs from 'node:fs'
import path from 'node:path'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { SQLiteD1Adapter } from './helpers/d1-sqlite-adapter.js'
import { recoverExpiredRuns, DEFAULT_RECOVERY_COOLDOWN_MS } from '../dist/workflow/recovery.js'
import { OutboxPublisher } from '../dist/workflow/publisher.js'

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

const SNAP = {
  id: 'wf-1', name: 'w', version: 1,
  nodes: [{ id: 'n1', type: 'set-variable', name: 'S', config: { key: 'k', value: 'v' } }],
  connections: [],
  createdAt: '2026-01-01T00:00:00.000Z', updatedAt: '2026-01-01T00:00:00.000Z',
}
const iso = () => new Date().toISOString()
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

// Малый cooldown для тестов (50ms); окно проверяем реальным временем
async function orphan(storage, ttlMs = 1) {
  const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: SNAP, input: {} })
  await storage.claimRun(run.id, 'tok', new Date().toISOString(), new Date(Date.now() + (ttlMs)).toISOString())
  await sleep(10) // аренда истекла
  return run
}

describe('№74: окно ожидания recovery ограничивает дубли', () => {
  it('5 последовательных cron без claim → только 1 сообщение (in-memory, cooldown 10s)', async () => {
    const storage = new InMemoryRunStorage()
    await orphan(storage)
    const COOLDOWN = 10_000

    let totalEnqueued = 0
    for (let i = 0; i < 5; i++) {
      const r = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
      totalEnqueued += r.enqueued
    }
    assert.strictEqual(totalEnqueued, 1, `за 5 cron должно быть 1 сообщение, получено ${totalEnqueued}`)
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 1)
  })

  it('после истечения окна (потеря сообщения) → повторная постановка (cooldown 50ms)', async () => {
    const storage = new InMemoryRunStorage()
    await orphan(storage)
    const COOLDOWN = 50

    const r1 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r1.enqueued, 1)
    // Публикуем (ключ снят), claim не происходит — сообщение "потеряно"
    const pub = new OutboxPublisher(storage, async () => {})
    await pub.publishBatch(10)

    await sleep(60) // окно истекло
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 1, 'после окна потерянное сообщение не блокирует recovery навсегда')
  })

  it('после claim + нового истечения lease → новый цикл recovery (last_recovery_at сброшен)', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 10_000

    await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    const c = await storage.claimRun(run.id, 'tok2', new Date().toISOString(), new Date(Date.now() + (1)).toISOString())
    assert.ok(c.ok)
    assert.strictEqual(c.run.lastRecoveryAt, undefined, 'claim сбросил lastRecoveryAt')
    await sleep(10) // новая аренда истекла
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 1, 'новое поколение аренды → свежее окно → recovery возможен')
  })

  it('5 cron без claim на реальном SQLite → 1 сообщение; 10 konkurrierende в окне → 0 новых', async () => {
    const storage = makeD1Storage()
    await orphan(storage)
    const COOLDOWN = 10_000

    let total = 0
    for (let i = 0; i < 5; i++) {
      const r = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
      total += r.enqueued
    }
    assert.strictEqual(total, 1, 'SQLite: 5 cron → 1 сообщение')

    const results = await Promise.all(Array.from({ length: 10 }, () =>
      recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })))
    assert.strictEqual(results.reduce((s, r) => s + r.enqueued, 0), 0, 'конкурентные в пределах окна → 0 новых')
    assert.strictEqual((await storage.listUnpublishedOutbox(100)).length, 1)
  })

  it('10 konkurrierende recovery при свежем окне на SQLite → ровно 1 сообщение (атомарность)', async () => {
    const storage = makeD1Storage()
    await orphan(storage)
    const COOLDOWN = 10_000
    const results = await Promise.all(Array.from({ length: 10 }, () =>
      recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })))
    const total = results.reduce((s, r) => s + r.enqueued, 0)
    assert.strictEqual(total, 1, 'атомарно: только один konkurent создал сообщение')
    assert.strictEqual((await storage.listUnpublishedOutbox(100)).length, 1)
  })

  it('сбой публикации не теряет задание; повторный cron в окне → 0 дублей', async () => {
    const storage = new InMemoryRunStorage()
    await orphan(storage)
    const COOLDOWN = 10_000
    await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })

    const pub = new OutboxPublisher(storage, async () => { throw new Error('queue down') })
    const res = await pub.publishBatch(10)
    assert.strictEqual(res.published, 0)
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 1, 'запись на месте')

    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 0, 'в пределах окна дубль не создаётся даже после сбоя публикации')
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 1)
  })

  it('Queue приняла, markOutboxPublished упал → запись published=0 с ключом, дедуп держит', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 10_000
    await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })

    const origMark = storage.markOutboxPublished.bind(storage)
    storage.markOutboxPublished = async () => { throw new Error('mark failed') }
    const pub = new OutboxPublisher(storage, async () => {})
    const res = await pub.publishBatch(10)
    assert.strictEqual(res.errored, 1)
    storage.markOutboxPublished = origMark
    const outbox = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(outbox.length, 1, 'запись не потеряна')
    assert.ok(outbox[0].dedupeKey, 'dedupe_key сохранён пока запись не опубликована')

    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 0)
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 1)
  })

  it('терминальный run, активная аренда, исчерпанный max_attempts — корректное поведение', async () => {
    const storage = new InMemoryRunStorage()
    const COOLDOWN = 10_000

    const active = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: SNAP, input: {} })
    await storage.claimRun(active.id, 't', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
    const done = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: SNAP, input: {} })
    await storage.claimRun(done.id, 't', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
    await storage.completeRun(done.id, 't', iso(), 'completed')
    const exhausted = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: SNAP, input: {} })
    await storage.claimRun(exhausted.id, 't', new Date().toISOString(), new Date(Date.now() + (1)).toISOString())
    await storage.updateRun(exhausted.id, { maxAttempts: 1, attempt: 1 })
    await sleep(10)

    const res = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(res.scanned, 1)
    assert.strictEqual(res.failed, 1)
    assert.strictEqual(res.enqueued, 0)
    assert.strictEqual((await storage.getById(exhausted.id)).status, 'failed')
    assert.strictEqual((await storage.getById(done.id)).status, 'completed')
    assert.strictEqual((await storage.getById(active.id)).status, 'running')
  })

  it('дублирующее сообщение не обходит fencing', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 10_000
    await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })

    const c1 = await storage.claimRun(run.id, 'tok-new', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
    assert.ok(c1.ok)
    const c2 = await storage.claimRun(run.id, 'tok-dup', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
    assert.ok(!c2.ok, 'дубль не перехватывает активную аренду')
    const ok = await storage.completeRun(run.id, 'tok', iso(), 'completed')
    assert.strictEqual(ok, false, 'старый токен не завершает после re-claim')
  })

  it('дефолтное окно = 5 минут', () => {
    assert.strictEqual(DEFAULT_RECOVERY_COOLDOWN_MS, 5 * 60 * 1000)
  })
})
