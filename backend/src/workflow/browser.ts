/**
 * Удалённые сессии браузера (P1: Remote Browser Runner).
 *
 * Позволяет Android-клиенту delegating браузерную автоматизацию
 * (BrowserOpen/Wait/Click/Type/ExtractText/Exists/Close) на внешний
 * "browser runner" — сервер, на котором запущен браузер (например,
 * Puppeteer/Playwright), и который обслуживает HTTP-endpoint'ы ниже.
 *
 * Сессии изолированы по пользователю (requireSession). Все URL проходят
 * через UrlGuard (SSRF-защита, только http/https, без приватных адресов),
 * поэтому клиент не может заставить runner общаться с локальной сетью.
 *
 * Хранилище — in-memory (прототип). Для продакшена добавить D1-адаптер
 * по образу D1RunStorage и деплой runner'а как отдельного сервиса.
 */

import type { D1Database } from '@cloudflare/workers-types'
import { extractBearer, requireSession, type AccountStorage } from './accounts.js'
import { AccountError } from './accounts.js'
import { errorResponse, successResponse, readJsonBody, isJsonContentType } from './api-types.js'

export interface RemoteBrowserSession {
  id: string
  userId: string
  runnerUrl: string
  status: 'created' | 'opened' | 'closed'
  url?: string
  createdAt: string
}

/** Запуск браузера на удалённом runner'е. */
export interface BrowserRunnerClient {
  /** Создать сессию. Возвращает id сессии runner'а. */
  createSession(runnerUrl: string, timeoutMs: number): Promise<string>
  /** Открыть URL в сессии. */
  open(runnerUrl: string, sessionId: string, url: string, timeoutMs: number): Promise<void>
  /** Выполнить JS в сессии, вернуть строку или null. */
  eval(runnerUrl: string, sessionId: string, js: string, timeoutMs: number): Promise<string | null>
  /** Закрыть сессию. */
  close(runnerUrl: string, sessionId: string, timeoutMs: number): Promise<void>
}

/** Реальный клиент runner'а через fetch с таймаутом. */
export class FetchBrowserRunnerClient implements BrowserRunnerClient {
  constructor(private readonly runnerToken?: string) {}

  private authHeaders(): Record<string, string> {
    if (!this.runnerToken || this.runnerToken.length < 32) throw new Error('Browser runner is not configured securely')
    return { authorization: `Bearer ${this.runnerToken}` }
  }
  private async fetchWithTimeout(url: string, init: RequestInit, timeoutMs: number): Promise<Response> {
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), timeoutMs)
    try {
      const res = await fetch(url, { ...init, signal: controller.signal })
      return res
    } finally {
      clearTimeout(timer)
    }
  }

  async createSession(runnerUrl: string, timeoutMs: number): Promise<string> {
    const res = await this.fetchWithTimeout(`${runnerUrl}/browser/sessions`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', ...this.authHeaders() },
      body: JSON.stringify({}),
    }, timeoutMs)
    if (!res.ok) throw new Error(`runner createSession: HTTP ${res.status}`)
    const data = await res.json<{ sessionId: string }>()
    return data.sessionId
  }

  async open(runnerUrl: string, sessionId: string, url: string, timeoutMs: number): Promise<void> {
    const res = await this.fetchWithTimeout(`${runnerUrl}/browser/sessions/${encodeURIComponent(sessionId)}/open`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', ...this.authHeaders() },
      body: JSON.stringify({ url }),
    }, timeoutMs)
    if (!res.ok) throw new Error(`runner open: HTTP ${res.status}`)
  }

  async eval(runnerUrl: string, sessionId: string, js: string, timeoutMs: number): Promise<string | null> {
    const res = await this.fetchWithTimeout(`${runnerUrl}/browser/sessions/${encodeURIComponent(sessionId)}/eval`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', ...this.authHeaders() },
      body: JSON.stringify({ js }),
    }, timeoutMs)
    if (!res.ok) throw new Error(`runner eval: HTTP ${res.status}`)
    const data = await res.json<{ result: string | null }>()
    return data.result
  }

  async close(runnerUrl: string, sessionId: string, timeoutMs: number): Promise<void> {
    await this.fetchWithTimeout(`${runnerUrl}/browser/sessions/${encodeURIComponent(sessionId)}`, {
      method: 'DELETE',
      headers: this.authHeaders(),
    }, timeoutMs).catch(() => undefined) // close — best effort
  }
}

