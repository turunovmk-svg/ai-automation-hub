import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { D1WorkflowStorage } from '../dist/workflow/d1-storage.js'
import { InMemoryWorkflowStorage } from '../dist/workflow/storage.js'

/**
 * Mock D1Database, поддерживающий таблицу workflows по схеме миграции 001:
 * workflows(id, name, version, definition, created_at, updated_at)
 * definition — JSON { nodes, connections }.
 */
class MockD1Database {
  constructor() {
    this.tables = { workflows: [], workflow_runs: [], workflow_run_steps: [] }
  }
  prepare(sql) { return new MockStatement(this, sql) }
  batch(statements) {
    for (const s of statements) s.run()
    return { results: statements.map(() => ({ meta: { changes: 1 } })) }
  }
}

class MockStatement {
  constructor(db, sql) { this.db = db; this.sql = sql.trim(); this.params = [] }
  bind(...params) { this.params = params; return this }

  async run() {
    const sql = this.sql.toLowerCase()
    if (sql.startsWith('insert into workflows')) {
      const colMatch = this.sql.match(/insert into workflows\s*\(([^)]+)\)/i)
      const row = {}
      if (colMatch) {
        const cols = colMatch[1].split(',').map(c => c.trim())
        cols.forEach((col, i) => { row[col] = this.params[i] })
      }
      this.db.tables.workflows.push(row)
      return { meta: { changes: 1 } }
    }
    if (sql.startsWith('update workflows')) {
      const idParam = this.params[this.params.length - 1]
      const row = this.db.tables.workflows.find(r => r.id === idParam)
      if (row) {
        const setMatch = this.sql.match(/set\s+(.+)\s+where/i)
        if (setMatch) {
          const assignments = setMatch[1].split(',').map(s => s.trim())
          assignments.forEach((a, i) => {
            const [col] = a.split('=').map(s => s.trim())
            row[col] = this.params[i]
          })
        }
      }
      return { meta: { changes: row ? 1 : 0 } }
    }
    return { meta: { changes: 0 } }
  }

  async first() {
    const sql = this.sql.toLowerCase()
    if (sql.startsWith('select') && sql.includes('from workflows')) {
      return this.db.tables.workflows.find(r => r.id === this.params[0]) || null
    }
    return null
  }

  async all() {
    const sql = this.sql.toLowerCase()
    if (sql.startsWith('select') && sql.includes('from workflows')) {
      const rows = [...this.db.tables.workflows].sort((a, b) =>
        (b.created_at || '').localeCompare(a.created_at || '')
      )
      return { results: rows }
    }
    return { results: [] }
  }
}

