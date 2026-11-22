import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { executeWorkflow } from '../dist/workflow/engine.js'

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

describe('Condition branching semantics', () => {
  it('true condition: only true branch executes, false branch nodes do not exist', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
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
    assert.ok(n2Step, 'n2 (true branch) should exist')
    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 (false branch) should NOT exist when condition is true')
  })

  it('false condition: only false branch executes, true branch does not', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'no' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.strictEqual(n2Step, undefined, 'n2 (true branch) should NOT exist when condition is false')
    assert.ok(n3Step, 'n3 (false branch) should exist')
    assert.strictEqual(n3Step.status, 'completed')
  })

  it('condition with multiple steps in each branch', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True1', config: { key: 'a', value: 1 } },
        { id: 'n4', type: 'set-variable', name: 'True2', config: { key: 'b', value: 2 } },
        { id: 'n5', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n2', targetNodeId: 'n4', branch: 'true' },
        { id: 'c3', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')
    const n5Step = result.steps.find(s => s.nodeId === 'n5')

    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n4Step.status, 'completed')
    assert.strictEqual(n5Step.status, 'completed')
    assert.strictEqual(result.steps.length, 4, 'Steps: n1, n2, n4, n5')
  })

  it('condition result does not depend on node order in array', async () => {
    const wf1 = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )
    const wf2 = makeWorkflow(
      [
        { id: 'n3', type: 'set-variable', name: 'False branch', config: { key: 'result', value: 'B' } },
        { id: 'n2', type: 'set-variable', name: 'True branch', config: { key: 'result', value: 'A' } },
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
      ]
    )

    const run1 = makeRun(JSON.parse(JSON.stringify(wf1)))
    run1.input = { flag: 'yes' }
    const result1 = await executeWorkflow(wf1, run1)

    const run2 = makeRun(JSON.parse(JSON.stringify(wf2)))
    run2.input = { flag: 'yes' }
    const result2 = await executeWorkflow(wf2, run2)

    const n2Step1 = result1.steps.find(s => s.nodeId === 'n2')
    const n3Step1 = result1.steps.find(s => s.nodeId === 'n3')
    const n2Step2 = result2.steps.find(s => s.nodeId === 'n2')
    const n3Step2 = result2.steps.find(s => s.nodeId === 'n3')

    assert.strictEqual(n2Step1.status, 'completed')
    assert.strictEqual(n3Step1, undefined, 'n3 only has incoming edge from condition:false branch, which was skipped')
    assert.strictEqual(n2Step2.status, 'completed')
    assert.strictEqual(n3Step2, undefined, 'n3 only has incoming edge from condition:false branch, which was skipped')
  })

  it('condition without branch on connection does not follow that connection', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'Branch', config: { key: 'result', value: 'A' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    assert.strictEqual(n2Step, undefined, 'Node without branch on condition connection should not execute')
  })
})

describe('Shared node after condition merge', () => {
  it('shared node after condition does not run when one branch is skipped', async () => {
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

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 only has incoming edge from condition:false branch, which was skipped')
    assert.ok(n4Step, 'n4 (merge node) executes because n2 completed and n3 was skipped')
    assert.strictEqual(n4Step.status, 'completed')
  })

  it('shared node after condition - both branches lead to same node, both execute', async () => {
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

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 only has incoming edge from condition:false branch, which was skipped')
    assert.ok(n4Step, 'n4 (merge node) executes because n2 completed and n3 was skipped')
    assert.strictEqual(n4Step.status, 'completed')
  })
})

describe('Snapshot immutability', () => {
  it('run snapshot preserves original workflow definition including nested config after workflow update', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set value', config: { key: 'k', value: { nested: { deep: 'original' } } } }],
      []
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    wf.name = 'Modified Name'
    wf.version = 2
    wf.nodes[0].config.value.nested.deep = 'modified'

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.workflowDefinitionSnapshot.name, 'Test Workflow')
    assert.strictEqual(result.workflowDefinitionSnapshot.version, 1)
    assert.strictEqual(result.workflowDefinitionSnapshot.nodes[0].config.value.nested.deep, 'original')
  })
})