/** Проверка URL на SSRF (бэкенд-сторона для browser runner). */
const BLOCKED_HOSTS = new Set(['localhost', 'localhost.localdomain', 'ip6-localhost', 'ip6-loopback'])
const BLOCKED_SUFFIXES = ['.local', '.localhost', '.internal', '.home.arpa']

function checkRunnerUrl(url: string): { valid: boolean; error?: string } {
  try {
    const u = new URL(url)
  } catch {
    return { valid: false, error: 'Invalid URL' }
  }
  const u2 = new URL(url)
  const scheme = u2.protocol.replace(/:$/, '').toLowerCase()
  if (scheme !== 'http' && scheme !== 'https') {
    return { valid: false, error: `Unsupported scheme ${scheme}` }
  }
  if (u2.username || u2.password) {
    return { valid: false, error: 'Embedded credentials not allowed' }
  }
  const host = (u2.hostname ?? '').toLowerCase()
  if (!host) return { valid: false, error: 'Host required' }
  if (BLOCKED_HOSTS.has(host)) return { valid: false, error: `Access to ${host} blocked` }
  // Reject literal IPs that target loopback, RFC1918, link-local, shared or reserved IPv4 ranges.
  if (/^\d{1,3}(?:\.\d{1,3}){3}$/.test(host)) {
    const octets = host.split('.').map(Number)
    if (octets.some(n => n < 0 || n > 255)) return { valid: false, error: 'Invalid IPv4 address' }
    const [a, b, c] = octets
    if (a === 0 || a === 10 || a === 127 || (a === 169 && b === 254) ||
        (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168) ||
        (a === 100 && b >= 64 && b <= 127) || a >= 224 ||
        (a === 192 && b === 0 && c === 0) || (a === 198 && (b === 18 || b === 19))) {
      return { valid: false, error: 'Private or reserved IP address blocked' }
    }
  }
  // IPv6 literals are denied here until the runner's network policy can pin and audit them safely.
  if (host.includes(':')) return { valid: false, error: 'IPv6 literal addresses are blocked' }
  for (const suf of BLOCKED_SUFFIXES) {
    if (host.endsWith(suf)) return { valid: false, error: `Access to ${host} blocked` }
  }
  return { valid: true }
}

const BROWSER_SESSION_TTL_MS = 30 * 60 * 1000

export interface BrowserSessionStorage {
  create(userId: string, runnerUrl: string): Promise<RemoteBrowserSession>
  getById(userId: string, id: string): Promise<RemoteBrowserSession | undefined>
  listByUser(userId: string): Promise<RemoteBrowserSession[]>
  close(userId: string, id: string): Promise<boolean>
  deleteByUser(userId: string): Promise<void>
}

/** Durable browser-session metadata backed by Cloudflare D1. */
export class D1BrowserSessionStorage implements BrowserSessionStorage {
  constructor(private readonly db: D1Database) {}

  async create(userId: string, runnerUrl: string): Promise<RemoteBrowserSession> {
    const session: RemoteBrowserSession = {
      id: `bs_${crypto.randomUUID().replace(/-/g, '').slice(0, 24)}`,
      userId,
      runnerUrl,
      status: 'created',
      createdAt: new Date().toISOString(),
    }
    await this.db.prepare(
      'INSERT INTO browser_sessions (id, user_id, runner_url, status, url, created_at) VALUES (?, ?, ?, ?, ?, ?)'
    ).bind(session.id, userId, runnerUrl, session.status, null, session.createdAt).run()
    return session
  }

