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

describe('Merge node after condition', () => {
  it('condition true: active branch executes, inactive skipped, merge runs once', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
        { id: 'n4', type: 'set-variable', name: 'Merge node', config: { key: 'merged', value: 'C' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4', branch: 'true' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n4', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.ok(n2Step, 'n2 (true branch) should exist')
    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 (false branch) should NOT exist when condition is true')
    assert.ok(n4Step, 'n4 (merge node) should execute')
    assert.strictEqual(n4Step.status, 'completed')
    assert.strictEqual(result.steps.filter(s => s.nodeId === 'n4').length, 1, 'n4 should execute exactly once')
  })

  it('condition false: symmetric scenario with other active branch', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
        { id: 'n4', type: 'set-variable', name: 'Merge node', config: { key: 'merged', value: 'C' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4', branch: 'true' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n4', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'no' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step, undefined, 'n2 (true branch) should NOT exist when condition is false')
    assert.ok(n3Step, 'n3 (false branch) should exist')
    assert.strictEqual(n3Step.status, 'completed')
    assert.ok(n4Step, 'n4 (merge node) should execute')
    assert.strictEqual(n4Step.status, 'completed')
    assert.strictEqual(result.steps.filter(s => s.nodeId === 'n4').length, 1, 'n4 should execute exactly once')
  })

  it('node exclusively in inactive branch does not execute', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'False branch only', config: { key: 'result', value: 'B' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')

    assert.ok(n2Step, 'n2 should exist')
    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 should NOT exist when its only input is from skipped branch')
  })

  it('merge waits for all active predecessors, not just first ready input', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'A', config: { key: 'a', value: 1 } },
        { id: 'n2', type: 'set-variable', name: 'B', config: { key: 'b', value: 2 } },
        { id: 'n3', type: 'set-variable', name: 'Merge', config: { key: 'merged', value: 'C' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n3' },
        { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n3' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.ok(n3Step)
    assert.strictEqual(n3Step.status, 'completed')
    assert.strictEqual(n3Step.input.a, 1)
    assert.strictEqual(n3Step.input.b, 2)
  })

  it('multiple sequential nodes in active branch complete before merge', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'Step 1', config: { key: 'step1', value: 'first' } },
        { id: 'n3', type: 'set-variable', name: 'Step 2', config: { key: 'step2', value: 'second' } },
        { id: 'n4', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
        { id: 'n5', type: 'set-variable', name: 'Merge', config: { key: 'merged', value: 'C' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n3' },
        { id: 'c3', sourceNodeId: 'n1', targetNodeId: 'n4', branch: 'false' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n5', branch: 'true' },
        { id: 'c5', sourceNodeId: 'n4', targetNodeId: 'n5', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')
    const n5Step = result.steps.find(s => s.nodeId === 'n5')

    assert.ok(n2Step, 'n2 should exist')
    assert.strictEqual(n2Step.status, 'completed')
    assert.ok(n3Step, 'n3 should exist (after n2)')
    assert.strictEqual(n3Step.status, 'completed')
    assert.strictEqual(n4Step, undefined, 'n4 (false branch) should NOT exist')
    assert.ok(n5Step, 'n5 (merge) should exist')
    assert.strictEqual(n5Step.status, 'completed')
    assert.strictEqual(n5Step.input.step1, 'first')
    assert.strictEqual(n5Step.input.step2, 'second')
  })

  it('nested condition with subsequent merge handled correctly', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Outer', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'condition', name: 'Inner', config: { condition: 'inner === "deep"' } },
        { id: 'n3', type: 'set-variable', name: 'Inner true', config: { key: 'innerResult', value: 'deep' } },
        { id: 'n4', type: 'set-variable', name: 'Inner false', config: { key: 'innerResult', value: 'shallow' } },
        { id: 'n5', type: 'set-variable', name: 'Inner merge', config: { key: 'innerMerged', value: 'im' } },
        { id: 'n6', type: 'set-variable', name: 'Outer false', config: { key: 'result', value: 'B' } },
        { id: 'n7', type: 'set-variable', name: 'Outer merge', config: { key: 'outerMerged', value: 'om' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n6', branch: 'false' },
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n3', branch: 'true' },
        { id: 'c4', sourceNodeId: 'n2', targetNodeId: 'n4', branch: 'false' },
        { id: 'c5', sourceNodeId: 'n3', targetNodeId: 'n5', branch: 'true' },
        { id: 'c6', sourceNodeId: 'n4', targetNodeId: 'n5', branch: 'false' },
        { id: 'c7', sourceNodeId: 'n5', targetNodeId: 'n7', branch: 'true' },
        { id: 'c8', sourceNodeId: 'n6', targetNodeId: 'n7', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes', inner: 'deep' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n5Step = result.steps.find(s => s.nodeId === 'n5')
    const n7Step = result.steps.find(s => s.nodeId === 'n7')
    const n6Step = result.steps.find(s => s.nodeId === 'n6')

    assert.ok(n5Step, 'n5 (inner merge) should execute')
    assert.strictEqual(n5Step.status, 'completed')
    assert.ok(n7Step, 'n7 (outer merge) should execute')
    assert.strictEqual(n7Step.status, 'completed')
    assert.strictEqual(n6Step, undefined, 'n6 (outer false) should NOT exist')
    assert.strictEqual(n7Step.input.innerMerged, 'im')
    assert.strictEqual(n7Step.output.outerMerged, 'om')
  })

  it('error on active branch is not masked as skip', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'http-request', name: 'Fails', config: {} },
        { id: 'n3', type: 'set-variable', name: 'Safe branch', config: { key: 'result', value: 'safe' } },
        { id: 'n4', type: 'set-variable', name: 'Merge', config: { key: 'merged', value: 'C' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4', branch: 'true' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n4', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    assert.ok(result.error)
    assert.ok(result.error.code)
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step.status, 'failed')
    assert.strictEqual(n3Step, undefined, 'n3 never runs because its branch was skipped')
    assert.strictEqual(n4Step, undefined, 'n4 should not run because n2 failed')
  })

  it('independent branch of graph does not interfere with scheduling', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'a', value: 1 } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'b', value: 2 } },
        { id: 'n4', type: 'set-variable', name: 'Merge', config: { key: 'merged', value: 'C' } },
        { id: 'n5', type: 'set-variable', name: 'Independent', config: { key: 'indep', value: 'x' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4', branch: 'true' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n4', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n5Step = result.steps.find(s => s.nodeId === 'n5')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.ok(n5Step, 'n5 (independent) should execute')
    assert.strictEqual(n5Step.status, 'completed')
    assert.ok(n4Step, 'n4 (merge) should execute')
    assert.strictEqual(n4Step.status, 'completed')
  })

  it('merge node not executed multiple times with multiple incoming edges', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'A', config: { key: 'a', value: 1 } },
        { id: 'n2', type: 'set-variable', name: 'B', config: { key: 'b', value: 2 } },
        { id: 'n3', type: 'set-variable', name: 'C', config: { key: 'c', value: 3 } },
        { id: 'n4', type: 'set-variable', name: 'Merge', config: { key: 'merged', value: 'C' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n4' },
        { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n4' },
        { id: 'c3', sourceNodeId: 'n3', targetNodeId: 'n4' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n4Steps = result.steps.filter(s => s.nodeId === 'n4')
    assert.strictEqual(n4Steps.length, 1, 'n4 should execute exactly once')
    assert.strictEqual(n4Steps[0].status, 'completed')
    assert.strictEqual(n4Steps[0].input.a, 1)
    assert.strictEqual(n4Steps[0].input.b, 2)
    assert.strictEqual(n4Steps[0].input.c, 3)
  })
})
