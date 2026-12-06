/**
 * Workflow Engine — типы ответов API и помощник для формирования ошибок.
 * Единый JSON-формат ошибок: { code, message, retryable }
 */

import type {
  WorkflowDefinition,
  WorkflowListItem,
} from './types'
import type { ValidationError } from './validation'

export interface ApiErrorResponse {
  error: {
    code: string
    message: string
    retryable: boolean
  }
}

export interface ApiSuccessResponse<T> {
  data: T
}

/**
 * Создаёт JSON-ответ с ошибкой.
 * Все ответы об ошибках используют единый формат.
 * retryable=false по умолчанию — клиент не должен повторять запрос без изменений.
 */
export function errorResponse(
  code: string,
  message: string,
  status: number,
  retryable = false
): Response {
  const body: ApiErrorResponse = {
    error: {
      code,
      message,
      retryable,
    },
  }
  return Response.json(body, { status })
}

/**
 * Создаёт JSON-ответ с данными.
 */
export function successResponse<T>(
  data: T,
  status = 200
): Response {
  const body: ApiSuccessResponse<T> = { data }
  return Response.json(body, { status })
}

/**
 * Преобразует ошибки валидации в ответ 400.
 */
export function validationErrorResponse(
  errors: ValidationError[]
): Response {
  const first = errors[0]
  return errorResponse(
    first.code,
    first.message,
    400,
    false
  )
}

/**
 * Проверяет, что Content-Type является application/json.
 */
export function isJsonContentType(request: Request): boolean {
  const contentType = request.headers.get('content-type') ?? ''
  return contentType.toLowerCase().includes('application/json')
}

/**
 * Читает тело запроса как JSON с ограничением размера.
 * Возвращает объект с parsed данными или с ошибкой.
 * maxSize — в байтах (по умолчанию 64 KiB).
 */
export async function readJsonBody(
  request: Request,
  maxSize = 64 * 1024
): Promise<{ data: unknown } | { error: Response }> {
  const contentLength = request.headers.get('content-length')
  if (contentLength) {
    const size = Number.parseInt(contentLength, 10)
    if (Number.isNaN(size) || size > maxSize) {
      return {
        error: errorResponse(
          'REQUEST_TOO_LARGE',
          `Request body exceeds ${maxSize} bytes limit`,
          413,
          false
        ),
      }
    }
  }

  // Читаем как текст и применяем лимит к ФАКТИЧЕСКОМУ размеру:
  // content-length может отсутствовать (chunked), тогда проверка выше не сработает.
  let text: string
  try {
    text = await request.text()
  } catch {
    return {
      error: errorResponse(
        'INVALID_JSON',
        'Request body could not be read',
        400,
        false,
      ),
    }
  }
  if (text.length > maxSize) {
    return {
      error: errorResponse(
        'REQUEST_TOO_LARGE',
        `Request body exceeds ${maxSize} bytes limit`,
        413,
        false,
      ),
    }
  }

  let body: unknown
  try {
    body = JSON.parse(text)
  } catch {
    return {
      error: errorResponse(
        'INVALID_JSON',
        'Request body is not valid JSON',
        400,
        false
      ),
    }
  }

  return { data: body }
}
