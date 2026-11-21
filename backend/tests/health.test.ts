import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'

describe('Health response type', () => {
  it('should have correct shape', () => {
    const health: { status: string; service: string; version: string } = {
      status: 'ok',
      service: 'ai-automation-hub-backend',
      version: '1.0.0-prototype',
    }

    assert.strictEqual(health.status, 'ok')
    assert.strictEqual(health.service, 'ai-automation-hub-backend')
    assert.strictEqual(health.version, '1.0.0-prototype')
  })
})

describe('Workflow request type', () => {
  it('should have required input field', () => {
    const request: { input: string; idempotencyKey?: string } = {
      input: 'test input',
    }

    assert.strictEqual(request.input, 'test input')
    assert.strictEqual(request.idempotencyKey, undefined)
  })

  it('should accept optional idempotency key', () => {
    const request: { input: string; idempotencyKey?: string } = {
      input: 'test input',
      idempotencyKey: 'unique-key-123',
    }

    assert.strictEqual(request.idempotencyKey, 'unique-key-123')
  })
})
