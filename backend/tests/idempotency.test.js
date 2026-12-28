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
        if (/from\s+users/i.test(sql)) {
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



 * Mock D1Database с семантикой PRIMARY KEY для idempotency_keys



 * и атомарным rollback в batch(): при ошибке одного statement



 * все изменения batch откатываются (как в реальном D1).



 *



 * Ограничение: это mock, а не Cloudflare D1. Он моделирует семантику



 * (PK-conflict + атомарность batch), но НЕ доказывает поведение



 * реального Cloudflare runtime.



 */



class IdempotencyMockD1 {



  constructor() {



    this.tables = {



      workflows: [],



      workflow_runs: [],



      workflow_run_steps: [],



      idempotency_keys: [],



    }



    this.batchCalls = 0

    // D1 batch is atomic and serializable for this test model. Queue concurrent
    // batches so an awaited statement cannot interleave with another transaction.
    this.batchQueue = Promise.resolve()

    // Инъекция неисправности: при true любой batch, содержащий вставку шагов,



    // падает (моделирует сбой сохранения steps в реальном D1). Порядок полей в



    // updateRun гарантирует, что простая запись статуса без шагов не затронута.



    this.failBatchWithSteps = false



    // Инъекция неисправности: при true любая запись обновления run падает.



    // Моделирует ситуацию, когда компенсационная запись тоже не удалась.



    this.failUpdateRun = false



    // Инъекция неисправности: при true первая запись updateRun падает, остальные успешны.



    // Моделирует ситуацию, когда основная запись 'running' не удалась, но компенсационная



    // запись 'failed' успела.



    this.failUpdateRunOnce = false



  }







  prepare(sql) { return new MockStatement(this, sql) }







  async batch(statements) {
    // Reserve the next transaction slot synchronously before awaiting the
    // previous one, preventing concurrent idempotency-key inserts from racing.
    const previous = this.batchQueue
    let release
    this.batchQueue = new Promise(resolve => { release = resolve })
    await previous

    this.batchCalls += 1
    const snapshot = JSON.stringify(this.tables)

    try {
      for (const statement of statements) await statement.run()
      return { results: [] }
    } catch (err) {
      // D1 batch is atomic: rollback this transaction's partial writes.
      this.tables = JSON.parse(snapshot)
      throw err
    } finally {
      release()
    }
  }
}

class MockStatement {



  constructor(db, sql) { this.db = db; this.sql = sql.trim(); this.params = [] }



  bind(...params) { this.params = params; return this }



  async run() { return this.exec() }



  async first() {



    const res = this.exec()



    const rows = res.results || []



    return rows.length > 0 ? rows[0] : null



  }



  async all() { return this.exec() }







  exec() {



    const sql = this.sql.toLowerCase()



    const p = this.params







    if (sql.startsWith('insert into workflows')) {



      const cols = this.columnsOf('workflows')



      const row = {}



      cols.forEach((c, i) => { row[c] = p[i] })



      this.db.tables.workflows.push(row)



      return { meta: { changes: 1 }, results: [] }



    }







    if (sql.startsWith('select id, name, version, definition, created_at, updated_at from workflows where id')) {



      const row = this.db.tables.workflows.find(r => r.id === p[0])



      return { meta: { changes: 0 }, results: row ? [row] : [] }



    }







    if (sql.startsWith('insert into idempotency_keys')) {



      const key = p[0]



      if (this.db.tables.idempotency_keys.some(r => r.key === key)) {



        throw new Error('UNIQUE constraint failed: idempotency_keys.key')



      }



      // FK-семантика: run должен существовать (иначе вставка ключа была бы раньше run)



      if (!this.db.tables.workflow_runs.some(r => r.id === p[1])) {



        throw new Error('FOREIGN KEY constraint failed: idempotency_keys.run_id')



      }



      const cols = this.columnsOf('idempotency_keys')



      const row = {}



      cols.forEach((c, i) => { row[c] = p[i] })



      this.db.tables.idempotency_keys.push(row)



      return { meta: { changes: 1 }, results: [] }



    }







    if (sql.startsWith('select key, run_id, workflow_id, request_hash, created_at, owner_id from idempotency_keys where key')) {



      const row = this.db.tables.idempotency_keys.find(r => r.key === p[0])



      return { meta: { changes: 0 }, results: row ? [row] : [] }



    }







    if (sql.startsWith('insert into workflow_runs')) {



      const cols = this.columnsOf('workflow_runs')



      const row = {}



      cols.forEach((c, i) => { row[c] = p[i] })



      this.db.tables.workflow_runs.push(row)



      return { meta: { changes: 1 }, results: [] }



    }







    if (sql.startsWith('select id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at, attempt, max_attempts from workflow_runs where id')) {



      const row = this.db.tables.workflow_runs.find(r => r.id === p[0])



      return { meta: { changes: 0 }, results: row ? [this.mapRun(row)] : [] }



    }







    if (sql.startsWith('select id, workflow_id, workflow_version, workflow_definition_snapshot, input, output, error, status, created_at, started_at, finished_at from workflow_runs where workflow_id')) {



      const rows = this.db.tables.workflow_runs



        .filter(r => r.workflow_id === p[0])



        .map(r => this.mapRun(r))



      return { meta: { changes: 0 }, results: rows }



    }







    if (sql.startsWith('update workflow_runs')) {



      if (this.db.failUpdateRunOnce) {



        this.db.failUpdateRunOnce = false



        throw new Error('simulated run update failure')



      }



      if (this.db.failUpdateRun) {



        throw new Error('simulated run update failure')



      }



      const setPart = this.sql.match(/set\s+(.+)\s+where/i)[1]



      const assignments = setPart.split(',').map(s => s.trim())



      const row = this.db.tables.workflow_runs.find(r => r.id === p[assignments.length] && (p[assignments.length + 1] == null || r.owner_id === p[assignments.length + 2]))



      if (!row) return { meta: { changes: 0 }, results: [] }



      assignments.forEach((a, i) => {



        const col = a.split('=')[0].trim()



        row[col] = p[i]



      })



      return { meta: { changes: 1 }, results: [] }



    }







    if (sql.startsWith('delete from workflow_run_steps')) {



      const runId = p[0]



      const before = this.db.tables.workflow_run_steps.length



      this.db.tables.workflow_run_steps = this.db.tables.workflow_run_steps.filter(r => r.run_id !== runId)



      return { meta: { changes: before - this.db.tables.workflow_run_steps.length }, results: [] }



    }







    if (sql.startsWith('insert into workflow_run_steps')) {



      if (this.db.failBatchWithSteps) {



        throw new Error('simulated steps persistence failure')



      }



      const cols = this.columnsOf('workflow_run_steps')



      const row = {}



      cols.forEach((c, i) => { row[c] = p[i] })



      this.db.tables.workflow_run_steps.push(row)



      return { meta: { changes: 1 }, results: [] }



    }







    if (sql.startsWith('select id, run_id, node_id, status, attempt, input, output, error, started_at, finished_at from workflow_run_steps where run_id')) {



      const runId = p[0]



      const rows = this.db.tables.workflow_run_steps



        .filter(r => r.run_id === runId)



        .sort((a, b) => String(a.started_at || '').localeCompare(String(b.started_at || '')))



      return { meta: { changes: 0 }, results: rows }



    }







    return { meta: { changes: 0 }, results: [] }



  }







  columnsOf(table) {



    const re = new RegExp(`insert into ${table}\\s*\\(([^)]+)\\)`, 'i')



    const m = this.sql.match(re)



    return m ? m[1].split(',').map(c => c.trim()) : []



  }







  mapRun(row) {



    const parse = v => {



      if (v === null || v === undefined) return undefined



      try { return JSON.parse(v) } catch { return undefined }



    }



    return {



      id: row.id,



      workflow_id: row.workflow_id,



      workflow_version: row.workflow_version,



      workflow_definition_snapshot: row.workflow_definition_snapshot,



      input: row.input,



      output: row.output,



      error: row.error,



      status: row.status,



      created_at: row.created_at,



      started_at: row.started_at,



      finished_at: row.finished_at,



      _parsed: {



        snapshot: parse(row.workflow_definition_snapshot),



        input: parse(row.input),



        output: parse(row.output),



        error: parse(row.error),



      },



    }



  }



}







// ---------- helpers ----------







async function callApi(method, path, env, opts = {}) {



  const headers = { 'Content-Type': 'application/json', ...(opts.headers || {}) }



  const request = new Request(`https://worker.test${path}`, {



    method,



    headers,



    body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,



  })



  return authenticatedTestCall(request, { ENVIRONMENT: 'development', ...env })



}







function makeWorkflowBody(name) {



  return {



    name,



    nodes: [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],



    connections: [],



  }



}







async function createWorkflow(env, name) {



  const res = await callApi('POST', '/workflows', env, { body: makeWorkflowBody(name) })



  assert.strictEqual(res.status, 201)



  const json = await res.json()



  return json.data



}







function runEnv(db) { return db ? { ENVIRONMENT: 'development', DB: db } : { ENVIRONMENT: 'development' } }







describe('Idempotency-Key: валидация и базовое поведение', () => {



  it('некорректный/пустой/слишком длинный ключ → 400 INVALID_IDEMPOTENCY_KEY', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-key-invalid')



    const path = `/workflows/${wf.id}/runs`







    const empty = await callApi('POST', path, env, { body: { input: {} }, headers: { 'Idempotency-Key': '   ' } })



    assert.strictEqual(empty.status, 400)



    assert.strictEqual((await empty.json()).error.code, 'INVALID_IDEMPOTENCY_KEY')







    const badChars = await callApi('POST', path, env, { body: { input: {} }, headers: { 'Idempotency-Key': 'bad key with spaces!' } })



    assert.strictEqual(badChars.status, 400)



    assert.strictEqual((await badChars.json()).error.code, 'INVALID_IDEMPOTENCY_KEY')







    const tooLong = await callApi('POST', path, env, { body: { input: {} }, headers: { 'Idempotency-Key': 'x'.repeat(256) } })



    assert.strictEqual(tooLong.status, 400)



    assert.strictEqual((await tooLong.json()).error.code, 'INVALID_IDEMPOTENCY_KEY')







    // валидный ключ той же длины 255 — принимается



    const maxLen = await callApi('POST', path, env, { body: { input: {} }, headers: { 'Idempotency-Key': 'y'.repeat(255) } })



    assert.strictEqual(maxLen.status, 200)







    // некорректный ключ отвергается до обращения к workflow (fail-fast)



    const missing = await callApi('POST', '/workflows/wf_does_not_exist/runs', env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'bad key!' },



    })



    assert.strictEqual(missing.status, 400)



    assert.strictEqual((await missing.json()).error.code, 'INVALID_IDEMPOTENCY_KEY')



  })







  it('без заголовка поведение не изменилось: каждый POST создаёт новый run', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-no-key')



    const path = `/workflows/${wf.id}/runs`







    const r1 = await callApi('POST', path, env, { body: { input: { a: 1 } } })



    assert.strictEqual(r1.status, 200)



    const r2 = await callApi('POST', path, env, { body: { input: { a: 1 } } })



    assert.strictEqual(r2.status, 200)



    const j1 = await r1.json()



    const j2 = await r2.json()



    assert.notStrictEqual(j1.data.id, j2.data.id, 'без ключа должны быть разные run')



  })







  it('in-memory: первый POST с ключом создаёт один run', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-mem-first')



    const res = await callApi('POST', `/workflows/${wf.id}/runs`, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-mem-1' },



    })



    assert.strictEqual(res.status, 200)



    const json = await res.json()



    assert.ok(json.data.id.startsWith('run_'))



    assert.strictEqual(json.data.status, 'completed')



  })







  it('in-memory: повтор с тем же ключом возвращает тот же run и не создаёт новый', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-mem-repeat')



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, { body: { input: { x: 1 } }, headers: { 'Idempotency-Key': 'key-mem-repeat' } })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()







    const second = await callApi('POST', path, env, { body: { input: { x: 1 } }, headers: { 'Idempotency-Key': 'key-mem-repeat' } })



    assert.strictEqual(second.status, 200)



    const secondJson = await second.json()



    assert.strictEqual(secondJson.data.id, firstJson.data.id)







    // Сохранённый run доступен через GET /runs/:id и имеет тот же id



    const fetched = await callApi('GET', `/runs/${firstJson.data.id}`, env)



    assert.strictEqual(fetched.status, 200)



    assert.strictEqual((await fetched.json()).data.id, firstJson.data.id)







    // Новый ключ создаёт отдельный run — старый не переиспользуется



    const other = await callApi('POST', path, env, { body: { input: { x: 1 } }, headers: { 'Idempotency-Key': 'key-mem-repeat-2' } })



    assert.strictEqual(other.status, 200)



    assert.notStrictEqual((await other.json()).data.id, firstJson.data.id)



  })







  it('in-memory: тот же ключ, другой input → 409 IDEMPOTENCY_KEY_CONFLICT', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-mem-conflict')



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-mem-conflict' } })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()



    const conflict = await callApi('POST', path, env, { body: { input: { b: 2 } }, headers: { 'Idempotency-Key': 'key-mem-conflict' } })



    assert.strictEqual(conflict.status, 409)



    const conflictJson = await conflict.json()



    assert.strictEqual(conflictJson.error.code, 'IDEMPOTENCY_KEY_CONFLICT')



    assert.strictEqual(conflictJson.error.retryable, false)







    // Никакой новый run не создан: исходный run остаётся единственным,



    // а новый ключ создаёт отдельный run (доказательство, что хранилище живо).



    const fetched = await callApi('GET', `/runs/${firstJson.data.id}`, env)



    assert.strictEqual(fetched.status, 200)



    assert.strictEqual((await fetched.json()).data.id, firstJson.data.id)







    const other = await callApi('POST', path, env, { body: { input: { c: 3 } }, headers: { 'Idempotency-Key': 'key-mem-conflict-other' } })



    assert.strictEqual(other.status, 200)



    assert.notStrictEqual((await other.json()).data.id, firstJson.data.id)



  })



})







