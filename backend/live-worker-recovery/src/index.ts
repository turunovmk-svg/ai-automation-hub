import type { D1Database, Queue, MessageBatch, ScheduledController } from '@cloudflare/workers-types'
import { handleCreateRun, handleGetRun, handleGetRunSteps } from './workflow/handler'
import { WorkflowQueueConsumer, PoisonMessageError } from './workflow/queue-consumer'
import { WorkflowExecutor } from './workflow/executor'
import { D1RunStorage } from './workflow/d1-storage'
import { OutboxPublisher } from './workflow/publisher'
import type { RunStorage } from './workflow/storage'
import type { Env } from './workflow/types'

export function createStorage(env: Env) {
  return new D1RunStorage(env.DB)
}

export function createPublisher(env: Env, storage: RunStorage) {
  return new OutboxPublisher(env, env.WORKFLOW_QUEUE, storage)
}

export function createExecutor(storage: RunStorage) {
  return new WorkflowExecutor(storage)
}

export function createConsumer(storage: RunStorage, executor: WorkflowExecutor, publisher: OutboxPublisher) {
  return new WorkflowQueueConsumer(storage, executor, publisher)
}

// --- API-аутентификация ---
// Bearer-токен из секрета Worker API_TOKEN. Сравнение — по SHA-256 дайджестам,
// constant-time (XOR-аккумулятор), чтобы не было timing-утечки.

/** true, если запрошенный маршрут публичный (не требует auth). */
function isPublicRoute(path: string, method: string): boolean {
  return path === '/health' && method === 'GET'
}

/** Constant-time сравнение двух строк через SHA-256 дайджесты. */
async function safeTokenEquals(a: string, b: string): Promise<boolean> {
  try {
    const enc = new TextEncoder()
    const ha = new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(a)))
    const hb = new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(b)))
    let diff = 0
    for (let i = 0; i < ha.length; i++) diff |= ha[i] ^ hb[i]
    return diff === 0
  } catch {
    return false
  }
}

/**
 * Политика доступа:
 * - GET /health — публичный.
 * - Все остальные маршруты требуют `Authorization: Bearer <API_TOKEN>`.
 * - Если API_TOKEN не задан — fail-closed (401), КРОМЕ local-dev режима
 *   (ENVIRONMENT === 'development' или не задан).
 */