  async getById(userId: string, id: string): Promise<RemoteBrowserSession | undefined> {
    const row = await this.db.prepare(
      'SELECT id, user_id, runner_url, status, url, created_at FROM browser_sessions WHERE id = ? AND user_id = ? LIMIT 1'
    ).bind(id, userId).first<{
      id: string; user_id: string; runner_url: string; status: 'created' | 'opened' | 'closed';
      url: string | null; created_at: string
    }>()
    if (!row) return undefined
    return { id: row.id, userId: row.user_id, runnerUrl: row.runner_url, status: row.status,
      ...(row.url ? { url: row.url } : {}), createdAt: row.created_at }
  }

  async listByUser(userId: string): Promise<RemoteBrowserSession[]> {
    const result = await this.db.prepare(
      'SELECT id, user_id, runner_url, status, url, created_at FROM browser_sessions WHERE user_id = ? ORDER BY created_at DESC LIMIT 100'
    ).bind(userId).all<{
      id: string; user_id: string; runner_url: string; status: 'created' | 'opened' | 'closed';
      url: string | null; created_at: string
    }>()
    return (result.results ?? []).map(row => ({
      id: row.id, userId: row.user_id, runnerUrl: row.runner_url, status: row.status,
      ...(row.url ? { url: row.url } : {}), createdAt: row.created_at
    }))
  }

  async close(userId: string, id: string): Promise<boolean> {
    const result = await this.db.prepare(
      "UPDATE browser_sessions SET status = 'closed' WHERE id = ? AND user_id = ?"
    ).bind(id, userId).run()
    return (result.meta?.changes ?? 0) > 0
  }

  async deleteByUser(userId: string): Promise<void> {
    await this.db.prepare('DELETE FROM browser_sessions WHERE user_id = ?').bind(userId).run()
  }
}

export class InMemoryBrowserSessionStorage implements BrowserSessionStorage {
  private sessions = new Map<string, RemoteBrowserSession>()

  async create(userId: string, runnerUrl: string): Promise<RemoteBrowserSession> {
    const session: RemoteBrowserSession = {
      id: `bs_${crypto.randomUUID().slice(0, 12)}`,
      userId,
      runnerUrl,
      status: 'created',
      createdAt: new Date().toISOString(),
    }
    this.sessions.set(session.id, session)
    return session
  }

  async getById(userId: string, id: string): Promise<RemoteBrowserSession | undefined> {
    const s = this.sessions.get(id)
    if (!s || s.userId !== userId) return undefined
    return s
  }

  async listByUser(userId: string): Promise<RemoteBrowserSession[]> {
    return Array.from(this.sessions.values()).filter(s => s.userId === userId)
  }

  async close(userId: string, id: string): Promise<boolean> {
    const s = this.sessions.get(id)
    if (!s || s.userId !== userId) return false
    s.status = 'closed'
    this.sessions.set(id, s)
    return true
  }

  async deleteByUser(userId: string): Promise<void> {
    for (const [id, s] of this.sessions) {
      if (s.userId === userId) this.sessions.delete(id)
    }
  }
}

/** Секундный таймаут по умолчанию для вызовов к runner'у. */
export const RUNNER_TIMEOUT_MS = 30_000

function runnerError(e: unknown): Response {
  if (e instanceof AccountError) return errorResponse(e.code, e.message, e.status, false)
  if (e instanceof Error) return errorResponse('RUNNER_ERROR', e.message, 502, true)
  return errorResponse('INTERNAL_ERROR', 'Внутренняя ошибка', 500, true)
}

/* ============================ HTTP-маршруты ============================ */

async function readJsonStrict(request: Request): Promise<unknown | Response> {
  if (!isJsonContentType(request)) {
    return errorResponse('INVALID_CONTENT_TYPE', 'Content-Type must be application/json', 415, false)
  }
  const parsed = await readJsonBody(request)
  if ('error' in parsed) return parsed.error
  return parsed.data
}