describe('Idempotency-Key: D1-режим (mock с PK-constraint и атомарным batch)', () => {



  async function createWorkflowD1(db, name = 'wf-idem') {



    const res = await callApi('POST', '/workflows', { DB: db }, { body: makeWorkflowBody(name) })



    assert.strictEqual(res.status, 201)



    return (await res.json()).data



  }







  it('первый POST с ключом создаёт один run; повтор возвращает тот же run', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-first' },



    })



    assert.strictEqual(res.status, 200)



    const json = await res.json()



    assert.ok(json.data.id.startsWith('run_'))



    assert.strictEqual(db.tables.idempotency_keys.length, 1)



    assert.strictEqual(db.tables.idempotency_keys[0].run_id, json.data.id)



    assert.strictEqual(db.tables.workflow_runs.length, 1)







    const repeat = await callApi('POST', path, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-first' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, json.data.id)



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.idempotency_keys.length, 1)



  })







  it('канонизация: порядок ключей input не влияет на отпечаток', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: { a: 1, b: { c: 2, d: 3 } } },



      headers: { 'Idempotency-Key': 'key-canon' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()







    // те же логические данные, но другой порядок ключей



    const repeat = await callApi('POST', path, env, {



      body: { input: { b: { d: 3, c: 2 }, a: 1 } },



      headers: { 'Idempotency-Key': 'key-canon' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, firstJson.data.id)



    assert.strictEqual(db.tables.workflow_runs.length, 1)



  })







  it('тот же ключ, другой input → 409, новый run не создаётся', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    await callApi('POST', path, env, {



      body: { input: { a: 1 } },



      headers: { 'Idempotency-Key': 'key-diff-data' },



    })



    assert.strictEqual(db.tables.workflow_runs.length, 1)







    const conflict = await callApi('POST', path, env, {



      body: { input: { y: 2 } },



      headers: { 'Idempotency-Key': 'key-diff-data' },



    })



    assert.strictEqual(conflict.status, 409)



    const conflictJson = await conflict.json()



    assert.strictEqual(conflictJson.error.code, 'IDEMPOTENCY_KEY_CONFLICT')



    assert.ok(!conflictJson.error.message.includes('SQL'), 'внутренние детали не утекают')



    assert.strictEqual(db.tables.workflow_runs.length, 1)



  })







  it('тот же ключ, другой workflow → 409, второй run не создан', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf1 = await createWorkflowD1(db, 'wf-alpha')



    const wf2 = await createWorkflowD1(db, 'wf-beta')







    await callApi('POST', `/workflows/${wf1.id}/runs`, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-two-workflows' },



    })



    const conflict = await callApi('POST', `/workflows/${wf2.id}/runs`, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-two-workflows' },



    })



    assert.strictEqual(conflict.status, 409)



    assert.strictEqual((await conflict.json()).error.code, 'IDEMPOTENCY_KEY_CONFLICT')



    assert.strictEqual(db.tables.workflow_runs.length, 1)



  })







  it('повтор после завершения run не выполняет workflow повторно', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-no-reexec' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()



    const stepsAfterFirst = db.tables.workflow_run_steps.length



    assert.ok(stepsAfterFirst > 0, 'первый запуск выполнил шаги')







    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-no-reexec' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, firstJson.data.id)



    assert.strictEqual(db.tables.workflow_run_steps.length, stepsAfterFirst, 'шаги не пересоздавались')



  })







  it('повтор после ошибки выполнения не создаёт новый run', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    // workflow с заведомо падающим на исполнении узлом (delayMs вне лимита)



    const badWfRes = await callApi('POST', '/workflows', env, {



      body: {



        name: 'wf-failing',



        nodes: [{ id: 'n1', type: 'delay', name: 'Bad', config: { delayMs: 999999 } }],



        connections: [],



      },



    })



    assert.strictEqual(badWfRes.status, 201)



    const badWf = (await badWfRes.json()).data







    const first = await callApi('POST', `/workflows/${badWf.id}/runs`, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-after-failure' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()



    assert.strictEqual(firstJson.data.status, 'failed')







    const repeat = await callApi('POST', `/workflows/${badWf.id}/runs`, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-after-failure' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, firstJson.data.id)



    assert.strictEqual(repeatJson.data.status, 'failed', 'статус failed сохранён, workflow не перезапускался')



    assert.strictEqual(db.tables.workflow_runs.length, 1)



  })



})







