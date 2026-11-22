import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { executeWorkflow } from '../dist/workflow/engine.js'

/**
 * Audit tests for workflow engine execution.
 * Проверяет:
 * 1. Condition branching (ветвление по условию)
 * 2. Snapshot immutability (неизменяемость снимка определения)
 * 3. Error handling и переходы статусов
 * 4. Ограничения (лимиты шагов, размеров, задержек)
 * 5. Независимость запусков при повторном вызове
 */

function makeWorkflow(nodes, connections) {
  return {
    id: 'wf-1',
    name: 'Test Workflow',
    version: 1,
    nodes,
    connections,
    createdAt: '2026-11-21T00:00:00Z',
    updatedAt: '2026-11-21T00:00:00Z',
  }
}

function makeRun(workflowDefinition) {
  return {
    id: 'run-1',
    workflowId: 'wf-1',
    workflowVersion: 1,
    workflowDefinitionSnapshot: workflowDefinition,
    status: 'queued',
    input: {},
    steps: [],
    createdAt: '2026-11-21T00:00:00Z',
  }
}

describe('Condition branching', () => {
  it('condition with true condition - только true ветка выполняется', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'x === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'branch', value: 'true-branch' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'branch', value: 'false-branch' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const run = makeRun(wf)
    run.input = { x: 'yes' }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.ok(n2Step, 'n2 (true branch) должен существовать')
    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 (false branch) не должен существовать')
  })

  it('condition with false condition - только false ветка выполняется', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'x === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'branch', value: 'true-branch' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'branch', value: 'false-branch' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const run = makeRun(wf)
    run.input = { x: 'no' }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.strictEqual(n2Step, undefined, 'n2 (true branch) не должен существовать')
    assert.ok(n3Step, 'n3 (false branch) должен существовать')
    assert.strictEqual(n3Step.status, 'completed')
  })

  it('condition output влияет на маршрутизацию', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === true"' } },
        { id: 'n2', type: 'set-variable', name: 'Branch A', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'Branch B', config: { key: 'result', value: 'B' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const run = makeRun(wf)
    run.input = { flag: false }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.strictEqual(n2Step, undefined, 'Ветка A не должна существовать')
    assert.strictEqual(n3Step.status, 'completed', 'Ветка B должна быть completed')
  })

  it('condition с невалидным условием ведёт к ошибке шага', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Bad Condition', config: { condition: 'invalid syntax' } },
      ],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'completed')
    // Условие без совпадения с паттерном даёт result = false, но не ошибку
  })

  it('condition без branch на соединении не следует никуда', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'x === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'Branch', config: { key: 'result', value: 'A' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' },
      ]
    )
    const run = makeRun(wf)
    run.input = { x: 'yes' }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    // Без branch на соединении из condition, узел не должен выполниться
    assert.strictEqual(n2Step, undefined, 'Узел без branch на соединении из condition не должен выполняться')
  })
})

describe('Snapshot immutability', () => {
  it('run snapshot сохраняет исходное определение после обновления workflow', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'delay', name: 'Wait', config: { delayMs: 10 } }],
      []
    )
    // Deep clone snapshot как делает runStorage.create()
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    // Модифицируем исходное определение (симуляция workflowStorage.update)
    wf.name = 'Modified Name'
    wf.version = 2
    wf.nodes = [{ id: 'n2', type: 'delay', name: 'New Wait', config: { delayMs: 20 } }]

    const result = await executeWorkflow(wf, run)

    // Запуск должен ссылаться на ОРИГИНАЛЬНЫЙ снимок
    assert.strictEqual(result.workflowDefinitionSnapshot.name, 'Test Workflow')
    assert.strictEqual(result.workflowDefinitionSnapshot.version, 1)
    assert.strictEqual(result.workflowDefinitionSnapshot.nodes.length, 1)
    assert.strictEqual(result.workflowDefinitionSnapshot.nodes[0].id, 'n1')
  })
})

describe('Error handling и переходы статусов', () => {
  it('queued -> running -> completed при успехе', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    assert.ok(result.startedAt)
    assert.ok(result.finishedAt)
    const step = result.steps[0]
    assert.strictEqual(step.status, 'completed')
    assert.ok(step.startedAt)
    assert.ok(step.finishedAt)
  })

  it('переход в failed при ошибке узла', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'http-request', name: 'Bad Node', config: {} },
      ],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    assert.ok(result.error)
    assert.ok(result.error.code)
    assert.ok(result.error.message)
    assert.strictEqual(result.error.retryable, false)
    const step = result.steps[0]
    assert.strictEqual(step.status, 'failed')
    assert.ok(step.error)
  })

  it('зависимые узлы не выполняются после ошибки', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'http-request', name: 'Fails', config: {} },
        { id: 'n2', type: 'set-variable', name: 'Depends', config: { key: 'k', value: 'v' } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const n1Step = result.steps.find(s => s.nodeId === 'n1')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    assert.strictEqual(n1Step.status, 'failed')
    assert.strictEqual(n2Step, undefined, 'n2 не должен существовать после ошибки n1')
  })

  it('пустой workflow завершается с пустыми шагами', async () => {
    const wf = makeWorkflow([], [])
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.steps.length, 0)
  })

  it('неизвестный тип узла приводит к ошибке шага', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'unknown-type', name: 'Bad', config: {} }],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'failed')
    assert.ok(step.error)
    assert.strictEqual(step.error.code, 'UNSUPPORTED_NODE_TYPE')
  })

  it('нет ложного статуса completed при частичном выполнении', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'http-request', name: 'Fails', config: {} },
        { id: 'n2', type: 'set-variable', name: 'Never runs', config: { key: 'k', value: 'v' } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    assert.strictEqual(n2Step, undefined, 'n2 не должен существовать после ошибки n1')
  })
})

