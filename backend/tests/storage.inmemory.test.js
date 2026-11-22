import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'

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

describe('InMemoryRunStorage', () => {
  it('создаёт запуск и читает его обратно', async () => {
    const storage = new InMemoryRunStorage()
    const runData = makeRunData()
    const run = await storage.create(runData)

    assert.strictEqual(run.workflowId, 'wf_1')
    assert.strictEqual(run.workflowVersion, 1)
    assert.strictEqual(run.status, 'queued')
    assert.deepStrictEqual(run.input, { key: 'value' })
    assert.deepStrictEqual(run.steps, [])
    assert.strictEqual(run.createdAt, runData.createdAt || run.createdAt)

    const fetched = await storage.getById(run.id)
    assert.ok(fetched)
    assert.strictEqual(fetched.id, run.id)
    assert.deepStrictEqual(fetched.steps, [])
  })

  it('getById возвращает undefined для неизвестного ID', async () => {
    const storage = new InMemoryRunStorage()
    const result = await storage.getById('nonexistent')
    assert.strictEqual(result, undefined)
  })

  it('обновляет поля запуска без потери шагов', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    const step1 = makeStep({ nodeId: 'node_a', status: 'completed' })
    const step2 = makeStep({ nodeId: 'node_b', status: 'running' })
    await storage.updateRun(run.id, {
      steps: [step1, step2],
      status: 'running',
    })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.status, 'running')
    assert.strictEqual(fetched.steps.length, 2)
    assert.deepStrictEqual(fetched.steps[0], step1)
    assert.deepStrictEqual(fetched.steps[1], step2)
  })

  it('записывает и читает несколько шагов', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    const steps = [
      makeStep({ nodeId: 'n1', status: 'completed', output: { a: 1 } }),
      makeStep({ nodeId: 'n2', status: 'failed', error: { code: 'ERR' } }),
      makeStep({ nodeId: 'n3', status: 'queued' }),
    ]
    await storage.updateRun(run.id, { steps, status: 'completed' })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.steps.length, 3)
    assert.strictEqual(fetched.steps[0].nodeId, 'n1')
    assert.deepStrictEqual(fetched.steps[0].output, { a: 1 })
    assert.strictEqual(fetched.steps[1].status, 'failed')
    assert.deepStrictEqual(fetched.steps[1].error, { code: 'ERR' })
    assert.strictEqual(fetched.steps[2].status, 'queued')
  })

  it('обновляет полный список шагов', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    const initial = [makeStep({ nodeId: 'n1' })]
    await storage.updateRun(run.id, { steps: initial })

    const updated = [makeStep({ nodeId: 'n2' }), makeStep({ nodeId: 'n3' })]
    await storage.updateRun(run.id, { steps: updated })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.steps.length, 2)
    assert.strictEqual(fetched.steps[0].nodeId, 'n2')
    assert.strictEqual(fetched.steps[1].nodeId, 'n3')
  })

  it('steps: [] очищает список шагов', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    await storage.updateRun(run.id, { steps: [makeStep({ nodeId: 'n1' })] })
    await storage.updateRun(run.id, { steps: [], status: 'completed' })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.status, 'completed')
    assert.deepStrictEqual(fetched.steps, [])
  })

  it('отсутствие steps в частичном обновлении не меняет список', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    const step = makeStep({ nodeId: 'n1' })
    await storage.updateRun(run.id, { steps: [step] })
    await storage.updateRun(run.id, { status: 'failed' })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.status, 'failed')
    assert.strictEqual(fetched.steps.length, 1)
    assert.deepStrictEqual(fetched.steps[0], step)
  })

  it('несколько шагов с одинаковыми runId и nodeId, но разными id и attempt', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    const step1 = makeStep({ nodeId: 'n1', attempt: 1, status: 'failed' })
    const step2 = makeStep({ nodeId: 'n1', attempt: 2, status: 'completed' })
    await storage.updateRun(run.id, { steps: [step1, step2] })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.steps.length, 2)
    assert.strictEqual(fetched.steps[0].attempt, 1)
    assert.strictEqual(fetched.steps[0].status, 'failed')
    assert.strictEqual(fetched.steps[1].attempt, 2)
    assert.strictEqual(fetched.steps[1].status, 'completed')
  })

  it('пустой список шагов при создании', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData())

    assert.deepStrictEqual(run.steps, [])
    const fetched = await storage.getById(run.id)
    assert.deepStrictEqual(fetched.steps, [])
  })

  it('null и undefined для необязательных данных', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(makeRunData({ input: null }))

    const step = makeStep({ input: null, output: undefined, error: null })
    await storage.updateRun(run.id, { steps: [step] })

    const fetched = await storage.getById(run.id)
    assert.strictEqual(fetched.input, null)
    assert.strictEqual(fetched.steps[0].input, null)
    assert.strictEqual(fetched.steps[0].output, undefined)
    assert.strictEqual(fetched.steps[0].error, null)
  })

  it('сохраняет и читает статус, ошибку и временные метки', async () => {
    const storage = new InMemoryRunStorage()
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
})