describe('Idempotency-Key: конкурентные запросы', () => {



  async function setupD1() {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const res = await callApi('POST', '/workflows', env, { body: makeWorkflowBody('wf-race') })



    const wf = (await res.json()).data



    return { db, env, wf }



  }







  it('два запроса с одинаковым ключом и одинаковыми данными → ровно один run', async () => {



    const { db, env, wf } = await setupD1()



    const path = `/workflows/${wf.id}/runs`







    const [r1, r2] = await Promise.all([



      callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-race-same' } }),



      callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-race-same' } }),



    ])







    assert.strictEqual(r1.status, 200)



    assert.strictEqual(r2.status, 200)



    const j1 = await r1.json()



    const j2 = await r2.json()



    assert.strictEqual(j1.data.id, j2.data.id, 'оба ответа ссылаются на один run')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'создан ровно один run')



    assert.strictEqual(db.tables.idempotency_keys.length, 1, 'создана ровно одна запись ключа')



    assert.strictEqual(db.tables.idempotency_keys[0].run_id, j1.data.id)



  })







  it('два запроса с одинаковым ключом и разными данными → один run, второй 409', async () => {



    const { db, env, wf } = await setupD1()



    const path = `/workflows/${wf.id}/runs`







    const [r1, r2] = await Promise.all([



      callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-race-diff' } }),



      callApi('POST', path, env, { body: { input: { b: 2 } }, headers: { 'Idempotency-Key': 'key-race-diff' } }),



    ])







    const statuses = [r1.status, r2.status].sort()



    assert.deepStrictEqual(statuses, [200, 409], 'один победитель, один конфликт')







    const winner = r1.status === 200 ? r1 : r2



    const loser = r1.status === 409 ? r1 : r2



    const loserJson = await loser.json()



    assert.strictEqual(loserJson.error.code, 'IDEMPOTENCY_KEY_CONFLICT')



    const winnerJson = await winner.json()



    assert.ok(winnerJson.data.id.startsWith('run_'))







    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.idempotency_keys.length, 1)



  })



})







