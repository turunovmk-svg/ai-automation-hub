import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'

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
