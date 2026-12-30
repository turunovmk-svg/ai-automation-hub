import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { InMemoryWorkflowStorage, InMemoryRunStorage } from '../dist/workflow/storage.js'
import handler from '../dist/index.js'

const workflowRequest = {
  name: 'Owner isolation',
  nodes: [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'x', value: 1 } }],
  connections: [],
}

function b64url(value) {
  const bytes = typeof value === 'string' ? new TextEncoder().encode(value) : value
  let binary = ''
  for (const b of bytes) binary += String.fromCharCode(b)
  return btoa(binary).replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_')
}

async function signToken(userId, secret, options = {}) {
  const header = b64url(JSON.stringify(options.header ?? { alg: 'HS256', typ: 'JWT' }))
  const claims = { sub: userId, exp: Math.floor(Date.now() / 1000) + 60, ...options.claims }
  const payload = b64url(JSON.stringify(claims))
  const message = header + '.' + payload
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  const signature = new Uint8Array(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(message)))
  return message + '.' + b64url(signature)
}

describe('Owner isolation', () => {
  it('hides workflows and runs from a different owner', async () => {
    const workflows = new InMemoryWorkflowStorage()
    const runs = new InMemoryRunStorage()
    const workflow = await workflows.create(workflowRequest, 'user-a')
    assert.equal((await workflows.list('user-b')).length, 0)
    assert.equal(await workflows.getById(workflow.id, 'user-b'), undefined)
    assert.equal(await workflows.update(workflow.id, { name: 'stolen' }, 'user-b'), undefined)

    const run = await runs.create({ workflowId: workflow.id, workflowVersion: workflow.version, ownerId: 'user-a' })
    assert.equal(await runs.getById(run.id, 'user-b'), undefined)
    assert.equal(await runs.updateRun(run.id, { status: 'completed' }, 'user-b'), undefined)
    assert.equal((await runs.listByWorkflow(workflow.id, 'user-b')).length, 0)
  })

  it('allows the same idempotency key for different owners without sharing runs', async () => {
    const runs = new InMemoryRunStorage()
    const a = await runs.createRunWithIdempotencyKey('same-key', 'hash-a', {
      workflowId: 'wf-a', workflowVersion: 1, ownerId: 'user-a',
    })
    const b = await runs.createRunWithIdempotencyKey('same-key', 'hash-b', {
      workflowId: 'wf-b', workflowVersion: 1, ownerId: 'user-b',
    })
    assert.equal(a.created, true)
    assert.equal(b.created, true)
    assert.notEqual(a.run.id, b.run.id)
    assert.equal((await runs.findIdempotencyKey('same-key', 'user-a')).runId, a.run.id)
    assert.equal((await runs.findIdempotencyKey('same-key', 'user-b')).runId, b.run.id)
  })

  it('rejects missing and invalid bearer tokens before touching persistent workflow storage', async () => {
    const secret = 'Valid-High-Entropy-Secret-For-Test-2026!'
    const db = {
      prepare(sql) {
        return {
          bind(...params) {
            return {
              async first() {
                if (sql.includes('FROM users')) return params[0] === 'user-a' ? { id: params[0] } : null
                return null
              },
              async all() { return { results: [] } },
            }
          },
        }
      },
    }
    const missing = await handler.fetch(new Request('https://example.test/workflows'), {
      ENVIRONMENT: 'production', DB: db, AUTH_SECRET: secret,
    })
    assert.equal(missing.status, 401)

    // A persistent D1 binding must never disable auth just because the Worker
    // was accidentally configured with ENVIRONMENT=development.
    const developmentWithDb = await handler.fetch(new Request('https://example.test/workflows'), {
      ENVIRONMENT: 'development', DB: db, AUTH_SECRET: secret,
    })
    assert.equal(developmentWithDb.status, 401)

    const invalid = await handler.fetch(new Request('https://example.test/workflows', {
      headers: { authorization: 'Bearer not.a.valid-token' },
    }), { ENVIRONMENT: 'production', DB: db, AUTH_SECRET: secret })
    assert.equal(invalid.status, 401)

    const token = await signToken('user-a', secret)
    // The workflow DB and account identity DB can be separate in staging.
    const workflowDb = {
      prepare(sql) {
        return {
          bind(...params) {
            return {
              async first() { throw new Error('workflow DB must not be used for identity lookup') },
              async all() { return { results: [] } },
            }
          },
        }
      },
    }
    const identityDb = {
      prepare(sql) {
        return {
          bind(...params) {
            return {
              async first() { return sql.includes('FROM users') && params[0] === 'user-a' ? { id: params[0] } : null },
              async all() { return { results: [] } },
            }
          },
        }
      },
    }
    const separatedDbAuth = await handler.fetch(new Request('https://example.test/workflows', {
      headers: { authorization: 'Bearer ' + token },
    }), { ENVIRONMENT: 'production', DB: workflowDb, AUTH_DB: identityDb, AUTH_SECRET: secret })
    assert.equal(separatedDbAuth.status, 200)

    const valid = await handler.fetch(new Request('https://example.test/workflows', {
      headers: { authorization: 'Bearer ' + token },
    }), { ENVIRONMENT: 'production', DB: db, AUTH_SECRET: secret })
    assert.equal(valid.status, 200)
    const body = await valid.json()
    assert.equal(Array.isArray(body.workflows ?? body.data?.workflows), true)

    const now = Math.floor(Date.now() / 1000)
    const negativeTokens = [
      await signToken('user-a', secret, { claims: { exp: now - 1 } }),
      await signToken('user-a', secret, { claims: { exp: now + 31 * 24 * 60 * 60 } }),
      await signToken('user-a', secret, { claims: { nbf: now + 3600 } }),
      await signToken('user-a', secret, { claims: { iat: now + 3600 } }),
      await signToken('user-a', secret, { claims: { iat: now - 31 * 24 * 60 * 60 } }),
      await signToken('user-a', secret, { header: { alg: 'none', typ: 'JWT' } }),
      await signToken('user-a', secret + '-wrong-key'),
      await signToken('deleted-user', secret),
    ]
    for (const badToken of negativeTokens) {
      const response = await handler.fetch(new Request('https://example.test/workflows', {
        headers: { authorization: 'Bearer ' + badToken },
      }), { ENVIRONMENT: 'production', DB: db, AUTH_SECRET: secret })
      assert.equal(response.status, 401)
    }
  })
})
