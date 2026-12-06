/**
 * Executor фонового выполнения workflow run через Queue.
 *
 * Поток: validate message → getById → skip terminal → claimRun (новый токен, TTL)
 * → выполнить workflow из сохранённого snapshot → completeRun с токеном аренды.
 *
 * Lease fencing: completeRun条件но сохраняет результат только для владельца
 * ДЕЙСТВУЮЩЕЙ аренды (lease_token совпадает и lease_until >= now). Устаревший
 * исполнитель (после re-claim или истечения аренды) не может перезаписать
 * результат нового владельца.
 *
 * Важно: lease fencing НЕ предотвращает повторный внешний побочный эффект.
 * Если workflow произвёл побочный эффект, но completeRun не сохранился
 * (сбой сети/памяти), повторная доставка сообщения приведёт к повторному
 * выполнению workflow и, соответственно, к повторному побочному эффекту.
 * Exactly-once для побочных эффектов не гарантируется.
 */

import type { RunStorage } from './storage.js'
import type { WorkflowDefinition, WorkflowRun, WorkflowStatus, ErrorInfo } from './types.js'
import type { WorkflowRunQueueMessage } from './queue-message.js'
import { executeWorkflow } from './engine.js'

/** Результат одного выполнения сообщения executor'ом. */
export interface ExecutorResult {
  outcome:
    | 'completed'        // run выполнен и завершён (status из executeWorkflow)
    | 'skipped-terminal' // run уже в терминальном статусе — безопасный дубликат
    | 'skipped-claim'    // захват не удался (активная аренда или max_attempts) — повторить позже
    | 'invalid'          // run не найден или snapshot невалиден — терминально, не ретраить
  runId?: string
  status?: WorkflowStatus
  reason?: string
}

export interface ExecutorDeps {
  runStorage: RunStorage
  /** TTL аренды в мс. По умолчанию 60_000. */
  leaseTtlMs?: number
  /** Фабрика токенов аренды (для тестов — детерминированная). */
  makeLeaseToken?: () => string
  /** Фабрика текущего времени ISO (для тестов — детерминированная). */
  now?: () => string
  /** Интервал heartbeat продления аренды в мс (0 — отключить). По умолчанию 10_000. */
  heartbeatIntervalMs?: number
}

const DEFAULT_LEASE_TTL_MS = 60_000

function isTerminalStatus(status: WorkflowStatus): boolean {
  return status === 'completed' || status === 'failed' || status === 'cancelled'
}

/** Проверить, что snapshot пригоден для исполнения существующим engine. */
function isValidSnapshot(snapshot: unknown): snapshot is WorkflowDefinition {
  if (!snapshot || typeof snapshot !== 'object') return false
  const def = snapshot as Partial<WorkflowDefinition>
  return Array.isArray(def.nodes) && Array.isArray(def.connections) && typeof def.id === 'string'
}

export class WorkflowExecutor {
  private readonly runStorage: RunStorage
  private readonly leaseTtlMs: number
  private readonly makeLeaseToken: () => string
  private readonly now: () => string
  private readonly heartbeatIntervalMs: number

  constructor(deps: ExecutorDeps) {
    this.runStorage = deps.runStorage
    this.leaseTtlMs = deps.leaseTtlMs ?? DEFAULT_LEASE_TTL_MS
    this.makeLeaseToken = deps.makeLeaseToken ?? (() => `lease_${Date.now()}_${crypto.randomUUID()}`)
    this.now = deps.now ?? (() => new Date().toISOString())
    this.heartbeatIntervalMs = deps.heartbeatIntervalMs ?? 10_000
  }

