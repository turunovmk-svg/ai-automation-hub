/**
 * Type contract reconstructed for the archived deployed queue-worker source.
 * Keep separate from backend/src/workflow/types.ts: that file belongs to a
 * different implementation and is not a substitute for this contract.
 */
import type { D1Database, Queue } from '@cloudflare/workers-types';

export type WorkflowStatus = 'queued' | 'running' | 'completed' | 'failed' | 'cancelled';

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

export interface WorkflowListItem {
  id: string;
  name: string;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface WorkflowStepRun {
  id: string;
  runId: string;
  nodeId: string;
  status: string;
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
  updatedAt?: string;
  startedAt?: string;
  finishedAt?: string;
  steps?: WorkflowStepRun[];
  leaseToken?: string;
  leaseUntil?: string;
  attempt?: number;
  maxAttempts?: number;
}

export interface OutboxRecord {
  id: string;
  runId: string;
  payload: unknown;
  published: boolean;
  createdAt: string;
  publishedAt?: string;
  publishAttempts: number;
}

export interface IdempotencyRecord {
  key: string;
  runId: string;
  workflowId: string;
  requestHash: string;
  createdAt: string;
}

export interface WorkflowRunQueueMessage {
  schema_version: number;
  type: string;
  runId: string;
  workflowId: string;
  enqueuedAt: string;
  dedupeKey: string;
  attempt: number;
}

export interface Env {
  DB: D1Database;
  WORKFLOW_QUEUE: Queue;
  API_TOKEN?: string;
  ENVIRONMENT?: string;
  QUEUED_RECOVERY_MIN_AGE_MS?: string;
  QUEUED_RECOVERY_COOLDOWN_MS?: string;
}