export async function handleBrowserSessionsCollection(
  request: Request,
  deps: {
    accountStorage: AccountStorage
    sessionStorage: BrowserSessionStorage
    runnerClient: BrowserRunnerClient
    configuredRunnerUrl?: string
    requireConfiguredRunner?: boolean
  },
): Promise<Response> {
  const { method } = request
  const token = extractBearer(request.headers.get('authorization'))
  try {
    if (method === 'POST') {
      const user = await requireSession(deps.accountStorage, token)
      const body = (await readJsonStrict(request)) as { runnerUrl?: string } | Response
      if (body instanceof Response) return body
      const configured = String(deps.configuredRunnerUrl ?? '').trim()
      if (deps.requireConfiguredRunner && !configured) {
        throw new AccountError('RUNNER_NOT_CONFIGURED', 'Browser runner is not configured on the server', 503)
      }
      const runnerUrl = (configured || String(body?.runnerUrl ?? '')).trim().replace(/\/$/, '')
      if (!runnerUrl || !/^https:\/\//i.test(runnerUrl)) {
        throw new AccountError('VALIDATION_ERROR', 'Требуется настроенный HTTPS browser runner', 400)
      }
      if (configured && body?.runnerUrl && String(body.runnerUrl).trim().replace(/\/$/, '') !== runnerUrl) {
        throw new AccountError('VALIDATION_ERROR', 'runnerUrl задаётся сервером и не может быть изменён клиентом', 400)
      }
      const guard = checkRunnerUrl(runnerUrl)
      if (!guard.valid) throw new AccountError('VALIDATION_ERROR', guard.error ?? 'Invalid URL', 400)
      const session = await deps.sessionStorage.create(user.id, runnerUrl)
      return successResponse({ session }, 201)
    }
    if (method === 'GET') {
      const user = await requireSession(deps.accountStorage, token)
      const sessions = await deps.sessionStorage.listByUser(user.id)
      return successResponse({ sessions })
    }
    return errorResponse('METHOD_NOT_ALLOWED', 'Method not allowed', 405, false)
  } catch (e) {
    return runnerError(e)
  }
}

export async function handleBrowserSessionItem(
  request: Request,
  sessionId: string,
  deps: { accountStorage: AccountStorage; sessionStorage: BrowserSessionStorage; runnerClient: BrowserRunnerClient },
): Promise<Response> {
  const { method } = request
  const token = extractBearer(request.headers.get('authorization'))
  try {
    const user = await requireSession(deps.accountStorage, token)
    const session = await deps.sessionStorage.getById(user.id, sessionId)
    if (!session) return errorResponse('SESSION_NOT_FOUND', 'Сессия браузера не найдена', 404, false)

    if (method === 'POST') {
      const body = (await readJsonStrict(request)) as { url?: string; js?: string } | Response
      if (body instanceof Response) return body
      const path = new URL(request.url).pathname
      if (path.endsWith('/open')) {
        const url = String(body?.url ?? '')
        const guard = checkRunnerUrl(url)
        if (!guard.valid) throw new AccountError('VALIDATION_ERROR', guard.error ?? 'Invalid URL', 400)
        await deps.runnerClient.open(session.runnerUrl, session.id, url, RUNNER_TIMEOUT_MS)
        return successResponse({ session: { ...session, status: 'opened', url } })
      }
      if (path.endsWith('/eval')) {
        const js = String(body?.js ?? '')
        if (!js) throw new AccountError('VALIDATION_ERROR', 'js обязателен', 400)
        const result = await deps.runnerClient.eval(session.runnerUrl, session.id, js, RUNNER_TIMEOUT_MS)
        return successResponse({ result })
      }
      return errorResponse('METHOD_NOT_ALLOWED', 'Method not allowed', 405, false)
    }
    if (method === 'DELETE') {
      await deps.runnerClient.close(session.runnerUrl, session.id, RUNNER_TIMEOUT_MS)
      await deps.sessionStorage.close(user.id, sessionId)
      return successResponse({ ok: true })
    }
    return errorResponse('METHOD_NOT_ALLOWED', 'Method not allowed', 405, false)
  } catch (e) {
    return runnerError(e)
  }
}
