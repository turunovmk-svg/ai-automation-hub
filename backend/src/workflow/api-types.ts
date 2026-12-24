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
 * Проверяет JSON media type без принятия некорректных префиксов.
 */
export function isJsonContentType(request: Request): boolean {
  const contentType = request.headers.get('content-type') ?? ''
  const mediaType = contentType.split(';', 1)[0]?.trim().toLowerCase()
  return mediaType === 'application/json' || Boolean(mediaType?.endsWith('+json'))
}

/**
 * Читает тело потоком и ограничивает фактически прочитанный размер.
 * Content-Length используется только для раннего отказа; лимит потока
 * остаётся обязательным, потому что заголовок может отсутствовать или лгать.
 */
export async function readJsonBody(
  request: Request,
  maxSize = 64 * 1024
): Promise<{ data: unknown } | { error: Response }> {
  const tooLarge = () => ({
    error: errorResponse(
      'REQUEST_TOO_LARGE',
      `Request body exceeds ${maxSize} bytes limit`,
      413,
      false
    ),
  })

  const contentLength = request.headers.get('content-length')
  if (contentLength !== null) {
    if (!/^\d+$/.test(contentLength)) {
      return {
        error: errorResponse('INVALID_CONTENT_LENGTH', 'Content-Length is invalid', 400, false),
      }
    }
    if (Number(contentLength) > maxSize) return tooLarge()
  }

  if (!request.body) {
    return {
      error: errorResponse('INVALID_JSON', 'Request body is not valid JSON', 400, false),
    }
  }

  const reader = request.body.getReader()
  const chunks: Uint8Array[] = []
  let total = 0
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      total += value.byteLength
      if (total > maxSize) {
        try { await reader.cancel() } catch { /* best-effort stream cancellation */ }
        return tooLarge()
      }
      chunks.push(value)
    }
  } catch {
    return {
      error: errorResponse('INVALID_JSON', 'Request body could not be read', 400, false),
    }
  } finally {
    reader.releaseLock()
  }

  const bytes = new Uint8Array(total)
  let offset = 0
  for (const chunk of chunks) {
    bytes.set(chunk, offset)
    offset += chunk.byteLength
  }

  try {
    return { data: JSON.parse(new TextDecoder('utf-8', { fatal: true, ignoreBOM: false }).decode(bytes)) }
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
}
