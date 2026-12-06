import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'

const TOKEN = 'test-secret-token-0123456789abcdef'
const AUTH = { authorization: `Bearer ${TOKEN}` }
const PROD = { API_TOKEN: TOKEN, ENVIRONMENT: 'production' }

function req(method, path, body = null, headers = {}) {
  const h = { ...headers }
  if (body !== null && !h['content-type']) h['content-type'] = 'application/json'
  return new Request(`http://localhost${path}`, {
    method,
    headers: h,
    body: body !== null ? JSON.stringify(body) : null,
  })
}

const wfBody = {
  name: 'WF',
  nodes: [{ id: 'n1', type: 'set-variable', name: 'S', config: { key: 'k', value: 'v' } }],
  connections: [],
}

describe('№80: Bearer-аутентификация API', () => {
  it('GET /health публичный — без токена 200', async () => {
    const res = await handler.fetch(req('GET', '/health'), PROD)
    assert.strictEqual(res.status, 200)
    const j = await res.json()
    assert.strictEqual(j.status, 'ok')
    assert.ok(!('API_TOKEN' in j) && !('DB' in j), 'health не раскрывает детали окружения')
  })

  it('POST /workflows без токена → 401 generic (без деталей)', async () => {
    const res = await handler.fetch(req('POST', '/workflows', wfBody), PROD)
    assert.strictEqual(res.status, 401)
    const j = await res.json()
    assert.strictEqual(j.error.code, 'UNAUTHORIZED')
    assert.ok(!JSON.stringify(j).includes(TOKEN), 'секрет не утекает в ответ')
  })

  it('POST /workflows с неверным токеном → 401', async () => {
    const res = await handler.fetch(req('POST', '/workflows', wfBody, { authorization: 'Bearer wrong' }), PROD)
    assert.strictEqual(res.status, 401)
  })

  it('POST /workflows с корректным токеном → проходит auth (не 401)', async () => {
    const res = await handler.fetch(req('POST', '/workflows', wfBody, AUTH), { ...PROD })
    assert.notStrictEqual(res.status, 401)
    assert.ok([200, 201, 400].includes(res.status), `status=${res.status}`)
  })

  it('обход через альтернативный маршрут: POST /workflows/test/runs без токена → 401', async () => {
    // /workflows/test/runs матчится runsMatch(id='test') — auth централизован, обхода нет
    const res = await handler.fetch(req('POST', '/workflows/test/runs', { input: {} }), PROD)
    assert.strictEqual(res.status, 401)
  })

  it('обход через другой метод: GET /workflows без токена → 401', async () => {
    const res = await handler.fetch(req('GET', '/workflows'), PROD)
    assert.strictEqual(res.status, 401)
  })

  it('обход через POST /workflows/test без токена → 401', async () => {
    const res = await handler.fetch(req('POST', '/workflows/test', { input: {} }), PROD)
    assert.strictEqual(res.status, 401)
  })

  it('обход через "Bearer" с лишними пробелами/регистром схемы — валидный токен принимается, мусор → 401', async () => {
    const ok = await handler.fetch(req('GET', '/workflows', null, { authorization: `  Bearer   ${TOKEN}  ` }), PROD)
    assert.notStrictEqual(ok.status, 401)
    const bad = await handler.fetch(req('GET', '/workflows', null, { authorization: 'Basic abc' }), PROD)
    assert.strictEqual(bad.status, 401)
  })

  it('API_TOKEN не задан + ENVIRONMENT=production → fail-closed 401 на защищённых маршрутах', async () => {
    const env = { ENVIRONMENT: 'production' } // без API_TOKEN
    const res = await handler.fetch(req('POST', '/workflows', wfBody), env)
    assert.strictEqual(res.status, 401)
    const health = await handler.fetch(req('GET', '/health'), env)
    assert.strictEqual(health.status, 200, 'health остаётся публичным')
  })

  it('API_TOKEN не задан + dev-режим → разрешено (документированный local-dev)', async () => {
    const env = { ENVIRONMENT: 'development' }
    const res = await handler.fetch(req('GET', '/workflows'), env)
    assert.notStrictEqual(res.status, 401)
  })

  it('секрет не попадает в логи: console.error не вызывается с токеном при 401', async () => {
    const logs = []
    const orig = console.error
    console.error = (...a) => logs.push(a.map(String).join(' '))
    try {
      await handler.fetch(req('POST', '/workflows', wfBody, { authorization: 'Bearer wrong' }), PROD)
    } finally {
      console.error = orig
    }
    assert.ok(!logs.join('\n').includes(TOKEN), 'токен не в логах')
  })

  it('лимит тела: POST /workflows с телом > 64KiB и валидным токеном → 413 (не 401, auth пройден)', async () => {
    const big = JSON.stringify({ ...wfBody, name: 'x'.repeat(100 * 1024) })
    const res = await handler.fetch(
      new Request('http://localhost/workflows', { method: 'POST', headers: { 'content-type': 'application/json', ...AUTH }, body: big }),
      { ...PROD }
    )
    assert.strictEqual(res.status, 413)
  })

  it('существующий контракт не регрессировал: idempotency POST /runs с токеном работает', async () => {
    const env = { ...PROD }
    const wf = await handler.fetch(req('POST', '/workflows', wfBody, AUTH), env)
    const wfJson = await wf.json()
    const id = wfJson.data.id
    const r1 = await handler.fetch(req('POST', `/workflows/${id}/runs`, { input: { x: 1 } }, { ...AUTH, 'idempotency-key': 'k1' }), env)
    assert.notStrictEqual(r1.status, 401)
    const r2 = await handler.fetch(req('POST', `/workflows/${id}/runs`, { input: { x: 1 } }, { ...AUTH, 'idempotency-key': 'k1' }), env)
    const j1 = await r1.json()
    const j2 = await r2.json()
    assert.strictEqual(j1.data.id, j2.data.id, 'idempotency: повторный запрос вернул тот же run')
  })
})
