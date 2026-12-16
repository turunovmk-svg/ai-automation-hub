import type { Env, WorkflowRunQueueMessage } from './types'
import { RunStorage } from './storage'
import { QUEUE_MESSAGE_SCHEMA_VERSION, WORKFLOW_RUN_QUEUE_MESSAGE_TYPE } from './queue-message'

export interface PublishResult {
  processed: number
  published: number
  errored: number
}

export type OutboxSender = (payload: unknown) => Promise<void>

export class OutboxPublisher {
  constructor(private env: Env, private queue: any, private storage: RunStorage) {}

  async publishBatch(limit: number = 10): Promise<PublishResult> {
    const records = await this.storage.listUnpublishedOutbox(limit)

    let processed = 0
    let published = 0
    let errored = 0

    for (const record of records) {
      processed += 1

      try {
        const payload = JSON.parse(String(record.payload)) as { workflowId: string; input: unknown }
        const message: WorkflowRunQueueMessage = {
          schema_version: QUEUE_MESSAGE_SCHEMA_VERSION,
          type: WORKFLOW_RUN_QUEUE_MESSAGE_TYPE,
          runId: String(record.runId),
          workflowId: payload.workflowId,
          enqueuedAt: new Date().toISOString(),
          dedupeKey: 'workflow-run:' + record.runId,
          attempt: 1,
        }
        await this.queue.send(JSON.stringify(message))
        const marked = await this.storage.markOutboxPublished(record.id)
        if (marked) {
          published += 1
        } else {
          await this.storage.incrementPublishAttempts(record.id)
          errored += 1
        }
      } catch (error) {
        console.error('publisher.sendFailed', { runId: record.runId, error })
        await this.storage.incrementPublishAttempts(record.id)
        errored += 1
      }
    }

    return { processed, published, errored }
  }
}
