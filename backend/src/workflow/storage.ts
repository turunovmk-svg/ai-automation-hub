/**
 * Workflow Engine — интерфейс хранилища определений workflow.
 * Реализация на этом этапе: in-memory Map.
 * Данные теряются при перезапуске Worker — это документированное ограничение.
 * Интерфейс отделяет логику хранения от HTTP-обработчиков,
 * чтобы позже заменить на D1 без переписывания endpoint.
 */

import type {
  WorkflowDefinition,
  CreateWorkflowRequest,
  UpdateWorkflowRequest,
  WorkflowListItem,
  WorkflowRun,
  OutboxRecord,
  WorkflowStatus,
  ErrorInfo,
} from './types'

/**
 * Сигнализирует о конфликте версий при обновлении workflow (optimistic concurrency).
 * D1-реализация бросает его, когда запись изменилась между чтением и записью.
 * InMemory-реализация не бросает (однопоточная Map).
 */
export class WorkflowConflictError extends Error {
  constructor(
    public readonly workflowId: string,
    public readonly expectedVersion: number,
    public readonly actualVersion: number
  ) {
    super(
      `Workflow "${workflowId}" was modified concurrently: expected version ${expectedVersion}, current version ${actualVersion}`
    )
    this.name = 'WorkflowConflictError'
  }
}

export interface WorkflowStorage {
  /** Получить все определения workflow (списком без узлов и соединений) */
  list(ownerId?: string): Promise<WorkflowListItem[]>

  /** Получить определение по ID или undefined, если не найдено */
  getById(id: string, ownerId?: string): Promise<WorkflowDefinition | undefined>

  /** Создать новое определение. Генерирует id, version=1, временные отметки. */
  create(request: CreateWorkflowRequest, ownerId?: string): Promise<WorkflowDefinition>

  /** Обновить существующее определение.
   * Увеличивает version на 1, обновляет updatedAt.
   * Не позволяет изменить id или createdAt.
   * Возвращает undefined, если определение не найдено.
   * Реализации с постоянным хранилищем могут бросать WorkflowConflictError,
   * если запись изменилась между чтением и записью (optimistic concurrency).
   */
  update(id: string, request: UpdateWorkflowRequest, ownerId?: string): Promise<WorkflowDefinition | undefined>
}

/**
 * Интерфейс хранилища запусков workflow.
 * Данные теряются при перезапуске Worker — документированное ограничение.
 */
