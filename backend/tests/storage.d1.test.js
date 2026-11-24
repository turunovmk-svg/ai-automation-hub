import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { D1RunStorage } from '../dist/workflow/d1-storage.js'

class MockD1Database {
  constructor() {
    this.tables = {
      workflow_runs: [],
      workflow_run_steps: [],
    }
    this.batchCalls = []
  }

  prepare(sql) {
    return new MockStatement(this, sql)
  }

  batch(statements) {
    this.batchCalls.push({ statements })
    for (const stmt of statements) {
      stmt.run()
    }
    return { results: statements.map(() => ({ meta: { changes: 1 } })) }
  }
}

class MockStatement {
  constructor(db, sql) {
    this.db = db
    this.sql = sql.trim()
    this.params = []
  }

  bind(...params) {
    this.params = params
    return this
  }

  async run() {
    const sql = this.sql.toLowerCase()

    if (sql.startsWith('insert into workflow_runs')) {
      const row = {}
      const colMatch = this.sql.match(/insert into workflow_runs\s*\(([^)]+)\)/i)
      if (colMatch) {
        const cols = colMatch[1].split(',').map(c => c.trim())
        cols.forEach((col, i) => {
          row[col] = this.params[i]
        })
      }
      this.db.tables.workflow_runs.push(row)
      return { meta: { changes: 1 } }
    }

    if (sql.startsWith('insert into workflow_run_steps')) {
      this.db.tables.workflow_run_steps.push({
        id: this.params[0],
        run_id: this.params[1],
        node_id: this.params[2],
        status: this.params[3],
        attempt: this.params[4],
        input: this.params[5],
        output: this.params[6],
        error: this.params[7],
        started_at: this.params[8],
        finished_at: this.params[9],
      })
      return { meta: { changes: 1 } }
    }

    if (sql.startsWith('update workflow_runs')) {
      const idPlaceholderPos = this.sql.indexOf('id = ?')
      const questionMarksBeforeId = (this.sql.slice(0, idPlaceholderPos).match(/\?/g) || []).length
      const idParam = this.params[questionMarksBeforeId]
      const rowIndex = this.db.tables.workflow_runs.findIndex(r => r.id === idParam)
      if (rowIndex !== -1) {
        const row = this.db.tables.workflow_runs[rowIndex]
        const setMatch = this.sql.match(/set\s+(.+)\s+where/i)
        if (setMatch) {
          const setClause = setMatch[1]
          const colRegex = /(\w+)\s*=\s*('[^']*'|\d+|\?)/g
          let colMatch
          let paramIdx = 0
          while ((colMatch = colRegex.exec(setClause)) !== null) {
            const col = colMatch[1].trim()
            const val = colMatch[2].trim()
            if (val === '?') {
              row[col] = this.params[paramIdx]
              paramIdx++
            } else if (val.startsWith("'") && val.endsWith("'")) {
              row[col] = val.slice(1, -1)
            } else if (!isNaN(Number(val))) {
              row[col] = Number(val)
            } else if (val === 'attempt + 1') {
              row[col] = (row[col] || 0) + 1
            }
          }
        }
      }
      return { meta: { changes: 1 } }
    }    if (sql.startsWith('update workflow_run_steps')) {
      const runIdParam = this.params[this.params.length - 2]
      const nodeIdParam = this.params[this.params.length - 1]
      const rowIndex = this.db.tables.workflow_run_steps.findIndex(r => r.run_id === runIdParam && r.node_id === nodeIdParam)
      if (rowIndex !== -1) {
        const setMatch = this.sql.match(/set\s+(.+)\s+where/i)
        if (setMatch) {
          const assignments = setMatch[1].split(',').map(s => s.trim())
          assignments.forEach((assignment, i) => {
            const [col] = assignment.split('=').map(s => s.trim())
            this.db.tables.workflow_run_steps[rowIndex][col] = this.params[i]
          })
        }
      }
      return { meta: { changes: 1 } }
    }

    if (sql.startsWith('delete from workflow_run_steps')) {
      const runIdParam = this.params[0]
      const before = this.db.tables.workflow_run_steps.length
      this.db.tables.workflow_run_steps = this.db.tables.workflow_run_steps.filter(
        r => r.run_id !== runIdParam
      )
      return { meta: { changes: before - this.db.tables.workflow_run_steps.length } }
    }

