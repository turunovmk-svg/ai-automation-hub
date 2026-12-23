import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'

const TEST_AUTH_SECRET = 'test-only-auth-secret-for-workflow-api-2026!'

function testB64url(value) {
  const bytes = typeof value === 'string' ? new TextEncoder().encode(value) : value
  let binary = ''
  for (const byte of bytes) binary += String.fromCharCode(byte)
  return btoa(binary).replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_')
}

async function testBearerToken() {
  const header = testB64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const payload = testB64url(JSON.stringify({ sub: 'test-user', exp: Math.floor(Date.now() / 1000) + 300 }))
  const message = header + '.' + payload
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(TEST_AUTH_SECRET), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  const signature = new Uint8Array(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(message)))
  return message + '.' + testB64url(signature)
}

async function authenticatedTestCall(request, env) {
  const headers = new Headers(request.headers)
  if (!headers.has('authorization')) headers.set('authorization', 'Bearer ' + await testBearerToken())
  const authenticatedRequest = new Request(request, { headers })
  const authenticatedEnv = { ...env, AUTH_SECRET: TEST_AUTH_SECRET }
  if (env.DB) {
    const db = env.DB
    authenticatedEnv.DB = {
      prepare(sql) {
        if (/from\\s+users/i.test(sql)) {
          return { bind(...params) { return { first: async () => ({ id: params[0] }), all: async () => ({ results: [{ id: params[0] }] }) } } }
        }
        return db.prepare(sql)
      },
      batch(...args) { return db.batch(...args) },
    }
  }
  return handler.fetch(authenticatedRequest, authenticatedEnv)
}


/**
 * Mock D1Database, исполняющий SQL-операции над in-memory таблицами
 * по схеме миграций 001+002. Проверяет реальные SQL-вызовы адаптеров,
 * а не подставляет готовые ответы.
 */
class MockD1Database {
  constructor() {
    this.tables = {
      workflows: [],
      workflow_runs: [],
      workflow_run_steps: [],
    }
    this.executedSql = []
  }
  prepare(sql) { return new MockStatement(this, sql) }
  batch(statements) {
    const results = []
    for (const s of statements) results.push(s.run())
    return { results }
  }
}

class MockStatement {
  constructor(db, sql) { this.db = db; this.sql = sql.trim(); this.params = [] }
  bind(...params) { this.params = params; return this }

