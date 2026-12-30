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
  })
})
