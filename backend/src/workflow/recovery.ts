/**
 * Recovery осиротевших workflow run (задача №70, дефект аудита №69).
 *
 * Осиротевший run: status='running', lease_until истёк, run не терминальный.
 * Recovery НЕ меняет статус run и НЕ сбрасывает attempt — он только:
 *  - помечает run в 'failed', если попытки исчерпаны (attempt >= max_attempts),
 *    через failExpiredRunIfExhausted (защищённый guarded UPDATE);
 *  - иначе создаёт в outbox идемпотентное recovery-сообщение
 *    (dedupe_key = `recovery:${runId}`), которое затем публикуется в Queue
 *    существующим OutboxPublisher и обрабатывается обычным Queue consumer.
 *
 * Защита от дублей и «окно ожидания» (cooldown):
 *  - markRecoveryAt(runId, now) атомарно ставит last_recovery_at только если
 *    отметки ещё нет → ровно один конкурентный сканер выигрывает гонку;
 *  - повторные сканеры в пределах cooldownMs пропускают run (skipped);
 *  - если постановка сообщения упала, отметка снимается (clearRecoveryAt) —
 *    компенсация, чтобы следующий cron повторил попытку без ожидания окна;
 *  - claimRun сбрасывает last_recovery_at → новое поколение аренды получает
 *    свежее окно.
 *
 * Run остаётся в 'running' с истёкшей арендой — claimRun позволит новому
 * исполнителю его re-claim'нуть (attempt++), либо, если max_attempts исчерпан,
 * run уже переведён в 'failed' и сообщение не создаётся.
 */

import type { RunStorage } from './storage.js'
import type { WorkflowRun } from './types.js'
import { buildWorkflowRunMessage } from './queue-message.js'

export interface RecoveryResult {
  scanned: number
  enqueued: number
  failed: number
  skipped: number
  /** Ошибки хранилища при постановке сообщения (компенсация выполнена). */
  errors: number
}

export interface RecoveryDeps {
  runStorage: RunStorage
  /** Размер batch сканирования. По умолчанию 100. */
  batchSize?: number
  /** Текущее время ISO (для тестов — контролируемые часы). */
  now?: () => string
  /** Окно ожидания между повторными постановками одного run. По умолчанию 5 минут. */
  cooldownMs?: number
}

export const RECOVERY_DEDUPE_PREFIX = 'recovery:'

/** Cooldown между повторными recovery-сканами одного run (5 минут). */
export const DEFAULT_RECOVERY_COOLDOWN_MS = 5 * 60 * 1000

/**
 * Просканировать истёкшие аренды и восстановить осиротевшие run.
 * Возвращает статистику. Не бросает исключений по отдельным run.
 */
export async function recoverExpiredRuns(deps: RecoveryDeps): Promise<RecoveryResult> {
  const nowFn = deps.now ?? (() => new Date().toISOString())
  const batchSize = deps.batchSize ?? 100
  const cooldownMs = deps.cooldownMs ?? DEFAULT_RECOVERY_COOLDOWN_MS
  const now = nowFn()

  const runs = await deps.runStorage.listExpiredLeaseRuns(now, batchSize)

  let enqueued = 0
  let failed = 0
  let skipped = 0
  let errors = 0

  for (const run of runs) {
    try {
      const outcome = await recoverOne(deps.runStorage, run, nowFn, cooldownMs)
      if (outcome === 'failed') failed++
      else if (outcome === 'enqueued') enqueued++
      else if (outcome === 'error') errors++
      else skipped++
    } catch {
      errors++
    }
  }

  return { scanned: runs.length, enqueued, failed, skipped, errors }
}

async function recoverOne(
  storage: RunStorage,
  run: WorkflowRun,
  nowFn: () => string,
  cooldownMs: number,
): Promise<'enqueued' | 'failed' | 'skipped' | 'error'> {
  const now = nowFn()
  const maxAttempts = run.maxAttempts ?? 5
  const attempt = run.attempt ?? 0

  // Окно ожидания: если этот run уже поставлялся недавно — пропускаем.
  if (run.lastRecoveryAt !== undefined) {
    const elapsed = new Date(now).getTime() - new Date(run.lastRecoveryAt).getTime()
    if (Number.isFinite(elapsed) && elapsed >= 0 && elapsed < cooldownMs) {
      return 'skipped'
    }
  }

  // Исчерпаны попытки → безопасный терминальный failed (не создаём сообщение).
  if (attempt >= maxAttempts) {
    const failed = await storage.failExpiredRunIfExhausted(run.id, now)
    return failed ? 'failed' : 'skipped'
  }

  // Взаимное исключение: отметку ставит только один конкурент.
  // Порог olderThan позволяет открыть новое окно после истечения cooldown.
  const olderThan = new Date(new Date(now).getTime() - cooldownMs).toISOString()
  const marked = await storage.markRecoveryAt(run.id, now, olderThan)
  if (!marked) {
    return 'skipped'
  }

  // Создаём идемпотентное recovery-сообщение в outbox.
  // Ключ привязан к окну recovery (метка отметки): повторные сканы в пределах
  // окна дают тот же ключ (дедуп), а новое окно после истечения cooldown или
  // новое поколение аренды — новый ключ и новое сообщение.
  const dedupeKey = `${RECOVERY_DEDUPE_PREFIX}${run.id}:${now}`
  const message = buildWorkflowRunMessage(run.id, run.workflowId, now)
  try {
    const created = await storage.createOutboxRecordIfAbsent(dedupeKey, run.id, message)
    // false = дубль, сообщение уже в outbox — отметку оставляем.
    return created ? 'enqueued' : 'skipped'
  } catch {
    // Компенсация: снимаем СВОЮ отметку, чтобы следующий сканер повторил
    // попытку без ожидания полного окна. Чужая отметка не затрагивается.
    try {
      await storage.clearRecoveryAt(run.id, now)
    } catch {
      // компенсация best-effort
    }
    return 'error'
  }
}