  /**
   * Выполнить одно сообщение очереди.
   * Никогда не бросает исключение наружу: все ошибки превращаются в outcome.
   * (Повторную доставку регулирует consumer по outcome.)
   */
  async execute(message: WorkflowRunQueueMessage): Promise<ExecutorResult> {
    const runId = message.runId

    // 1. Актуальное состояние run
    let run: WorkflowRun | undefined
    try {
      run = await this.runStorage.getById(runId)
    } catch (err) {
      // Временный сбой storage — повторить позже
      return { outcome: 'skipped-claim', runId, reason: `storage getById failed: ${(err as Error).message}` }
    }
    if (!run) {
      return { outcome: 'invalid', runId, reason: 'run not found' }
    }

    // 2. Терминальный run — безопасный повтор, workflow не перезапускаем
    if (isTerminalStatus(run.status)) {
      return { outcome: 'skipped-terminal', runId, status: run.status, reason: `already ${run.status}` }
    }

    // 3. Атомарный захват с новым токеном и ограниченным TTL
    const leaseToken = this.makeLeaseToken()
    let claim
    try {
      const claimNow = new Date().toISOString()
      const claimLeaseUntil = new Date(Date.now() + this.leaseTtlMs).toISOString()
      claim = await this.runStorage.claimRun(runId, leaseToken, claimNow, claimLeaseUntil)
    } catch (err) {
      return { outcome: 'skipped-claim', runId, reason: `claimRun failed: ${(err as Error).message}` }
    }
    if (!claim.ok) {
      // Не удалось захватить: активная аренда другого исполнителя или
      // исчерпаны max_attempts (тогда run уже переведён в failed).
      // Перечитываем состояние, чтобы отличить терминальный случай.
      const current = await this.runStorage.getById(runId).catch(() => undefined)
      if (current && isTerminalStatus(current.status)) {
        return { outcome: 'skipped-terminal', runId, status: current.status, reason: 'max_attempts exhausted, run failed' }
      }
      return { outcome: 'skipped-claim', runId, reason: 'active lease or not claimable' }
    }

    const claimedRun = claim.run

    // 3a. Heartbeat: пока workflow выполняется, продлеваем аренду.
    // При неудачном renew помечаем leaseAlive=false — результат не сохраняем (fencing).
    let leaseAlive = true
    const heartbeatTimer = this.heartbeatIntervalMs > 0
      ? setInterval(() => {
          this.runStorage
            .renewLease(runId, leaseToken, this.now(), this.leaseTtlMs)
            .then((ok) => { if (!ok) leaseAlive = false })
            .catch(() => { leaseAlive = false })
        }, this.heartbeatIntervalMs)
      : null
    if (heartbeatTimer && typeof (heartbeatTimer as any).unref === 'function') {
      (heartbeatTimer as any).unref()
    }

    // 4. Snapshot обязателен: исполняем сохранённое определение, а не актуальное,
    //    чтобы сохранить воспроизводимость запуска (semantics snapshot).
    const snapshot = claimedRun.workflowDefinitionSnapshot
    if (!isValidSnapshot(snapshot)) {
      const error: ErrorInfo = {
        code: 'SNAPSHOT_MISSING_OR_INVALID',
        message: 'workflow_definition_snapshot is missing or not a valid WorkflowDefinition',
        retryable: false,
      }
      if (heartbeatTimer) clearInterval(heartbeatTimer)
      const saved = await this.finishClaim(claimedRun, leaseToken, 'failed', undefined, error)
      return {
        outcome: saved ? 'completed' : 'skipped-claim',
        runId,
        status: 'failed',
        reason: saved ? 'invalid snapshot' : 'completeRun rejected (stale/expired lease)',
      }
    }

    // 5. Выполняем workflow существующим механизмом из snapshot
    let executed: WorkflowRun
    try {
      executed = await executeWorkflow(snapshot, claimedRun)
    } catch (err) {
      const error: ErrorInfo = {
        code: 'EXECUTOR_CRASH',
        message: (err as Error).message || 'workflow execution crashed',
        retryable: true,
      }
      if (heartbeatTimer) clearInterval(heartbeatTimer)
      const saved = await this.finishClaim(claimedRun, leaseToken, 'failed', undefined, error)
      return {
        outcome: saved ? 'completed' : 'skipped-claim',
        runId,
        status: 'failed',
        reason: saved ? 'execution crashed' : 'completeRun rejected (stale/expired lease)',
      }
    }

    // 6. Условное сохранение результата с токеном текущей аренды
    if (heartbeatTimer) clearInterval(heartbeatTimer)
    // Финальная детерминированная проверка владения аренды перед сохранением (fencing):
    // даже если workflow быстрый, один renew точно узнает, потеряна ли аренда.
    let finalRenewOk = true
    if (this.heartbeatIntervalMs > 0) {
      try {
        finalRenewOk = await this.runStorage.renewLease(runId, leaseToken, this.now(), this.leaseTtlMs)
      } catch {
        finalRenewOk = false
      }
    }
    if (!leaseAlive || !finalRenewOk) {
      // Аренда потеряна: результат НЕ сохраняем (другой исполнитель мог перехватить run).
      return { outcome: 'skipped-claim', runId, reason: 'lease lost during execution (heartbeat failed)' }
    }
    const saved = await this.finishClaim(
      claimedRun,
      leaseToken,
      executed.status,
      executed.output,
      executed.error,
      executed.steps,
    )

    if (!saved) {
      // completeRun отклонил: аренда истекла или run перехвачен другим.
      // НЕ перезаписываем результат — fencing. Повторная доставка обработает run.
      return { outcome: 'skipped-claim', runId, reason: 'completeRun rejected: stale or expired lease' }
    }

    return { outcome: 'completed', runId, status: executed.status }
  }

  /**
   * Завершить захваченный run: fenced completeRun + сохранение шагов.
   * Шаги сохраняются только если completeRun принял результат (мы — владелец аренды,
   * run стал терминальным, повторный захват невозможен).
   */
  private async finishClaim(
    claimedRun: WorkflowRun,
    leaseToken: string,
    status: WorkflowStatus,
    output: unknown,
    error: ErrorInfo | undefined,
    steps?: WorkflowRun['steps'],
  ): Promise<boolean> {
    const now = this.now()
    let saved = false
    try {
      saved = await this.runStorage.completeRun(claimedRun.id, leaseToken, now, status, output, error)
    } catch {
      return false
    }
    if (!saved) return false

    // Run теперь терминальный — никто не сможет его re-claim, поэтому
    // запись шагов (диагностика) безопасна.
    if (steps && steps.length > 0) {
      try {
        await this.runStorage.updateRun(claimedRun.id, { steps })
      } catch {
        // Шаги — диагностические данные; их потеря не меняет терминальный статус.
      }
    }
    return true
  }
}