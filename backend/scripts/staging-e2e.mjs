import assert from 'node:assert/strict'

const accountBase = process.env.ACCOUNT_BASE_URL
const workflowBase = process.env.WORKFLOW_BASE_URL
const accountId = process.env.CLOUDFLARE_ACCOUNT_ID
const apiToken = process.env.CLOUDFLARE_API_TOKEN
const queueId = process.env.QUEUE_ID
const dlqId = process.env.DLQ_ID
const workflowDbId = process.env.WORKFLOW_DB_ID
const failureToken = process.env.E2E_QUEUE_FAILURE_TOKEN
for (const [key, value] of Object.entries({ accountBase, workflowBase, accountId, apiToken, queueId, dlqId, workflowDbId, failureToken })) {
  assert.ok(value, `Missing required environment variable: ${key}`)
}

async function http(base, path, options = {}) {
  const response = await fetch(`${base}${path}`, {
    ...options,
    headers: { ...(options.body ? { 'content-type': 'application/json' } : {}), ...(options.headers ?? {}) },
  })
  return { response, body: await response.json().catch(() => ({})) }
}
async function cloudflare(path, body) {
  const response = await fetch(`https://api.cloudflare.com/client/v4/accounts/${accountId}${path}`, {
    method: 'POST',
    headers: { authorization: `Bearer ${apiToken}`, 'content-type': 'application/json' },
    body: JSON.stringify(body),
  })
  const result = await response.json()
  assert.equal(response.ok && result.success, true, `Cloudflare API failed for ${path}: ${JSON.stringify(result.errors ?? result)}`)
  return result.result
}
const query = (sql, params = []) => cloudflare(`/d1/database/${workflowDbId}/query`, { sql, params })
const unique = `e2e_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`
async function register(username) {
  const { response, body } = await http(accountBase, '/auth/register', {
    method: 'POST',
    body: JSON.stringify({ username, password: `Strong-E2E-${crypto.randomUUID()}-Aa9!` }),
  })
  assert.equal(response.status, 201, `registration failed: ${JSON.stringify(body)}`)
  assert.equal(typeof body.token, 'string')
  assert.equal(typeof body.user?.id, 'string')
  return { token: body.token, id: body.user.id }
}
const a = await register(`${unique}_a`)
const b = await register(`${unique}_b`)
const auth = who => ({ authorization: `Bearer ${who.token}` })
async function createWorkflow(who, name) {
  const { response, body } = await http(workflowBase, '/workflows', {
    method: 'POST',
    headers: auth(who),
    body: JSON.stringify({ name, nodes: [], connections: [] }),
  })
  assert.equal(response.status, 201, `workflow creation failed: ${JSON.stringify(body)}`)
  return body.data ?? body
}
const wa = await createWorkflow(a, `${unique} A`)
const wb = await createWorkflow(b, `${unique} B`)
const listA = await http(workflowBase, '/workflows', { headers: auth(a) })
assert.equal(listA.response.status, 200)
const itemsA = listA.body.data?.workflows ?? listA.body.workflows
assert.ok(Array.isArray(itemsA))
assert.ok(itemsA.some(item => item.id === wa.id))
assert.ok(!itemsA.some(item => item.id === wb.id), 'owner A must not see owner B workflow')
const foreignRead = await http(workflowBase, `/workflows/${wb.id}`, { headers: auth(a) })
assert.ok([403, 404].includes(foreignRead.response.status), `cross-owner read unexpectedly returned ${foreignRead.response.status}`)
const noAuth = await http(workflowBase, '/workflows')
assert.ok([401, 503].includes(noAuth.response.status), `unauthenticated request unexpectedly returned ${noAuth.response.status}`)

// Insert a run with an expired lease in the isolated staging DB, then send its real
// Queue message. The deployed consumer must reclaim it and complete it on attempt 2.
const now = new Date().toISOString()
const expired = new Date(Date.now() - 120_000).toISOString()
const runId = `run_e2e_lease_${Date.now()}`
const snapshot = JSON.stringify({ id: wa.id, name: wa.name, version: 1, nodes: [], connections: [], createdAt: now, updatedAt: now })
await query(
  `INSERT INTO workflow_runs (id, workflow_id, workflow_version, workflow_definition_snapshot, input, status, created_at, started_at, lease_token, lease_until, attempt, max_attempts, updated_at, owner_id) VALUES (?, ?, 1, ?, ?, 'running', ?, ?, 'expired-e2e-lease', ?, 1, 5, ?, ?)`,
  [runId, wa.id, snapshot, JSON.stringify({ e2e: 'lease-recovery' }), now, now, expired, now, a.id],
)
await cloudflare(`/queues/${queueId}/messages`, { body: { runId }, content_type: 'json' })
let recovered = false
for (let i = 0; i < 60; i++) {
  const result = await query('SELECT status, attempt FROM workflow_runs WHERE id = ?', [runId])
  const row = result[0]?.results?.[0]
  if (row?.status === 'completed' && row?.attempt >= 2) { recovered = true; break }
  await new Promise(resolve => setTimeout(resolve, 2000))
}
assert.ok(recovered, 'expired running lease was not reclaimed and completed by the real Queue consumer')

// Inject a secret-tagged poison message; the staging-only handler retries it until
// Cloudflare moves it to the attached staging dead-letter queue.
await cloudflare(`/queues/${queueId}/messages`, { body: { runId: `run_e2e_dlq_${Date.now()}`, e2eFailureToken: failureToken }, content_type: 'json' })
let deadLettered = false
for (let i = 0; i < 180; i++) {
  const peek = await cloudflare(`/queues/${dlqId}/messages/peek`, { batch_size: 100 })
  const messages = peek.messages ?? peek
  if (Array.isArray(messages) && messages.some(message => {
    const body = typeof message.body === 'string' ? (() => { try { return JSON.parse(message.body) } catch { return {} } })() : message.body
    return body?.e2eFailureToken === failureToken
  })) { deadLettered = true; break }
  await new Promise(resolve => setTimeout(resolve, 2000))
}
assert.ok(deadLettered, 'poison message did not reach the configured staging DLQ')
console.log(JSON.stringify({ auth: 'passed', ownerIsolation: 'passed', expiredLeaseRecovery: 'passed', realQueueRedelivery: 'passed', deadLetterQueue: 'passed' }))
