import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { DatabaseSync } from 'node:sqlite'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { SQLiteD1Adapter } from './helpers/d1-sqlite-adapter.js'

function makeD1Storage() {
  const adapter = new SQLiteD1Adapter(':memory:', false) // миграции применяет сам тест
  const migDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../migrations')
  for (const f of fs.readdirSync(migDir).filter(f => f.endsWith('.sql')).sort()) {
    adapter.exec(fs.readFileSync(path.join(migDir, f), 'utf8'))
  }
  // seed workflows для FK (тесты используют и wf-1, и wf_1)
  adapter.db.prepare(
    `INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
     VALUES ('wf-1', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`
  ).run()
  adapter.db.prepare(
    `INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
     VALUES ('wf_1', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`
  ).run()
  return new D1RunStorage(adapter)
}

async function makeCompletedRun(storage) {
  const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, input: {} })
  const claim = await storage.claimRun(run.id, 'tok-1', new Date().toISOString(), new Date(Date.now() + (60000)).toISOString())
  assert.ok(claim.ok)
  const now = new Date().toISOString()
  const ok = await storage.completeRun(run.id, 'tok-1', now, 'completed', { result: 'ok' })
  assert.strictEqual(ok, true)
  return run
}

const storages = [
  ['in-memory', () => new InMemoryRunStorage()],
  ['D1/SQLite', () => makeD1Storage()],
]

for (const [name, make] of storages) {
  describe(`updateRun terminal guard (${name})`, () => {
    it(`${name}: терминальный run нельзя изменить через updateRun(status/output/error)`, async () => {
      const storage = make()
      const run = await makeCompletedRun(storage)
      const res = await storage.updateRun(run.id, {
        status: 'failed',
        output: { evil: true },
        error: { code: 'X' },
        finishedAt: new Date().toISOString(),
      })
      assert.strictEqual(res, undefined, 'updateRun вернул undefined — запись отклонена')
      const after = await storage.getById(run.id)
      assert.strictEqual(after.status, 'completed')
      assert.deepStrictEqual(after.output, { result: 'ok' })
    })

    it(`${name}: после completeRun можно записать steps (диагностика executor'а)`, async () => {
      const storage = make()
      const run = await makeCompletedRun(storage)
      const res = await storage.updateRun(run.id, {
        steps: [{ id: 's1', runId: run.id, nodeId: 'n1', status: 'completed', attempt: 1 }],
      })
      assert.ok(res, 'steps разрешены после терминала')
      assert.strictEqual(res.steps.length, 1)
      assert.strictEqual(res.status, 'completed', 'статус не тронут')
    })

    it(`${name}: нетерминальный run обновляется как раньше`, async () => {
      const storage = make()
      const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, input: {} })
      const res = await storage.updateRun(run.id, { status: 'running', output: { a: 1 } })
      assert.ok(res)
      assert.strictEqual(res.status, 'running')
      assert.deepStrictEqual(res.output, { a: 1 })
    })
  })
}

describe('№79-D: гонка terminal-guard (SQL-level, реальный SQLite)', () => {
  it('run финализирован между чтением и UPDATE → результат НЕ перезаписан, updateRun вернул undefined', async () => {
    const storage = makeD1Storage()
    const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, input: {} })

    // Детерминированная гонка: подменяем batch, чтобы "другой writer" (completeRun)
    // финализировал run ДО фактического UPDATE внутри updateRun.
    const origBatch = storage.db.batch.bind(storage.db)
    let flipped = false
    storage.db.batch = async (stmts) => {
      if (!flipped) {
        flipped = true
        await origBatch([
          storage.db.prepare(
            "UPDATE workflow_runs SET status='completed', output=?, finished_at=? WHERE id=?"
          ).bind(JSON.stringify({ real: 'result' }), new Date().toISOString(), run.id),
        ])
      }
      return origBatch(stmts)
    }

    const res = await storage.updateRun(run.id, {
      status: 'failed',
      output: { evil: 'overwrite' },
      finishedAt: new Date().toISOString(),
    })
    assert.strictEqual(res, undefined, 'guard в SQL: updateRun вернул undefined (гонка проиграна)')
    const after = await storage.getById(run.id)
    assert.strictEqual(after.status, 'completed', 'статус не перезаписан')
    assert.deepStrictEqual(after.output, { real: 'result' }, 'output не перезаписан')
  })

  it('без гонки нетерминальный run обновляется штатно (guard не мешает)', async () => {
    const storage = makeD1Storage()
    const run = await storage.create({ workflowId: 'wf-1', workflowVersion: 1, input: {} })
    const res = await storage.updateRun(run.id, { status: 'running' })
    assert.ok(res)
    assert.strictEqual(res.status, 'running')
  })
})
