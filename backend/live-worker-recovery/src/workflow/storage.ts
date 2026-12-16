import type {
  WorkflowDefinition,
  CreateWorkflowRequest,
  UpdateWorkflowRequest,
  WorkflowListItem,
  WorkflowRun,
  OutboxRecord,
  WorkflowStatus,
  ErrorInfo,
  IdempotencyRecord,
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

/** Терминальные статусы run: после них результат (status/output/error/finishedAt) защищён от перезаписи. */
export const TERMINAL_RUN_STATUSES: ReadonlySet<string> = new Set([
  'completed',
  'failed',
  'cancelled',
])

export interface WorkflowStorage {
  /** Получить все опредества workflow (списком без узлов и соединений) */
  list(): Promise<WorkflowListItem[]>

  /** Получить опредество по ID или undefined, если не найдено */
  getById(id: string): Promise<WorkflowDefinition | undefined>

  /** Создать новое опредество. Генерирует id, version=1, временные отметки. */
  create(request: CreateWorkflowRequest): Promise<WorkflowDefinition>

  /** Обновить существующее опредество. */
  update(id: string, request: UpdateWorkflowRequest): Promise<WorkflowDefinition | undefined>
}

/**
 * Интерфейс хранилища запусков workflow.
 */
export interface RunStorage {
  /** Создать новый запуск workflow. Генерирует id, статус 'queued', временные отметки. */
  create(data: { workflowId: string; workflowVersion: number; workflowDefinitionSnapshot?: WorkflowDefinition; input?: unknown }): Promise<WorkflowRun>

  /** Получить запуск по ID или undefined, если не найдено */
  getById(id: string): Promise<WorkflowRun | undefined>

  /** Получить все запуски конкретного workflow */
  listByWorkflow(workflowId: string): Promise<WorkflowRun[]>

  /** Обновить запуск (статус, шаги, результат, ошибка). */
  updateRun(id: string, updates: Partial<WorkflowRun>): Promise<WorkflowRun | undefined>

  /**
   * Найти запись идемпотентности по ключу.
   * Возвращает undefined, если ключ не зарегистрирован.
   */
  findIdempotencyKey(key: string): Promise<IdempotencyRecord | undefined>

  /**
   * Атомарно зарезервировать idempotency key, создать связанный run.
   *
   * Возвращает { created: true, run } если ключ новый и run создан,
   * либо { created: false, record } если ключ уже существует (run не создаётся).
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
    }
  ): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }>

  /**
   * Атомарно зарезервировать idempotency key, создать связанный run и запись outbox.
   *
   * Параметры в порядке: key, requestHash, runData, outboxPayload.
   * Возвращает { created: true, run, outboxId } если ключ новый,
   * либо { created: false, record } если ключ уже существует.
   *
   * D1-реализация выполняет создание run, ключа и outbox в одной
   * batch()/транзакции; in-memory — в одном синхронном участке.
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
   * ttlMs — время жизни аренды в миллисекундах от now.
   */
  claimRun(runId: string, leaseToken: string, ttlMs: number): Promise<{ ok: true; run: WorkflowRun } | { ok: false }>

  /**
   * Условно сохранить результат выполнения run.
   *
   * Сохраняет только если:
   * - run с таким id существует,
   * - статус run равен 'running',
   * - lease_token совпадает с переданным,
   * - аренда ещё действует: lease_until >= now (строгая семантика аренды).
   *
   * now — текущее время в формате ISO 8601 UTC.
   */
  completeRun(runId: string, leaseToken: string, now: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean>

  /**
   * Атомарно продлить аренду run (heartbeat).
   * Требуется для фонового исполнения (отдельный этап).
   */
  renewLease(runId: string, leaseToken: string, now: string, ttlMs: number): Promise<boolean>

  /**
   * Найти run со статусом 'running' и истёкшей арендой (lease_until < now).
   * Ограничено limit. Используется recovery-сканером.
   */
  listExpiredLeaseRuns(now: string, limit: number): Promise<WorkflowRun[]>

  /**
   * Зависшие queued runs с опубликованным outbox старше minAgeMs,
   * не отмеченные recovery в пределах cooldownMs.
   */
  listStaleQueuedRuns(now: string, minAgeMs: number, cooldownMs: number, limit: number): Promise<WorkflowRun[]>

  /** Атомарная отметка queued run для recovery (защита от гонок cron). */
  markQueuedRunRecovery(runId: string, now: string, cooldownMs: number): Promise<boolean>

  /**
   * Атомарно перевести run с истёкшей арендой в 'failed', если попытки
   * исчерпаны (attempt >= max_attempts).
   */
  failExpiredRunIfExhausted(runId: string, now: string): Promise<boolean>

  /**
   * Идемпотентно создать запись outbox по dedupe_key.
   * Возвращает true, если запись создана; false, если запись с таким
   * dedupe_key уже существует.
   */
  createOutboxRecordIfAbsent(dedupeKey: string, runId: string, payload: unknown): Promise<boolean>
}

/**
 * In-memory реализация RunStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 */
class InMemoryRunStorage implements RunStorage {
  private runs = new Map<string, WorkflowRun>()
  private outbox = new Map<string, OutboxRecord>()
  private idempotencyKeys = new Map<string, IdempotencyRecord>()

  async create(data) {
    const now = new Date().toISOString()
    const run: WorkflowRun = {
      id: 'run_' + crypto.randomUUID(),
      workflowId: data.workflowId,
      workflowVersion: data.workflowVersion,
      workflowDefinitionSnapshot: data.workflowDefinitionSnapshot,
      input: data.input,
      status: 'queued',
      createdAt: now,
      attempt: 0,
      maxAttempts: 5,
      steps: [],
    }
    this.runs.set(run.id, run)
    return run
  }

  async getById(id) {
    return this.runs.get(id)
  }

  async listByWorkflow(workflowId) {
    return Array.from(this.runs.values()).filter(r => r.workflowId === workflowId)
  }

  async updateRun(id, updates) {
    const existing = this.runs.get(id)
    if (!existing) return undefined
    const updated: WorkflowRun = { ...existing, ...updates }
    this.runs.set(id, updated)
    return updated
  }

  async findIdempotencyKey(key) {
    return this.idempotencyKeys.get(key)
  }

  async createRunWithIdempotencyKey(key: string, requestHash: string, runData: { workflowId: string; workflowVersion: number; workflowDefinitionSnapshot?: WorkflowDefinition; input?: unknown }): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }> {
    const existing = this.idempotencyKeys.get(key)
    if (existing) {
      return { created: false, record: existing }
    }
    const run = await this.create(runData)
    const record: IdempotencyRecord = {
      key,
      runId: run.id,
      workflowId: run.workflowId,
      requestHash,
      createdAt: run.createdAt,
    }
    this.idempotencyKeys.set(key, record)
    return { created: true, run }
  }

  async createRunWithOutbox(key: string, requestHash: string, runData: { workflowId: string; workflowVersion: number; workflowDefinitionSnapshot?: WorkflowDefinition; input?: unknown }, outboxPayload: unknown): Promise<{ created: true; run: WorkflowRun; outboxId: string } | { created: false; record: IdempotencyRecord }> {
    const existing = this.idempotencyKeys.get(key)
    if (existing) {
      return { created: false, record: existing }
    }
    const run = await this.create(runData)
    const outboxId = 'outbox_' + crypto.randomUUID()
    const now = new Date().toISOString()
    const record: OutboxRecord = {
      id: outboxId,
      runId: run.id,
      payload: JSON.stringify(outboxPayload),
      published: false,
      createdAt: now,
      publishAttempts: 0,
    }
    this.outbox.set(outboxId, record)
    const idemRecord: IdempotencyRecord = {
      key,
      runId: run.id,
      workflowId: run.workflowId,
      requestHash,
      createdAt: now,
    }
    this.idempotencyKeys.set(key, idemRecord)
    return { created: true, run, outboxId }
  }

  async listUnpublishedOutbox(limit) {
    return Array.from(this.outbox.values())
      .filter(r => !r.published)
      .slice(0, limit)
  }

  async incrementPublishAttempts(id) {
    const rec = this.outbox.get(id)
    if (rec) {
      rec.publishAttempts = (rec.publishAttempts || 0) + 1
      this.outbox.set(id, rec)
    }
  }

  async markOutboxPublished(id) {
    const rec = this.outbox.get(id)
    if (!rec || rec.published) return false
    rec.published = true
    rec.publishedAt = new Date().toISOString()
    rec.dedupeKey = null
    this.outbox.set(id, rec)
    return true
  }

  async claimRun(runId: string, leaseToken: string, ttlMs: number): Promise<{ ok: true; run: WorkflowRun } | { ok: false }> {
    const run = this.runs.get(runId)
    if (!run) return { ok: false }

    const now = new Date().toISOString()
    const leaseUntilMs = run.leaseUntil ? new Date(run.leaseUntil).getTime() : 0
    const nowMs = new Date(now).getTime()

    if (run.status !== 'queued' && !(run.status === 'running' && leaseUntilMs < nowMs)) {
      return { ok: false }
    }
    if (run.attempt !== undefined && run.attempt >= (run.maxAttempts ?? 5)) {
      return { ok: false }
    }

    const leaseUntil = new Date(nowMs + ttlMs).toISOString()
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

  async completeRun(runId: string, leaseToken: string, now: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) return false
    if (run.status !== 'running') return false
    if (run.leaseToken !== leaseToken) return false
    if (run.leaseUntil && new Date(run.leaseUntil).getTime() <= new Date(now).getTime()) return false

    const updated: WorkflowRun = {
      ...run,
      status,
      output,
      error,
      finishedAt: now,
    }
    this.runs.set(runId, updated)
    return true
  }

  async updateRunWithLease(runId: string, leaseToken: string, updates: Partial<Pick<WorkflowRun, 'output' | 'error' | 'steps' | 'startedAt' | 'finishedAt' | 'attempt' | 'maxAttempts' | 'status'>>): Promise<{ ok: true; run: WorkflowRun } | { ok: false }> {
    const run = this.runs.get(runId)
    if (!run) return { ok: false }
    if (run.leaseToken !== leaseToken) return { ok: false }
    if (run.leaseUntil && new Date(run.leaseUntil).getTime() <= Date.now()) return { ok: false }
    if (run.status !== 'running') return { ok: false }
    if (updates.status && ['completed', 'failed', 'cancelled'].includes(updates.status)) return { ok: false }
    const updated: WorkflowRun = { ...run, ...updates }
    this.runs.set(runId, updated)
    return { ok: true, run: updated }
  }

  async renewLease(runId: string, leaseToken: string, now: string, ttlMs: number): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) return false
    if (
      run.status !== 'running' ||
      run.leaseToken !== leaseToken ||
      run.leaseUntil === undefined ||
      new Date(run.leaseUntil).getTime() <= new Date(now).getTime()
    ) {
      return false
    }
    const leaseUntil = new Date(new Date(now).getTime() + ttlMs).toISOString()
    this.runs.set(runId, { ...run, leaseUntil })
    return true
  }

  async listExpiredLeaseRuns(now: string, limit: number): Promise<WorkflowRun[]> {
    const nowMs = new Date(now).getTime()
    return Array.from(this.runs.values())
      .filter((r) => r.status === 'running' && r.leaseUntil !== undefined && new Date(r.leaseUntil).getTime() < nowMs)
      .slice(0, limit)
  }

  /**
   * Найти зависшие queued runs: outbox уже опубликован (сообщение ушло в Queue),
   * но run старше minAgeMs и ещё не помечен recovery (или cooldown истёк).
   */
  async listStaleQueuedRuns(now: string, minAgeMs: number, cooldownMs: number, limit: number): Promise<WorkflowRun[]> {
    const nowMs = new Date(now).getTime()
    const ageCutoff = new Date(nowMs - minAgeMs).toISOString()
    const cooldownCutoff = new Date(nowMs - cooldownMs).toISOString()
    const publishedRunIds = new Set(
      Array.from(this.outbox.values()).filter((o) => o.published).map((o) => o.runId),
    )
    return Array.from(this.runs.values())
      .filter((r) =>
        r.status === 'queued' &&
        r.createdAt < ageCutoff &&
        publishedRunIds.has(r.id) &&
        (r.lastQueuedRecoveryAt === undefined || r.lastQueuedRecoveryAt < cooldownCutoff),
      )
      .slice(0, limit)
  }

  /**
   * Атомарно отметить queued run как взятый в recovery (защита от конкурентных cron).
   * Возвращает true, если отметка установлена этим вызовом.
   */
  async markQueuedRunRecovery(runId: string, now: string, cooldownMs: number): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run || run.status !== 'queued') return false
    const cooldownCutoff = new Date(new Date(now).getTime() - cooldownMs).toISOString()
    if (run.lastQueuedRecoveryAt !== undefined && run.lastQueuedRecoveryAt >= cooldownCutoff) return false
    run.lastQueuedRecoveryAt = now
    return true
  }

  async failExpiredRunIfExhausted(runId: string, now: string): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) return false
    if (
      run.status === 'running' &&
      run.leaseUntil !== undefined &&
      new Date(run.leaseUntil).getTime() <= new Date(now).getTime() &&
      (run.attempt ?? 0) >= (run.maxAttempts ?? 5)
    ) {
      this.runs.set(runId, { ...run, status: 'failed', finishedAt: now })
      return true
    }
    return false
  }

  async createOutboxRecordIfAbsent(dedupeKey: string, runId: string, payload: unknown): Promise<boolean> {
    for (const rec of this.outbox.values()) {
      if (rec.dedupeKey === dedupeKey) return false
    }
    const id = 'outbox_' + crypto.randomUUID()
    const record: OutboxRecord = {
      id,
      runId,
      payload: JSON.stringify(payload),
      published: false,
      createdAt: new Date().toISOString(),
      publishAttempts: 0,
      dedupeKey,
    }
    this.outbox.set(id, record)
    return true
  }
}

export { InMemoryRunStorage }
