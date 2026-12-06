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
  list(): Promise<WorkflowListItem[]>

  /** Получить определение по ID или undefined, если не найдено */
  getById(id: string): Promise<WorkflowDefinition | undefined>

  /** Создать новое определение. Генерирует id, version=1, временные отметки. */
  create(request: CreateWorkflowRequest): Promise<WorkflowDefinition>

  /** Обновить существующее определение.
   * Увеличивает version на 1, обновляет updatedAt.
   * Не позволяет изменить id или createdAt.
   * Возвращает undefined, если определение не найдено.
   * Реализации с постоянным хранилищем могут бросать WorkflowConflictError,
   * если запись изменилась между чтением и записью (optimistic concurrency).
   */
  update(id: string, request: UpdateWorkflowRequest): Promise<WorkflowDefinition | undefined>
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
    attempt?: number
    maxAttempts?: number
  }): Promise<WorkflowRun>

  /** Получить запуск по ID или undefined, если не найден */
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
   * - lease_token совпадает с переданным,
   * - аренда ещё действует: lease_until >= now (строгая семантика аренды).
   *
   * При успехе устанавливает статус, output/error, finished_at.
   * Возвращает true при успешном сохранении, false в противном случае.
   */
  completeRun(runId: string, leaseToken: string, now: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean>

  /**
   * Атомарно продлить аренду run (heartbeat).
   *
   * Продление разрешено ТОЛЬКО если:
   * - run существует,
   * - статус 'running' (терминальные — нет),
   * - lease_token совпадает с переданным,
   * - аренда ещё НЕ истекла: lease_until >= now.
   *
   * При успехе устанавливает lease_until = now + ttlMs.
   * Возвращает true при успешном продлении, false если владение потеряно
   * (неверный токен, истёкшая аренда, терминальный статус, run не найден).
   * Устаревший исполнитель после re-claim не может продлить аренду.
   */
  renewLease(runId: string, leaseToken: string, now: string, ttlMs: number): Promise<boolean>

  /**
   * Найти run со статусом 'running' и истёкшей арендой (lease_until < now).
   * Ограничено limit. Используется recovery-сканером.
   */
  listExpiredLeaseRuns(now: string, limit: number): Promise<WorkflowRun[]>

  /**
   * Атомарно перевести run с истёкшей арендой в 'failed', если попытки
   * исчерпаны (attempt >= max_attempts). Защищено: только status='running',
   * lease_until < now. Терминальные run не трогает.
   * Возвращает true, если run был переведён в failed.
   */
  failExpiredRunIfExhausted(runId: string, now: string): Promise<boolean>

  /**
   * Идемпотентно создать запись outbox по dedupe_key.
   * Возвращает true, если запись создана; false, если запись с таким
   * dedupe_key уже существует (INSERT ... ON CONFLICT DO NOTHING).
   * Позволяет recovery не плодить дубли сообщений.
   */
  createOutboxRecordIfAbsent(dedupeKey: string, runId: string, payload: unknown): Promise<boolean>

  /**
   * Атомарно отметить run как поставленный в recovery (last_recovery_at = now).
   *
   * Отметка ставится, если она ещё не стояла (last_recovery_at IS NULL) —
   * это даёт взаимное исключение между конкурентными recovery-сканерами:
   * ровно один из них получает true и продолжает постановку сообщения.
   *
   * Если передан olderThan (ISO-метка "отметка считается устаревшей, если
   * last_recovery_at <= olderThan"), отметка обновляется и в этом случае:
   * так открывается новое окно после истечения cooldown.
   *
   * Возвращает true, если отметка установлена/обновлена этим вызовом.
   */
  markRecoveryAt(runId: string, now: string, olderThan?: string): Promise<boolean>

  /**
   * Компенсация: снять отметку recovery (last_recovery_at = NULL).
   *
   * Снимается ТОЛЬКО отметка, равная markedAt (условный UPDATE):
   * если между отметкой и сбоем произошёл новый claim (он сбрасывает
   * last_recovery_at в NULL), чужая отметка не затрагивается.
   *
   * Возвращает true, если отметка была снята.
   */
  clearRecoveryAt(runId: string, markedAt: string): Promise<boolean>
}

