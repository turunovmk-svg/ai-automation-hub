import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { handleBrowserSessionsCollection, handleBrowserSessionItem } from '../dist/workflow/browser.js'
import { InMemoryAccountStorage } from '../dist/workflow/accounts.js'
import { InMemoryBrowserSessionStorage } from '../dist/workflow/browser.js'

class FakeRunner {
  calls = []
  sessions = new Set()
  fail = false
  results = new Map() // sessionId -> eval result

  async createSession(runnerUrl, timeoutMs) {
    this.calls.push(['create', runnerUrl])
    const id = `runner_${this.calls.length}`
    this.sessions.add(id)
    return id
  }
  async open(runnerUrl, sessionId, url, timeoutMs) {
    this.calls.push(['open', sessionId, url])
    if (this.fail) throw new Error('runner down')
  }
  async eval(runnerUrl, sessionId, js, timeoutMs) {
    this.calls.push(['eval', sessionId, js])
    if (this.fail) throw new Error('runner down')
    return this.results.get(sessionId) ?? 'ok'
  }
  async close(runnerUrl, sessionId, timeoutMs) {
    this.calls.push(['close', sessionId])
  }
}

function req(method, url, body, token) {
  const headers = {}
  if (token) headers.authorization = `Bearer ${token}`
  if (body !== null) headers['content-type'] = 'application/json'
  return new Request(url, { method, headers, body: body !== null ? JSON.stringify(body) : null })
}

async function jb(res) {
  return await res.json().catch(() => ({}))
}

const depsOf = (accountStorage, sessionStorage, runnerClient) => ({
  accountStorage,
  sessionStorage,
  runnerClient,
})

