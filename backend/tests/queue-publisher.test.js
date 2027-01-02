import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'
import { OutboxPublisher } from '../dist/workflow/publisher.js'
const runData = ownerId => ({ workflowId: 'wf_test', workflowVersion: 1, workflowDefinitionSnapshot: { id: 'wf_test', name: 'Test', version: 1, nodes: [], connections: [], createdAt: new Date().toISOString(), updatedAt: new Date().toISOString() }, input: { value: 1 }, ownerId })
describe('durable queue dispatch', () => {
  it('persists runId and scopes idempotency by owner', async () => {
    const storage = new InMemoryRunStorage()
    const a = await storage.createRunWithOutbox('same-key', 'hash-a', runData('owner-a'), { type: 'workflow.run' })
    const duplicate = await storage.createRunWithOutbox('same-key', 'hash-a', runData('owner-a'), { type: 'workflow.run' })
    const b = await storage.createRunWithOutbox('same-key', 'hash-b', runData('owner-b'), { type: 'workflow.run' })
    assert.equal(a.created, true); assert.equal(duplicate.created, false); assert.equal(b.created, true)
    const rows = await storage.listUnpublishedOutbox(10)
    assert.equal(rows.length, 2); assert.equal(rows[0].payload.runId, a.run.id); assert.equal(rows[1].payload.runId, b.run.id)
    assert.equal(await storage.getById(a.run.id, 'owner-b'), undefined)
  })
  it('bounds caller-supplied and constructor batch sizes', async () => {
    const requestedLimits = []
    const storage = {
      async listUnpublishedOutbox(limit) { requestedLimits.push(limit); return [] },
    }
    const publisher = new OutboxPublisher(storage, async () => {}, 100000)
    await publisher.publishBatch()
    await publisher.publishBatch(-5)
    await publisher.publishBatch(Number.NaN)
    assert.deepEqual(requestedLimits, [100, 1, 100])
  })

  it('marks published only after successful send', async () => {
    const storage = new InMemoryRunStorage()
    await storage.createRunWithOutbox('key', 'hash', runData('owner'), { type: 'workflow.run' })
    const sent = []
    assert.deepEqual(await new OutboxPublisher(storage, async payload => sent.push(payload), 10).publishBatch(), { processed: 1, published: 1, errored: 0 })
    assert.ok(sent[0].runId); assert.equal((await storage.listUnpublishedOutbox(10)).length, 0)
  })
  it('keeps failed sends retryable and increments attempts', async () => {
    const storage = new InMemoryRunStorage()
    await storage.createRunWithOutbox('key', 'hash', runData('owner'), { type: 'workflow.run' })
    assert.deepEqual(await new OutboxPublisher(storage, async () => { throw new Error('offline') }, 10).publishBatch(), { processed: 1, published: 0, errored: 1 })
    const rows = await storage.listUnpublishedOutbox(10); assert.equal(rows.length, 1); assert.equal(rows[0].publishAttempts, 1)
  })
  it('rejects stale lease owners', async () => {
    const storage = new InMemoryRunStorage(); const run = await storage.create(runData('owner')); const now = new Date().toISOString()
    assert.equal((await storage.claimRun(run.id, 'lease-current', now, new Date(Date.now() + 60000).toISOString())).ok, true)
    assert.equal(await storage.updateRun(run.id, { status: 'failed', leaseToken: 'lease-stale' }), undefined)
    assert.equal(await storage.updateRun(run.id, { status: 'failed' }), undefined)
    assert.equal(await storage.completeRun(run.id, 'lease-stale', 'completed', { stale: true }), false)
    assert.equal(await storage.completeRun(run.id, 'lease-current', 'completed', { ok: true }), true)
    assert.equal((await storage.getById(run.id)).output.ok, true)
  })

  it('recovers a run after its lease expires and fences the previous executor', async () => {
    const storage = new InMemoryRunStorage()
    const run = await storage.create(runData('owner'))
    const firstNow = new Date(Date.now() - 120_000)
    const firstUntil = new Date(firstNow.getTime() + 30_000)
    const first = await storage.claimRun(run.id, 'lease-before-expiry', firstNow.toISOString(), firstUntil.toISOString())
    assert.equal(first.ok, true)

    const retryNow = new Date()
    const second = await storage.claimRun(run.id, 'lease-after-expiry', retryNow.toISOString(), new Date(retryNow.getTime() + 60_000).toISOString())
    assert.equal(second.ok, true)
    assert.equal(second.run.attempt, 2)
    assert.equal(await storage.completeRun(run.id, 'lease-before-expiry', 'completed', { stale: true }), false)
    assert.equal(await storage.completeRun(run.id, 'lease-after-expiry', 'completed', { recovered: true }), true)
    assert.deepEqual((await storage.getById(run.id)).output, { recovered: true })
  })
})
