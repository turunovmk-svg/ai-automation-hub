import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import {
  executeTestWorkflowLogic,
  type TestWorkflowPayload,
} from '../src/workflows/testWorkflowLogic'

describe('executeTestWorkflowLogic', () => {
  const basePayload: TestWorkflowPayload = {
    input: 'hello world',
    triggerSource: 'test',
  }

  it('should process input through all 4 steps successfully', () => {
    const result = executeTestWorkflowLogic(basePayload, 'test-instance-1')

    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.results.length, 4)
    assert.strictEqual(result.results[0].stepName, 'validate-input')
    assert.strictEqual(result.results[0].status, 'completed')
    assert.strictEqual(result.results[1].stepName, 'process-data')
    assert.strictEqual(result.results[1].status, 'completed')
    assert.strictEqual(result.results[2].stepName, 'unstable-operation')
    assert.strictEqual(result.results[2].status, 'completed')
    assert.strictEqual(result.results[3].stepName, 'finalize')
    assert.strictEqual(result.results[3].status, 'completed')
  })

  it('should reject empty input', () => {
    const result = executeTestWorkflowLogic(
      { ...basePayload, input: '' },
      'test-instance-2'
    )

    assert.strictEqual(result.status, 'completed')
    assert.strictEqual(result.results[0].status, 'failed')
    assert.match(result.results[0].error!, /Input parameter is required/)
  })

  it('should reject whitespace-only input', () => {
    const result = executeTestWorkflowLogic(
      { ...basePayload, input: '   ' },
      'test-instance-3'
    )

    assert.strictEqual(result.results[0].status, 'failed')
    assert.match(result.results[0].error!, /Input parameter is required/)
  })

  it('should handle --fail-first input (simulated transient error)', () => {
    const result = executeTestWorkflowLogic(
      { ...basePayload, input: '--fail-first' },
      'test-instance-4'
    )

    const unstableStep = result.results.find((r) => r.stepName === 'unstable-operation')
    assert.ok(unstableStep, 'unstable-operation step should exist')
    assert.strictEqual(unstableStep!.status, 'failed')
    assert.match(unstableStep!.error!, /Simulated transient error/)
  })

  it('should produce deterministic output for same input', () => {
    const result1 = executeTestWorkflowLogic(basePayload, 'instance-a')
    const result2 = executeTestWorkflowLogic(basePayload, 'instance-b')

    // timestamp генерируется из реальных часов и по контракту не детерминирован;
    // сравниваем только детерминированную часть output
    const stripTimestamp = (output: unknown): unknown => {
      if (output && typeof output === 'object' && !Array.isArray(output)) {
        const { timestamp, ...rest } = output as Record<string, unknown>
        return rest
      }
      return output
    }

    assert.deepStrictEqual(stripTimestamp(result1.results[1].output), stripTimestamp(result2.results[1].output))
    assert.deepStrictEqual(stripTimestamp(result1.results[3].output), stripTimestamp(result2.results[3].output))
  })

  it('should include timestamps in all step results', () => {
    const result = executeTestWorkflowLogic(basePayload, 'test-instance-5')

    for (const step of result.results) {
      assert.ok(step.timestamp, 'timestamp should be defined')
      assert.strictEqual(typeof step.timestamp, 'string')
    }
  })
})
