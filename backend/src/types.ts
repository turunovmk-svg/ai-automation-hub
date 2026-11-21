export interface WorkflowRequest {
  input: string
  idempotencyKey?: string
}

export interface WorkflowResponse {
  workflowId: string
  status: string
  message: string
}

export interface HealthResponse {
  status: string
  service: string
  version: string
}

export interface StepResult {
  stepName: string
  status: 'completed' | 'failed' | 'skipped'
  output?: unknown
  error?: string
  executedAt: string
}

export interface WorkflowExecution {
  id: string
  input: string
  status: 'pending' | 'running' | 'completed' | 'failed'
  results: StepResult[]
  createdAt: string
  updatedAt: string
}
