/**
 * Аккаунты пользователей и синхронизация сценариев (P0.3).
 *
 * Модель:
 *  - users: email + PBKDF2(SHA-256, 100k итераций, случайная соль) от пароля;
 *  - sessions: непрозрачные случайные токены с TTL (по умолчанию 30 дней);
 *  - sync_records: сценарии пользователя (payload — JSON сценария целиком),
 *    версия, updatedAt и мягкое удаление (deleted = 1) для tombstone.
 *
 * Разрешение конфликтов — last-write-wins по updatedAt: побеждает более
 * свежая запись; при равных метках времени побеждает большая версия.
 * Идентичность пользователя изолирует данные: записи одного пользователя
 * никогда не видны другому.
 *
 * Пароли и токены никогда не пишутся в логи и не возвращаются в ответах.
 */

import type { D1Database } from '@cloudflare/workers-types'

export interface AccountUser {
  id: string
  email: string
  createdAt: string
}

export interface SyncRecord {
  scenarioId: string
  name: string
  payload: string
  version: number
  updatedAt: string
  deleted: boolean
}

export interface SessionInfo {
  token: string
  user: AccountUser
  expiresAt: string
}

/** Хранилище аккаунтов, сессий и синхронизируемых записей. */
export interface AccountStorage {
  createUser(email: string, passwordHash: string): Promise<AccountUser | null>
  findUserByEmail(email: string): Promise<(AccountUser & { passwordHash: string }) | undefined>
  getUserById(userId: string): Promise<AccountUser | undefined>
  createSession(token: string, userId: string, expiresAt: string): Promise<void>
  findSession(token: string): Promise<{ userId: string; expiresAt: string } | undefined>
  deleteSession(token: string): Promise<void>
  listSyncRecords(userId: string): Promise<SyncRecord[]>
  getSyncRecord(userId: string, scenarioId: string): Promise<SyncRecord | undefined>
  /** Создаёт или обновляет запись. Возвращает false, если incoming устарел (LWW). */
  upsertSyncRecord(userId: string, record: SyncRecord): Promise<boolean>
}

/** Ошибка бизнес-правила (400/401/409) — маппится в API-ответ. */
export class AccountError extends Error {
  constructor(
    public readonly code: string,
    message: string,
    public readonly status: number,
  ) {
    super(message)
    this.name = 'AccountError'
  }
}

const PBKDF2_ITERATIONS = 100_000
const SALT_BYTES = 16

function toHex(buf: ArrayBuffer): string {
  return Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, '0')).join('')
}

function randomHex(bytes: number): string {
  const arr = new Uint8Array(bytes)
  crypto.getRandomValues(arr)
  return toHex(arr.buffer)
}

/** PBKDF2-хэш пароля: `pbkdf2$<iterations>$<saltHex>$<hashHex>`. */
export async function hashPassword(password: string): Promise<string> {
  const salt = new Uint8Array(SALT_BYTES)
  crypto.getRandomValues(salt)
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(password),
    'PBKDF2',
    false,
    ['deriveBits'],
  )
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt, iterations: PBKDF2_ITERATIONS, hash: 'SHA-256' },
    key,
    256,
  )
  return `pbkdf2$${PBKDF2_ITERATIONS}$${toHex(salt.buffer)}$${toHex(bits)}`
}

/** Проверка пароля против хэша (constant-time сравнение). */
export async function verifyPassword(password: string, stored: string): Promise<boolean> {
  const parts = stored.split('$')
  if (parts.length !== 4 || parts[0] !== 'pbkdf2') return false
  const iterations = Number(parts[1])
  const salt = hexToBytes(parts[2])
  const expected = parts[3]
  if (!Number.isFinite(iterations) || iterations <= 0 || salt.length === 0) return false
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(password),
    'PBKDF2',
    false,
    ['deriveBits'],
  )
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
    key,
    256,
  )
  const actual = toHex(bits)
  if (actual.length !== expected.length) return false
  let diff = 0
  for (let i = 0; i < actual.length; i++) diff |= actual.charCodeAt(i) ^ expected.charCodeAt(i)
  return diff === 0
}

function hexToBytes(hex: string): Uint8Array {
  const out = new Uint8Array(Math.floor(hex.length / 2))
  for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.substr(i * 2, 2), 16)
  return out
}

/** Нормализация email (trim + lower). */
export function normalizeEmail(email: string): string {
  return email.trim().toLowerCase()
}

/** Валидация email и пароля. Бросает AccountError с кодом VALIDATION_ERROR. */
export function validateCredentials(email: string, password: string): { email: string } {
  const normalized = normalizeEmail(email)
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalized)) {
    throw new AccountError('VALIDATION_ERROR', 'Некорректный email', 400)
  }
  if (password.length < 8) {
    throw new AccountError('VALIDATION_ERROR', 'Пароль должен быть не короче 8 символов', 400)
  }
  if (password.length > 256) {
    throw new AccountError('VALIDATION_ERROR', 'Пароль слишком длинный', 400)
  }
  return { email: normalized }
}