    return { meta: { changes: 0 } }
  }

  async first() {
    const sql = this.sql.toLowerCase()

    if (sql.startsWith('select') && sql.includes('from workflow_runs')) {
      const idParam = this.params[0]
      return this.db.tables.workflow_runs.find(r => r.id === idParam) || null
    }

    if (sql.startsWith('select') && sql.includes('from workflow_run_steps')) {
      const runIdParam = this.params[0]
      const nodeIdParam = this.params[1]
      return (
        this.db.tables.workflow_run_steps.find(
          r => r.run_id === runIdParam && r.node_id === nodeIdParam
        ) || null
      )
    }

    return null
  }

  async all() {
    const sql = this.sql.toLowerCase()

    if (sql.startsWith('select') && sql.includes('from workflow_runs')) {
      const workflowIdParam = this.params[0]
      return {
        results: this.db.tables.workflow_runs.filter(r => r.workflow_id === workflowIdParam),
      }
    }

    if (sql.startsWith('select') && sql.includes('from workflow_run_steps')) {
      const runIdParam = this.params[0]
      const steps = this.db.tables.workflow_run_steps
        .filter(r => r.run_id === runIdParam)
        .sort((a, b) => {
          const aTime = a.started_at || ''
          const bTime = b.started_at || ''
          const byTime = aTime.localeCompare(bTime)
          if (byTime !== 0) return byTime
          return (a.id || '').localeCompare(b.id || '')
        })
      return { results: steps }
    }

    return { results: [] }
  }
}

function makeRunData(overrides = {}) {
  return {
    workflowId: 'wf_1',
    workflowVersion: 1,
    workflowDefinitionSnapshot: { id: 'wf_1', name: 'Test' },
    input: { key: 'value' },
    ...overrides,
  }
}

