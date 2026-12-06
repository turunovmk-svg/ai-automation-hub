import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'

function makeRequest(method, url, body = null, extraHeaders = {}) {
  const headers = { 'content-type': 'application/json', ...extraHeaders }
  if (body === null) delete headers['content-type']
  return new Request(url, { method, headers, body: body !== null ? JSON.stringify(body) : null })
}

async function callApi(method, path, body, env, extraHeaders = {}) {
  const res = await handler.fetch(makeRequest(method, `http://localhost${path}`, body, extraHeaders), env)
  return { status: res.status, body: await res.json().catch(() => ({})) }
}

function iso() {
  return new Date(Date.now() + 1000).toISOString()
}

describe('P0.3: аккаунты и синхронизация', () => {
  const env = {} // in-memory

  it('регистрация нового пользователя → 201 и пользователь без пароля в ответе', async () => {
    const res = await callApi('POST', '/auth/register', { email: 'alice@example.com', password: 'Secret123!' }, env)
    assert.strictEqual(res.status, 201)
    assert.ok(res.body.data.user.id.startsWith('usr_'))
    assert.strictEqual(res.body.data.user.email, 'alice@example.com')
    assert.strictEqual(res.body.data.user.passwordHash, undefined)
    assert.ok(res.body.data.user.createdAt)
  })

  it('повторная регистрация с тем же email → 409', async () => {
    await callApi('POST', '/auth/register', { email: 'alice@example.com', password: 'Secret123!' }, env)
    const res = await callApi('POST', '/auth/register', { email: 'alice@example.com', password: 'OtherPass1!' }, env)
    assert.strictEqual(res.status, 409)
    assert.strictEqual(res.body.error.code, 'EMAIL_TAKEN')
  })

  it('регистрация с некорректным email → 400', async () => {
    const res = await callApi('POST', '/auth/register', { email: 'not-an-email', password: 'Secret123!' }, env)
    assert.strictEqual(res.status, 400)
    assert.strictEqual(res.body.error.code, 'VALIDATION_ERROR')
  })

  it('регистрация с коротким паролем → 400', async () => {
    const res = await callApi('POST', '/auth/register', { email: 'bob@example.com', password: 'short' }, env)
    assert.strictEqual(res.status, 400)
    assert.strictEqual(res.body.error.code, 'VALIDATION_ERROR')
  })

  it('вход с верным паролем → сессионный токен', async () => {
    await callApi('POST', '/auth/register', { email: 'carol@example.com', password: 'Secret123!' }, env)
    const res = await callApi('POST', '/auth/login', { email: 'CAROL@EXAMPLE.COM', password: 'Secret123!' }, env)
    assert.strictEqual(res.status, 200)
    assert.strictEqual(res.body.data.user.email, 'carol@example.com')
    assert.strictEqual(typeof res.body.data.token, 'string')
    assert.strictEqual(res.body.data.token.length, 64)
    assert.strictEqual(res.body.data.expiresAt > new Date().toISOString(), true)
    assert.strictEqual(res.body.data.user.passwordHash, undefined)
  })

  it('вход с неверным паролем → 401', async () => {
    const res = await callApi('POST', '/auth/login', { email: 'carol@example.com', password: 'WrongPass1!' }, env)
    assert.strictEqual(res.status, 401)
    assert.strictEqual(res.body.error.code, 'INVALID_CREDENTIALS')
  })

  it('вход с несуществующим email → 401 (не выдаёт наличие учётки)', async () => {
    const res = await callApi('POST', '/auth/login', { email: 'nobody@example.com', password: 'Secret123!' }, env)
    assert.strictEqual(res.status, 401)
    assert.strictEqual(res.body.error.code, 'INVALID_CREDENTIALS')
  })

  it('GET /auth/me без токена → 401; с токеном → пользователь', async () => {
    const noToken = await callApi('GET', '/auth/me', null, env)
    assert.strictEqual(noToken.status, 401)

    const login = await callApi('POST', '/auth/login', { email: 'carol@example.com', password: 'Secret123!' }, env)
    const token = login.body.data.token

    const me = await callApi('GET', '/auth/me', null, env, { Authorization: `Bearer ${token}` })
    assert.strictEqual(me.status, 200)
    assert.strictEqual(me.body.data.user.email, 'carol@example.com')

    const badMe = await callApi('GET', '/auth/me', null, env, { Authorization: 'Bearer deadbeef' })
    assert.strictEqual(badMe.status, 401)
  })

  it('POST /auth/logout удаляет сессию', async () => {
    const login = await callApi('POST', '/auth/login', { email: 'carol@example.com', password: 'Secret123!' }, env)
    const token = login.body.data.token

    const loggedOut = await callApi('POST', '/auth/logout', null, env, { Authorization: `Bearer ${token}` })
    assert.strictEqual(loggedOut.status, 200)
    assert.strictEqual(loggedOut.body.data.ok, true)

    const me = await callApi('GET', '/auth/me', null, env, { Authorization: `Bearer ${token}` })
    assert.strictEqual(me.status, 401)
  })

  it('sync push/pull: изоляция пользователей и LWW', async () => {
    await callApi('POST', '/auth/register', { email: 'sync-alice@example.com', password: 'Secret123!' }, env)
    await callApi('POST', '/auth/register', { email: 'sync-bob@example.com', password: 'Secret123!' }, env)
    const tokenA = (await callApi('POST', '/auth/login', { email: 'sync-alice@example.com', password: 'Secret123!' }, env)).body.data.token
    const tokenB = (await callApi('POST', '/auth/login', { email: 'sync-bob@example.com', password: 'Secret123!' }, env)).body.data.token

    const now = iso()
    const resA = await callApi('POST', '/sync/push', {
      records: [
        { scenarioId: 's1', name: 'Сценарий 1', payload: JSON.stringify({ steps: [] }), version: 1, updatedAt: now },
        { scenarioId: 's2', name: 'Устаревший', payload: JSON.stringify({ steps: [] }), version: 5, updatedAt: new Date(Date.now() - 2000).toISOString() },
      ],
    }, env, { Authorization: `Bearer ${tokenA}` })
    assert.strictEqual(resA.status, 200)
    assert.deepStrictEqual(resA.body.data.accepted, ['s1', 's2'])

    const pullB = await callApi('GET', '/sync/pull', null, env, { Authorization: `Bearer ${tokenB}` })
    assert.strictEqual(pullB.status, 200)
    assert.deepStrictEqual(pullB.body.data.records, [])

    const pullA = await callApi('GET', '/sync/pull', null, env, { Authorization: `Bearer ${tokenA}` })
    assert.strictEqual(pullA.status, 200)
    assert.strictEqual(pullA.body.data.records.length, 2)
    const s1 = pullA.body.data.records.find((r) => r.scenarioId === 's1')
    assert.ok(s1)
    assert.strictEqual(s1.name, 'Сценарий 1')
    assert.strictEqual(s1.deleted, false)

    const fresher = await callApi('POST', '/sync/push', {
      records: [{ scenarioId: 's1', name: 'Обновлённый', payload: JSON.stringify({ steps: [] }), version: 2, updatedAt: iso() }],
    }, env, { Authorization: `Bearer ${tokenA}` })
    assert.strictEqual(fresher.status, 200)
    assert.deepStrictEqual(fresher.body.data.accepted, ['s1'])

    const stale = await callApi('POST', '/sync/push', {
      records: [{ scenarioId: 's1', name: 'Старый', payload: JSON.stringify({ steps: [] }), version: 9, updatedAt: new Date(Date.now() - 5000).toISOString() }],
    }, env, { Authorization: `Bearer ${tokenA}` })
    assert.strictEqual(stale.status, 200)
    assert.deepStrictEqual(stale.body.data.rejected, ['s1'])
    assert.deepStrictEqual(stale.body.data.accepted, [])

    const deleted = await callApi('POST', '/sync/push', {
      records: [{ scenarioId: 's2', name: 'Удалено', payload: '', version: 2, updatedAt: iso(), deleted: true }],
    }, env, { Authorization: `Bearer ${tokenA}` })
    assert.deepStrictEqual(deleted.body.data.accepted, ['s2'])

    const pullA2 = await callApi('GET', '/sync/pull', null, env, { Authorization: `Bearer ${tokenA}` })
    const s2 = pullA2.body.data.records.find((r) => r.scenarioId === 's2')
    assert.ok(s2)
    assert.strictEqual(s2.deleted, true)
  })
})