function makeCreateRequest(overrides = {}) {
  return {
    name: 'Test Workflow',
    nodes: [
      { id: 'n1', type: 'set-variable', name: 'Set A', config: { key: 'a', value: 1 } },
      { id: 'n2', type: 'delay', name: 'Wait', config: { ms: 100 } },
    ],
    connections: [
      { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' },
    ],
    ...overrides,
  }
}

// Один и тот же контракт для обеих реализаций WorkflowStorage
async function contractSuite(label, makeStorage) {
  describe(`WorkflowStorage contract: ${label}`, () => {
    it('create → getById round-trip', async () => {
      const storage = makeStorage()
      const req = makeCreateRequest()
      const created = await storage.create(req)

      assert.ok(created.id.startsWith('wf_'))
      assert.strictEqual(created.name, req.name)
      assert.strictEqual(created.version, 1)
      assert.deepStrictEqual(created.nodes, req.nodes)
      assert.deepStrictEqual(created.connections, req.connections)
      assert.ok(created.createdAt)
      assert.strictEqual(created.updatedAt, created.createdAt)

      const fetched = await storage.getById(created.id)
      assert.deepStrictEqual(fetched, created)
    })

    it('getById возвращает undefined для отсутствующей записи', async () => {
      const storage = makeStorage()
      assert.strictEqual(await storage.getById('wf_nonexistent'), undefined)
    })

    it('create → list возвращает WorkflowListItem с camelCase полями', async () => {
      const storage = makeStorage()
      const a = await storage.create(makeCreateRequest({ name: 'A' }))
      const b = await storage.create(makeCreateRequest({ name: 'B' }))

      const list = await storage.list()
      assert.strictEqual(list.length, 2)
      for (const item of list) {
        assert.ok(item.id)
        assert.ok(item.name)
        assert.strictEqual(typeof item.version, 'number')
        // snake_case не должен утекать в API
        assert.ok(item.createdAt, 'createdAt должен быть определён')
        assert.ok(item.updatedAt, 'updatedAt должен быть определён')
        assert.strictEqual(item.created_at, undefined, 'snake_case created_at не должен присутствовать')
        assert.strictEqual(item.updated_at, undefined, 'snake_case updated_at не должен присутствовать')
        // list не должен содержать полные nodes/connections
        assert.strictEqual(item.nodes, undefined)
        assert.strictEqual(item.connections, undefined)
      }
      const ids = list.map(i => i.id)
      assert.ok(ids.includes(a.id) && ids.includes(b.id))
    })

    it('create → update → getById: version+1, поля обновлены', async () => {
      const storage = makeStorage()
      const created = await storage.create(makeCreateRequest())

      const updated = await storage.update(created.id, {
        name: 'Renamed',
        nodes: [{ id: 'nx', type: 'delay', name: 'X', config: {} }],
      })
      assert.ok(updated)
      assert.strictEqual(updated.id, created.id)
      assert.strictEqual(updated.name, 'Renamed')
      assert.strictEqual(updated.version, 2)
      assert.strictEqual(updated.createdAt, created.createdAt)
      assert.deepStrictEqual(updated.nodes, [{ id: 'nx', type: 'delay', name: 'X', config: {} }])
      // connections не переданы — должны остаться прежними (частичное обновление)
      assert.deepStrictEqual(updated.connections, created.connections)

      const fetched = await storage.getById(created.id)
      assert.deepStrictEqual(fetched, updated)
    })

    it('частичное update только name не затирает nodes/connections', async () => {
      const storage = makeStorage()
      const created = await storage.create(makeCreateRequest())
      const updated = await storage.update(created.id, { name: 'Only Name' })
      assert.strictEqual(updated.name, 'Only Name')
      assert.deepStrictEqual(updated.nodes, created.nodes)
      assert.deepStrictEqual(updated.connections, created.connections)
      assert.strictEqual(updated.version, created.version + 1)
    })

    it('update для отсутствующей записи возвращает undefined', async () => {
      const storage = makeStorage()
      assert.strictEqual(await storage.update('wf_nope', { name: 'x' }), undefined)
    })

    it('definition корректно сериализуется и десериализуется (round-trip через JSON)', async () => {
      const storage = makeStorage()
      const req = makeCreateRequest()
      const created = await storage.create(req)
      const fetched = await storage.getById(created.id)
      // nodes/connections должны быть структурно равны, не строками
      assert.ok(Array.isArray(fetched.nodes))
      assert.ok(Array.isArray(fetched.connections))
      assert.deepStrictEqual(fetched.nodes, req.nodes)
      assert.deepStrictEqual(fetched.connections, req.connections)
    })
  })
}

await contractSuite('D1WorkflowStorage (mock)', () => new D1WorkflowStorage(new MockD1Database()))
await contractSuite('InMemoryWorkflowStorage', () => new InMemoryWorkflowStorage())

describe('D1WorkflowStorage (mock): детали схемы', () => {
  it('create записывает definition как JSON в колонку definition', async () => {
    const db = new MockD1Database()
    const storage = new D1WorkflowStorage(db)
    const req = makeCreateRequest()
    const created = await storage.create(req)

    const row = db.tables.workflows.find(r => r.id === created.id)
    assert.ok(row)
    assert.strictEqual(row.name, req.name)
    assert.strictEqual(row.version, 1)
    assert.strictEqual(typeof row.definition, 'string')
    const parsed = JSON.parse(row.definition)
    assert.deepStrictEqual(parsed.nodes, req.nodes)
    assert.deepStrictEqual(parsed.connections, req.connections)
    // колонок nodes/connections в схеме 001 нет — адаптер их не создаёт
    assert.strictEqual(row.nodes, undefined)
    assert.strictEqual(row.connections, undefined)
  })

  it('list при пустой таблице возвращает []', async () => {
    const storage = new D1WorkflowStorage(new MockD1Database())
    assert.deepStrictEqual(await storage.list(), [])
  })
})
