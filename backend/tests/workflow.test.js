import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { executeTestWorkflowLogic } from '../dist/workflows/testWorkflowLogic.js'

describe('executeTestWorkflowLogic', () => {
  const basePayload = {
    input: 'hello world',
    triggerSource: 'test',
  }

  it('should process input through all 4 steps successfully', () => {
    const result = executeTestWorkflowLogic(basePayload, 'test-instance-1')

    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.results.length, 4)
    assert.deepStrictEqual(
      result.results.map((step) => [step.stepName, step.status]),
      [
        ['validate-input', 'completed'],
        ['process-data', 'completed'],
        ['unstable-operation', 'completed'],
        ['finalize', 'completed'],
      ]
    )
    assert.strictEqual(result.results[3].output.allCompleted, true)
  })

  it('should fail fast on empty input instead of reporting success', () => {
    const result = executeTestWorkflowLogic({ ...basePayload, input: '' }, 'test-instance-2')

    assert.strictEqual(result.status, 'failed')
    assert.strictEqual(result.results.length, 1)
    assert.strictEqual(result.results[0].stepName, 'validate-input')
    assert.strictEqual(result.results[0].status, 'failed')
    assert.match(result.results[0].error, /Input parameter is required/)
  })

  it('should fail fast on whitespace-only input', () => {
    const result = executeTestWorkflowLogic({ ...basePayload, input: '   ' }, 'test-instance-3')

    assert.strictEqual(result.status, 'failed')
    assert.strictEqual(result.results.length, 1)
    assert.strictEqual(result.results[0].status, 'failed')
    assert.match(result.results[0].error, /Input parameter is required/)
  })

  it('should retry a transient first failure and then complete', () => {
    const result = executeTestWorkflowLogic(
      { ...basePayload, input: '--fail-first' },
      'test-instance-4'
    )
    const unstableStep = result.results.find((step) => step.stepName === 'unstable-operation')

    assert.strictEqual(result.status, 'completed')
    assert.ok(unstableStep, 'unstable-operation step should exist')
    assert.strictEqual(unstableStep.status, 'completed')
    assert.strictEqual(unstableStep.output.attempts, 2)
  })

  it('should stop finalization when a step exhausts retries', () => {
    const result = executeTestWorkflowLogic(
      { ...basePayload, input: '--always-fail' },
      'test-instance-5'
    )
    const unstableStep = result.results.find((step) => step.stepName === 'unstable-operation')

    assert.strictEqual(result.status, 'failed')
    assert.ok(unstableStep, 'unstable-operation step should exist')
    assert.strictEqual(unstableStep.status, 'failed')
    assert.match(unstableStep.error, /Simulated transient error/)
    assert.strictEqual(result.results.some((step) => step.stepName === 'finalize'), false)
  })

  it('should produce deterministic output for same input', () => {
    const result1 = executeTestWorkflowLogic(basePayload, 'instance-a')
    const result2 = executeTestWorkflowLogic(basePayload, 'instance-b')

    const stripTimestamp = (output) => {
      if (output && typeof output === 'object' && !Array.isArray(output)) {
        const { timestamp, ...rest } = output
        return rest
      }
      return output
    }

    assert.deepStrictEqual(stripTimestamp(result1.results[1].output), stripTimestamp(result2.results[1].output))
    assert.deepStrictEqual(stripTimestamp(result1.results[3].output), stripTimestamp(result2.results[3].output))
  })

  it('should include timestamps in all step results', () => {
    const result = executeTestWorkflowLogic(basePayload, 'test-instance-6')

    for (const step of result.results) {
      assert.ok(step.timestamp, 'timestamp should be defined')
      assert.strictEqual(typeof step.timestamp, 'string')
    }
  })
})
