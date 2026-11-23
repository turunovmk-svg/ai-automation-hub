/**
 * Workflow Engine — валидация графа определения workflow.
 * Правила:
 * 1. Уникальные ID узлов и соединений.
 * 2. Все соединения ссылаются на существующие узлы.
 * 3. Неизвестные типы узлов отклоняются.
 * 4. Циклы отклоняются (на первой версии не поддерживаются).
 * 5. Пустой workflow обрабатывается предсказуемо.
 */

import type { WorkflowNode, WorkflowConnection, WorkflowDefinition } from './types.js';

export interface ValidationError {
  code: string;
  message: string;
  path?: string;
}

export interface ValidationResult {
  valid: boolean;
  errors: ValidationError[];
}

// Набор типов узлов, поддерживаемых движком на первой версии.
// Любой тип вне этого списка будет отклонён валидатором до создания run.
// Типы http-request, ai-prompt, telegram-send, webhook объявлены в модели
// (WorkflowNode.type: string) для будущих интеграций, но пока не исполняются
// движком (engine.ts:163 → UNSUPPORTED_NODE_TYPE) и therefore не проходят
// валидацию.
const KNOWN_NODE_TYPES = new Set([
  'delay',
  'set-variable',
  'condition',
]);

/**
 * Валидирует определение workflow.
 * Возвращает результат со списком ошибок, если определение некорректно.
 */
export function validateWorkflowDefinition(
  definition: WorkflowDefinition,
): ValidationResult {
  const errors: ValidationError[] = [];

  // 1. Пустой workflow — допустим (предупреждение не является ошибкой)
  if (definition.nodes.length === 0 && definition.connections.length === 0) {
    return { valid: true, errors: [] };
  }

  // 2. Уникальные ID узлов
  const nodeIds = new Set<string>();
  for (const node of definition.nodes) {
    if (nodeIds.has(node.id)) {
      errors.push({
        code: 'DUPLICATE_NODE_ID',
        message: `Node with id "${node.id}" is defined more than once`,
        path: `nodes[${node.id}]`,
      });
    } else {
      nodeIds.add(node.id);
    }
  }

  // 3. Уникальные ID соединений
  const connectionIds = new Set<string>();
  for (const conn of definition.connections) {
    if (connectionIds.has(conn.id)) {
      errors.push({
        code: 'DUPLICATE_CONNECTION_ID',
        message: `Connection with id "${conn.id}" is defined more than once`,
        path: `connections[${conn.id}]`,
      });
    } else {
      connectionIds.add(conn.id);
    }
  }

  // 4. Все соединения ссылаются на существующие узлы
  for (const conn of definition.connections) {
    if (!nodeIds.has(conn.sourceNodeId)) {
      errors.push({
        code: 'UNKNOWN_SOURCE_NODE',
        message: `Connection "${conn.id}" references non-existent source node "${conn.sourceNodeId}"`,
        path: `connections[${conn.id}].sourceNodeId`,
      });
    }
    if (!nodeIds.has(conn.targetNodeId)) {
      errors.push({
        code: 'UNKNOWN_TARGET_NODE',
        message: `Connection "${conn.id}" references non-existent target node "${conn.targetNodeId}"`,
        path: `connections[${conn.id}].targetNodeId`,
      });
    }
  }

  // 5. Неизвестные типы узлов
  for (const node of definition.nodes) {
    if (!KNOWN_NODE_TYPES.has(node.type)) {
      errors.push({
        code: 'UNKNOWN_NODE_TYPE',
        message: `Node "${node.id}" has unknown type "${node.type}"`,
        path: `nodes[${node.id}].type`,
      });
    }
  }

  // 6. Циклы (топологическая сортировка Kahn's algorithm)
  // Построим adjacency list только для существующих узлов и соединений
  const adj = new Map<string, string[]>();
  const inDegree = new Map<string, number>();
  for (const node of definition.nodes) {
    adj.set(node.id, []);
    inDegree.set(node.id, 0);
  }
  for (const conn of definition.connections) {
    // Пропускаем соединения с несуществующими узлами — они уже зафиксированы как ошибки выше
    if (!nodeIds.has(conn.sourceNodeId) || !nodeIds.has(conn.targetNodeId)) {
      continue;
    }
    const targets = adj.get(conn.sourceNodeId);
    if (targets) {
      targets.push(conn.targetNodeId);
    }
    inDegree.set(conn.targetNodeId, (inDegree.get(conn.targetNodeId) ?? 0) + 1);
  }

  const queue: string[] = [];
  for (const [nodeId, degree] of inDegree) {
    if (degree === 0) {
      queue.push(nodeId);
    }
  }

  let visited = 0;
  while (queue.length > 0) {
    const current = queue.shift()!;
    visited++;
    const targets = adj.get(current);
    if (targets) {
      for (const target of targets) {
        const newDegree = (inDegree.get(target) ?? 0) - 1;
        inDegree.set(target, newDegree);
        if (newDegree === 0) {
          queue.push(target);
        }
      }
    }
  }

  if (visited < definition.nodes.length) {
    errors.push({
      code: 'CYCLE_DETECTED',
      message: 'Workflow contains a cycle. Cycles are not supported in version 1.',
      path: undefined,
    });
  }

  return {
    valid: errors.length === 0,
    errors,
  };
}

/**
 * Валидирует запрос на создание workflow (CreateWorkflowRequest).
 * Не включает id, version, createdAt, updatedAt — они генерируются сервером.
 */
export function validateCreateWorkflowRequest(
  request: { name?: unknown; nodes?: unknown; connections?: unknown },
): ValidationResult {
  const errors: ValidationError[] = [];

  if (typeof request.name !== 'string' || request.name.trim().length === 0) {
    errors.push({
      code: 'INVALID_NAME',
      message: 'Field "name" is required and must be a non-empty string',
      path: 'name',
    });
  }

  if (!Array.isArray(request.nodes)) {
    errors.push({
      code: 'INVALID_NODES',
      message: 'Field "nodes" is required and must be an array',
      path: 'nodes',
    });
  }

  if (!Array.isArray(request.connections)) {
    errors.push({
      code: 'INVALID_CONNECTIONS',
      message: 'Field "connections" is required and must be an array',
      path: 'connections',
    });
  }

  if (errors.length > 0) {
    return { valid: false, errors };
  }

  // Валидируем как определение (без id, version, createdAt, updatedAt)
  const definition: WorkflowDefinition = {
    id: '',
    name: request.name as string,
    version: 1,
    nodes: request.nodes as WorkflowNode[],
    connections: request.connections as WorkflowConnection[],
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
  };

  return validateWorkflowDefinition(definition);
}