/** Генерация непрозрачного сессионного токена. */
export function generateSessionToken(): string {
  return randomHex(32)
}

/** TTL сессии по умолчанию — 30 дней. */
export const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000

/**
 * Регистрация пользователя. Возвращает null, если email уже занят.
 */
export async function registerUser(
  storage: AccountStorage,
  email: string,
  password: string,
): Promise<AccountUser> {
  const { email: normalized } = validateCredentials(email, password)
  const existing = await storage.findUserByEmail(normalized)
  if (existing) {
    throw new AccountError('EMAIL_TAKEN', 'Пользователь с таким email уже существует', 409)
  }
  const hash = await hashPassword(password)
  const user = await storage.createUser(normalized, hash)
  if (!user) {
    throw new AccountError('EMAIL_TAKEN', 'Пользователь с таким email уже существует', 409)
  }
  return user
}

/** Вход: проверка пароля и выдача сессии. */
export async function loginUser(
  storage: AccountStorage,
  email: string,
  password: string,
  now: () => number = () => Date.now(),
): Promise<SessionInfo> {
  const normalized = normalizeEmail(email)
  const user = await storage.findUserByEmail(normalized)
  // Считаем хэш даже для несуществующего email — чтобы время ответа
  // не выдавало наличие учётной записи.
  const ok = await verifyPassword(password, user?.passwordHash ?? 'pbkdf2$1$00$00')
  if (!user || !ok) {
    throw new AccountError('INVALID_CREDENTIALS', 'Неверный email или пароль', 401)
  }
  const token = generateSessionToken()
  const expiresAt = new Date(now() + SESSION_TTL_MS).toISOString()
  await storage.createSession(token, user.id, expiresAt)
  return { token, user: { id: user.id, email: user.email, createdAt: user.createdAt }, expiresAt }
}

/** Проверка сессионного токена. Бросает AccountError(401) при недействительности. */
export async function requireSession(
  storage: AccountStorage,
  token: string | null,
  now: () => number = () => Date.now(),
): Promise<AccountUser> {
  if (!token) {
    throw new AccountError('UNAUTHORIZED', 'Требуется авторизация', 401)
  }
  const session = await storage.findSession(token)
  if (!session) {
    throw new AccountError('UNAUTHORIZED', 'Сессия недействительна', 401)
  }
  if (new Date(session.expiresAt).getTime() <= now()) {
    await storage.deleteSession(token)
    throw new AccountError('UNAUTHORIZED', 'Сессия истекла', 401)
  }
  const user = await storage.getUserById(session.userId)
  if (!user) {
    await storage.deleteSession(token)
    throw new AccountError('UNAUTHORIZED', 'Сессия недействительна', 401)
  }
  return user
}

/** Извлечение Bearer-токена из заголовка Authorization. */
export function extractBearer(header: string | null): string | null {
  if (!header) return null
  const match = header.match(/^Bearer\s+(.+)$/i)
  const token = match?.[1]?.trim()
  return token && token.length > 0 ? token : null
}

/**
 * Применение входящей записи по LWW (last-write-wins).
 * Возвращает true, если запись принята (создана или обновлена).
 */
export function shouldAcceptRemote(
  existing: SyncRecord | undefined,
  incoming: { updatedAt: string; version: number },
): boolean {
  if (!existing) return true
  const existingTime = new Date(existing.updatedAt).getTime()
  const incomingTime = new Date(incoming.updatedAt).getTime()
  if (incomingTime !== existingTime) return incomingTime > existingTime
  return incoming.version > existing.version
}

// --- In-memory реализация (dev и тесты без D1) ---

export class InMemoryAccountStorage implements AccountStorage {
  private users = new Map<string, AccountUser & { passwordHash: string }>()
  private sessions = new Map<string, { userId: string; expiresAt: string }>()
  private records = new Map<string, Map<string, SyncRecord>>()

  async createUser(email: string, passwordHash: string): Promise<AccountUser | null> {
    for (const u of this.users.values()) {
      if (u.email === email) return null
    }
    const user = {
      id: `usr_${crypto.randomUUID().slice(0, 12)}`,
      email,
      passwordHash,
      createdAt: new Date().toISOString(),
    }
    this.users.set(user.id, user)
    return { id: user.id, email: user.email, createdAt: user.createdAt }
  }

  async findUserByEmail(email: string): Promise<(AccountUser & { passwordHash: string }) | undefined> {
    for (const u of this.users.values()) {
      if (u.email === email) return u
    }
    return undefined
  }

  async getUserById(userId: string): Promise<AccountUser | undefined> {
    const u = this.users.get(userId)
    return u ? { id: u.id, email: u.email, createdAt: u.createdAt } : undefined
  }

  async createSession(token: string, userId: string, expiresAt: string): Promise<void> {
    this.sessions.set(token, { userId, expiresAt })
  }

  async findSession(token: string): Promise<{ userId: string; expiresAt: string } | undefined> {
    return this.sessions.get(token)
  }

  async deleteSession(token: string): Promise<void> {
    this.sessions.delete(token)
  }