async function checkApiAuth(request: Request, env: Env): Promise<Response | null> {
  const url = new URL(request.url)
  if (isPublicRoute(url.pathname, request.method)) return null

  const configured = env.API_TOKEN
  // Fail-closed: только ЯВНО заданный development-режим разрешает работу без токена.
  // Отсутствующее или неизвестное значение ENVIRONMENT НЕ включает открытый режим.
  const isExplicitDev = env.ENVIRONMENT === 'development'
  if (!configured || configured === '') {
    if (isExplicitDev) return null // документированный local-dev режим без секрета
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401, false)
  }

  const header = request.headers.get('authorization') ?? ''
  const match = header.match(/^Bearer\s+(.+)$/i)
  if (!match) {
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401, false)
  }
  const provided = match[1].trim()
  if (provided === '') {
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401, false)
  }
  if (!(await safeTokenEquals(provided, configured))) {
    return errorResponse('UNAUTHORIZED', 'Unauthorized', 401, false)
  }
  return null
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      return await handleRequest(request, env)
    } catch (error) {
      console.error('api.unhandled_error', { errorName: safeErrorName(error) })
      return errorResponse('INTERNAL_ERROR', 'Internal server error', 500, true)
    }
  },

  async queue(batch: MessageBatch, env: Env): Promise<void> {
    const storage = createStorage(env)
    const executor = createExecutor(storage)
    const publisher = createPublisher(env, storage)
    const consumer = createConsumer(storage, executor, publisher)

    for (const message of batch.messages) {
      try {
        const result = await consumer.handleMessage(message.body as any)
        // ok:true — обработано или безопасно пропущено (claim занят) → ack
        message.ack()
        if (result.skipped) {
          console.log('consumer.skipped', { reason: result.skipped, runId: result.message?.runId })
        }
      } catch (error) {
        if (error instanceof PoisonMessageError) {
          // Постоянная ошибка формата: ack + лог, без бесконечных retry.
          // После max_retries Cloudflare при наличии DLQ отправит туда; иначе сообщение теряется —
          // это отдельный инфраструктурный этап (DLQ), здесь не настраиваем.
          console.error('consumer.poison', { reason: error.reason })
          message.ack()
        } else {
          // Временная ошибка (БД, runtime) → retry для повторной доставки.
          // После max_retries (5) Cloudflare направит сообщение в dead_letter_queue.
          // В лог — только имя ошибки и attempt, без секретов и тел сообщений.
          console.error('consumer.retry', { errorName: safeErrorName(error), attempt: (message as any).attempts })
          message.retry()
        }
      }
    }
  },

  async scheduled(controller: ScheduledController, env: Env): Promise<void> {
    const storage = createStorage(env)
    const publisher = createPublisher(env, storage)

    // 1. Публикация неопубликованных outbox-записей
    await publisher.publishBatch(10)

    // 2. Восстановление просроченных аренд (running)
    const now = new Date().toISOString()
    const expiredRuns = await storage.listExpiredLeaseRuns(now, 100)

    for (const run of expiredRuns) {
      // Сначала проверяем, не исчерпаны ли попытки — переводим в failed
      const failed = await storage.failExpiredRunIfExhausted(run.id, now)
      if (failed) continue

      // Иначе создаём outbox-запись для повторной обработки (идемпотентно по dedupe_key)
      await storage.createOutboxRecordIfAbsent(
        'recovery:' + run.id,
        run.id,
        { workflowId: run.workflowId, input: run.input },
      )
    }

    // 3. Восстановление зависших queued runs: outbox опубликован, но сообщение
    //    не дошло до consumer (потеряно в Queue). Порог 5 мин (cron каждые 2 мин),
    //    cooldown 10 мин — re-enqueue не чаще раза в 10 мин на run.
    //    Атомарная отметка markQueuedRunRecovery защищает от конкурентных cron.
    const minAgeMs = Number(env.QUEUED_RECOVERY_MIN_AGE_MS ?? 300000)
    const cooldownMs = Number(env.QUEUED_RECOVERY_COOLDOWN_MS ?? 600000)
    const staleQueued = await storage.listStaleQueuedRuns(now, minAgeMs, cooldownMs, 100)

    for (const run of staleQueued) {
      // Атомарно помечаем: если другой cron уже взял — пропускаем
      const marked = await storage.markQueuedRunRecovery(run.id, now, cooldownMs)
      if (!marked) continue

      // Re-enqueue через новый outbox record (идемпотентно по dedupe_key).
      // Run остаётся 'queued' — запуск пройдёт обычный claim/lease путь в consumer.
      await storage.createOutboxRecordIfAbsent(
        'recovery-queued:' + run.id,
        run.id,
        { workflowId: run.workflowId, input: run.input },
      )
      console.log('recovery.queuedRecovered', { runId: run.id })
    }
  },
}

async function handleRequest(request: Request, env: Env): Promise<Response> {
  // Центральная проверка auth ДО маршрутизации
  const authError = await checkApiAuth(request, env)
  if (authError) return authError

  const storage = createStorage(env)
  const { pathname } = new URL(request.url)

  // Health check — публичный
  if (pathname === '/health' && request.method === 'GET') {
    return successResponse({ status: 'ok', service: 'ai-automation-hub-backend', version: '1.0.0' }, 200)
  }

  if (request.method === 'POST' && pathname.match(/^\/workflows\/([^\/]+)\/runs$/)) {
    return handleCreateRun(request, env, storage)
  }

  if (request.method === 'GET' && pathname.match(/^\/workflows\/([^\/]+)\/runs\/([^\/]+)$/)) {
    return handleGetRun(request, env, storage)
  }

  if (request.method === 'GET' && pathname.match(/^\/workflows\/([^\/]+)\/runs\/([^\/]+)\/steps$/)) {
    return handleGetRunSteps(request, env, storage)
  }

  return errorResponse('NOT_FOUND', 'Not found', 404, false)
}

function safeErrorName(error: unknown): string {
  return error instanceof Error ? error.constructor.name : 'Unknown'
}

function errorResponse(code: string, message: string, status: number, includeDetails: boolean): Response {
  return new Response(JSON.stringify({ error: { code, message } }), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function successResponse(data: any, status: number = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}