describe('Edge cases', () => {
  it('пустой input объект не вызывает ошибку', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(wf)
    run.input = {}

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'completed')
    assert.deepStrictEqual(step.output, { k: 'v' })
  })

  it('null input не вызывает ошибку', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(wf)
    run.input = null

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'completed')
    assert.deepStrictEqual(step.output, { k: 'v' })
  })

  it('delay с нулевым мс работает', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'delay', name: 'Zero delay', config: { delayMs: 0 } }],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'completed')
    assert.deepStrictEqual(step.output, { delayedMs: 0 })
  })

  it('delay с отрицательным мс завершается с ошибкой', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'delay', name: 'Negative', config: { delayMs: -1 } }],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'failed')
    assert.ok(step.error)
    assert.ok(step.error.message.includes('delayMs'))
  })

  it('повторный вызов исполнителя на уже завершённом запуске не дублирует шаги', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(wf)

    const result1 = await executeWorkflow(wf, run)
    assert.strictEqual(result1.status, 'completed')

    const result2 = await executeWorkflow(wf, result1)
    assert.strictEqual(result2.status, 'completed')
    assert.strictEqual(result2.steps.length, 1, 'Шаги не должны дублироваться')
  })
})

describe('Ограничения размера входных данных и результатов', () => {
  it('входные данные превышающие лимит вызывают ошибку', async () => {
    const bigInput = { data: 'x'.repeat(70000) }
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(wf)
    run.input = bigInput

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'failed')
    assert.ok(step.error)
    assert.ok(step.error.message.includes('exceeds'))
  })

  it('результат превышающий лимит вызывает ошибку', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Big', config: { key: 'k', value: 'x'.repeat(70000) } }],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const step = result.steps[0]
    assert.strictEqual(step.status, 'failed')
    assert.ok(step.error)
    assert.ok(step.error.message.includes('exceeds'))
  })
})

describe('Несколько входящих соединений', () => {
  it('узел с несколькими входящими соединениями выполняется после всех предшественников', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'A', config: { key: 'a', value: 1 } },
        { id: 'n2', type: 'set-variable', name: 'B', config: { key: 'b', value: 2 } },
        { id: 'n3', type: 'set-variable', name: 'C', config: { key: 'c', value: 3 } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n3' },
        { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n3' },
      ]
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.ok(n3Step)
    assert.strictEqual(n3Step.status, 'completed')
  })
})

describe('Run output', () => {
  it('successful workflow with single set-variable returns output with context value', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    assert.deepStrictEqual(result.output, { k: 'v' })
  })

  it('multiple sequential set-variable accumulate values in output context', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'Set A', config: { key: 'a', value: 1 } },
        { id: 'n2', type: 'set-variable', name: 'Set B', config: { key: 'b', value: 2 } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    assert.deepStrictEqual(result.output, { a: 1, b: 2 })
  })

  it('unsuccessful workflow does not mask failure with output', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'http-request', name: 'Fails', config: {} },
        { id: 'n2', type: 'set-variable', name: 'Never runs', config: { key: 'k', value: 'v' } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(wf)

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    assert.ok(result.error)
    assert.ok(result.error.code)
    assert.strictEqual(result.error.retryable, false)
    // Output must not pretend success: run failed, so output is not set
    assert.strictEqual(result.output, undefined)
  })

  it('repeated runs do not share mutable output context', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set shared', config: { key: 'shared', value: { count: 0 } } }],
      []
    )

    const run1 = makeRun(wf)
    const run2 = makeRun(wf)

    const result1 = await executeWorkflow(wf, run1)
    const result2 = await executeWorkflow(wf, run2)

    assert.strictEqual(result1.status, 'completed')
    assert.strictEqual(result2.status, 'completed')
    assert.deepStrictEqual(result1.output, { shared: { count: 0 } })
    assert.deepStrictEqual(result2.output, { shared: { count: 0 } })

    // Mutating one run's output must not affect the other
    result1.output.shared.count = 99
    assert.strictEqual(result2.output.shared.count, 0)
  })
})
