/**
 * Outbox publisher — отправляет неопубликованные записи из таблицы outbox в очередь.
 *
 * Публикация следует модели "send → markPublished":
 * 1. Берём неопublikованную запись из outbox.
 * 2. Отправляем payload в очередь.
 * 3. Если отправка успешна — помечаем запись как опубликованную (published = 1).
 * 4. Если отправка упала — запись остаётся неопубликованной для повторной попытки.
 * 5. Если отправка успешна, но фиксация публикации (markPublished) не удалась,
 *    запись останется неопубликованной и при следующем проходе может быть отправлена
 *    повторно — это ожидаемое поведение (дublирование сообщения в очереди).
 *
 * Это приведёт к at-least-once семантике: сообщение может быть доставлено в очередь
 * более одного раза. Exactly-once гарантировать на этом этапе невозможно без
 * дополнительной координации с очередью и дедупликации на стороне получателя.
 *
 * Зависимости инжектируются через конструктор для тестирования без реального Queue.
 */

import type { OutboxRecord } from './types'
import type { RunStorage } from './storage'

/** Результат прохода публикатора. */
export interface PublishResult {
  processed: number
  published: number
  errored: number
}

/** Функция отправки сообщения в очередь. */
export type OutboxSender = (payload: unknown) => Promise<void>

const DEFAULT_OUTBOX_BATCH_SIZE = 10
const MAX_OUTBOX_BATCH_SIZE = 100

/** Bound queue work per invocation even if a caller supplies an unsafe limit. */
function boundedBatchSize(value: number | undefined, fallback = DEFAULT_OUTBOX_BATCH_SIZE): number {
  const candidate = typeof value === 'number' && Number.isFinite(value) ? Math.trunc(value) : fallback
  return Math.min(MAX_OUTBOX_BATCH_SIZE, Math.max(1, candidate))
}

/**
 * Публикатор неопубликованных записей outbox.
 *
 * Зависимости (runStorage, sendMessage) инжектируются через конструктор,
 * что позволяет тестировать publisher без реальной Cloudflare Queue.
 */
export class OutboxPublisher {
  constructor(
    private storage: RunStorage,
    private sendMessage: OutboxSender,
    private batchSize: number = DEFAULT_OUTBOX_BATCH_SIZE,
  ) {
    this.batchSize = boundedBatchSize(batchSize)
  }

  /**
   * Обрабатывает неопубликованные записи outbox.
   *
   * Возвращает статистику прохода: сколько записей обработано, успешно опубликовано
   * и завершилось с ошибкой. Вызывающая сторона не должна интерпретировать
   * errored > 0 как успех — это сигнал о необходимости повторного запуска.
   */
  async publishBatch(limit?: number): Promise<PublishResult> {
    const batchSize = boundedBatchSize(limit, this.batchSize)
    const records = await this.storage.listUnpublishedOutbox(batchSize)

    let processed = 0
    let published = 0
    let errored = 0

    for (const record of records) {
      processed += 1

      try {
        // Отправляем payload в очередь.
        await this.sendMessage(record.payload)

        // Помечаем запись как опубликованную. Если не удалось — запись
        // остаётся неопубликованной и будет отправлена повторно при следующем проходе.
        const marked = await this.storage.markOutboxPublished(record.id)

        if (marked) {
          published += 1
        } else {
          // markPublished вернул false — запись либо уже опубликована другим
          // процессом, либо была удалена. Считаем как ошибку, чтобы не молчаливо
          // пропустить.
          errored += 1
        }
      } catch (err) {
        // Ошибка отправки или обновления хранилища — запись остаётся неопубликованной.
        // Увеличиваем счётчик попыток для отслеживания.
        try {
          await this.storage.incrementPublishAttempts(record.id)
        } catch {
          // Если даже инкремент не удался — это серьёзная проблема хранилища,
          // но мы не хотим прерывать обработку остальных записей.
        }
        errored += 1
      }
    }

    return { processed, published, errored }
  }
}