export interface RunStorage {
  /** Создать новый запуск workflow. Генерирует id, статус 'queued', временные отметки. */
  create(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
    ownerId?: string
  }): Promise<WorkflowRun>

  /** Получить запуск по ID или undefined, если не найден */
  getById(id: string, ownerId?: string): Promise<WorkflowRun | undefined>

  /** Получить все запуски конкретного workflow */
  listByWorkflow(workflowId: string, ownerId?: string): Promise<WorkflowRun[]>

  /** Обновить запуск (статус, шаги, результат, ошибка). */
  updateRun(id: string, updates: Partial<WorkflowRun>, ownerId?: string): Promise<WorkflowRun | undefined>

  /**
   * Найти запись идемпотентности по ключу.
   * Возвращает undefined, если ключ не зарегистрирован.
   */
  findIdempotencyKey(key: string, ownerId?: string): Promise<IdempotencyRecord | undefined>

  /**
   * Атомарно зарезервировать idempotency key, создать связанный run.
   *
   * Возвращает { created: true, run } если ключ новый и run создан,
   * либо { created: false, record } если ключ уже существует (run не создаётся).
   *
   * D1-реализация выполняет резервирование ключа и создание run в одной
   * batch()/транзакции; in-memory — в одном синхронном участке.
   */
  createRunWithIdempotencyKey(
    key: string,
    requestHash: string,
    runData: {
      workflowId: string
      workflowVersion: number
      workflowDefinitionSnapshot?: WorkflowDefinition
      input?: unknown
      attempt?: number
      maxAttempts?: number
      ownerId?: string
    }
  ): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }>

  /**
   * Атомарно зарезервировать idempotency key, создать связанный run и запись outbox.
   *
   * Возвращает { created: true, run, outboxId } если ключ новый и run создан,
   * либо { created: false, record } если ключ уже существует (run и outbox не создаются).
   *
   * D1-реализация выполняет создание run, ключа и outbox в одной
   * batch()/транзакции; in-memory — в одном синхронном участке.
   *
   * Не отправляет сообщение в Queue — только подготавливает запись outbox
   * для будущего фонового исполнителя (Этап B).
   */
  createRunWithOutbox(
    key: string,
    requestHash: string,
    runData: {
      workflowId: string
      workflowVersion: number
      workflowDefinitionSnapshot?: WorkflowDefinition
      input?: unknown
      attempt?: number
      maxAttempts?: number
      ownerId?: string
    },
    outboxPayload: unknown
  ): Promise<{ created: true; run: WorkflowRun; outboxId: string } | { created: false; record: IdempotencyRecord }>

  /** Получить неопубликованные записи outbox с ограничением по количеству. */
  listUnpublishedOutbox(limit: number): Promise<OutboxRecord[]>

  /** Увеличить счётчик попыток публикации для записи outbox. */
  incrementPublishAttempts(id: string): Promise<void>

  /**
   * Условно пометить запись outbox как опубликованную.
   * Возвращает true если запись была найдена, была неопубликованной и была обновлена.
   * Возвращает false если запись не найдена или уже опубликована.
   */
  markOutboxPublished(id: string): Promise<boolean>

  /**
   * Атомарно перехватить run в аренду для выполнения.
   *
   * Захват возможен только если:
   * - run имеет статус 'queued', ИЛИ
   * - статус 'running' с истёкшей арендой (lease_until < now), И
   * - attempt < max_attempts.
   *
   * При успешном захвате устанавливает:
   * - status = 'running'
   * - lease_token = leaseToken
   * - lease_until = leaseUntil
   * - attempt = attempt + 1
   * - started_at = now (если ещё не установлен)
   *
   * Возвращает { ok: true, run } при успешном захвате,
   * либо { ok: false } если захват невозможен.
   */
  claimRun(runId: string, leaseToken: string, now: string, leaseUntil: string): Promise<{ ok: true; run: WorkflowRun } | { ok: false }>

  /**
   * Условно сохранить результат выполнения run.
   *
   * Сохраняет только если:
   * - run с таким id существует,
   * - статус run равен 'running',
   * - lease_token совпадает с переданным.
   *
   * При успехе устанавливает статус, output/error, finished_at.
   * Возвращает true при успешном сохранении, false в противном случае.
   */
  completeRun(runId: string, leaseToken: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean>
}

/** Запись идемпотентности: связь ключа с run и отпечатком запроса. */
export interface IdempotencyRecord {
  key: string
  ownerId?: string
  runId: string
  workflowId: string
  requestHash: string
  createdAt: string
}

/**
 * In-memory реализация RunStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 * Не претендует на долговременное хранение.
 */
export class InMemoryRunStorage implements RunStorage {
  private runs = new Map<string, WorkflowRun>()
  private runOwners = new Map<string, string | undefined>()
  private idempotencyKeys = new Map<string, IdempotencyRecord>()
  private outbox = new Map<string, OutboxRecord>()