  async run() {
    const sql = this.sql.toLowerCase()
    this.db.executedSql.push(this.sql)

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
          setMatch[1].split(',').map(s => s.trim()).forEach((a, i) => {
            const [col] = a.split('=').map(s => s.trim())
            row[col] = this.params[i]
          })
        }
      }
      return { meta: { changes: row ? 1 : 0 } }
    }
    if (sql.startsWith('insert into workflow_runs')) {
      const colMatch = this.sql.match(/insert into workflow_runs\s*\(([^)]+)\)/i)
      const row = {}
      if (colMatch) {
        colMatch[1].split(',').map(c => c.trim()).forEach((col, i) => { row[col] = this.params[i] })
      }
      this.db.tables.workflow_runs.push(row)
      return { meta: { changes: 1 } }
    }
    if (sql.startsWith('update workflow_runs')) {
      const setMatch = this.sql.match(/set\s+(.+)\s+where/i)
      const assignmentCount = setMatch ? setMatch[1].split(',').length : 0
      const idParam = this.params[assignmentCount]
      const ownerParam = this.params[assignmentCount + 1]
      const row = this.db.tables.workflow_runs.find(r => r.id === idParam && (ownerParam == null || r.owner_id === ownerParam))
      if (row) {
        if (setMatch) {
          setMatch[1].split(',').map(s => s.trim()).forEach((a, i) => {
            const [col] = a.split('=').map(s => s.trim())
            row[col] = this.params[i]
          })
        }
      }
      return { meta: { changes: row ? 1 : 0 } }
    }
    if (sql.startsWith('insert into workflow_run_steps')) {
      this.db.tables.workflow_run_steps.push({
        id: this.params[0], run_id: this.params[1], node_id: this.params[2],
        status: this.params[3], attempt: this.params[4], input: this.params[5],
        output: this.params[6], error: this.params[7],
        started_at: this.params[8], finished_at: this.params[9],
      })
      return { meta: { changes: 1 } }
    }
    if (sql.startsWith('delete from workflow_run_steps')) {
      const runId = this.params[0]
      const before = this.db.tables.workflow_run_steps.length
      this.db.tables.workflow_run_steps = this.db.tables.workflow_run_steps.filter(r => r.run_id !== runId)
      return { meta: { changes: before - this.db.tables.workflow_run_steps.length } }
    }
    return { meta: { changes: 0 } }
  }

  async first() {
    const sql = this.sql.toLowerCase()
    this.db.executedSql.push(this.sql)
    if (sql.includes('from workflows')) {
      return this.db.tables.workflows.find(r => r.id === this.params[0]) || null
    }
    if (sql.includes('from workflow_runs')) {
      return this.db.tables.workflow_runs.find(r => r.id === this.params[0]) || null
    }
    if (sql.includes('from workflow_run_steps')) {
      return this.db.tables.workflow_run_steps.find(
        r => r.run_id === this.params[0] && r.node_id === this.params[1]
      ) || null
    }
    return null
  }

  async all() {
    const sql = this.sql.toLowerCase()
    this.db.executedSql.push(this.sql)
    if (sql.includes('from workflows')) {
      const rows = [...this.db.tables.workflows].sort((a, b) => (b.created_at || '').localeCompare(a.created_at || ''))
      return { results: rows }
    }
    if (sql.includes('from workflow_runs')) {
      const rows = this.db.tables.workflow_runs.filter(r => r.workflow_id === this.params[0])
      return { results: rows }
    }
    if (sql.includes('from workflow_run_steps')) {
      const rows = this.db.tables.workflow_run_steps
        .filter(r => r.run_id === this.params[0])
        .sort((a, b) => {
          const byTime = (a.started_at || '').localeCompare(b.started_at || '')
          return byTime !== 0 ? byTime : (a.id || '').localeCompare(b.id || '')
        })
      return { results: rows }
    }
    return { results: [] }
  }
}

function makeRequest(method, url, body = null) {
  const headers = {}
  if (body !== null) headers['content-type'] = 'application/json'
  return new Request(url, { method, headers, body: body !== null ? JSON.stringify(body) : null })
}

async function callApi(method, path, body, env) {
  const res = await authenticatedTestCall(makeRequest(method, `http://localhost${path}`, body), { ENVIRONMENT: 'development', ...env })
  return { status: res.status, body: await res.json() }
}