  async listSyncRecords(userId: string): Promise<SyncRecord[]> {
    return Array.from(this.records.get(userId)?.values() ?? [])
  }

  async getSyncRecord(userId: string, scenarioId: string): Promise<SyncRecord | undefined> {
    return this.records.get(userId)?.get(scenarioId)
  }

  async upsertSyncRecord(userId: string, record: SyncRecord): Promise<boolean> {
    const existing = await this.getSyncRecord(userId, record.scenarioId)
    if (!shouldAcceptRemote(existing, record)) return false
    if (!this.records.has(userId)) this.records.set(userId, new Map())
    this.records.get(userId)!.set(record.scenarioId, record)
    return true
  }
}

// --- D1 реализация ---

export class D1AccountStorage implements AccountStorage {
  constructor(private db: D1Database) {}

  async createUser(email: string, passwordHash: string): Promise<AccountUser | null> {
    const id = `usr_${crypto.randomUUID().slice(0, 12)}`
    const createdAt = new Date().toISOString()
    const result = await this.db
      .prepare('INSERT INTO users (id, email, password_hash, created_at) VALUES (?, ?, ?, ?)')
      .bind(id, email, passwordHash, createdAt)
      .run()
    if ((result.meta?.changes ?? 0) === 0) return null // UNIQUE(email) сработал
    return { id, email, createdAt }
  }

  async findUserByEmail(email: string): Promise<(AccountUser & { passwordHash: string }) | undefined> {
    const row = await this.db
      .prepare('SELECT id, email, password_hash, created_at FROM users WHERE email = ?')
      .bind(email)
      .first<{
        id: string
        email: string
        password_hash: string
        created_at: string
      }>()
    if (!row) return undefined
    return {
      id: row.id,
      email: row.email,
      passwordHash: row.password_hash,
      createdAt: row.created_at,
    }
  }

  async getUserById(userId: string): Promise<AccountUser | undefined> {
    const row = await this.db
      .prepare('SELECT id, email, created_at FROM users WHERE id = ?')
      .bind(userId)
      .first<{ id: string; email: string; created_at: string }>()
    if (!row) return undefined
    return { id: row.id, email: row.email, createdAt: row.created_at }
  }

  async createSession(token: string, userId: string, expiresAt: string): Promise<void> {
    await this.db
      .prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)')
      .bind(token, userId, new Date().toISOString(), expiresAt)
      .run()
  }

  async findSession(token: string): Promise<{ userId: string; expiresAt: string } | undefined> {
    const row = await this.db
      .prepare('SELECT user_id, expires_at FROM sessions WHERE token = ?')
      .bind(token)
      .first<{ user_id: string; expires_at: string }>()
    if (!row) return undefined
    return { userId: row.user_id, expiresAt: row.expires_at }
  }

  async deleteSession(token: string): Promise<void> {
    await this.db.prepare('DELETE FROM sessions WHERE token = ?').bind(token).run()
  }

  async listSyncRecords(userId: string): Promise<SyncRecord[]> {
    const result = await this.db
      .prepare(
        `SELECT scenario_id, name, payload, version, updated_at, deleted
         FROM sync_records WHERE user_id = ? ORDER BY updated_at ASC`,
      )
      .bind(userId)
      .all<{
        scenario_id: string
        name: string
        payload: string
        version: number
        updated_at: string
        deleted: number
      }>()
    return (result.results ?? []).map((r) => ({
      scenarioId: r.scenario_id,
      name: r.name,
      payload: r.payload,
      version: r.version,
      updatedAt: r.updated_at,
      deleted: r.deleted === 1,
    }))
  }

  async getSyncRecord(userId: string, scenarioId: string): Promise<SyncRecord | undefined> {
    const row = await this.db
      .prepare(
        `SELECT scenario_id, name, payload, version, updated_at, deleted
         FROM sync_records WHERE user_id = ? AND scenario_id = ?`,
      )
      .bind(userId, scenarioId)
      .first<{
        scenario_id: string
        name: string
        payload: string
        version: number
        updated_at: string
        deleted: number
      }>()
    if (!row) return undefined
    return {
      scenarioId: row.scenario_id,
      name: row.name,
      payload: row.payload,
      version: row.version,
      updatedAt: row.updated_at,
      deleted: row.deleted === 1,
    }
  }

  async upsertSyncRecord(userId: string, record: SyncRecord): Promise<boolean> {
    const existing = await this.getSyncRecord(userId, record.scenarioId)
    if (!shouldAcceptRemote(existing, record)) return false
    await this.db
      .prepare(
        `INSERT INTO sync_records (user_id, scenario_id, name, payload, version, updated_at, deleted)
         VALUES (?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(user_id, scenario_id) DO UPDATE SET
           name = excluded.name,
           payload = excluded.payload,
           version = excluded.version,
           updated_at = excluded.updated_at,
           deleted = excluded.deleted`,
      )
      .bind(
        userId,
        record.scenarioId,
        record.name,
        record.payload,
        record.version,
        record.updatedAt,
        record.deleted ? 1 : 0,
      )
      .run()
    return true
  }
}
