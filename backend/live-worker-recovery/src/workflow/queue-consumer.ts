import { WorkflowRunQueueMessage, buildWorkflowRunMessage, parseQueueMessage } from './queue-message'
import { RunStorage } from './storage'
import { WorkflowExecutor } from './executor'
import { OutboxPublisher } from './publisher'

/**
 * Постоянная ошибка сообщения (poison): невалидный формат/поля.
 * Такое сообщение никогда не станет валидным — повторять бессмысленно.
 */
export class PoisonMessageError extends Error {
  constructor(public readonly reason: string) {
    super(`Poison queue message: ${reason}`)
    this.name = 'PoisonMessageError'
  }
}

export interface HandleMessageResult {
  ok: boolean
  skipped?: 'claim' | 'terminal'
  message?: WorkflowRunQueueMessage
  error?: string
}

export class WorkflowQueueConsumer {
  constructor(
    private storage: RunStorage,
    private executor: WorkflowExecutor,
    private publisher: OutboxPublisher,
  ) {}

  async handleMessage(rawMessage: unknown): Promise<HandleMessageResult> {
    // Невалидный формат — постоянная ошибка: бросаем PoisonMessageError,
    // чтобы вызывающий код мог ack'нуть без бесконечных retry.
    const parsed = parseQueueMessage(rawMessage)
    if (!parsed.ok) {
      throw new PoisonMessageError((parsed as { error: string }).error)
    }

    const { runId } = parsed.message

    // Claim: если аренда занята другим worker или run терминальный — это не ошибка,
    // сообщение можно ack'нуть (повторная доставка не нужна).
    const claimed = await this.storage.claimRun(runId, parsed.message.dedupeKey, 300000)
    if (!claimed.ok) {
      return { ok: true, skipped: 'claim' }
    }

    // Выполнение: временные ошибки (БД, runtime) пусть бросаются наружу → retry.
    await this.executor.execute(parsed.message)

    return { ok: true, message: parsed.message }
  }
}