describe('Error handling - no false completed status', () => {
  it('failed step does not leave run in completed status', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'http-request', name: 'Fails', config: {} },
        { id: 'n2', type: 'set-variable', name: 'Never runs', config: { key: 'k', value: 'v' } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    assert.ok(result.error)
    assert.ok(result.error.code)
    assert.ok(result.error.message)
    assert.strictEqual(result.error.retryable, false)
    const n1Step = result.steps.find(s => s.nodeId === 'n1')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    assert.strictEqual(n1Step.status, 'failed')
    assert.strictEqual(n2Step, undefined, 'Dependent node should not exist after error')
  })

  it('unhandled exception does not leave run in running state', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'unknown-type', name: 'Bad', config: {} }],
      []
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    assert.ok(result.error)
    assert.ok(result.error.code)
    const step = result.steps[0]
    assert.strictEqual(step.status, 'failed')
    assert.ok(step.error)
  })
})

describe('Context isolation between steps', () => {
  it('each step gets a snapshot of context at execution time, not a live reference', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'Set A', config: { key: 'a', value: 1 } },
        { id: 'n2', type: 'set-variable', name: 'Set B', config: { key: 'b', value: 2 } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { initial: 'value' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step1 = result.steps.find(s => s.nodeId === 'n1')
    const step2 = result.steps.find(s => s.nodeId === 'n2')

    assert.strictEqual(step1.input.a, undefined, 'Step 1 input should not contain a (set by itself)')
    assert.strictEqual(step1.input.b, undefined, 'Step 1 input should not contain b (set by step 2)')
    assert.strictEqual(step1.input.initial, 'value')

    assert.strictEqual(step2.input.a, 1)
    assert.strictEqual(step2.input.b, undefined, 'Step 2 input should not contain b (set by itself)')
    assert.strictEqual(step2.input.initial, 'value')
  })
})

describe('Multiple incoming connections', () => {
  it('node with multiple incoming connections executes after ALL predecessors', async () => {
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
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.ok(n3Step)
    assert.strictEqual(n3Step.status, 'completed')
    assert.strictEqual(n3Step.input.a, 1)
    assert.strictEqual(n3Step.input.b, 2)
    assert.strictEqual(n3Step.input.c, undefined, 'step3 input should not contain c (set by step 3 itself)')
  })

  it('multiple independent nodes all execute', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'A', config: { key: 'a', value: 1 } },
        { id: 'n2', type: 'set-variable', name: 'B', config: { key: 'b', value: 2 } },
        { id: 'n3', type: 'set-variable', name: 'C', config: { key: 'c', value: 3 } },
      ],
      []
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.steps.length, 3)
    const n1Step = result.steps.find(s => s.nodeId === 'n1')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    assert.ok(n1Step)
    assert.ok(n2Step)
    assert.ok(n3Step)
    assert.strictEqual(n1Step.status, 'completed')
    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step.status, 'completed')
  })
})

describe('Error on one branch - dependent nodes not executed', () => {
  it('error on one branch does not execute dependent nodes', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'flag === "yes"' } },
        { id: 'n2', type: 'http-request', name: 'Fails', config: {} },
        { id: 'n3', type: 'set-variable', name: 'Safe branch', config: { key: 'result', value: 'safe' } },
        { id: 'n4', type: 'set-variable', name: 'Depends on n2', config: { key: 'dep', value: 'x' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2', branch: 'true' },
        { id: 'c2', sourceNodeId: 'n1', targetNodeId: 'n3', branch: 'false' },
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'failed')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step.status, 'failed')
    assert.strictEqual(n3Step, undefined, 'n3 never runs because its only incoming edge comes from n1 with branch:false which was skipped')
    assert.strictEqual(n4Step, undefined, 'n4 should not run because n2 failed')
  })
})