  async create(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
    ownerId?: string
  }): Promise<WorkflowRun> {
    const run = this.buildRun(runData)
    this.runs.set(run.id, run)
    this.runOwners.set(run.id, runData.ownerId)
    return run
  }

  /**
   * Синхронное построение объекта run.
   * Вынесено отдельно, чтобы createRunWithIdempotencyKey мог выполнить
   * создание run и запись ключа БЕЗ await между ними (одна синхронная секция).
   */
  private buildRun(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
    attempt?: number
    maxAttempts?: number
    ownerId?: string
  }): WorkflowRun {
    const now = new Date().toISOString()
    const id = `run_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`

    // Глубокая копия снимка определения, чтобы защитить от мутации
    // исходного объекта workflow после создания запуска.
    const snapshot = runData.workflowDefinitionSnapshot
      ? JSON.parse(JSON.stringify(runData.workflowDefinitionSnapshot))
      : undefined

    return {
      id,
      workflowId: runData.workflowId,
      workflowVersion: runData.workflowVersion,
      workflowDefinitionSnapshot: snapshot,
      status: 'queued',
      input: runData.input,
      steps: [],
      createdAt: now,
      attempt: runData.attempt ?? 0,
      maxAttempts: runData.maxAttempts ?? 5,
    }
  }

  async getById(id: string, ownerId?: string): Promise<WorkflowRun | undefined> {
    if (ownerId !== undefined && this.runOwners.get(id) !== ownerId) return undefined
    return this.runs.get(id)
  }

  async listByWorkflow(workflowId: string, ownerId?: string): Promise<WorkflowRun[]> {
    return Array.from(this.runs.values()).filter(
      (r) => r.workflowId === workflowId && (ownerId === undefined || this.runOwners.get(r.id) === ownerId)
    )
  }

  async updateRun(id: string, updates: Partial<WorkflowRun>, ownerId?: string): Promise<WorkflowRun | undefined> {
    if (ownerId !== undefined && this.runOwners.get(id) !== ownerId) return undefined
    const existing = this.runs.get(id)
    if (!existing) return undefined
    // Once a run has a lease, every mutation must present that exact token.
    if (existing.leaseToken && updates.leaseToken !== existing.leaseToken) return undefined
    const updated: WorkflowRun = { ...existing, ...updates }
    this.runs.set(id, updated)
    return updated
  }

  async findIdempotencyKey(key: string, ownerId?: string): Promise<IdempotencyRecord | undefined> {
    const record = this.idempotencyKeys.get(`${ownerId ?? ''}:${key}`)
    return record && (ownerId === undefined || record.ownerId === ownerId) ? record : undefined
  }

  async createRunWithIdempotencyKey(
    key: string,
    requestHash: string,
    runData: {
      workflowId: string
      workflowVersion: number
      workflowDefinitionSnapshot?: WorkflowDefinition
      input?: unknown
      attempt?: number
      maxAttempts?: number
      ownerId?: string
    }
  ): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }> {
    // Атомарность: между проверкой ключа и его записью нет await —
    // вся операция выполняется в одном синхронном участке, поэтому
    // два "конкурентных" вызова в одном isolate не могут вклиниться.
    const scopedKey = `${runData.ownerId ?? ''}:${key}`
    const existing = this.idempotencyKeys.get(scopedKey)
    if (existing) {
      return { created: false, record: existing }
    }
    const run = this.buildRun(runData)
    this.runs.set(run.id, run)
    this.runOwners.set(run.id, runData.ownerId)
    const record: IdempotencyRecord = {
      key,
      ownerId: runData.ownerId,
      runId: run.id,
      workflowId: run.workflowId,
      requestHash,
      createdAt: run.createdAt,
    }
    this.idempotencyKeys.set(scopedKey, record)
    return { created: true, run }
  }

  async createRunWithOutbox(
    key: string,
    requestHash: string,
    runData: {
      workflowId: string
      workflowVersion: number
      workflowDefinitionSnapshot?: WorkflowDefinition
      input?: unknown
      attempt?: number
      maxAttempts?: number
      ownerId?: string
    },
    outboxPayload: unknown
  ): Promise<{ created: true; run: WorkflowRun; outboxId: string } | { created: false; record: IdempotencyRecord }> {
    // Атомарность: между проверкой ключа и его записью нет await —
    // вся операция выполняется в одном синхронном участке, поэтому
    // два "конкурентных" вызова в одном isolate не могут вклиниться.
    const scopedKey = `${runData.ownerId ?? ''}:${key}`
    const existing = this.idempotencyKeys.get(scopedKey)
    if (existing) return { created: false, record: existing }
    const run = this.buildRun(runData)
    this.runs.set(run.id, run)
    this.runOwners.set(run.id, runData.ownerId)

    const outboxId = `box_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`
    const outboxRecord: OutboxRecord = {
      id: outboxId,
      runId: run.id,
      payload: outboxPayload && typeof outboxPayload === 'object' && !Array.isArray(outboxPayload) ? { ...(outboxPayload as Record<string, unknown>), runId: run.id } : { runId: run.id },
      published: false,
      createdAt: run.createdAt,
      publishAttempts: 0,
    }
    this.outbox.set(outboxId, outboxRecord)

    const record: IdempotencyRecord = {
      key,
      ownerId: runData.ownerId,
      runId: run.id,
      workflowId: run.workflowId,
      requestHash,
      createdAt: run.createdAt,
    }
    this.idempotencyKeys.set(scopedKey, record)
    return {
      created: true,
      run: {
        ...run,
        attempt: runData.attempt ?? 0,
        maxAttempts: runData.maxAttempts ?? 5,
      },
      outboxId,
    }
  }

  async listUnpublishedOutbox(limit: number): Promise<OutboxRecord[]> {
    const unpublished = Array.from(this.outbox.values()).filter((r) => !r.published)
    return unpublished.slice(0, limit)
  }

  async incrementPublishAttempts(id: string): Promise<void> {
    const record = this.outbox.get(id)
    if (record) {
      record.publishAttempts += 1
      this.outbox.set(id, record)
    }
  }

  async markOutboxPublished(id: string): Promise<boolean> {
    const record = this.outbox.get(id)
    if (!record || record.published) {
      return false
    }
    record.published = true
    record.publishedAt = new Date().toISOString()
    this.outbox.set(id, record)
    return true
  }

  async claimRun(runId: string, leaseToken: string, now: string, leaseUntil: string): Promise<{ ok: true; run: WorkflowRun } | { ok: false }> {
    const run = this.runs.get(runId)
    if (!run) {
      return { ok: false }
    }

    // Проверяем условия захвата:
    // - статус 'queued', ИЛИ
    // - статус 'running' с истёкшей арендой, И
    // - attempt < max_attempts
    const isRunningWithExpiredLease = run.status === 'running' && run.leaseUntil !== undefined && run.leaseUntil < now
    const canClaim =
      (run.status === 'queued' || isRunningWithExpiredLease) &&
      run.attempt! < (run.maxAttempts ?? 5)

    if (!canClaim) {
      // Do not terminalize an actively leased run just because a duplicate
      // delivery observes an exhausted attempt budget. Recovery is eligible
      // only for queued runs or running runs whose lease has expired.
      const eligibleForRecovery = run.status === 'queued' || isRunningWithExpiredLease
      if (eligibleForRecovery && run.attempt! >= (run.maxAttempts ?? 5)) {
        const failed: WorkflowRun = {
          ...run,
          status: 'failed',
          error: {
            code: 'MAX_ATTEMPTS_EXHAUSTED',
            message: 'Workflow run exhausted its retry budget before recovery.',
            retryable: false,
          },
          finishedAt: now,
          leaseToken: undefined,
          leaseUntil: undefined,
        }
        this.runs.set(runId, failed)
      }
      return { ok: false }
    }

    const updated: WorkflowRun = {
      ...run,
      status: 'running',
      leaseToken,
      leaseUntil,
      attempt: (run.attempt ?? 0) + 1,
      startedAt: run.startedAt ?? now,
    }

    this.runs.set(runId, updated)
    return { ok: true, run: updated }
  }

  async completeRun(runId: string, leaseToken: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) {
      return false
    }

    // Проверяем: статус должен быть 'running', а lease_token должен совпадать
    if (run.status !== 'running' || run.leaseToken !== leaseToken) {
      return false
    }

    const updated: WorkflowRun = {
      ...run,
      status,
      output,
      error,
      finishedAt: new Date().toISOString(),
      leaseToken: undefined,
      leaseUntil: undefined,
    }

    this.runs.set(runId, updated)
    return true
  }
}