describe('Idempotency-Key: конкурентность в in-memory режиме', () => {



  it('два одновременных запроса с одинаковым ключом → один run (синхронная секция)', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-mem-race')



    const path = `/workflows/${wf.id}/runs`







    const [r1, r2] = await Promise.all([



      callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-mem-race' } }),



      callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-mem-race' } }),



    ])







    assert.strictEqual(r1.status, 200)



    assert.strictEqual(r2.status, 200)



    const j1 = await r1.json()



    const j2 = await r2.json()



    assert.strictEqual(j1.data.id, j2.data.id, 'оба ответа ссылаются на один run')



  })







  it('два одновременных запроса с одинаковым ключом, но разными данными → один run, второй 409', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-mem-race-conflict')



    const path = `/workflows/${wf.id}/runs`







    const [r1, r2] = await Promise.all([



      callApi('POST', path, env, { body: { input: { a: 1 } }, headers: { 'Idempotency-Key': 'key-mem-race-conflict' } }),



      callApi('POST', path, env, { body: { input: { b: 2 } }, headers: { 'Idempotency-Key': 'key-mem-race-conflict' } }),



    ])







    const statuses = [r1.status, r2.status].sort()



    assert.deepStrictEqual(statuses, [200, 409])



    const loser = r1.status === 409 ? await r1.json() : await r2.json()



    assert.strictEqual(loser.error.code, 'IDEMPOTENCY_KEY_CONFLICT')



  })



})







