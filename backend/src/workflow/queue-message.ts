/**
 * Сообщения очереди workflow-run: единый формат, сборка и разбор.
 *
 * Используется producer (recovery/outbox), consumer (queue-consumer)
 * и тестами. Контракт сообщения:
 *   { type: 'workflow-run', runId: string, workflowId: string, enqueuedAt?: string }
 */

export interface WorkflowRunQueueMessage {
  readonly type: 'workflow-run'
  readonly runId: string
  readonly workflowId: string
  readonly enqueuedAt?: string
}

export type ParseQueueMessageResult =
  | { ok: true; message: WorkflowRunQueueMessage }
  | { ok: false; reason: string }

/** Собирает сообщение постановки run в очередь. */
export function buildWorkflowRunMessage(
  runId: string,
  workflowId: string,
  enqueuedAt: string = new Date().toISOString()
): WorkflowRunQueueMessage {
  return { type: 'workflow-run', runId, workflowId, enqueuedAt }
}

/**
 * Разбирает тело сообщения очереди. Принимает объект или JSON-строку.
 * Невалидное тело → { ok: false, reason } (poison message, consumer ack'ает).
 */
export function parseQueueMessage(body: unknown): ParseQueueMessageResult {
  let value: unknown = body
  if (typeof body === 'string') {
    try {
      value = JSON.parse(body)
    } catch {
      return { ok: false, reason: 'body is not valid JSON' }
    }
  }
  if (typeof value !== 'object' || value === null || Array.isArray(value)) {
    return { ok: false, reason: 'body is not an object' }
  }
  const msg = value as Record<string, unknown>
  if (msg.type !== 'workflow-run') {
    return { ok: false, reason: `unknown message type: ${String(msg.type)}` }
  }
  if (typeof msg.runId !== 'string' || msg.runId.length === 0) {
    return { ok: false, reason: 'missing runId' }
  }
  if (typeof msg.workflowId !== 'string' || msg.workflowId.length === 0) {
    return { ok: false, reason: 'missing workflowId' }
  }
  return {
    ok: true,
    message: {
      type: 'workflow-run',
      runId: msg.runId,
      workflowId: msg.workflowId,
      enqueuedAt: typeof msg.enqueuedAt === 'string' ? msg.enqueuedAt : undefined,
    },
  }
}
