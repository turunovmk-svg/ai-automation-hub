import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import {
  validateWorkflowDefinition,
  validateCreateWorkflowRequest,
} from '../dist/workflow/validation.js'

describe('validateWorkflowDefinition', () => {
  const baseNode = {
    id: 'node-1',
    type: 'http-request',
    name: 'Fetch data',
    config: { url: 'https://example.com' },
  }

  it('accepts empty workflow (no nodes, no connections)', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'Empty',
      version: 1,
      nodes: [],
      connections: [],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, true)
    assert.strictEqual(result.errors.length, 0)
  })

  it('accepts single node without connections', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'Single',
      version: 1,
      nodes: [baseNode],
      connections: [],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, true)
    assert.strictEqual(result.errors.length, 0)
  })

  it('accepts linear chain of nodes', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'Chain',
      version: 1,
      nodes: [
        { ...baseNode, id: 'node-1' },
        { ...baseNode, id: 'node-2', type: 'ai-prompt', name: 'Summarize', config: {} },
        { ...baseNode, id: 'node-3', type: 'telegram-send', name: 'Send', config: {} },
      ],
      connections: [
        { id: 'conn-1', sourceNodeId: 'node-1', targetNodeId: 'node-2' },
        { id: 'conn-2', sourceNodeId: 'node-2', targetNodeId: 'node-3' },
      ],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, true)
    assert.strictEqual(result.errors.length, 0)
  })

  it('rejects duplicate node IDs', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'Dup',
      version: 1,
      nodes: [
        { ...baseNode, id: 'node-1' },
        { ...baseNode, id: 'node-1' },
      ],
      connections: [],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, false)
    // Дубликат ID создаёт две ошибки: дубликат узла и неразрешимый граф (цикл)
    assert.strictEqual(result.errors.length, 2)
    assert.strictEqual(result.errors[0].code, 'DUPLICATE_NODE_ID')
    assert.ok(result.errors.some((e) => e.code === 'CYCLE_DETECTED'))
  })

  it('rejects duplicate connection IDs', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'DupConn',
      version: 1,
      nodes: [
        { ...baseNode, id: 'node-1' },
        { ...baseNode, id: 'node-2', type: 'delay', name: 'Wait', config: {} },
      ],
      connections: [
        { id: 'conn-1', sourceNodeId: 'node-1', targetNodeId: 'node-2' },
        { id: 'conn-1', sourceNodeId: 'node-1', targetNodeId: 'node-2' },
      ],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, false)
    assert.strictEqual(result.errors.length, 1)
    assert.strictEqual(result.errors[0].code, 'DUPLICATE_CONNECTION_ID')
  })

  it('rejects connection to non-existent source node', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'BadConn',
      version: 1,
      nodes: [{ ...baseNode, id: 'node-1' }],
      connections: [
        { id: 'conn-1', sourceNodeId: 'missing-node', targetNodeId: 'node-1' },
      ],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, false)
    assert.strictEqual(result.errors.length, 1)
    assert.strictEqual(result.errors[0].code, 'UNKNOWN_SOURCE_NODE')
  })

  it('rejects connection to non-existent target node', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'BadConn',
      version: 1,
      nodes: [{ ...baseNode, id: 'node-1' }],
      connections: [
        { id: 'conn-1', sourceNodeId: 'node-1', targetNodeId: 'missing-node' },
      ],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, false)
    assert.strictEqual(result.errors.length, 1)
    assert.strictEqual(result.errors[0].code, 'UNKNOWN_TARGET_NODE')
  })

  it('rejects unknown node type', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'BadType',
      version: 1,
      nodes: [
        { ...baseNode, id: 'node-1', type: 'unknown-type' },
      ],
      connections: [],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, false)
    assert.strictEqual(result.errors.length, 1)
    assert.strictEqual(result.errors[0].code, 'UNKNOWN_NODE_TYPE')
  })

  it('rejects cycle in workflow graph', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'Cycle',
      version: 1,
      nodes: [
        { ...baseNode, id: 'node-1' },
        { ...baseNode, id: 'node-2', type: 'delay', name: 'Wait', config: {} },
      ],
      connections: [
        { id: 'conn-1', sourceNodeId: 'node-1', targetNodeId: 'node-2' },
        { id: 'conn-2', sourceNodeId: 'node-2', targetNodeId: 'node-1' },
      ],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, false)
    assert.ok(result.errors.some((e) => e.code === 'CYCLE_DETECTED'))
  })

  it('accepts diamond-shaped graph (no cycle)', () => {
    const result = validateWorkflowDefinition({
      id: 'wf-1',
      name: 'Diamond',
      version: 1,
      nodes: [
        { ...baseNode, id: 'node-1' },
        { ...baseNode, id: 'node-2', type: 'condition', name: 'Check', config: {} },
        { ...baseNode, id: 'node-3', type: 'http-request', name: 'Path A', config: {} },
        { ...baseNode, id: 'node-4', type: 'http-request', name: 'Path B', config: {} },
        { ...baseNode, id: 'node-5', type: 'telegram-send', name: 'Notify', config: {} },
      ],
      connections: [
        { id: 'c1', sourceNodeId: 'node-1', targetNodeId: 'node-2' },
        { id: 'c2', sourceNodeId: 'node-2', targetNodeId: 'node-3' },
        { id: 'c3', sourceNodeId: 'node-2', targetNodeId: 'node-4' },
        { id: 'c4', sourceNodeId: 'node-3', targetNodeId: 'node-5' },
        { id: 'c5', sourceNodeId: 'node-4', targetNodeId: 'node-5' },
      ],
      createdAt: '2026-11-21T00:00:00Z',
      updatedAt: '2026-11-21T00:00:00Z',
    })

    assert.strictEqual(result.valid, true)
    assert.strictEqual(result.errors.length, 0)
  })
})

describe('validateCreateWorkflowRequest', () => {
  const validRequest = {
    name: 'My Workflow',
    nodes: [
      {
        id: 'node-1',
        type: 'http-request',
        name: 'Fetch',
        config: { url: 'https://example.com' },
      },
    ],
    connections: [],
  }

  it('accepts valid request', () => {
    const result = validateCreateWorkflowRequest(validRequest)
    assert.strictEqual(result.valid, true)
    assert.strictEqual(result.errors.length, 0)
  })

  it('rejects missing name', () => {
    const result = validateCreateWorkflowRequest({ ...validRequest, name: '' })
    assert.strictEqual(result.valid, false)
    assert.ok(result.errors.some((e) => e.code === 'INVALID_NAME'))
  })

  it('rejects missing nodes', () => {
    const result = validateCreateWorkflowRequest({ ...validRequest, nodes: undefined })
    assert.strictEqual(result.valid, false)
    assert.ok(result.errors.some((e) => e.code === 'INVALID_NODES'))
  })

  it('rejects missing connections', () => {
    const result = validateCreateWorkflowRequest({ ...validRequest, connections: undefined })
    assert.strictEqual(result.valid, false)
    assert.ok(result.errors.some((e) => e.code === 'INVALID_CONNECTIONS'))
  })
})
