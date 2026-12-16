export type WorkflowRunQueueMessage = {
  schema_version: number
  type: string
  runId: string
  workflowId: string
  enqueuedAt: string
  dedupeKey: string
  attempt: number
}

export const QUEUE_MESSAGE_SCHEMA_VERSION = 1
export const WORKFLOW_RUN_QUEUE_MESSAGE_TYPE = 'workflow-run'

export interface WorkflowRun {
  id: string
  workflowId: string
  workflowVersion: number
  workflowDefinitionSnapshot: any
  input: any
  status: string
  createdAt: string
  updatedAt: string
  attempt: number
  maxAttempts: number
  leaseToken?: string
  leaseUntil?: string
  startedAt?: string
  finishedAt?: string
  output?: unknown
  error?: ErrorInfo
  steps?: any[]
}

export interface ErrorInfo {
  message: string
  type: string
}

export function buildWorkflowRunMessage(run: WorkflowRun, attempt: number): WorkflowRunQueueMessage {
  return {
    schema_version: QUEUE_MESSAGE_SCHEMA_VERSION,
    type: WORKFLOW_RUN_QUEUE_MESSAGE_TYPE,
    runId: run.id,
    workflowId: run.workflowId,
    enqueuedAt: new Date().toISOString(),
    dedupeKey: 'workflow-run:' + run.id,
    attempt,
  }
}

export function parseQueueMessage(raw: unknown): { ok: true; message: WorkflowRunQueueMessage } | { ok: false; error: string } {
  if (typeof raw !== 'string') {
    return { ok: false, error: 'Message is not a string' }
  }
  try {
    const parsed = JSON.parse(raw)
    if (parsed.schema_version !== QUEUE_MESSAGE_SCHEMA_VERSION) {
      return { ok: false, error: 'Unsupported schema version' }
    }
    if (parsed.type !== WORKFLOW_RUN_QUEUE_MESSAGE_TYPE) {
      return { ok: false, error: 'Invalid message type' }
    }
    if (!parsed.runId || !parsed.workflowId || !parsed.dedupeKey || !parsed.enqueuedAt || !parsed.attempt) {
      return { ok: false, error: 'Missing required fields' }
    }
    return { ok: true, message: parsed }
  } catch (e) {
    return { ok: false, error: 'Invalid JSON' }
  }
}
