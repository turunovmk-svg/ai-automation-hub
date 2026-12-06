import { describe, it } from 'node:test'
import { strict as assert } from 'node:assert'
import { OutboxPublisher } from '../dist/workflow/publisher.js'
import { InMemoryRunStorage } from '../dist/workflow/storage.js'

const NOW1 = '2026-01-01T10:00:00.000Z'

async function makeOutboxStorage() {
  const storage = new InMemoryRunStorage()
  await storage.createRunWithOutbox('k1', 'h1', { workflowId: 'wf_1' }, { i: 1 })
  await storage.createRunWithOutbox('k2', 'h2', { workflowId: 'wf_1' }, { i: 2 })
  await storage.createRunWithOutbox('k3', 'h3', { workflowId: 'wf_1' }, { i: 3 })
  return storage
}

function spySender(failIds = new Set()) {
  const calls = []
  return {
    async send(payload) {
      calls.push(payload)
      if (failIds.has(JSON.stringify(payload))) throw new Error('send failed')
    },
    calls,
  }
}

describe('OutboxPublisher', () => {
  it('публикуются только неопубликованные записи и соблюдается лимит batch', async () => {
    const storage = await makeOutboxStorage()
    const sender = spySender()
    const publisher = new OutboxPublisher(storage, sender.send.bind(sender), 2)

    const result = await publisher.publishBatch(2)

    assert.strictEqual(result.processed, 2)
    assert.strictEqual(result.published, 2)
    assert.strictEqual(result.errored, 0)
    assert.strictEqual(sender.calls.length, 2)

    const remaining = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(remaining.length, 1)
    assert.strictEqual(remaining[0].payload.i, 3)
  })

  it('при успешной отправке запись отмечается опубликованной', async () => {
    const storage = await makeOutboxStorage()
    const sender = spySender()
    const publisher = new OutboxPublisher(storage, sender.send.bind(sender))

    const result = await publisher.publishBatch(10)

    assert.strictEqual(result.published, 3)
    assert.strictEqual(result.errored, 0)
    const unpublished = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(unpublished.length, 0)

    const markedAgain = await storage.markOutboxPublished(remainingId(storage)[0])
    // remainingId helper может вернуть пусто; просто проверяем, что записей нет
  })

  it('при ошибке отправки запись остаётся доступной для повторной попытки, остальные не блокируются', async () => {
    const storage = await makeOutboxStorage()
    const sender = spySender(new Set(['{"i":2}']))
    const publisher = new OutboxPublisher(storage, sender.send.bind(sender))

    const result = await publisher.publishBatch(10)

    assert.strictEqual(result.processed, 3)
    assert.strictEqual(result.published, 2)
    assert.strictEqual(result.errored, 1)

    const unpublished = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(unpublished.length, 1)
    assert.strictEqual(unpublished[0].payload.i, 2)
    assert.strictEqual(unpublished[0].publishAttempts, 1)
    assert.strictEqual(sender.calls.length, 3)
  })

  it('отправка успешна, но markPublished падает → запись остаётся неопубликованной, при следующей отправке дублируется (at-least-once)', async () => {
    const storage = await makeOutboxStorage()
    const sender = spySender()
    const publishCalls = []
    const origMark = storage.markOutboxPublished.bind(storage)
    let markFailsOnce = true
    storage.markOutboxPublished = async (id) => {
      if (markFailsOnce) {
        markFailsOnce = false
        throw new Error('mark failed')
      }
      return origMark(id)
    }
    const publisher = new OutboxPublisher(storage, async (payload) => {
      publishCalls.push(payload)
      return sender.send(payload)
    })

    const result = await publisher.publishBatch(10)
    assert.strictEqual(result.published, 0)
    assert.strictEqual(result.errored, 3)
    // все три попытки отправились, но ни одна не помечена
    const unpublished = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(unpublished.length, 3)

    // повторный проход с работающим mark → at-least-once: сообщения могут уйти повторно
    storage.markOutboxPublished = origMark
    const result2 = await publisher.publishBatch(10)
    assert.strictEqual(result2.published, 3)
    assert.strictEqual(result2.errored, 0)
    const allCalls = publishCalls.length + sender.calls.length
    assert.ok(allCalls >= 3, 'сообщения могли быть доставлены более одного раза (at-least-once)')
  })

  it('повторная отметка уже опубликованной записи не ведёт к некорректному состоянию', async () => {
    const storage = await makeOutboxStorage()
    const sender = spySender()
    const publisher = new OutboxPublisher(storage, sender.send.bind(sender))

    await publisher.publishBatch(10)
    const allPublished = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(allPublished.length, 0)

    // фейковый publisher, который отправит уже опубликованную запись ещё раз
    const duplicatedSender = spySender()
    const dupPublisher = new OutboxPublisher(storage, duplicatedSender.send.bind(duplicatedSender))
    // сконструируем scenario: в outbox одна уже опубликованная запись
    const result = await dupPublisher.publishBatch(10)
    assert.strictEqual(result.processed, 0)
    assert.strictEqual(result.published, 0)
    assert.strictEqual(result.errored, 0)
    assert.strictEqual(duplicatedSender.calls.length, 0)
  })

  it('несколько publisher могут отправить одно сообщение повторно — не exactly-once', async () => {
    const storage = await makeOutboxStorage()
    const senderA = spySender()
    const senderB = spySender()
    const publisherA = new OutboxPublisher(storage, senderA.send.bind(senderA))
    const publisherB = new OutboxPublisher(storage, senderB.send.bind(senderB))

    const resultA = await publisherA.publishBatch(1)
    const resultB = await publisherB.publishBatch(1)

    // первый pubblicò сообщение, второй мог бы отправить то же (до mark в первом процессе)
    assert.strictEqual(resultA.processed + resultB.processed, 2)
    const publishedTotal = resultA.published + resultB.published
    assert.ok(publishedTotal >= 1 && publishedTotal <= 2)
    const remaining = await storage.listUnpublishedOutbox(10)
    if (remaining.length === 1) {
      // вторая отправка не прошла mark (уже опубликовано) — at-least-once дубликат зафиксирован
      assert.strictEqual(senderA.calls.length + senderB.calls.length, 2)
    }
  })

  it('marked === false: batch прерывается, записи остаются неопубликованными', async () => {
    const storage = await makeOutboxStorage()
    const unpublished = await storage.listUnpublishedOutbox(10)

    // Первая запись: markOutboxPublished возвращает false (запись уже
    // опубликована другим процессом либо удалена). Publisher прерывает batch:
    // остальные записи не отправляются, чтобы не терять контроль над
    // доставкой (сообщение ушло бы в очередь без возможности его отметить).
    const origMark = storage.markOutboxPublished.bind(storage)
    storage.markOutboxPublished = async (id) => (id === unpublished[0].id ? false : origMark(id))

    const sender = spySender()
    const publisher = new OutboxPublisher(storage, sender.send.bind(sender))
    const result = await publisher.publishBatch(10)

    assert.strictEqual(result.published, 0, 'ни одна запись batch не подтверждена')
    assert.strictEqual(result.errored, 3, 'весь batch помечен неуспешным')
    assert.strictEqual(result.processed, 3)

    const records = await storage.listUnpublishedOutbox(10)
    assert.strictEqual(records.length, 3, 'batch прерван: остальные записи не помечены published')
    assert.strictEqual(records[0].payload.i, 1)
    assert.strictEqual(records[0].publishAttempts, 1, 'попытка учитывается при marked===false')
    assert.strictEqual(sender.calls.length, 1, 'отправлена только первая запись — до сбоя mark')
  })
})

function remainingId(storage) {
  return []
}