/** Запись идемпотентности: связь ключа с run и отпечатком запроса. */
export interface IdempotencyRecord {
  key: string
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
const TERMINAL_RUN_STATUSES: ReadonlySet<string> = new Set(['completed', 'failed', 'cancelled'])
const GUARDED_UPDATE_FIELDS = ['status', 'output', 'error', 'finishedAt']

export class InMemoryRunStorage implements RunStorage {
  private runs = new Map<string, WorkflowRun>()
  private idempotencyKeys = new Map<string, IdempotencyRecord>()
  private outbox = new Map<string, OutboxRecord>()

  async create(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
    attempt?: number
    maxAttempts?: number
  }): Promise<WorkflowRun> {
    const run = this.buildRun(runData)
    this.runs.set(run.id, run)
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

  async getById(id: string): Promise<WorkflowRun | undefined> {
    return this.runs.get(id)
  }

  async listByWorkflow(workflowId: string): Promise<WorkflowRun[]> {
    return Array.from(this.runs.values()).filter(
      (r) => r.workflowId === workflowId
    )
  }

  async updateRun(id: string, updates: Partial<WorkflowRun>): Promise<WorkflowRun | undefined> {
    const existing = this.runs.get(id)
    if (!existing) {
      return undefined
    }
    // Terminal guard: у терминального run нельзя МЕНЯТЬ результат (status/output/error/finishedAt).
    // Повторная запись тех же значений (re-assert, например при replay идемпотентности) допустима.
    if (TERMINAL_RUN_STATUSES.has(existing.status)) {
      const changesTerminalState = GUARDED_UPDATE_FIELDS.some((f) => {
        const incoming = (updates as Record<string, unknown>)[f]
        if (incoming === undefined) return false
        const current = (existing as unknown as Record<string, unknown>)[f]
        return JSON.stringify(incoming) !== JSON.stringify(current)
      })
      if (changesTerminalState) {
        return undefined
      }
    }
    const updated: WorkflowRun = { ...existing, ...updates }
    this.runs.set(id, updated)
    return updated
  }

  async findIdempotencyKey(key: string): Promise<IdempotencyRecord | undefined> {
    return this.idempotencyKeys.get(key)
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
    }
  ): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }> {
    // Атомарность: между проверкой ключа и его записью нет await —
    // вся операция выполняется в одном синхронном участке, поэтому
    // два "конкурентных" вызова в одном isolate не могут вклиниться.
    const existing = this.idempotencyKeys.get(key)
    if (existing) {
      return { created: false, record: existing }
    }
    const run = this.buildRun(runData)
    this.runs.set(run.id, run)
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
    },
    outboxPayload: unknown
  ): Promise<{ created: true; run: WorkflowRun; outboxId: string } | { created: false; record: IdempotencyRecord }> {
    // Атомарность: между проверкой ключа и его записью нет await —
    // вся операция выполняется в одном синхронном участке, поэтому
    // два "конкурентных" вызова в одном isolate не могут вклиниться.
    const existing = this.idempotencyKeys.get(key)
    if (existing) {
      return { created: false, record: existing }
    }
    const run = this.buildRun(runData)
    this.runs.set(run.id, run)

    const outboxId = `box_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`
    const outboxRecord: OutboxRecord = {
      id: outboxId,
      runId: run.id,
      payload: outboxPayload,
      published: false,
      createdAt: run.createdAt,
      publishAttempts: 0,
    }
    this.outbox.set(outboxId, outboxRecord)

    const record: IdempotencyRecord = {
      key,
      runId: run.id,
      workflowId: run.workflowId,
      requestHash,
      createdAt: run.createdAt,
    }
    this.idempotencyKeys.set(key, record)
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
      // Исчерпание попыток переводит в failed ТОЛЬКО нетерминальный run —
      // completed/cancelled не перезаписываются.
      if (
        (run.status === 'queued' || run.status === 'running') &&
        run.attempt! >= (run.maxAttempts ?? 5)
      ) {
        run.status = 'failed'
        this.runs.set(runId, run)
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
      // Новое поколение аренды → прежняя отметка recovery больше не относится
      // к этому run: окно cooldown обнуляется (как в D1: last_recovery_at = NULL).
      lastRecoveryAt: undefined,
    }

    this.runs.set(runId, updated)
    return { ok: true, run: updated }
  }

  async completeRun(runId: string, leaseToken: string, now: string, status: WorkflowStatus, output?: unknown, error?: ErrorInfo): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) {
      return false
    }

    // Строгая семантика аренды: завершить может только текущий владелец
    // ДЕЙСТВУЮЩЕЙ аренды — статус 'running', совпадающий lease_token
    // и lease_until >= now.
    if (
      run.status !== 'running' ||
      run.leaseToken !== leaseToken ||
      run.leaseUntil === undefined ||
      run.leaseUntil < now
    ) {
      return false
    }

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

  async renewLease(runId: string, leaseToken: string, now: string, ttlMs: number): Promise<boolean> {
    // Синхронная проверка-изменение без await между ними — атомарно в одном isolate.
    const run = this.runs.get(runId)
    if (!run) return false
    if (
      run.status !== 'running' ||
      run.leaseToken !== leaseToken ||
      run.leaseUntil === undefined ||
      run.leaseUntil < now
    ) {
      return false
    }
    const leaseUntil = new Date(new Date(now).getTime() + ttlMs).toISOString()
    this.runs.set(runId, { ...run, leaseUntil })
    return true
  }

  async listExpiredLeaseRuns(now: string, limit: number): Promise<WorkflowRun[]> {
    return Array.from(this.runs.values())
      .filter((r) => r.status === 'running' && r.leaseUntil !== undefined && r.leaseUntil < now)
      .slice(0, limit)
  }

  async failExpiredRunIfExhausted(runId: string, now: string): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) return false
    if (
      run.status === 'running' &&
      run.leaseUntil !== undefined &&
      run.leaseUntil < now &&
      run.attempt! >= (run.maxAttempts ?? 5)
    ) {
      this.runs.set(runId, { ...run, status: 'failed', finishedAt: now })
      return true
    }
    return false
  }

  async createOutboxRecordIfAbsent(dedupeKey: string, runId: string, payload: unknown): Promise<boolean> {
    for (const rec of this.outbox.values()) {
      if ((rec as { dedupeKey?: string }).dedupeKey === dedupeKey) return false
    }
    const id = `box_${Date.now()}_${Math.random().toString(36).substring(2, 10)}`
    const record: OutboxRecord & { dedupeKey?: string } = {
      id,
      runId,
      payload,
      published: false,
      createdAt: new Date().toISOString(),
      publishAttempts: 0,
      dedupeKey,
    }
    this.outbox.set(id, record)
    return true
  }

  async markRecoveryAt(runId: string, now: string, olderThan?: string): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) return false
    if (run.lastRecoveryAt !== undefined) {
      // Отметка уже стоит: обновляем её только если она успела устареть
      // (истёкло окно cooldown). Иначе другой recovery выиграл гонку.
      if (olderThan === undefined) return false
      if (run.lastRecoveryAt > olderThan) return false
    }
    this.runs.set(runId, { ...run, lastRecoveryAt: now })
    return true
  }

  async clearRecoveryAt(runId: string, markedAt: string): Promise<boolean> {
    const run = this.runs.get(runId)
    if (!run) return false
    // Снимаем только СВОЮ отметку: если отметки нет или она принадлежит
    // другому вызову (новое поколение аренды) — не трогаем.
    if (run.lastRecoveryAt !== markedAt) return false
    const { lastRecoveryAt, ...rest } = run
    void lastRecoveryAt
    this.runs.set(runId, rest as WorkflowRun)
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

  async list(): Promise<WorkflowListItem[]> {
    return Array.from(this.workflows.values()).map((w) => ({
      id: w.id,
      name: w.name,
      version: w.version,
      createdAt: w.createdAt,
      updatedAt: w.updatedAt,
    }))
  }

  async getById(id: string): Promise<WorkflowDefinition | undefined> {
    return this.workflows.get(id)
  }

  async create(request: CreateWorkflowRequest): Promise<WorkflowDefinition> {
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
    return definition
  }

  async update(id: string, request: UpdateWorkflowRequest): Promise<WorkflowDefinition | undefined> {
    const existing = this.workflows.get(id)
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