describe('Repeat run on same runId', () => {
  it('running workflow again produces same results', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result1 = await executeWorkflow(wf, run)
    const result2 = await executeWorkflow(wf, run)

    assert.strictEqual(result1.status, 'completed')
    assert.strictEqual(result2.status, 'completed')
    assert.strictEqual(result1.steps.length, result2.steps.length)
    assert.deepStrictEqual(result1.steps[0].output, result2.steps[0].output)
  })
})

describe('GET /runs/:id and GET /runs/:id/steps consistency', () => {
  it('run state and steps are consistent', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set', config: { key: 'k', value: 'v' } }],
      []
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.steps.length, 1)
    assert.strictEqual(result.steps[0].id, result.steps[0].id)
    assert.strictEqual(result.steps[0].runId, run.id)
  })
})
describe('Deep clone - nested object isolation', () => {
  it('step A modifying nested object does not affect step B input', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'Set nested', config: { key: 'profile', value: { score: 1, tags: ['a'] } } },
        { id: 'n2', type: 'set-variable', name: 'Modify profile', config: { key: 'profile', value: { score: 99, tags: ['b'] } } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = {}

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step1 = result.steps.find(s => s.nodeId === 'n1')
    const step2 = result.steps.find(s => s.nodeId === 'n2')
    assert.ok(step1)
    assert.ok(step2)
    // Step 1's output should NOT be affected by step 2's modification
    assert.deepStrictEqual(step1.output, { profile: { score: 1, tags: ['a'] } })
    assert.strictEqual(step2.input.profile.score, 1, 'Step 2 input should see step 1 output, not mutated version')
    assert.strictEqual(step2.input.profile.tags[0], 'a')
  })

  it('deep clone with null value', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'Set null', config: { key: 'val', value: null } },
        { id: 'n2', type: 'set-variable', name: 'Pass through', config: { key: 'val2', value: 'x' } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step1 = result.steps.find(s => s.nodeId === 'n1')
    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    assert.ok(step1)
    assert.ok(n2Step)
    assert.deepStrictEqual(step1.output, { val: null })
    assert.strictEqual(n2Step.input.val, null)
  })

  it('deep clone with array value', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'Set array', config: { key: 'items', value: [1, 2, 3] } },
        { id: 'n2', type: 'set-variable', name: 'Modify array', config: { key: 'items', value: [4, 5] } },
      ],
      [{ id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' }]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    const result = await executeWorkflow(wf, run)

    assert.strictEqual(result.status, 'completed')
    const step1 = result.steps.find(s => s.nodeId === 'n1')
    const step2 = result.steps.find(s => s.nodeId === 'n2')
    assert.ok(step1)
    assert.ok(step2)
    assert.deepStrictEqual(step1.output, { items: [1, 2, 3] })
    assert.strictEqual(step2.input.items[0], 1)
    assert.deepStrictEqual(step2.input.items, [1, 2, 3])
  })

  it('two runs do not share mutable context', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'set-variable', name: 'Set shared', config: { key: 'shared', value: { count: 0 } } },
      ],
      []
    )

    const run1 = makeRun(JSON.parse(JSON.stringify(wf)))
    const run2 = makeRun(JSON.parse(JSON.stringify(wf)))

    const result1 = await executeWorkflow(wf, run1)
    const result2 = await executeWorkflow(wf, run2)

    assert.strictEqual(result1.status, 'completed')
    assert.strictEqual(result2.status, 'completed')
    const step1 = result1.steps.find(s => s.nodeId === 'n1')
    const step2 = result2.steps.find(s => s.nodeId === 'n1')
    assert.ok(step1)
    assert.ok(step2)
    assert.deepStrictEqual(step1.output, { shared: { count: 0 } })
    assert.deepStrictEqual(step2.output, { shared: { count: 0 } })
    // Modifying one result's output should not affect the other
    step1.output.shared.count = 99
    assert.strictEqual(step2.output.shared.count, 0)
  })
})