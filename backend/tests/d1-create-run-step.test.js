import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'

describe('D1RunStorage.createRunStep SQL', () => {
  it('binds exactly one parameter for each SQL placeholder', async () => {
    let preparedSql = ''
    let boundValues = []

    const db = {
      prepare(sql) {
        preparedSql = sql
        return {
          bind(...values) {
            boundValues = values
            return {
              async run() {
                return { meta: { changes: 1 } }
              },
            }
          },
        }
      },
    }

    const input = { value: 42 }
    const storage = new D1RunStorage(db)
    const step = await storage.createRunStep('run-a', 'node-a', input)

    assert.match(preparedSql, /INSERT INTO workflow_run_steps/)
    assert.ok(preparedSql.includes("VALUES (?, ?, ?, 'running', 1, ?, ?)"))
    assert.equal(preparedSql.split('?').length - 1, boundValues.length)
    assert.equal(boundValues.length, 5)
    assert.equal(boundValues[1], 'run-a')
    assert.equal(boundValues[2], 'node-a')
    assert.equal(boundValues[3], JSON.stringify(input))
    assert.equal(step.runId, 'run-a')
    assert.equal(step.nodeId, 'node-a')
    assert.deepEqual(step.input, input)
    assert.equal(step.status, 'running')
  })
  it('preserves falsey JSON inputs instead of storing SQL NULL', async () => {
    for (const input of [false, 0, '']) {
      let boundValues = []
      const db = {
        prepare() {
          return {
            bind(...values) {
              boundValues = values
              return { async run() { return { meta: { changes: 1 } } } }
            },
          }
        },
      }

      const storage = new D1RunStorage(db)
      const step = await storage.createRunStep('run-a', 'node-a', input)
      assert.equal(boundValues[3], JSON.stringify(input))
      assert.equal(step.input, input)
    }
  })

  it('selects retry counters and scopes run reads to the owner', async () => {
    let runSelectSql = ''
    let runSelectValues = []
    const db = {
      prepare(sql) {
        if (sql.includes('FROM workflow_runs')) runSelectSql = sql
        return {
          bind(...values) {
            if (sql.includes('FROM workflow_runs')) runSelectValues = values
            return {
              async first() {
                return {
                  id: 'run-a',
                  workflow_id: 'wf-a',
                  workflow_version: 1,
                  workflow_definition_snapshot: null,
                  input: null,
                  output: null,
                  error: null,
                  status: 'queued',
                  created_at: '2026-01-01T00:00:00.000Z',
                  started_at: null,
                  finished_at: null,
                  attempt: 2,
                  max_attempts: 5,
                }
              },
              async all() { return { results: [] } },
            }
          },
        }
      },
    }

    const run = await new D1RunStorage(db).getById('run-a', 'user-a')
    assert.match(runSelectSql, /attempt, max_attempts FROM workflow_runs/)
    assert.deepEqual(runSelectValues, ['run-a', 'user-a', 'user-a'])
    assert.equal(run.attempt, 2)
    assert.equal(run.maxAttempts, 5)
  })

})


describe('InMemoryRunStorage exhausted-attempt lease recovery', () => {
  async function createExhaustedRun(status, leaseUntil) {
    const storage = new InMemoryRunStorage()
    const created = await storage.createRunWithIdempotencyKey(
      'lease-regression-' + status + '-' + String(leaseUntil),
      'request-hash',
      { workflowId: 'wf-lease', workflowVersion: 1, attempt: 1, maxAttempts: 1 }
    )
    assert.equal(created.created, true)
    const run = created.run
    await storage.updateRun(run.id, {
      status,
      leaseToken: status === 'running' ? 'live-token' : undefined,
      leaseUntil,
    })
    return { storage, run }
  }

  it('does not fail a run with an active lease when a duplicate delivery sees exhausted attempts', async () => {
    const now = '2027-01-01T12:00:00.000Z'
    const { storage, run } = await createExhaustedRun('running', '2027-01-01T12:05:00.000Z')

    const result = await storage.claimRun(run.id, 'duplicate-token', now, '2027-01-01T12:01:00.000Z')
    const after = await storage.getById(run.id)

    assert.deepEqual(result, { ok: false })
    assert.equal(after.status, 'running')
    assert.equal(after.leaseToken, 'live-token')
    assert.equal(after.leaseUntil, '2027-01-01T12:05:00.000Z')
    assert.equal(after.finishedAt, undefined)
  })

  it('terminalizes an exhausted run only after its lease has expired', async () => {
    const now = '2027-01-01T12:00:00.000Z'
    const { storage, run } = await createExhaustedRun('running', '2027-01-01T11:59:00.000Z')

    const result = await storage.claimRun(run.id, 'recovery-token', now, '2027-01-01T12:01:00.000Z')
    const after = await storage.getById(run.id)

    assert.deepEqual(result, { ok: false })
    assert.equal(after.status, 'failed')
    assert.equal(after.error.code, 'MAX_ATTEMPTS_EXHAUSTED')
    assert.equal(after.error.retryable, false)
    assert.equal(after.leaseToken, undefined)
    assert.equal(after.leaseUntil, undefined)
    assert.ok(after.finishedAt)
  })
})


