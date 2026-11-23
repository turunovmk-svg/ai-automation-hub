import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'

/**
 * Mock D1, который бросает исключение с "секретным" текстом при любом SQL —
 * чтобы проверить, что fetch() возвращает структурированный 500 без утечки деталей.
 */
class FailingD1Database {
  prepare() {
    throw new Error('SQL_SECRET_INTERNAL_DETAILS: syntax error near "token" at line 1')
  }
  batch() {
    throw new Error('SQL_SECRET_INTERNAL_DETAILS: batch failed')
  }
}

function makeRequest(method, url, body = null) {
  const headers = {}
  if (body !== null) headers['content-type'] = 'application/json'
  return new Request(url, { method, headers, body: body !== null ? JSON.stringify(body) : null })
}

async function callApi(method, path, body, env) {
  const res = await handler.fetch(makeRequest(method, `http://localhost${path}`, body), env)
  const text = await res.text()
  return { status: res.status, text, body: text ? JSON.parse(text) : null }
}

const wfBody = {
  name: 'Err Test WF',
  nodes: [{ id: 'n1', type: 'set-variable', name: 'S', config: { key: 'k', value: 'v' } }],
  connections: [],
}

describe('Централизованная обработка ошибок storage (500)', () => {
  it('исключение из storage.create → 500 со структурированным контрактом', async () => {
    const res = await callApi('POST', '/workflows', wfBody, { DB: new FailingD1Database() })
    assert.strictEqual(res.status, 500)
    assert.deepStrictEqual(res.body, {
      error: { code: 'INTERNAL_ERROR', message: 'Internal server error', retryable: true },
    })
  })

  it('текст внутренней ошибки (SQL_SECRET_INTERNAL_DETAILS) отсутствует в теле ответа', async () => {
    const res = await callApi('POST', '/workflows', wfBody, { DB: new FailingD1Database() })
    assert.ok(!res.text.includes('SQL_SECRET_INTERNAL_DETAILS'))
    assert.ok(!res.text.includes('syntax error'))
    assert.ok(!res.text.includes('at line'))
  })

  it('исключение из storage.getById → 500 (GET /workflows/:id)', async () => {
    const res = await callApi('GET', '/workflows/wf_any', null, { DB: new FailingD1Database() })
    assert.strictEqual(res.status, 500)
    assert.strictEqual(res.body.error.code, 'INTERNAL_ERROR')
  })

  it('исключение из runStorage → 500 (GET /runs/:id)', async () => {
    const res = await callApi('GET', '/runs/run_any', null, { DB: new FailingD1Database() })
    assert.strictEqual(res.status, 500)
    assert.strictEqual(res.body.error.code, 'INTERNAL_ERROR')
  })

  it('обычный 404 не превращается в 500 (in-memory режим)', async () => {
    const res = await callApi('GET', '/workflows/wf_nonexistent', null, {})
    assert.strictEqual(res.status, 404)
    assert.strictEqual(res.body.error.code, 'WORKFLOW_NOT_FOUND')
    assert.strictEqual(res.body.error.retryable, false)
  })

  it('обычный 400 (валидация) не превращается в 500', async () => {
    const res = await callApi('POST', '/workflows', { name: '' }, {})
    assert.strictEqual(res.status, 400)
    assert.ok(res.body.error.code)
    assert.strictEqual(res.body.error.retryable, false)
  })

  it('успешные запросы работают, DI не смешивает хранилища', async () => {
    // in-memory ветка
    const created = await callApi('POST', '/workflows', wfBody, {})
    assert.strictEqual(created.status, 201)
    const got = await callApi('GET', `/workflows/${created.body.data.id}`, null, {})
    assert.strictEqual(got.status, 200)

    // D1-ветка с падающим DB не должна затронуть in-memory состояние:
    // тот же id в режиме {} по-прежнему читается
    const got2 = await callApi('GET', `/workflows/${created.body.data.id}`, null, {})
    assert.strictEqual(got2.status, 200)
    assert.strictEqual(got2.body.data.id, created.body.data.id)
  })

  it('полный run-цикл в in-memory режиме не падает в 500', async () => {
    const created = await callApi('POST', '/workflows', wfBody, {})
    const wfId = created.body.data.id
    const run = await callApi('POST', `/workflows/${wfId}/runs`, { input: {} }, {})
    assert.strictEqual(run.status, 200)
    const got = await callApi('GET', `/runs/${run.body.data.id}`, null, {})
    assert.strictEqual(got.status, 200)
    const steps = await callApi('GET', `/runs/${run.body.data.id}/steps`, null, {})
    assert.strictEqual(steps.status, 200)
    assert.ok(Array.isArray(steps.body.data))
  })
})
