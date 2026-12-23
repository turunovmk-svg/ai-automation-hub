import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { D1WorkflowStorage } from '../dist/workflow/d1-storage.js'
import { InMemoryWorkflowStorage, WorkflowConflictError } from '../dist/workflow/storage.js'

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
      // хук для моделирования конкурентной записи, закоммиченной между нашим чтением и UPDATE:
      // он срабатывает ДО оценки WHERE, как в настоящей гонке
      if (this.db.onBeforeWorkflowUpdate) {
        for (const r of this.db.tables.workflows) this.db.onBeforeWorkflowUpdate(r)
      }
      // Разбираем WHERE как набор условий "col = ?"; параметры WHERE идут после SET-параметров.
      const whereMatch = this.sql.match(/where\s+(.+)$/i)
      const setMatch = this.sql.match(/set\s+(.+?)\s+where/i)
      const setCols = setMatch
        ? setMatch[1].split(',').map(s => s.split('=')[0].trim())
        : []
      const whereConds = whereMatch
        ? whereMatch[1].split(/\s+and\s+/i).map(c => c.split('=')[0].trim())
        : []
      const whereParams = this.params.slice(setCols.length)
      const row = this.db.tables.workflows.find(r =>
        r.id === whereParams[0] &&
        r.version === whereParams[1] &&
        (whereParams[2] == null || r.owner_id === whereParams[3])
      )
      if (row) {
        setCols.forEach((col, i) => { row[col] = this.params[i] })
        return { meta: { changes: 1 } }
      }
      return { meta: { changes: 0 } }
    }
    return { meta: { changes: 0 } }
  }

  async first() {
    const sql = this.sql.toLowerCase()
    if (sql.startsWith('select') && sql.includes('from workflows')) {
      return this.db.tables.workflows.find(r =>
        r.id === this.params[0] && (this.params[1] == null || r.owner_id === this.params[1])
      ) || null
    }
    return null
  }

  async all() {
    const sql = this.sql.toLowerCase()
    if (sql.startsWith('select') && sql.includes('from workflows')) {
      const rows = [...this.db.tables.workflows]
        .filter(r => this.params[0] == null || r.owner_id === this.params[0])
        .sort((a, b) => (b.created_at || '').localeCompare(a.created_at || ''))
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


    it('owner-scoped reads do not return another user workflow', async () => {
      const storage = makeStorage()
      const owned = await storage.create(makeCreateRequest({ name: 'A' }), 'user-a')
      const other = await storage.create(makeCreateRequest({ name: 'B' }), 'user-b')
      assert.equal((await storage.list('user-a')).length, 1)
      assert.equal((await storage.list('user-a'))[0].id, owned.id)
      assert.equal(await storage.getById(other.id, 'user-a'), undefined)
      assert.equal(await storage.update(other.id, { name: 'stolen' }, 'user-a'), undefined)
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

describe('D1WorkflowStorage: optimistic concurrency', () => {
  it('обычное update с актуальной версией проходит, version+1', async () => {
    const db = new MockD1Database()
    const storage = new D1WorkflowStorage(db)
    const created = await storage.create(makeCreateRequest())

    const updated = await storage.update(created.id, { name: 'v2 name' })
    assert.ok(updated)
    assert.strictEqual(updated.version, 2)
    assert.strictEqual(updated.name, 'v2 name')

    const row = db.tables.workflows.find(r => r.id === created.id)
    assert.strictEqual(row.version, 2)
    assert.strictEqual(row.name, 'v2 name')
  })

  it('гонка: версия изменилась между чтением и записью → конфликт, данные не перезаписаны', async () => {
    const db = new MockD1Database()
    const storage = new D1WorkflowStorage(db)
    const created = await storage.create(makeCreateRequest({ name: 'original' }))

    // Имитируем конкурентное обновление, которое "коммитится" после нашего getById,
    // но до нашего UPDATE: хук меняет версию и имя в строке до оценки WHERE.
    db.onBeforeWorkflowUpdate = (row) => {
      if (row.id === created.id && row.version === 1) {
        row.version = 2
        row.name = 'concurrent-write'
        row.definition = JSON.stringify({ nodes: [], connections: [] })
      }
    }

    // update читает версию 1, но к моменту UPDATE в БД уже версия 2 → changes=0 → конфликт
    await assert.rejects(
      () => storage.update(created.id, { name: 'my-write' }),
      (err) => {
        assert.ok(err instanceof WorkflowConflictError)
        assert.strictEqual(err.workflowId, created.id)
        assert.strictEqual(err.expectedVersion, 1)
        assert.strictEqual(err.actualVersion, 2)
        return true
      }
    )

    // Данные konkurentной записи НЕ перезаписаны
    const row = db.tables.workflows.find(r => r.id === created.id)
    assert.strictEqual(row.version, 2)
    assert.strictEqual(row.name, 'concurrent-write')
    assert.deepStrictEqual(JSON.parse(row.definition), { nodes: [], connections: [] })

    db.onBeforeWorkflowUpdate = undefined
  })

  it('после конфликта повторный update с актуальными данными проходит', async () => {
    const db = new MockD1Database()
    const storage = new D1WorkflowStorage(db)
    const created = await storage.create(makeCreateRequest({ name: 'original' }))

    db.onBeforeWorkflowUpdate = (row) => {
      if (row.id === created.id && row.version === 1) {
        row.version = 2
        row.name = 'concurrent-write'
      }
    }
    await assert.rejects(() => storage.update(created.id, { name: 'my-write' }), WorkflowConflictError)
    db.onBeforeWorkflowUpdate = undefined

    // перечитали свежее состояние и повторили — успешно, version 3
    const updated = await storage.update(created.id, { name: 'my-write' })
    assert.ok(updated)
    assert.strictEqual(updated.version, 3)
    assert.strictEqual(updated.name, 'my-write')
  })

  it('ownership change during update does not reveal the row as a version conflict', async () => {
    const db = new MockD1Database()
    const storage = new D1WorkflowStorage(db)
    const created = await storage.create(makeCreateRequest(), 'user-a')

    // Simulate an ownership change after the owner-scoped read but before UPDATE.
    db.onBeforeWorkflowUpdate = (row) => {
      if (row.id === created.id) row.owner_id = 'user-b'
    }

    assert.strictEqual(
      await storage.update(created.id, { name: 'stolen' }, 'user-a'),
      undefined
    )
  })

  it('update несуществующей записи по-прежнему возвращает undefined', async () => {
    const storage = new D1WorkflowStorage(new MockD1Database())
    assert.strictEqual(await storage.update('wf_nope', { name: 'x' }), undefined)
  })
})
