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

  async update(
    id: string,
    request: UpdateWorkflowRequest
  ): Promise<WorkflowDefinition | undefined> {
    const existing = this.workflows.get(id)
    if (!existing) {
      return undefined
    }

    const now = new Date().toISOString()
    const updated: WorkflowDefinition = {
      id: existing.id, // не меняется
      name: request.name ?? existing.name,
      version: existing.version + 1, // увеличиваем версию
      nodes: request.nodes ?? existing.nodes,
      connections: request.connections ?? existing.connections,
      createdAt: existing.createdAt, // не меняется
      updatedAt: now,
    }

    this.workflows.set(id, updated)
    return updated
  }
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
   * Атомарно зарезервировать idempotency key и создать связанный run.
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
    }
  ): Promise<{ created: true; run: WorkflowRun } | { created: false; record: IdempotencyRecord }>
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
export class InMemoryRunStorage implements RunStorage {
  private runs = new Map<string, WorkflowRun>()
  private idempotencyKeys = new Map<string, IdempotencyRecord>()

  async create(runData: {
    workflowId: string
    workflowVersion: number
    workflowDefinitionSnapshot?: WorkflowDefinition
    input?: unknown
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
}