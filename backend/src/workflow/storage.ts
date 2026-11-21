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
import type { ValidationResult } from './validation'

export interface WorkflowStorage {
  /** Получить все определения workflow (списком без узлов и соединений) */
  list(): WorkflowListItem[]

  /** Получить определение по ID или undefined, если не найдено */
  getById(id: string): WorkflowDefinition | undefined

  /** Создать новое определение. Генерирует id, version=1, временные отметки. */
  create(request: CreateWorkflowRequest): WorkflowDefinition

  /** Обновить существующее определение.
   * Увеличивает version на 1, обновляет updatedAt.
   * Не позволяет изменить id или createdAt.
   * Возвращает undefined, если определение не найдено.
   */
  update(id: string, request: UpdateWorkflowRequest): WorkflowDefinition | undefined
}

/**
 * In-memory реализация WorkflowStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 * Не претендует на долговременное хранение.
 */
export class InMemoryWorkflowStorage implements WorkflowStorage {
  private workflows = new Map<string, WorkflowDefinition>()

  list(): WorkflowListItem[] {
    return Array.from(this.workflows.values()).map((w) => ({
      id: w.id,
      name: w.name,
      version: w.version,
      createdAt: w.createdAt,
      updatedAt: w.updatedAt,
    }))
  }

  getById(id: string): WorkflowDefinition | undefined {
    return this.workflows.get(id)
  }

  create(request: CreateWorkflowRequest): WorkflowDefinition {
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

  update(
    id: string,
    request: UpdateWorkflowRequest
  ): WorkflowDefinition | undefined {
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
  }): WorkflowRun

  /** Получить запуск по ID или undefined, если не найден */
  getById(id: string): WorkflowRun | undefined

  /** Получить все запуски конкретного workflow */
  listByWorkflow(workflowId: string): WorkflowRun[]

  /** Обновить запуск (статус, шаги, результат, ошибка). */
  updateRun(id: string, updates: Partial<WorkflowRun>): WorkflowRun | undefined
}

/**
 * In-memory реализация RunStorage.
 * Ограничение: все данные хранятся в памяти процесса и теряются при перезапуске.
 * Не претендует на долговременное хранение.
 */
export class InMemoryRunStorage implements RunStorage {
  private runs = new Map<string, WorkflowRun>()

  create(runData: {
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

    const run: WorkflowRun = {
      id,
      workflowId: runData.workflowId,
      workflowVersion: runData.workflowVersion,
      workflowDefinitionSnapshot: snapshot,
      status: 'queued',
      input: runData.input,
      steps: [],
      createdAt: now,
    }

    this.runs.set(id, run)
    return run
  }

  getById(id: string): WorkflowRun | undefined {
    return this.runs.get(id)
  }

  listByWorkflow(workflowId: string): WorkflowRun[] {
    return Array.from(this.runs.values()).filter(
      (r) => r.workflowId === workflowId
    )
  }

  updateRun(id: string, updates: Partial<WorkflowRun>): WorkflowRun | undefined {
    const existing = this.runs.get(id)
    if (!existing) {
      return undefined
    }
    const updated: WorkflowRun = { ...existing, ...updates }
    this.runs.set(id, updated)
    return updated
  }
}
