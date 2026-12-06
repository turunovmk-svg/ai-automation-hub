import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { DatabaseSync } from 'node:sqlite'
import fs from 'node:fs'
import path from 'node:path'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { SQLiteD1Adapter } from './helpers/d1-sqlite-adapter.js'
import { recoverExpiredRuns } from '../dist/workflow/recovery.js'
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

async function orphan(storage, ttlMs = 1) {
  const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, workflowDefinitionSnapshot: SNAP, input: {} })
  await storage.claimRun(run.id, 'tok', new Date().toISOString(), new Date(Date.now() + (ttlMs)).toISOString())
  await sleep(10)
  return run
}

describe('№76: компенсация cooldown при сбое создания outbox', () => {
  it('mark ок, insert падает → следующий recovery повторяет попытку БЕЗ ожидания окна (in-memory)', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 60_000 // большое окно: без компенсации ждали бы минуту

    // Саботаж: insert падает
    const orig = storage.createOutboxRecordIfAbsent.bind(storage)
    storage.createOutboxRecordIfAbsent = async () => { throw new Error('storage down at insert') }
    const r1 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r1.errors, 1, 'ошибка видна в статистике, не маскируется как успех')
    assert.strictEqual(r1.enqueued, 0)
    // Компенсация сработала: отметка сброшена
    assert.strictEqual((await storage.getById(run.id)).lastRecoveryAt, undefined, 'lastRecoveryAt сброшен после сбоя insert')

    // Storage восстановился — сразу следующий cron (окно НЕ истекло) повторяет попытку
    storage.createOutboxRecordIfAbsent = orig
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 1, 'следующий recovery без ожидания полного окна создал сообщение')
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 1)
  })

  it('тот же сценарий на реальном SQLite', async () => {
    const storage = makeD1Storage()
    const run = await orphan(storage)
    const COOLDOWN = 60_000

    const orig = storage.createOutboxRecordIfAbsent.bind(storage)
    storage.createOutboxRecordIfAbsent = async () => { throw new Error('db down') }
    const r1 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r1.errors, 1)

    // На SQLite: last_recovery_at должен быть NULL после компенсации
    const row = await storage.db.prepare('SELECT last_recovery_at FROM workflow_runs WHERE id = ?').bind(run.id).first()
    assert.strictEqual(row.last_recovery_at, null, 'SQLite: last_recovery_at сброшен условным UPDATE')

    storage.createOutboxRecordIfAbsent = orig
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 1, 'SQLite: повторная попытка сразу, без ожидания окна')
  })

  it('сбой insert НЕ сбрасывает состояние нового поколения lease (claim между mark и insert)', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 60_000

    // mark пройдёт, затем "происходит claim" (новое поколение lease → lastRecoveryAt=NULL), затем insert падает
    const origInsert = storage.createOutboxRecordIfAbsent.bind(storage)
    storage.createOutboxRecordIfAbsent = async () => {
      // имитируем claim между mark и insert
      await storage.claimRun(run.id, 'tok-new', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
      throw new Error('insert failed after claim')
    }
    const r1 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r1.errors, 1)
    // Компенсация не должна затронуть новое поколение: lastRecoveryAt остаётся NULL от claim,
    // а lease нового поколения жива — run не должен попадать в recovery
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'running')
    assert.ok(after.leaseUntil && after.leaseUntil >= iso(), 'lease нового поколения жива')
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.scanned, 0, 'активная аренда нового поколения не сканируется')
  })

  it('конфликт UNIQUE (created=false) НЕ сбрасывает cooldown и не уничтожает запись', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 60_000

    // Первая постановка успешна (запись создана, но не опубликована)
    const r1 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r1.enqueued, 1)
    // Имитируем: mark не сработал (окно активно) — второй cron в окне
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 0, 'в окне дубль не создаётся')
    assert.strictEqual(r2.errors, 0, 'конфликт/окно — не ошибка')
    // Запись на месте, cooldown сохранён
    assert.strictEqual((await storage.listUnpublishedOutbox(10)).length, 1)
    assert.ok((await storage.getById(run.id)).lastRecoveryAt, 'cooldown сохранён после успешной постановки')
  })

  it('конкурирующие recovery при сбое insert: компенсация не создаёт дублей', async () => {
    const storage = makeD1Storage()
    await orphan(storage)
    const COOLDOWN = 60_000

    let failCount = 0
    const orig = storage.createOutboxRecordIfAbsent.bind(storage)
    storage.createOutboxRecordIfAbsent = async (...a) => {
      failCount++
      if (failCount <= 5) throw new Error('transient') // первые 5 падают
      return orig(...a)
    }
    // Несколько конкурентных recovery со сбоем
    const rs = await Promise.all(Array.from({ length: 5 }, () =>
      recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })))
    const errs = rs.reduce((s, r) => s + r.errors, 0)
    assert.ok(errs >= 1, 'ошибки видны')
    // После восстановления storage — одна запись
    storage.createOutboxRecordIfAbsent = orig
    const rFinal = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(rFinal.enqueued, 1)
    assert.strictEqual((await storage.listUnpublishedOutbox(100)).length, 1, 'ровно одна активная запись')
  })

  it('после claim и повторного истечения lease — следующий цикл recovery работает', async () => {
    const storage = new InMemoryRunStorage()
    const run = await orphan(storage)
    const COOLDOWN = 60_000
    await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    const pub = new OutboxPublisher(storage, async () => {})
    await pub.publishBatch(10)

    const c = await storage.claimRun(run.id, 'tok2', new Date().toISOString(), new Date(Date.now() + (1)).toISOString())
    assert.ok(c.ok)
    await sleep(10)
    const r2 = await recoverExpiredRuns({ runStorage: storage, now: iso, cooldownMs: COOLDOWN })
    assert.strictEqual(r2.enqueued, 1, 'новый цикл после claim и истечения lease')
  })
})
