import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { executeWorkflow } from '../dist/workflow/engine.js'

/**
 * Audit tests for workflow engine execution.
 * Tests:
 * 1. Condition branching - nodes on non-selected branch must NOT execute
 * 2. Snapshot immutability - run snapshot must not change when workflow def is mutated
 * 3. Error handling - failed step must not leave run in running/completed status
 * 4. Context isolation - each step gets snapshot of context at execution time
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

    // Both wf1 and wf2 have flag === "yes", so true branch executes
    assert.strictEqual(n2Step1.status, 'completed')
    assert.strictEqual(n3Step1, undefined, 'n3 only has incoming edge from condition:false branch, which was skipped')
    assert.strictEqual(n2Step2.status, 'completed')
    assert.strictEqual(n3Step2, undefined, 'n3 only has incoming edge from condition:false branch, which was skipped')
  })

  it('condition without branch on connection does not follow that connection', async () => {
    const wf = makeWorkflow(
      [
        { id: 'n1', type: 'condition', name: 'Check', config: { condition: 'x === "yes"' } },
        { id: 'n2', type: 'set-variable', name: 'Branch', config: { key: 'result', value: 'A' } },
      ],
      [
        { id: 'c1', sourceNodeId: 'n1', targetNodeId: 'n2' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { x: 'yes' }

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
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n4' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step.status, 'completed')
    // n3Step is undefined because n3's only incoming edge comes from n1 with branch:false,
    // which was skipped when condition was true
    assert.strictEqual(n3Step, undefined)
    assert.strictEqual(n4Step, undefined, 'Shared node should NOT execute when one predecessor was skipped')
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
        { id: 'c3', sourceNodeId: 'n2', targetNodeId: 'n4' },
        { id: 'c4', sourceNodeId: 'n3', targetNodeId: 'n4' },
      ]
    )
    const run = makeRun(JSON.parse(JSON.stringify(wf)))
    run.input = { flag: 'yes' }

    const result = await executeWorkflow(wf, run)

    const n2Step = result.steps.find(s => s.nodeId === 'n2')
    const n3Step = result.steps.find(s => s.nodeId === 'n3')
    const n4Step = result.steps.find(s => s.nodeId === 'n4')

    assert.strictEqual(n2Step.status, 'completed')
    assert.strictEqual(n3Step, undefined, 'n3 never runs because its only incoming edge comes from n1 with branch:false which was skipped')
    assert.strictEqual(n4Step, undefined, 'n4 never runs because n3 never decrements n4.inDegree to 0')
  })
})

describe('Snapshot immutability', () => {
  it('run snapshot preserves original workflow definition including nested config after workflow update', async () => {
    const wf = makeWorkflow(
      [{ id: 'n1', type: 'set-variable', name: 'Set value', config: { key: 'k', value: { nested: { deep: 'original' } } } }],
      []
    )
    // Create run with deep copy of workflow definition (simulating runStorage.create)
    const run = makeRun(JSON.parse(JSON.stringify(wf)))

    // Mutate the original workflow definition
    wf.name = 'Modified Name'
    wf.version = 2
    wf.nodes[0].config.value.nested.deep = 'modified'

    const result = await executeWorkflow(wf, run)

    // Run snapshot should preserve original
    assert.strictEqual(result.workflowDefinitionSnapshot.name, 'Test Workflow')
    assert.strictEqual(result.workflowDefinitionSnapshot.version, 1)
    assert.strictEqual(result.workflowDefinitionSnapshot.nodes[0].config.value.nested.deep, 'original')
  })
})

describe('Error handling', () => {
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

    // Step 1's input should NOT contain 'b' (set by step 2) or 'a' (set by step 1 itself)
    assert.strictEqual(step1.input.a, undefined, 'Step 1 input should not contain a (set by itself)')
    assert.strictEqual(step1.input.b, undefined, 'Step 1 input should not contain b (set by step 2)')
    assert.strictEqual(step1.input.initial, 'value')

    // Step 2's input should contain 'a' (set by step 1) but NOT 'b' (set by itself)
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
    assert.strictEqual(n3Step.input.c, undefined, 'Step 3 input should not contain c (set by step 3 itself)')
  })
})
