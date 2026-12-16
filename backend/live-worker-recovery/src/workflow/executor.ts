import type { WorkflowRun, WorkflowRunQueueMessage } from './types'
import { RunStorage } from './storage'

// Lease TTL из queue-consumer.ts: 300000 мс (5 минут)
// Heartbeat интервал: 1/3 от TTL = 100000 мс (~100 сек), чтобы успеть до истечения
const LEASE_TTL_MS = 300000
const HEARTBEAT_INTERVAL_MS = Math.floor(LEASE_TTL_MS / 3)

export class WorkflowExecutor {
  private heartbeatIntervalMs: number

  constructor(private storage: RunStorage, heartbeatIntervalMs?: number) {
    // По умолчанию 1/3 от TTL lease; для тестов можно передать меньшее значение
    this.heartbeatIntervalMs = heartbeatIntervalMs ?? HEARTBEAT_INTERVAL_MS
  }

  async execute(message: WorkflowRunQueueMessage): Promise<void> {
    const { runId } = message

    const run = await this.storage.getById(runId)
    if (!run) {
      console.error('executor.runNotFound', { runId })
      return
    }

    if (run.status !== 'running') {
      console.log('executor.notRunning', { runId, status: run.status })
      return
    }

    const leaseToken = run.leaseToken
    if (!leaseToken) {
      console.error('executor.noLeaseToken', { runId })
      return
    }

    // H1 + H2: состояние heartbeat
    let leaseLost = false
    let heartbeatTimer: ReturnType<typeof setInterval> | null = null
    let inFlightHeartbeat: Promise<void> | null = null
    let stopping = false

    const doHeartbeat = async (): Promise<void> => {
      if (leaseLost || stopping) return
      try {
        const now = new Date().toISOString()
        const renewed = await this.storage.renewLease(runId, leaseToken, now, LEASE_TTL_MS)
        if (!renewed) {
          // H1: lease потерян — помечаем, чтобы остановить новые шаги
          leaseLost = true
          console.error('executor.leaseLost', { runId })
        }
      } catch (err) {
        // H1: ошибка heartbeat — не можем подтвердить владение lease
        leaseLost = true
        console.error('executor.heartbeatError', { runId })
      }
    }

    const startHeartbeat = () => {
      heartbeatTimer = setInterval(() => {
        // H2: не допускаем параллельных вызовов renewLease
        if (inFlightHeartbeat || stopping) return
        inFlightHeartbeat = doHeartbeat().finally(() => {
          inFlightHeartbeat = null
        })
      }, this.heartbeatIntervalMs)
    }

    const stopHeartbeat = async (): Promise<void> => {
      stopping = true
      if (heartbeatTimer) {
        clearInterval(heartbeatTimer)
        heartbeatTimer = null
      }
      // H2: дождаться уже начатый heartbeat перед выходом
      if (inFlightHeartbeat) {
        try {
          await inFlightHeartbeat
        } catch {
          // ошибка уже обработана в doHeartbeat
        }
      }
    }

    startHeartbeat()
    // Немедленный heartbeat при старте — await'им его, чтобы leaseLost
    // был установлен до начала выполнения шагов (критично для H1)
    inFlightHeartbeat = doHeartbeat().finally(() => {
      inFlightHeartbeat = null
    })
    await inFlightHeartbeat
    inFlightHeartbeat = null

    if (leaseLost) {
      // Lease потерян до начала выполнения — не запускаем ни одного шага
      console.error('executor.abortedLeaseLost', { runId })
      await stopHeartbeat()
      return
    }

    try {
      const workflowDef = run.workflowDefinitionSnapshot
      if (!workflowDef) {
        throw new Error('No workflow definition snapshot')
      }

      const result = await this.executeWorkflow(workflowDef, run.input, () => leaseLost)

      if (leaseLost) {
        // H1: после потери lease НЕ вызываем completeRun —
        // fencing отклонил бы его, но мы не пытаемся перезаписать чужой run.
        // Run уйдёт в recovery через listExpiredLeaseRuns.
        console.error('executor.abortedLeaseLost', { runId })
        return
      }

      const now = new Date().toISOString()
      const completed = await this.storage.completeRun(runId, leaseToken, now, 'completed', result)
      if (!completed) {
        // Гонка: lease истёк между последним heartbeat и completeRun
        console.error('executor.completeRunRejected', { runId })
      }
    } catch (error) {
      if (leaseLost) {
        // H1: при потере lease не помечаем failed через completeRun —
        // операция fenced и отклонит, run уйдёт в recovery
        console.error('executor.abortedLeaseLost', { runId })
        return
      }
      const now = new Date().toISOString()
      await this.storage.completeRun(runId, leaseToken, now, 'failed', undefined, {
        code: error instanceof Error ? error.constructor.name : 'Error',
        message: error instanceof Error ? error.message : String(error),
        retryable: false,
      })
    } finally {
      // H2: гарантированная очистка таймера + ожидание in-flight heartbeat
      await stopHeartbeat()
    }
  }

  private async executeWorkflow(workflowDef: any, input: any, isLeaseLost: () => boolean): Promise<any> {
    const steps = workflowDef.steps || []
    const results: any[] = []

    for (const step of steps) {
      // H1: если lease потерян — не запускаем следующие шаги.
      // Уже начатый шаг мог выполнить side effect — это at-least-once,
      // отмена начатого внешнего вызова не гарантируется.
      if (isLeaseLost()) {
        console.error('executor.stepSkippedLeaseLost', { stepId: step.id })
        break
      }
      const stepResult = await this.executeStep(step, input, results)
      results.push(stepResult)
    }

    return { results, steps: results.length, aborted: isLeaseLost() }
  }

  private async executeStep(step: any, input: any, previousResults: any[]): Promise<any> {
    // Простой шаг без внешних side effects — просто возвращает результат
    return {
      stepId: step.id,
      stepType: step.type,
      status: 'completed',
      output: { processed: true, input, stepId: step.id },
      completedAt: new Date().toISOString(),
    }
  }
}
