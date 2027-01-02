import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import handler from '../dist/index.js'

describe('Queue consumer integration', () => {
  it('dispatches a queued run and completes it through the Worker queue handler', async () => {
    const sent = []
    const env = { WORKFLOW_QUEUE: { send: async message => { sent.push(message) } } }
    const createResponse = await handler.fetch(new Request('http://localhost/workflows', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ name: 'queue integration', nodes: [], connections: [] }),
    }), env)
    assert.equal(createResponse.status, 201)
    const created = await createResponse.json()
    const workflow = created.data ?? created
    assert.ok(workflow.id)

    const runResponse = await handler.fetch(new Request(`http://localhost/workflows/${workflow.id}/runs`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'Idempotency-Key': 'queue-integration-test' },
      body: JSON.stringify({ input: { queued: true } }),
    }), env)
    assert.equal(runResponse.status, 202)
    const createdRunBody = await runResponse.json()
    const run = createdRunBody.data ?? createdRunBody
    assert.equal(run.status, 'queued')
    assert.equal(sent.length, 1)
    assert.equal(sent[0].runId, run.id)

    let acked = false
    let retried = false
    await handler.queue({ messages: [{
      body: sent[0],
      ack() { acked = true },
      retry() { retried = true },
    }] }, env)
    assert.equal(acked, true)
    assert.equal(retried, false)

    const finalResponse = await handler.fetch(new Request(`http://localhost/runs/${run.id}`), env)
    assert.equal(finalResponse.status, 200)
    const finalBody = await finalResponse.json()
    const finalRun = finalBody.data ?? finalBody
    assert.equal(finalRun.status, 'completed')
    assert.deepEqual(finalRun.output, { queued: true })

    // At-least-once delivery: a duplicate after completion is acknowledged,
    // but it must not execute or mutate the terminal run again.
    let duplicateAcked = false
    let duplicateRetried = false
    await handler.queue({ messages: [{
      body: sent[0],
      ack() { duplicateAcked = true },
      retry() { duplicateRetried = true },
    }] }, env)
    assert.equal(duplicateAcked, true)
    assert.equal(duplicateRetried, false)
    const duplicateRead = await handler.fetch(new Request(`http://localhost/runs/${run.id}`), env)
    const duplicateBody = await duplicateRead.json()
    const duplicateRun = duplicateBody.data ?? duplicateBody
    assert.equal(duplicateRun.status, 'completed')
    assert.deepEqual(duplicateRun.output, { queued: true })
  })

  it('retries queue messages when persistent storage is temporarily unavailable', async () => {
    const env = {
      ENVIRONMENT: 'production',
      DB: { prepare() { throw new Error('simulated transient D1 outage') } },
    }
    let acked = false
    let retried = false
    await handler.queue({ messages: [{
      body: { runId: 'run_12345678' },
      ack() { acked = true },
      retry() { retried = true },
    }] }, env)
    assert.equal(acked, false)
    assert.equal(retried, true)
  })

  it('retries a staging poison message only with the provisioned E2E token', async () => {
    let acked = false
    let retried = false
    await handler.queue({ messages: [{
      body: { runId: 'run_12345678', e2eFailureToken: 'stage-token-0123456789-abcdef-0123456789' },
      ack() { acked = true },
      retry() { retried = true },
    }] }, {
      ENVIRONMENT: 'staging',
      E2E_QUEUE_FAILURE_TOKEN: 'stage-token-0123456789-abcdef-0123456789',
    })
    assert.equal(acked, false)
    assert.equal(retried, true)
  })

  it('does not activate the poison-message path outside staging', async () => {
    let acked = false
    let retried = false
    await handler.queue({ messages: [{
      body: { runId: '../not-a-run-id', e2eFailureToken: 'stage-token-0123456789-abcdef-0123456789' },
      ack() { acked = true },
      retry() { retried = true },
    }] }, {
      ENVIRONMENT: 'production',
      E2E_QUEUE_FAILURE_TOKEN: 'stage-token-0123456789-abcdef-0123456789',
    })
    assert.equal(acked, true)
    assert.equal(retried, false)
  })

  it('acknowledges malformed queue payloads without invoking storage', async () => {
    let acked = false
    let retried = false
    await handler.queue({ messages: [{
      body: { runId: '../not-a-run-id' },
      ack() { acked = true },
      retry() { retried = true },
    }] }, { ENVIRONMENT: 'production' })
    assert.equal(acked, true)
    assert.equal(retried, false)
  })
})
