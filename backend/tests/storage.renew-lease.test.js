import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { DatabaseSync } from 'node:sqlite'
import fs from 'node:fs'
import path from 'node:path'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { SQLiteD1Adapter } from './helpers/d1-sqlite-adapter.js'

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

function iso(offsetMs = 0) {
  return new Date(Date.now() + offsetMs).toISOString()
}

async function makeClaimedRun(storage, { ttlMs = 60_000, token = 'tok-1', maxAttempts, attempt } = {}) {
  const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, input: { x: 1 } })
  if (maxAttempts !== undefined || attempt !== undefined) {
    await storage.updateRun(run.id, { maxAttempts, attempt })
  }
  const claim = await storage.claimRun(run.id, token, new Date().toISOString(), new Date(Date.now() + (ttlMs)).toISOString())
  assert.ok(claim.ok, 'claim must succeed')
  return { run, claim }
}

// Общие сценарии для обоих хранилищ
function renewLeaseSuite(name, makeStorage) {
  describe(`renewLease (${name})`, () => {
    it('действующий токен продлевает аренду (lease_until увеличивается)', async () => {
      const storage = makeStorage()
      const { run } = await makeClaimedRun(storage, { ttlMs: 1000, token: 't1' })
      const before = (await storage.getById(run.id)).leaseUntil
      await new Promise((r) => setTimeout(r, 20))
      const now = iso()
      const ok = await storage.renewLease(run.id, 't1', now, 5000)
      assert.strictEqual(ok, true)
      const after = (await storage.getById(run.id)).leaseUntil
      assert.ok(new Date(after).getTime() > new Date(before).getTime(), 'lease_until продлён')
      assert.ok(new Date(after).getTime() >= new Date(now).getTime() + 4999, 'lease_until ≈ now+ttl')
    })

    it('неправильный токен не продлевает аренду', async () => {
      const storage = makeStorage()
      const { run } = await makeClaimedRun(storage, { token: 'right' })
      const before = (await storage.getById(run.id)).leaseUntil
      const ok = await storage.renewLease(run.id, 'wrong', iso(), 5000)
      assert.strictEqual(ok, false)
      assert.strictEqual((await storage.getById(run.id)).leaseUntil, before)
    })

    it('просроченная аренда не продлевается', async () => {
      const storage = makeStorage()
      const { run } = await makeClaimedRun(storage, { ttlMs: 1, token: 't1' })
      await new Promise((r) => setTimeout(r, 10))
      // now сильно позже lease_until
      const futureNow = iso(60_000)
      const ok = await storage.renewLease(run.id, 't1', futureNow, 5000)
      assert.strictEqual(ok, false, 'истёкшую аренду нельзя продлить')
    })

    it('терминальный run не продлевается', async () => {
      const storage = makeStorage()
      const { run } = await makeClaimedRun(storage, { token: 't1' })
      await storage.completeRun(run.id, 't1', iso(), 'completed', { ok: 1 })
      const ok = await storage.renewLease(run.id, 't1', iso(), 5000)
      assert.strictEqual(ok, false)
      assert.strictEqual((await storage.getById(run.id)).status, 'completed')
    })

    it('старый токен после re-claim не может продлить аренду (fencing)', async () => {
      const storage = makeStorage()
      const { run } = await makeClaimedRun(storage, { ttlMs: 1, token: 'old' })
      await new Promise((r) => setTimeout(r, 10))
      const c2 = await storage.claimRun(run.id, 'new', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
      assert.ok(c2.ok)
      const ok = await storage.renewLease(run.id, 'old', iso(), 5000)
      assert.strictEqual(ok, false, 'устаревший токен не продлевает')
      // новая аренда нетронута
      const after = await storage.getById(run.id)
      assert.strictEqual(after.leaseToken, 'new')
    })

    it('конкурентное продление и перехват: только владелец продлевает', async () => {
      const storage = makeStorage()
      const { run } = await makeClaimedRun(storage, { ttlMs: 1, token: 'A' })
      await new Promise((r) => setTimeout(r, 10))
      // B перехватывает
      const cB = await storage.claimRun(run.id, 'B', new Date().toISOString(), new Date(Date.now() + (60_000)).toISOString())
      assert.ok(cB.ok)
      // A пытается продлить — отклонено
      assert.strictEqual(await storage.renewLease(run.id, 'A', iso(), 9000), false)
      // B продлевает успешно
      assert.strictEqual(await storage.renewLease(run.id, 'B', iso(), 9000), true)
    })
  })
}

renewLeaseSuite('in-memory', () => new InMemoryRunStorage())
renewLeaseSuite('D1 (real SQLite)', () => makeD1Storage())