describe('D1RunStorage exhausted-attempt lease recovery SQL', () => {
  it('terminalizes only queued or expired-lease runs after claim loses a race', async () => {
    const updates = []
    const db = {
      prepare(sql) {
        return {
          bind(...values) {
            return {
              async run() {
                updates.push({ sql, values })
                return { meta: { changes: 0 } }
              },
              async first() {
                return null
              },
              async all() {
                return { results: [] }
              },
            }
          },
        }
      },
    }

    const result = await new D1RunStorage(db).claimRun(
      'run-exhausted',
      'new-token',
      '2027-01-01T12:00:00.000Z',
      '2027-01-01T12:01:00.000Z'
    )

    assert.deepEqual(result, { ok: false })
    assert.equal(updates.length, 2)
    assert.match(updates[0].sql, /attempt < max_attempts/)
    assert.match(updates[1].sql, /attempt >= max_attempts/)
    assert.match(updates[1].sql, /status = 'queued'/)
    assert.match(updates[1].sql, /lease_until IS NOT NULL AND lease_until < \?/)
    assert.match(updates[1].sql, /lease_token = NULL/)
    assert.equal(updates[1].values[2], 'run-exhausted')
    assert.equal(updates[1].values[3], '2027-01-01T12:00:00.000Z')
  })
})

describe('lease-token fencing for run completion', () => {
  it('rejects completion with a stale lease token in D1 storage', async () => {
    let completionSql = ''
    let completionValues = []
    const db = {
      prepare(sql) {
        if (sql.includes('UPDATE workflow_runs')) completionSql = sql
        return {
          bind(...values) {
            if (sql.includes('UPDATE workflow_runs')) completionValues = values
            return {
              async run() { return { meta: { changes: 0 } } },
            }
          },
        }
      },
    }

    const completed = await new D1RunStorage(db).completeRun(
      'run-fenced',
      'stale-token',
      'completed',
      { result: 'must-not-commit' },
    )

    assert.equal(completed, false)
    assert.match(completionSql, /status = 'running'/)
    assert.match(completionSql, /lease_token = \?/)
    assert.equal(completionValues[completionValues.length - 1], 'stale-token')
  })

  it('rejects completion with a stale lease token in in-memory storage', async () => {
    const storage = new InMemoryRunStorage()
    const created = await storage.createRunWithIdempotencyKey(
      'stale-lease-completion',
      'request-hash',
      { workflowId: 'wf-fenced', workflowVersion: 1 },
    )
    assert.equal(created.created, true)
    const run = created.run
    await storage.updateRun(run.id, {
      status: 'running',
      leaseToken: 'current-token',
      leaseUntil: '2027-01-01T12:05:00.000Z',
    })

    const completed = await storage.completeRun(
      run.id,
      'stale-token',
      'completed',
      { result: 'must-not-commit' },
    )
    const after = await storage.getById(run.id)

    assert.equal(completed, false)
    assert.equal(after.status, 'running')
    assert.equal(after.leaseToken, 'current-token')
    assert.equal(after.output, undefined)
  })
})


describe('run completion lease cleanup', () => {
  it('clears lease fields after successful in-memory completion', async () => {
    const storage = new InMemoryRunStorage()
    const created = await storage.createRunWithIdempotencyKey(
      'completed-lease-cleanup',
      'request-hash',
      { workflowId: 'wf-cleanup', workflowVersion: 1 },
    )
    const run = created.run
    await storage.updateRun(run.id, {
      status: 'running',
      leaseToken: 'owner-token',
      leaseUntil: '2027-01-01T12:05:00.000Z',
    })

    assert.equal(await storage.completeRun(run.id, 'owner-token', 'completed', { ok: true }), true)
    const after = await storage.getById(run.id)
    assert.equal(after.status, 'completed')
    assert.equal(after.leaseToken, undefined)
    assert.equal(after.leaseUntil, undefined)
  })

  it('clears lease fields in the conditional D1 completion update', async () => {
    let sql = ''
    const db = {
      prepare(statement) {
        sql = statement
        return {
          bind() {
            return { async run() { return { meta: { changes: 1 } } } }
          },
        }
      },
    }

    assert.equal(
      await new D1RunStorage(db).completeRun('run-cleanup', 'owner-token', 'completed', { ok: true }),
      true,
    )
    assert.match(sql, /lease_token = NULL/)
    assert.match(sql, /lease_until = NULL/)
    assert.match(sql, /status = 'running'/)
    assert.match(sql, /lease_token = \?/)
  })
})
