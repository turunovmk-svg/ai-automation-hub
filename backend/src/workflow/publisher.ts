/**
 * Outbox publisher — отправляет неопубликованные записи из таблицы outbox в очередь.
 *
 * Публикация следует модели "send → markPublished":
 * 1. Берём неопубликованную запись из outbox.
 * 2. Отправляем payload в очередь.
 * 3. Если отправка успешна — помечаем запись как опубликованную (published = 1).
 * 4. Если отправка упала — запись остаётся неопубликованной для повторной попытки;
 *    остальные записи batch обрабатываются как обычно.
 * 5. Если фиксация публикации (markPublished) не удалась, работа хранилища
 *    считается сбойной: batch ПРЕРЫВАЕТСЯ (остальные записи не отправляются),
 *    и весь batch помечается как неуспешный. Иначе мы отправили бы сообщения,
 *    которые невозможно отследить (записи остались бы неопубликованными и
 *    ушли бы повторно), потеряв контроль над доставкой.
 *
 * Семантика доставки — at-least-once: сообщение может попасть в очередь
 * более одного раза. Exactly-once без координации с очередью не гарантируется.
 *
 * Зависимости инжектируются через конструктор для тестирования без реальной Queue.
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
    private batchSize: number = 10,
  ) {}

  /**
   * Обрабатывает неопубликованные записи outbox.
   *
   * Возвращает статистику прохода: сколько записей обработано, успешно опубликовано
   * и завершилось с ошибкой. Вызывающая сторона не должна интерпретировать
   * errored > 0 как успех — это сигнал о необходимости повторного запуска.
   */
  async publishBatch(limit?: number): Promise<PublishResult> {
    const batchSize = limit ?? this.batchSize
    const records = await this.storage.listUnpublishedOutbox(batchSize)

    let processed = 0
    let published = 0
    let errored = 0

    for (const record of records) {
      processed += 1

      try {
        // Отправляем payload в очередь.
        await this.sendMessage(record.payload)
      } catch {
        // Сбой отправки затрагивает только эту запись: она остаётся
        // неопубликованной, остальные записи batch публикуются как обычно.
        try {
          await this.storage.incrementPublishAttempts(record.id)
        } catch {
          // best-effort: даже если инкремент не удался, не прерываем проход
        }
        errored += 1
        continue
      }

      // Помечаем запись как опубликованную.
      let marked = false
      try {
        marked = await this.storage.markOutboxPublished(record.id)
      } catch {
        marked = false
      }

      if (marked) {
        published += 1
        continue
      }

      // Фиксация публикации не удалась (запись уже опубликована другим
      // процессом, удалена или хранилище сбойно) → прерываем batch:
      // не отправляем остальные записи, чтобы не потерять контроль
      // над доставкой. Весь batch считаем неуспешным.
      try {
        await this.storage.incrementPublishAttempts(record.id)
      } catch {
        // best-effort
      }
      return { processed: records.length, published: 0, errored: records.length }
    }

    return { processed, published, errored }
  }
}
