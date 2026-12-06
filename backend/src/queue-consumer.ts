/**
 * Обработчик сообщений Cloudflare Queue (Stage C).
 *
 * Семантика подтверждений (Cloudflare Queues):
 * - Если batch-handler возвращает управление — все НЕ подтверждённые (не ack)
 *   сообщения автоматически ack'аются.
 * - Если handler бросает исключение — все не-ack сообщения ретраятся.
 * - Поэтому каждое сообщение обрабатывается независимо: терминальные случаи
 *   подтверждаются через message.ack(), временные — через message.retry(),
 *   и handler НЕ бросает исключение, чтобы одна ошибка не ретраила весь batch.
 *
 * Политика повторов:
 * - invalid message (poison) или run not found или терминальный run → ack (не ретраить).
 * - skipped-claim (активная аренда, временный сбой storage) → retry (повторная доставка).
 * - выполнено (completed) → ack.
 *
 * max_attempts на уровне storage: при исчерпании попыток claimRun переводит run
 * в 'failed', и следующие сообщения видят терминальный статус → ack.
 * Queue-level max_retries ограничивает число повторных доставок сообщения.
 */

import type { RunStorage } from './workflow/storage.js'
import { WorkflowExecutor, type ExecutorResult } from './workflow/executor.js'
import { parseQueueMessage } from './workflow/queue-message.js'

/** Минимальный контракт сообщения очереди (совместим с Cloudflare Message). */
export interface QueueMessageLike {
  readonly body: unknown
  readonly attempts: number
  ack(): void
  retry(): void
}

/** Минимальный контракт batch (совместим с Cloudflare MessageBatch). */
export interface QueueBatchLike {
  readonly messages: readonly QueueMessageLike[]
}

export interface QueueConsumerDeps {
  runStorage: RunStorage
  leaseTtlMs?: number
  makeLeaseToken?: () => string
  now?: () => string
}

export interface MessageOutcome {
  action: 'ack' | 'retry'
  result: ExecutorResult | { outcome: 'invalid'; reason: string }
}

/**
 * Обработать один batch сообщений очереди. Никогда не бросает исключение:
 * ошибка одного сообщения не влияет на остальные.
 */
export async function handleQueueBatch(
  batch: QueueBatchLike,
  deps: QueueConsumerDeps,
): Promise<MessageOutcome[]> {
  const executor = new WorkflowExecutor({
    runStorage: deps.runStorage,
    leaseTtlMs: deps.leaseTtlMs,
    makeLeaseToken: deps.makeLeaseToken,
    now: deps.now,
  })

  const outcomes: MessageOutcome[] = []

  for (const message of batch.messages) {
    let outcome: MessageOutcome
    try {
      const parsed = parseQueueMessage(message.body)
      if (!parsed.ok) {
        // Poison message: валидировать бесполезно, ретраить бесконечно нельзя → ack (drop)
        outcome = { action: 'ack', result: { outcome: 'invalid', reason: parsed.reason } }
      } else {
        const result = await executor.execute(parsed.message)
        // skipped-claim → временный случай (активная аренда / сбой storage) → retry.
        // Все остальные исходы терминальны для сообщения → ack.
        outcome = { action: result.outcome === 'skipped-claim' ? 'retry' : 'ack', result }
      }
    } catch (err) {
      // Неожиданный сбой обработки одного сообщения — ретраим только его,
      // не бросая исключение для всего batch.
      outcome = {
        action: 'retry',
        result: { outcome: 'skipped-claim', reason: `unexpected: ${(err as Error).message}` },
      }
    }

    if (outcome.action === 'ack') {
      message.ack()
    } else {
      message.retry()
    }
    outcomes.push(outcome)
  }

  return outcomes
}