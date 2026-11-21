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