describe('P1: удалённые сессии браузера', () => {
  it('создание сессии без токена → 401', async () => {
    const res = await handleBrowserSessionsCollection(req('POST', 'http://localhost/browser/sessions', { runnerUrl: 'https://runner.example' }, null), depsOf(new InMemoryAccountStorage(), new InMemoryBrowserSessionStorage(), new FakeRunner()))
    assert.strictEqual(res.status, 401)
  })

  it('создание сессии с невалидным runnerUrl → 400', async () => {
    const storage = new InMemoryAccountStorage()
    const user = await storage.createUser('a@b.c', 'x')
    // login to get a real token via accounts logic is heavy; emulate session directly
    const ss = new InMemoryBrowserSessionStorage()
    const runner = new FakeRunner()
    // manually create a session token in account storage sessions map
    await storage.createSession('tok-good', user.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const res = await handleBrowserSessionsCollection(req('POST', 'http://localhost/browser/sessions', { runnerUrl: 'ftp://bad' }, 'tok-good'), depsOf(storage, ss, runner))
    assert.strictEqual(res.status, 400)
    const b2 = await jb(res)
    assert.strictEqual(b2.error.code, 'VALIDATION_ERROR')
  })

  it('создание сессии с localhost runner → 400 (SSRF)', async () => {
    const storage = new InMemoryAccountStorage()
    const user = await storage.createUser('a@b.c', 'x')
    await storage.createSession('tok-good', user.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const ss = new InMemoryBrowserSessionStorage()
    const runner = new FakeRunner()
    const res = await handleBrowserSessionsCollection(req('POST', 'http://localhost/browser/sessions', { runnerUrl: 'http://localhost:9999' }, 'tok-good'), depsOf(storage, ss, runner))
    assert.strictEqual(res.status, 400)
    assert.strictEqual(runner.calls.length, 0)
  })

  it('создание сессии → 201, сессия belongs to user', async () => {
    const storage = new InMemoryAccountStorage()
    const user = await storage.createUser('a@b.c', 'x')
    await storage.createSession('tok-good', user.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const ss = new InMemoryBrowserSessionStorage()
    const runner = new FakeRunner()
    const res = await handleBrowserSessionsCollection(req('POST', 'http://localhost/browser/sessions', { runnerUrl: 'https://runner.example' }, 'tok-good'), depsOf(storage, ss, runner))
    assert.strictEqual(res.status, 201)
    const b4 = await jb(res)
    assert.strictEqual(b4.data.session.userId, user.id)
    assert.strictEqual(b4.data.session.status, 'created')
    const all = await ss.listByUser(user.id)
    assert.strictEqual(all.length, 1)
  })

  it('открытие URL в сессии делегируется раннеру', async () => {
    const storage = new InMemoryAccountStorage()
    const user = await storage.createUser('a@b.c', 'x')
    await storage.createSession('tok-good', user.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const ss = new InMemoryBrowserSessionStorage()
    const session = await ss.create(user.id, 'https://runner.example')
    const runner = new FakeRunner()
    const res = await handleBrowserSessionItem(req('POST', `http://localhost/browser/sessions/${session.id}/open`, { url: 'https://example.com' }, 'tok-good'), session.id, depsOf(storage, ss, runner))
    assert.strictEqual(res.status, 200)
    const b5 = await jb(res)
    assert.strictEqual(b5.data.session.status, 'opened')
    assert.strictEqual(b5.data.session.url, 'https://example.com')
    assert.deepStrictEqual(runner.calls, [['open', session.id, 'https://example.com']])
  })

  it('eval возвращает результат раннера', async () => {
    const storage = new InMemoryAccountStorage()
    const user = await storage.createUser('a@b.c', 'x')
    await storage.createSession('tok-good', user.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const ss = new InMemoryBrowserSessionStorage()
    const session = await ss.create(user.id, 'https://runner.example')
    const runner = new FakeRunner()
    runner.results.set(session.id, 'document.title')
    const res = await handleBrowserSessionItem(req('POST', `http://localhost/browser/sessions/${session.id}/eval`, { js: 'document.title' }, 'tok-good'), session.id, depsOf(storage, ss, runner))
    assert.strictEqual(res.status, 200)
    const b6 = await jb(res)
    assert.strictEqual(b6.data.result, 'document.title')
    assert.deepStrictEqual(runner.calls, [['eval', session.id, 'document.title']])
  })

  it('close закрывает сессию и runner', async () => {
    const storage = new InMemoryAccountStorage()
    const user = await storage.createUser('a@b.c', 'x')
    await storage.createSession('tok-good', user.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const ss = new InMemoryBrowserSessionStorage()
    const session = await ss.create(user.id, 'https://runner.example')
    const runner = new FakeRunner()
    const res = await handleBrowserSessionItem(req('DELETE', `http://localhost/browser/sessions/${session.id}`, null, 'tok-good'), session.id, depsOf(storage, ss, runner))
    assert.strictEqual(res.status, 200)
    const b7 = await jb(res)
    assert.strictEqual(b7.data.ok, true)
    assert.deepStrictEqual(runner.calls, [['close', session.id]])
    const after = await ss.getById(user.id, session.id)
    assert.strictEqual(after.status, 'closed')
  })

  it('чужой пользователь не видит сессию (изоляция)', async () => {
    const storage = new InMemoryAccountStorage()
    const u1 = await storage.createUser('u1@b.c', 'x')
    const u2 = await storage.createUser('u2@b.c', 'x')
    await storage.createSession('t1', u1.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    await storage.createSession('t2', u2.id, new Date(Date.now() + 1000 * 60 * 60).toISOString())
    const ss = new InMemoryBrowserSessionStorage()
    const s1 = await ss.create(u1.id, 'https://runner.example')
    await ss.create(u2.id, 'https://runner.example')
    const res = await handleBrowserSessionItem(req('GET', `http://localhost/browser/sessions/${s1.id}`, null, 't2'), s1.id, depsOf(storage, ss, new FakeRunner()))
    assert.strictEqual(res.status, 404)
    const list = await ss.listByUser(u2.id)
    assert.strictEqual(list.length, 1)
    assert.strictEqual(list[0].userId, u2.id)
  })
})
