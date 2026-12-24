import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { executeWorkflow } from '../dist/workflow/engine.js'

function makeRun(input = {}) {
  return {
    id: 'run-condition-test',
    workflowId: 'workflow-condition-test',
    workflowVersion: 1,
    status: 'running',
    input,
    createdAt: '2026-12-24T00:00:00.000Z',
    steps: [],
  }
}

function makeDefinition(condition, branchTargets = true) {
  const nodes = [
    { id: 'condition', type: 'condition', name: 'Check', config: { condition } },
    { id: 'yes', type: 'set-variable', name: 'True path', config: { key: 'branchResult', value: 'yes' } },
    { id: 'no', type: 'set-variable', name: 'False path', config: { key: 'branchResult', value: 'no' } },
  ]
  const connections = [
    { id: 'edge-true', sourceNodeId: 'condition', targetNodeId: 'yes', branch: 'true' },
    { id: 'edge-false', sourceNodeId: 'condition', targetNodeId: branchTargets ? 'no' : 'yes', branch: 'false' },
  ]
  return {
    id: 'workflow-condition-test',
    name: 'Condition literal test',
    version: 1,
    nodes,
    connections,
    createdAt: '2026-12-24T00:00:00.000Z',
    updatedAt: '2026-12-24T00:00:00.000Z',
  }
}

describe('typed condition literals and branch connection identity', () => {
  it('compares numeric JSON literals as numbers rather than strings', async () => {
    const result = await executeWorkflow(makeDefinition('count === 3'), makeRun({ count: 3 }))
    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.output.branchResult, 'yes')
    assert.deepStrictEqual(result.steps.map((step) => step.nodeId), ['condition', 'yes'])
  })

  it('compares boolean JSON literals without string coercion', async () => {
    const result = await executeWorkflow(makeDefinition('enabled === true'), makeRun({ enabled: true }))
    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.output.branchResult, 'yes')
    assert.deepStrictEqual(result.steps.map((step) => step.nodeId), ['condition', 'yes'])
  })

  it('retains legacy unquoted string comparison and quoted strings', async () => {
    const unquoted = await executeWorkflow(makeDefinition('mode === fast'), makeRun({ mode: 'fast' }))
    const quoted = await executeWorkflow(makeDefinition('mode === "fast"'), makeRun({ mode: 'fast' }))
    assert.strictEqual(unquoted.output.branchResult, 'yes')
    assert.strictEqual(quoted.output.branchResult, 'yes')
  })

  it('uses the exact branch edge when true and false edges converge on one target', async () => {
    const result = await executeWorkflow(makeDefinition('count === 3', false), makeRun({ count: 2 }))
    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.output.branchResult, 'yes')
    assert.strictEqual(result.steps.filter((step) => step.nodeId === 'yes').length, 1)
  })
})