/**
 * In-memory реализация WorkflowStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 * Не претендует на долговременное хранение.
 */
export class InMemoryWorkflowStorage implements WorkflowStorage {
  private workflows = new Map<string, WorkflowDefinition>()
  private workflowOwners = new Map<string, string | undefined>()

  async list(ownerId?: string): Promise<WorkflowListItem[]> {
    return Array.from(this.workflows.values()).filter(w => ownerId === undefined || this.workflowOwners.get(w.id) === ownerId).map((w) => ({
      id: w.id,
      name: w.name,
      version: w.version,
      createdAt: w.createdAt,
      updatedAt: w.updatedAt,
    }))
  }

  async getById(id: string, ownerId?: string): Promise<WorkflowDefinition | undefined> {
    if (ownerId !== undefined && this.workflowOwners.get(id) !== ownerId) return undefined
    return this.workflows.get(id)
  }

  async create(request: CreateWorkflowRequest, ownerId?: string): Promise<WorkflowDefinition> {
    const now = new Date().toISOString()
    const id = `wf_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`

    const definition: WorkflowDefinition = {
      id,
      name: request.name,
      version: 1,
      nodes: request.nodes,
      connections: request.connections,
      createdAt: now,
      updatedAt: now,
    }

    this.workflows.set(id, definition)
    this.workflowOwners.set(id, ownerId)
    return definition
  }

  async update(id: string, request: UpdateWorkflowRequest, ownerId?: string): Promise<WorkflowDefinition | undefined> {
    const existing = await this.getById(id, ownerId)
    if (!existing) {
      return undefined
    }

    const now = new Date().toISOString()
    const updated: WorkflowDefinition = {
      id: existing.id,
      name: request.name ?? existing.name,
      version: existing.version + 1,
      nodes: request.nodes ?? existing.nodes,
      connections: request.connections ?? existing.connections,
      createdAt: existing.createdAt,
      updatedAt: now,
    }

    this.workflows.set(id, updated)
    return updated
  }
}