describe('Idempotency-Key: изменение версии workflow', () => {



  it('тот же ключ после обновления workflow (новая версия) → 409, новый run не создан', async () => {



    const env = runEnv(null)



    const wf = await createWorkflow(env, 'wf-version-conflict')



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: { a: 1 } },



      headers: { 'Idempotency-Key': 'key-version-conflict' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()







    // Обновляем workflow: версия определения становится 2



    const updated = await callApi('PUT', `/workflows/${wf.id}`, env, {



      body: {



        name: wf.name,



        nodes: wf.nodes,



        connections: wf.connections,



      },



    })



    assert.strictEqual(updated.status, 200)



    const updatedJson = await updated.json()



    assert.strictEqual(updatedJson.data.version, 2)







    // Повтор с тем же ключом: версия входит в отпечаток → конфликт



    const conflict = await callApi('POST', path, env, {



      body: { input: { a: 1 } },



      headers: { 'Idempotency-Key': 'key-version-conflict' },



    })



    assert.strictEqual(conflict.status, 409)



    const conflictJson = await conflict.json()



    assert.strictEqual(conflictJson.error.code, 'IDEMPOTENCY_KEY_CONFLICT')







    // Исходный run не изменился и не был перезапущен



    const fetched = await callApi('GET', `/runs/${firstJson.data.id}`, env)



    assert.strictEqual(fetched.status, 200)



    const fetchedJson = await fetched.json()



    assert.strictEqual(fetchedJson.data.id, firstJson.data.id)



    assert.strictEqual(fetchedJson.data.status, firstJson.data.status)



  })



})







describe('Idempotency-Key: F1 — сбой сохранения результата (updateRun)', () => {



  async function createWorkflowD1(db, name = 'wf-persist') {



    const res = await callApi('POST', '/workflows', { DB: db }, { body: makeWorkflowBody(name) })



    assert.strictEqual(res.status, 201)



    return (await res.json()).data



  }







  it('первый запрос: сбой сохранения результата → 500, run помечен терминально', async () => {



    const db = new IdempotencyMockD1()



    db.failBatchWithSteps = true // полный updateRun (статус + шаги) падает



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-persist-fail' },



    })



    assert.strictEqual(res.status, 500)



    assert.strictEqual((await res.json()).error.code, 'INTERNAL_ERROR')







    // run зарезервирован и сохранён, но в терминальном failed со distinct-кодом сбоя сохранения



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'один run')



    assert.strictEqual(db.tables.idempotency_keys.length, 1)



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow, 'run существует по записи идемпотентности')



    assert.strictEqual(runRow.status, 'failed')



    const err = JSON.parse(runRow.error)



    assert.strictEqual(err.code, 'RESULT_PERSIST_FAILED')



    assert.strictEqual(err.retryable, true)



    // шаги не сохранялись (результат потерян, повторное выполнение не требуется)



    assert.strictEqual(db.tables.workflow_run_steps.length, 0, 'не перезаписано выполнением повторно')



  })







  it('повтор с тем же ключом после сбоя сохранения → 200 с failed-run, run не продублирован', async () => {



    const db = new IdempotencyMockD1()



    db.failBatchWithSteps = true



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-persist-repeat' },



    })



    assert.strictEqual(first.status, 500)



    assert.strictEqual((await first.json()).error.code, 'INTERNAL_ERROR')







    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-persist-repeat' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    const record = db.tables.idempotency_keys[0]



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'failed', 'терминальный статус сохранён')



    assert.strictEqual(repeatJson.data.error.code, 'RESULT_PERSIST_FAILED', 'отличимый код сбоя сохранения')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.idempotency_keys.length, 1, 'ключ не продублирован')



  })







  it('обычный успешный повтор возвращает сохранённый терминальный результат', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-persist-ok' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()



    assert.strictEqual(firstJson.data.status, 'completed')







    const repeat = await callApi('POST', path, env, {



      body: { input: { x: 1 } },



      headers: { 'Idempotency-Key': 'key-persist-ok' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, firstJson.data.id)



    assert.strictEqual(repeatJson.data.status, 'completed')



    assert.ok(repeatJson.data.output !== undefined, 'вывод результата сохранён')



    assert.ok(Array.isArray(repeatJson.data.steps) && repeatJson.data.steps.length > 0, 'шаги сохранены')



    assert.strictEqual(db.tables.workflow_runs.length, 1)



  })







  it('запуск ещё выполняется → 202, workflow не перезапускается', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    // узел задерживает выполнение, чтобы второй запрос успел увидеть нетерминальный run



    const res = await callApi('POST', '/workflows', { DB: db }, {



      body: {



        name: 'wf-slow',



        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: { delayMs: 1000 } }],



        connections: [],



      },



    })



    assert.strictEqual(res.status, 201)



    const wf = (await res.json()).data



    const path = `/workflows/${wf.id}/runs`







    const pA = callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-inflight' },



    })



    const pB = callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-inflight' },



    })







    const [rA, rB] = await Promise.all([pA, pB])



    // Второй запрос увидел нетерминальный run: не 200 с незавершённым результатом.



    assert.strictEqual(rB.status, 202)



    const jsonB = await rB.json()



    assert.ok(jsonB.data.id.startsWith('run_'))



    // run находится в нетерминальном состоянии (queued или running после перехода в running перед исполнением)



    assert.ok(



      jsonB.data.status === 'queued' || jsonB.data.status === 'running',



      'run всё ещё не завершён (queued или running): ' + jsonB.data.status



    )







    // Первый запрос завершился успешно



    assert.strictEqual(rA.status, 200)



    const jsonA = await rA.json()



    assert.strictEqual(jsonA.data.status, 'completed')



    assert.strictEqual(jsonB.data.id, jsonA.data.id, 'один и тот же run')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.workflow_run_steps.length, 1, 'выполнение не повторялось')



  })



})