function makeStep(overrides = {}) {
  return {
    id: `step_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    runId: 'run_1',
    nodeId: 'node_1',
    status: 'completed',
    attempt: 1,
    input: { x: 1 },
    output: { y: 2 },
    error: null,
    startedAt: new Date().toISOString(),
    finishedAt: new Date().toISOString(),
    ...overrides,
  }
}

function insertStepIntoMock(db, step) {
  db.tables.workflow_run_steps.push({
    id: step.id,
    run_id: step.runId,
    node_id: step.nodeId,
    status: step.status,
    attempt: step.attempt,
    input: step.input !== undefined ? JSON.stringify(step.input) : null,
    output: step.output !== undefined ? JSON.stringify(step.output) : null,
    error: step.error !== undefined ? JSON.stringify(step.error) : null,
    started_at: step.startedAt ?? null,
    finished_at: step.finishedAt ?? null,
  })
}

describe('D1RunStorage (mock)', () => {
  it('создаёт запуск и читает его обратно', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const runData = makeRunData()
    const run = await storage.create(runData)

    assert.strictEqual(run.workflowId, 'wf_1')
    assert.strictEqual(run.workflowVersion, 1)
    assert.strictEqual(run.status, 'queued')
    assert.deepStrictEqual(run.input, { key: 'value' })
    assert.deepStrictEqual(run.steps, [])

    const fetched = await storage.getById(run.id)
    assert.ok(fetched)
    assert.strictEqual(fetched.id, run.id)
    assert.deepStrictEqual(fetched.steps, [])
    assert.deepStrictEqual(fetched.workflowDefinitionSnapshot, runData.workflowDefinitionSnapshot)
  })

  it('getById возвращает undefined для неизвестного ID', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const result = await storage.getById('nonexistent')
    assert.strictEqual(result, undefined)
  })

  it('обновляет поля запуска без потери шагов', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const startedAt = new Date().toISOString()
    const finishedAt = new Date().toISOString()
    const error = { code: 'STEP_ERROR', message: 'Something failed', retryable: false }

    await storage.updateRun(run.id, {
      status: 'failed',
      output: { result: 'partial' },
      error,
      startedAt,
      finishedAt,
    })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.status, 'failed')
    assert.deepStrictEqual(fetched.output, { result: 'partial' })
    assert.deepStrictEqual(fetched.error, error)
    assert.strictEqual(fetched.startedAt, startedAt)
    assert.strictEqual(fetched.finishedAt, finishedAt)
    assert.deepStrictEqual(fetched.steps, [])
  })

  it('updateRun с шагами: сохраняет и возвращает шаги', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const step = makeStep({ nodeId: 'n1', runId: run.id, output: { result: 'ok' } })
    await storage.updateRun(run.id, {
      steps: [step],
      status: 'completed',
    })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.status, 'completed')
    assert.strictEqual(fetched.steps.length, 1)
    assert.strictEqual(fetched.steps[0].nodeId, 'n1')
    assert.deepStrictEqual(fetched.steps[0].output, { result: 'ok' })
  })

  it('updateRun с шагами использует batch() для атомарности', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const step = makeStep({ nodeId: 'n1', runId: run.id })
    await storage.updateRun(run.id, {
      steps: [step],
      status: 'completed',
    })

    assert.strictEqual(db.batchCalls.length, 1)
    const batchStatements = db.batchCalls[0].statements
    assert.strictEqual(batchStatements.length, 3)
    assert.ok(batchStatements[0].sql.includes('UPDATE workflow_runs'))
    assert.ok(batchStatements[1].sql.includes('DELETE FROM workflow_run_steps'))
    assert.ok(batchStatements[2].sql.includes('INSERT INTO workflow_run_steps'))
  })

  it('updateRun с steps: [] очищает шаги', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const step = makeStep({ nodeId: 'n1', runId: run.id })
    await storage.updateRun(run.id, { steps: [step] })

    const fetched1 = await storage.getById(run.id)
    assert.strictEqual(fetched1.steps.length, 1)

    await storage.updateRun(run.id, { steps: [], status: 'completed' })

    const fetched2 = await storage.getById(run.id)
    assert.strictEqual(fetched2.status, 'completed')
    assert.deepStrictEqual(fetched2.steps, [])
  })

  it('отсутствие steps в частичном обновлении не меняет список', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const step = makeStep({ nodeId: 'n1', runId: run.id })
    await storage.updateRun(run.id, { steps: [step] })

    const fetched1 = await storage.getById(run.id)
    assert.strictEqual(fetched1.steps.length, 1)

    await storage.updateRun(run.id, { status: 'failed' })

    const fetched2 = await storage.getById(run.id)
    assert.strictEqual(fetched2.status, 'failed')
    assert.strictEqual(fetched2.steps.length, 1)
    assert.deepStrictEqual(fetched2.steps[0], step)
  })

  it('несколько шагов с одинаковыми runId и nodeId, но разными id и attempt', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const step1 = makeStep({ nodeId: 'n1', attempt: 1, status: 'failed', runId: run.id, startedAt: '2026-01-01T10:00:00.000Z' })
    const step2 = makeStep({ nodeId: 'n1', attempt: 2, status: 'completed', runId: run.id, startedAt: '2026-01-01T10:00:01.000Z' })
    await storage.updateRun(run.id, { steps: [step1, step2] })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.steps.length, 2)
    // порядок детерминирован: ORDER BY started_at, id
    assert.strictEqual(fetched.steps[0].attempt, 1)
    assert.strictEqual(fetched.steps[0].status, 'failed')
    assert.strictEqual(fetched.steps[1].attempt, 2)
    assert.strictEqual(fetched.steps[1].status, 'completed')
  })

  it('пустой список шагов при создании', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    assert.deepStrictEqual(run.steps, [])
    const fetched = await storage.getById(run.id)
    assert.deepStrictEqual(fetched.steps, [])
  })

  it('null и undefined для необязательных данных', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData({ input: null }))

    const step = makeStep({ input: null, output: undefined, error: null, runId: run.id })
    await storage.updateRun(run.id, { steps: [step] })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.input, null)
    assert.strictEqual(fetched.steps[0].input, null)
    assert.strictEqual(fetched.steps[0].output, undefined)
    assert.strictEqual(fetched.steps[0].error, null)
  })

  it('сохраняет и читает статус, ошибку и временные метки', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const startedAt = new Date().toISOString()
    const finishedAt = new Date().toISOString()
    const error = { code: 'STEP_ERROR', message: 'Something failed', retryable: false }

    await storage.updateRun(run.id, {
      status: 'failed',
      output: { result: 'partial' },
      error,
      startedAt,
      finishedAt,
    })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.status, 'failed')
    assert.deepStrictEqual(fetched.output, { result: 'partial' })
    assert.deepStrictEqual(fetched.error, error)
    assert.strictEqual(fetched.startedAt, startedAt)
    assert.strictEqual(fetched.finishedAt, finishedAt)
  })

  it('listByWorkflow возвращает полные запуски со шагами', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)

    const run1 = await storage.create(makeRunData({ workflowId: 'wf_a' }))
    const run2 = await storage.create(makeRunData({ workflowId: 'wf_a' }))
    await storage.create(makeRunData({ workflowId: 'wf_b' }))

    const step1 = makeStep({ nodeId: 'n1', runId: run1.id })
    const step2 = makeStep({ nodeId: 'n2', runId: run2.id })
    const step3 = makeStep({ nodeId: 'n3', runId: run2.id })
    await storage.updateRun(run1.id, { steps: [step1] })
    await storage.updateRun(run2.id, { steps: [step2, step3] })

    const runs = await storage.listByWorkflow('wf_a')
    assert.strictEqual(runs.length, 2)
    assert.strictEqual(runs[0].steps.length, 1)
    assert.strictEqual(runs[1].steps.length, 2)
  })

  it('listByWorkflow возвращает полные поля запуска (input, output, error, snapshot)', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData({ workflowId: 'wf_x' }))

    const err = { code: 'E', message: 'm', retryable: true }
    await storage.updateRun(run.id, {
      status: 'completed',
      output: { done: true },
      error: err,
    })

    const runs = await storage.listByWorkflow('wf_x')
    assert.strictEqual(runs.length, 1)
    const listed = runs[0]
    assert.strictEqual(listed.id, run.id)
    assert.deepStrictEqual(listed.input, { key: 'value' })
    assert.deepStrictEqual(listed.output, { done: true })
    assert.deepStrictEqual(listed.error, err)
    assert.deepStrictEqual(listed.workflowDefinitionSnapshot, { id: 'wf_1', name: 'Test' })
    assert.deepStrictEqual(listed.steps, [])
  })

  it('listSteps возвращает шаги запуска в порядке started_at', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const t1 = new Date('2026-01-01T10:00:00Z').toISOString()
    const t2 = new Date('2026-01-01T10:00:01Z').toISOString()
    const t3 = new Date('2026-01-01T10:00:02Z').toISOString()

    await storage.updateRun(run.id, {
      steps: [
        makeStep({ id: 's3', nodeId: 'n3', startedAt: t3, runId: run.id }),
        makeStep({ id: 's1', nodeId: 'n1', startedAt: t1, runId: run.id }),
        makeStep({ id: 's2', nodeId: 'n2', startedAt: t2, runId: run.id }),
      ],
    })

    const listed = await storage.listSteps(run.id)
    assert.strictEqual(listed.length, 3)
    assert.strictEqual(listed[0].startedAt, t1)
    assert.strictEqual(listed[1].startedAt, t2)
    assert.strictEqual(listed[2].startedAt, t3)
  })

  it('listSteps при одинаковом started_at сортирует по id (детерминированно)', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const sameTime = new Date('2026-01-01T10:00:00Z').toISOString()
    await storage.updateRun(run.id, {
      steps: [
        makeStep({ id: 's-c', nodeId: 'n3', startedAt: sameTime, runId: run.id }),
        makeStep({ id: 's-a', nodeId: 'n1', startedAt: sameTime, runId: run.id }),
        makeStep({ id: 's-b', nodeId: 'n2', startedAt: sameTime, runId: run.id }),
      ],
    })

    const listed = await storage.listSteps(run.id)
    assert.strictEqual(listed.length, 3)
    assert.deepStrictEqual(listed.map(s => s.id), ['s-a', 's-b', 's-c'])
  })

  it('createRunStep и updateStep работают через D1RunStorage', async () => {
    const db = new MockD1Database()
    const storage = new D1RunStorage(db)
    const run = await storage.create(makeRunData())

    const step = await storage.createRunStep(run.id, 'n1', { x: 1 })
    assert.strictEqual(step.runId, run.id)
    assert.strictEqual(step.nodeId, 'n1')
    assert.strictEqual(step.status, 'running')
    assert.strictEqual(step.attempt, 1)

    const updated = await storage.updateStep(run.id, 'n1', {
      status: 'completed',
      output: { y: 2 },
      finishedAt: new Date().toISOString(),
    })
    assert.ok(updated)
    assert.strictEqual(updated.status, 'completed')
    assert.deepStrictEqual(updated.output, { y: 2 })

    const fetched = await storage.getStep(run.id, 'n1')
    assert.ok(fetched)
    assert.strictEqual(fetched.status, 'completed')
  })
})