const wfBody = {
  name: 'DI Test WF',
  nodes: [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
  connections: [],
}

describe('DI выбора хранилищ через env.DB', () => {
  it('env={} использует in-memory: create → get виден в последующих запросах', async () => {
    const created = await callApi('POST', '/workflows', wfBody, {})
    assert.strictEqual(created.status, 201)
    const id = created.body.data.id

    const got = await callApi('GET', `/workflows/${id}`, null, {})
    assert.strictEqual(got.status, 200)
    assert.strictEqual(got.body.data.id, id)
    assert.strictEqual(got.body.data.name, wfBody.name)
  })

  it('env.DB выбирает D1-адаптеры: create → get через mock D1', async () => {
    const db = new MockD1Database()
    const env = { DB: db }

    const created = await callApi('POST', '/workflows', wfBody, env)
    assert.strictEqual(created.status, 201)
    const id = created.body.data.id

    // проверяем, что реально выполнялся INSERT в таблицу workflows
    assert.ok(db.executedSql.some(s => s.toLowerCase().includes('insert into workflows')))
    assert.strictEqual(db.tables.workflows.length, 1)
    assert.strictEqual(JSON.parse(db.tables.workflows[0].definition).nodes[0].id, 'n1')

    const got = await callApi('GET', `/workflows/${id}`, null, env)
    assert.strictEqual(got.status, 200)
    assert.strictEqual(got.body.data.id, id)
    assert.deepStrictEqual(got.body.data.nodes, wfBody.nodes)
  })

  it('POST /workflows/:id/runs + GET /runs/:id + /steps используют одно D1-хранилище', async () => {
    const db = new MockD1Database()
    const env = { DB: db }

    const created = await callApi('POST', '/workflows', wfBody, env)
    const wfId = created.body.data.id

    const runRes = await callApi('POST', `/workflows/${wfId}/runs`, { input: { x: 1 } }, env)
    assert.strictEqual(runRes.status, 200)
    const runId = runRes.body.data.id
    assert.strictEqual(runRes.body.data.status, 'completed')
    assert.strictEqual(runRes.body.data.steps.length, 1)
    // шаги реально записаны в workflow_run_steps
    assert.strictEqual(db.tables.workflow_run_steps.length, 1)

    const got = await callApi('GET', `/runs/${runId}`, null, env)
    assert.strictEqual(got.status, 200)
    assert.strictEqual(got.body.data.id, runId)
    assert.strictEqual(got.body.data.steps.length, 1)

    const steps = await callApi('GET', `/runs/${runId}/steps`, null, env)
    assert.strictEqual(steps.status, 200)
    assert.strictEqual(steps.body.data.length, 1)
    assert.strictEqual(steps.body.data[0].nodeId, 'n1')
  })

  it('запрос без DB после запроса с DB не видит D1-данные (нет смешивания)', async () => {
    const db = new MockD1Database()
    const created = await callApi('POST', '/workflows', wfBody, { DB: db })
    const d1Id = created.body.data.id

    // тот же id в in-memory режиме должен вернуть 404
    const got = await callApi('GET', `/workflows/${d1Id}`, null, {})
    assert.strictEqual(got.status, 404)
    assert.strictEqual(got.body.error.code, 'WORKFLOW_NOT_FOUND')
  })

  it('разные экземпляры DB изолированы друг от друга', async () => {
    const db1 = new MockD1Database()
    const db2 = new MockD1Database()

    const c1 = await callApi('POST', '/workflows', wfBody, { DB: db1 })
    const id1 = c1.body.data.id

    // db2 пустая — id из db1 там не найден
    const got = await callApi('GET', `/workflows/${id1}`, null, { DB: db2 })
    assert.strictEqual(got.status, 404)

    // а в db1 находится
    const got1 = await callApi('GET', `/workflows/${id1}`, null, { DB: db1 })
    assert.strictEqual(got1.status, 200)
  })

  it('404 для неизвестного run в D1-режиме', async () => {
    const db = new MockD1Database()
    const got = await callApi('GET', '/runs/run_nonexistent', null, { DB: db })
    assert.strictEqual(got.status, 404)
    assert.strictEqual(got.body.error.code, 'RUN_NOT_FOUND')

    const steps = await callApi('GET', '/runs/run_nonexistent/steps', null, { DB: db })
    assert.strictEqual(steps.status, 404)
    assert.strictEqual(steps.body.error.code, 'RUN_NOT_FOUND')
  })

  it('GET /workflows в D1-режиме возвращает camelCase поля', async () => {
    const db = new MockD1Database()
    const env = { DB: db }
    await callApi('POST', '/workflows', wfBody, env)

    const list = await callApi('GET', '/workflows', null, env)
    assert.strictEqual(list.status, 200)
    assert.strictEqual(list.body.data.workflows.length, 1)
    const item = list.body.data.workflows[0]
    assert.ok(item.createdAt)
    assert.ok(item.updatedAt)
    assert.strictEqual(item.created_at, undefined)
  })

  it('/health работает независимо от env', async () => {
    const r1 = await callApi('GET', '/health', null, {})
    assert.strictEqual(r1.status, 200)
    assert.strictEqual(r1.body.status, 'ok')
    const r2 = await callApi('GET', '/health', null, { DB: new MockD1Database() })
    assert.strictEqual(r2.status, 200)
  })

  it('in-memory режим сохраняет прежние ответы (регрессия контракта)', async () => {
    const created = await callApi('POST', '/workflows', wfBody, {})
    assert.strictEqual(created.status, 201)
    assert.strictEqual(created.body.data.version, 1)

    const list = await callApi('GET', '/workflows', null, {})
    assert.strictEqual(list.status, 200)
    assert.ok(Array.isArray(list.body.data.workflows))

    const updated = await callApi('PUT', `/workflows/${created.body.data.id}`, { name: 'New' }, {})
    assert.strictEqual(updated.status, 200)
    assert.strictEqual(updated.body.data.version, 2)
    assert.strictEqual(updated.body.data.name, 'New')
  })
})