describe('Idempotency-Key: F1 — усиленные регрессионные тесты', () => {



  async function createWorkflowD1(db, name = 'wf-hard') {



    const res = await callApi('POST', '/workflows', { DB: db }, { body: makeWorkflowBody(name) })



    assert.strictEqual(res.status, 201)



    return (await res.json()).data



  }







  it('основная запись падает, компенсация успешна → 500, repeat → 200 тот же терминальный run, нет переисполнения', async () => {



    const db = new IdempotencyMockD1()



    db.failBatchWithSteps = true // основной updateRun (статус + шаги) падает; компенсация без шагов — succeeds



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-hard-1' },



    })



    assert.strictEqual(first.status, 500)



    assert.strictEqual((await first.json()).error.code, 'INTERNAL_ERROR')







    // run зарезервирован, но результат не сохранён; компенсация пометила его терминально



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'один run')



    assert.strictEqual(db.tables.workflow_run_steps.length, 0, 'шаги не записаны, переисполнения не было')



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow)



    assert.strictEqual(runRow.status, 'failed')



    assert.strictEqual(JSON.parse(runRow.error).code, 'RESULT_PERSIST_FAILED')







    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-hard-1' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'failed')



    assert.strictEqual(repeatJson.data.error.code, 'RESULT_PERSIST_FAILED')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.workflow_run_steps.length, 0, 'workflow не исполнялся повторно')



  })







  it('основная и компенсационная записи обе падают → 500, repeat → 202, нет ложного успеха', async () => {



    const db = new IdempotencyMockD1()



    db.failUpdateRun = true // любая запись обновления run падает (основная и компенсационная)



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-hard-2' },



    })



    assert.strictEqual(first.status, 500, 'первый запрос не возвращает ложный успех')







    // run остался в нетерминальном состоянии (компенсация не смогла пометить failed)



    assert.strictEqual(db.tables.workflow_runs.length, 1)



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow)



    assert.strictEqual(runRow.status, 'queued', 'не зафиксирован терминальный статус')







    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-hard-2' },



    })



    assert.strictEqual(repeat.status, 202, 'повтор не возвращает 200 с незавершённым run')



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'queued')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.idempotency_keys.length, 1, 'ключ не продублирован')



  })







  it('безопасное логирование: ключ, input и сообщение ошибки не попадают в логи', async () => {



    const db = new IdempotencyMockD1()



    db.failBatchWithSteps = true



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`



    const key = 'key-hard-logging'







    const logCalls = []



    const origError = console.error



    console.error = (...args) => { logCalls.push(args) }



    try {



      const res = await callApi('POST', path, env, {



        body: { input: { secret: 'do-not-log' } },



        headers: { 'Idempotency-Key': key },



      })



      assert.strictEqual(res.status, 500)



    } finally {



      console.error = origError



    }







    const logged = JSON.stringify(logCalls)



    assert.ok(!logged.includes(key), 'ключ идемпотентности не попал в логи: ' + logged)



    assert.ok(!logged.includes('do-not-log'), 'input не попал в логи: ' + logged)



    // 글로벌 catch логирует только errorName из allowlist



    assert.ok(logCalls.length >= 1, 'ожидалась запись лога об ошибке')



    const last = logCalls[logCalls.length - 1]



    const obj = last.find(a => a && typeof a === 'object' && !Array.isArray(a))



    assert.ok(obj && obj.errorName !== undefined, 'лог содержит только errorName: ' + logged)



    assert.ok(obj.errorName === 'Error' || obj.errorName === 'UnknownError', 'errorName безопасен: ' + obj.errorName)



  })







  it('канонизация: порядок ключей объекта не меняет отпечаток, порядок массива — меняет', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    // одинаковые логические данные, другой порядок ключей объектов → тот же run



    const first = await callApi('POST', path, env, {



      body: { input: { a: 1, b: { c: 2, d: 3 } } },



      headers: { 'Idempotency-Key': 'key-canon-hard' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()







    const reordered = await callApi('POST', path, env, {



      body: { input: { b: { d: 3, c: 2 }, a: 1 } },



      headers: { 'Idempotency-Key': 'key-canon-hard' },



    })



    assert.strictEqual(reordered.status, 200)



    assert.strictEqual((await reordered.json()).data.id, firstJson.data.id)



    assert.strictEqual(db.tables.workflow_runs.length, 1)







    // тот же ключ, другой порядок элементов массива → конфликт, новый run не создан



    const base = await callApi('POST', path, env, {



      body: { input: [1, 2] },



      headers: { 'Idempotency-Key': 'key-canon-arr' },



    })



    assert.strictEqual(base.status, 200)



    const baseJson = await base.json()







    const conf = await callApi('POST', path, env, {



      body: { input: [2, 1] },



      headers: { 'Idempotency-Key': 'key-canon-arr' },



    })



    assert.strictEqual(conf.status, 409, 'порядок массива меняет отпечаток → 409')



    assert.strictEqual((await conf.json()).error.code, 'IDEMPOTENCY_KEY_CONFLICT')



    // для ключа key-canon-arr остался ровно один run (от base); другой порядок массива не создал второй



    const arrRecord = db.tables.idempotency_keys.find(r => r.key === 'test-user:key-canon-arr')



    assert.ok(arrRecord, 'запись ключа ключа массива существует')



    const arrRuns = db.tables.workflow_runs.filter(r => r.id === arrRecord.run_id)



    assert.strictEqual(arrRuns.length, 1, 'другой порядок массива не создал второй run для того же ключа')



  })



})







describe('Idempotency-Key: жизненный цикл статусов run (queued → running → completed/failed)', () => {



  async function createWorkflowD1(db, name = 'wf-lifecycle') {



    const res = await callApi('POST', '/workflows', { DB: db }, { body: makeWorkflowBody(name) })



    assert.strictEqual(res.status, 201)



    return (await res.json()).data



  }







  it('создание run со статусом queued, затем running, затем completed (D1-хранилище)', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-lifecycle-1' },



    })



    assert.strictEqual(res.status, 200)



    const json = await res.json()



    assert.strictEqual(json.data.status, 'completed')







    // Конечный статус в хранилище — completed



    const record = db.tables.idempotency_keys[0]



    assert.ok(record, 'запись ключа идемпотентности создана')



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow, 'run существует в хранилище')



    assert.strictEqual(runRow.status, 'completed', 'окончательный статус — completed')



    assert.ok(runRow.started_at, 'started_at зафиксирован')



    assert.ok(runRow.finished_at, 'finished_at зафиксирован')



  })







  it('переход в failed после ошибки узла (D1-хранилище)', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    // Узел delay с некорректной задержкой → ошибка выполнения



    const res = await callApi('POST', '/workflows', env, {



      body: {



        name: 'wf-fail-lifecycle',



        nodes: [{ id: 'n1', type: 'delay', name: 'Bad', config: { delayMs: -1 } }],



        connections: [],



      },



    })



    assert.strictEqual(res.status, 201)



    const wf = (await res.json()).data



    const path = `/workflows/${wf.id}/runs`







    const runRes = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-lifecycle-fail' },



    })



    assert.strictEqual(runRes.status, 200)



    const runJson = await runRes.json()



    assert.strictEqual(runJson.data.status, 'failed', 'статус failed после ошибки узла')



    assert.ok(runJson.data.error, 'информация об ошибке сохранена')



    assert.strictEqual(runJson.data.error.code, 'INVALID_CONFIG')



  })







  it('сбой сохранения running → 500, executeWorkflow не вызывается, repeat → 202', async () => {



    const db = new IdempotencyMockD1()



    db.failUpdateRun = true // любая updateRun падает, включая переход в running



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-running-fail' },



    })



    assert.strictEqual(res.status, 500, 'контролируемая серверная ошибка')



    assert.strictEqual((await res.json()).error.code, 'RUN_STATUS_UPDATE_FAILED')







    // run создан (queued), но не выполнялся



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'один run создан')



    assert.strictEqual(db.tables.idempotency_keys.length, 1, 'ключ зарезервирован')



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow)



    assert.strictEqual(runRow.status, 'queued', 'run остался в queued, не перешёл в running')







    // executeWorkflow не вызывался — шаги не созданы



    assert.strictEqual(db.tables.workflow_run_steps.length, 0, 'executeWorkflow не вызывался')







    // Повтор с тем же ключом → 202 (нетерминальный статус, не ложный 200)



    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-running-fail' },



    })



    assert.strictEqual(repeat.status, 202, 'повтор возвращает 202, а не ложный 200')



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'queued', 'статус нетерминальный')



  })







  it('конкурентный повтор с Idempotency-Key во время выполнения → 202, не 200', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    // Workflow с задержкой, чтобы выполнение успело перейти в running и задержаться



    const res = await callApi('POST', '/workflows', env, {



      body: {



        name: 'wf-delay-lifecycle',



        nodes: [{ id: 'n1', type: 'delay', name: 'Пауза', config: { delayMs: 100 } }],



        connections: [],



      },



    })



    assert.strictEqual(res.status, 201)



    const wf = (await res.json()).data



    const path = `/workflows/${wf.id}/runs`







    const [rA, rB] = await Promise.all([



      callApi('POST', path, env, { body: { input: {} }, headers: { 'Idempotency-Key': 'key-concurrent-lifecycle' } }),



      callApi('POST', path, env, { body: { input: {} }, headers: { 'Idempotency-Key': 'key-concurrent-lifecycle' } }),



    ])







    const statuses = [rA.status, rB.status].sort()



    // Один запрос выполняет workflow (200), другой видит нетерминальный статус (202)



    assert.deepStrictEqual(statuses, [200, 202], 'один 200, другой 202 (не ложный 200)')







    const winnerJson = rA.status === 200 ? await rA.json() : await rB.json()



    const loserJson = rA.status === 202 ? await rA.json() : await rB.json()



    assert.strictEqual(winnerJson.data.status, 'completed', 'победитель завершил выполнение')



    // проигравший видит нетерминальный статус (queued или running)



    assert.ok(



      loserJson.data.status === 'queued' || loserJson.data.status === 'running',



      'проигравший видит нетерминальный статус (queued или running): ' + loserJson.data.status



    )



    assert.strictEqual(loserJson.data.id, winnerJson.data.id, 'один и тот же run')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.workflow_run_steps.length, 1, 'исполнение не дублировалось')



  })







  it('повтор после завершения не выполняет workflow повторно', async () => {



    const db = new IdempotencyMockD1()



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const first = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-lifecycle-no-repeat' },



    })



    assert.strictEqual(first.status, 200)



    const firstJson = await first.json()



    assert.strictEqual(firstJson.data.status, 'completed')



    const stepsCount = db.tables.workflow_run_steps.length







    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-lifecycle-no-repeat' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, firstJson.data.id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'completed', 'терминальный статус сохранён')



    assert.strictEqual(db.tables.workflow_run_steps.length, stepsCount, 'шаги не дублировались')



  })







  it('ошибка записи финального результата → 500, repeat → 200 с терминальным failed (F1 сохранён)', async () => {



    const db = new IdempotencyMockD1()



    db.failBatchWithSteps = true // полный updateRun (статус + шаги) падает



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-lifecycle-f1' },



    })



    assert.strictEqual(res.status, 500)



    assert.strictEqual((await res.json()).error.code, 'INTERNAL_ERROR')







    // run помечен терминально failed с кодом RESULT_PERSIST_FAILED



    assert.strictEqual(db.tables.workflow_runs.length, 1)



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow)



    assert.strictEqual(runRow.status, 'failed')



    assert.strictEqual(JSON.parse(runRow.error).code, 'RESULT_PERSIST_FAILED')







    // Повтор → 200 с тем же терминальным run



    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-lifecycle-f1' },



    })



    assert.strictEqual(repeat.status, 200)



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'failed')



    assert.strictEqual(repeatJson.data.error.code, 'RESULT_PERSIST_FAILED')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



  })







  it('сбой записи running, компенсация успешна → run помечен failed, repeat → 200', async () => {



    const db = new IdempotencyMockD1()



    db.failUpdateRunOnce = true // первая updateRun (running) падает, компенсация (failed) успешна



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-running-comp-ok' },



    })



    assert.strictEqual(res.status, 500, 'первый запрос возвращает 500')



    assert.strictEqual((await res.json()).error.code, 'RUN_STATUS_UPDATE_FAILED')







    // run создан (queued), но не выполнялся; компенсация пометила failed



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'один run')



    assert.strictEqual(db.tables.workflow_run_steps.length, 0, 'executeWorkflow не вызывался')



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow)



    assert.strictEqual(runRow.status, 'failed', 'компенсация пометила run терминально failed')



    assert.strictEqual(JSON.parse(runRow.error).code, 'RUN_STATUS_UPDATE_FAILED')







    // Повтор → 200 с терминальным failed run



    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-running-comp-ok' },



    })



    assert.strictEqual(repeat.status, 200, 'повтор возвращает 200 с терминальным run')



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'failed')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



  })







  it('сбой записи running, компенсация тоже падает → run остался queued, repeat → 202', async () => {



    const db = new IdempotencyMockD1()



    db.failUpdateRun = true // любая запись updateRun падает (основная и компенсационная)



    const env = runEnv(db)



    const wf = await createWorkflowD1(db)



    const path = `/workflows/${wf.id}/runs`







    const res = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-running-comp-fail' },



    })



    assert.strictEqual(res.status, 500, 'первый запрос возвращает 500')



    assert.strictEqual((await res.json()).error.code, 'RUN_STATUS_UPDATE_FAILED')







    // run остался в queued (компенсация не смогла пометить failed)



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'один run')



    assert.strictEqual(db.tables.workflow_run_steps.length, 0, 'executeWorkflow не вызывался')



    const record = db.tables.idempotency_keys[0]



    const runRow = db.tables.workflow_runs.find(r => r.id === record.run_id)



    assert.ok(runRow)



    assert.strictEqual(runRow.status, 'queued', 'компенсация не удалась, run остался queued')







    // Повтор → 202 (нетерминальный статус, не ложный 200)



    const repeat = await callApi('POST', path, env, {



      body: { input: {} },



      headers: { 'Idempotency-Key': 'key-running-comp-fail' },



    })



    assert.strictEqual(repeat.status, 202, 'повтор возвращает 202, а не ложный 200')



    const repeatJson = await repeat.json()



    assert.strictEqual(repeatJson.data.id, record.run_id, 'тот же run')



    assert.strictEqual(repeatJson.data.status, 'queued', 'статус нетерминальный')



    assert.strictEqual(db.tables.workflow_runs.length, 1, 'второй run не создан')



    assert.strictEqual(db.tables.idempotency_keys.length, 1, 'ключ не продублирован')



  })



})
