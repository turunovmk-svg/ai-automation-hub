/**
 * Workflow Engine — минимальная согласованная модель данных.
 * Используется для фиксации контракта между Android-клиентом и бэкендом.
 * Все временные отметки в ISO 8601 UTC.
 */

export type WorkflowStatus = 'queued' | 'running' | 'completed' | 'failed' | 'cancelled';

export type StepRunStatus = 'queued' | 'running' | 'completed' | 'failed' | 'cancelled' | 'skipped';

export interface ErrorInfo {
  code: string;
  message: string;
  retryable: boolean;
}

export interface WorkflowNode {
  id: string;
  type: string;
  name: string;
  config: Record<string, unknown>;
}

export interface WorkflowConnection {
  id: string;
  sourceNodeId: string;
  targetNodeId: string;
  sourcePort?: string;
  targetPort?: string;
  branch?: 'true' | 'false';
}

export interface WorkflowDefinition {
  id: string;
  name: string;
  version: number;
  nodes: WorkflowNode[];
  connections: WorkflowConnection[];
  createdAt: string;
  updatedAt: string;
}

export interface WorkflowStepRun {
  id: string;
  runId: string;
  nodeId: string;
  status: StepRunStatus;
  attempt: number;
  input?: unknown;
  output?: unknown;
  error?: ErrorInfo;
  startedAt?: string;
  finishedAt?: string;
}

export interface WorkflowRun {
  id: string;
  workflowId: string;
  workflowVersion: number;
  workflowDefinitionSnapshot?: WorkflowDefinition;
  status: WorkflowStatus;
  input?: unknown;
  output?: unknown;
  error?: ErrorInfo;
  createdAt: string;
  startedAt?: string;
  finishedAt?: string;
  steps: WorkflowStepRun[];
  // Поля аренды и попыток (подготовка к фоновому исполнению, Этап A)
  leaseToken?: string;
  leaseUntil?: string;
  attempt?: number;
  maxAttempts?: number;
  /** Время последней постановки recovery-сообщения (миграция 007). NULL после claim. */
  lastRecoveryAt?: string;
}

/** Запись outbox для публикации сообщения в Queue (подготовка к Этапу B) */
export interface OutboxRecord {
  id: string
  runId: string
  payload: unknown
  published: boolean
  createdAt: string
  publishedAt?: string
  publishAttempts: number
  /** Идемпотентный ключ дедупликации (миграция 006). NULL для старых записей. */
  dedupeKey?: string | null
}

export interface CreateWorkflowRequest {
  name: string;
  nodes: WorkflowNode[];
  connections: WorkflowConnection[];
}

export interface UpdateWorkflowRequest {
  name?: string;
  nodes?: WorkflowNode[];
  connections?: WorkflowConnection[];
}

export interface CreateRunRequest {
  input?: unknown;
  idempotencyKey?: string;
}

export interface WorkflowListItem {
  id: string;
  name: string;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface RunListItem {
  id: string;
  workflowId: string;
  status: WorkflowStatus;
  createdAt: string;
  startedAt?: string;
  finishedAt?: string;
}
