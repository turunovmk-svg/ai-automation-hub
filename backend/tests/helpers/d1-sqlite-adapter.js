// Адаптер: настоящий SQLite (node:sqlite) с API, совместимым с Cloudflare D1Database.
// Используется в тестах, чтобы D1RunStorage работал на реальном движке SQLite,
// а не на mock — это позволяет проверять атомарность условных UPDATE по-настоящему.
//
// ВАЖНО: это проверка движка SQLite локально, а НЕ Cloudflare D1 runtime.
// Схема поднимается из реальных миграций migrations/001..005.

import { DatabaseSync } from 'node:sqlite'
import fs from 'node:fs'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const MIGRATIONS_DIR = path.resolve(HERE, '../../migrations')

// Список миграций читается из каталога динамически, чтобы новые миграции
// (006, 007, ...) применялись автоматически.
const MIGRATION_FILES = fs.readdirSync(MIGRATIONS_DIR).filter(f => f.endsWith('.sql')).sort()

class SqliteD1Statement {
  constructor(db, sql, owner = null) {
    this.db = db
    this.sql = sql
    this.params = []
    this.owner = owner
  }

  bind(...params) {
    // node:sqlite не принимает undefined — маппим в null (как D1).
    this.params = params.map((p) => (p === undefined ? null : p))
    return this
  }

  run() {
    try {
      // Fault injection для тестов: db.failUpdateRun / failUpdateRunOnce
      const o = this.owner
      if (o && this.sql.includes('UPDATE workflow_runs')) {
        if (o.failUpdateRunOnce) {
          o.failUpdateRunOnce = false
          throw new Error('injected: failUpdateRunOnce')
        }
        if (o.failUpdateRun) throw new Error('injected: failUpdateRun')
      }
      const info = this.db.prepare(this.sql).run(...this.params)
      return { meta: { changes: Number(info.changes) } }
    } catch (e) {
      if (process.env.DEBUG_SQL) console.error('SQL FAILED:', this.sql, JSON.stringify(this.params), '|', e.message)
      throw e
    }
  }

  async all() {
    const rows = this.db.prepare(this.sql).all(...this.params)
    return { results: rows }
  }

  async first() {
    const row = this.db.prepare(this.sql).get(...this.params)
    return row === undefined ? null : row
  }
}

export class SqliteD1Database {
  constructor(_path = ':memory:', applyMigrations = true) {
    this.db = new DatabaseSync(':memory:')
    this.db.exec('PRAGMA foreign_keys = ON')
    if (applyMigrations) {
      for (const name of MIGRATION_FILES) {
        this.db.exec(readFileSync(path.join(MIGRATIONS_DIR, name), 'utf8'))
      }
    }
  }

  prepare(sql) {
    return new SqliteD1Statement(this.db, sql, this)
  }

  // D1Database API: exec для применения миграций напрямую
  exec(sql) {
    this.db.exec(sql)
  }

  // batch() в D1 атомарен — здесь транзакция SQLite.
  async batch(statements) {
    // Fault injection: db.failBatchWithSteps — полный updateRun (статус + шаги) падает
    if (this.failBatchWithSteps && statements.some((st) => st.sql.includes('workflow_run_steps'))) {
      throw new Error('injected: failBatchWithSteps')
    }
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const results = []
      for (const stmt of statements) {
        results.push(await stmt.run())
      }
      this.db.exec('COMMIT')
      return { results }
    } catch (err) {
      this.db.exec('ROLLBACK')
      throw err
    }
  }
}

/** Создать D1RunStorage поверх настоящего in-memory SQLite со схемой миграций. */
export async function createSqliteRunStorage(D1RunStorageClass) {
  const db = new SqliteD1Database()
  // workflows нужен из-за FK workflow_runs.workflow_id -> workflows(id)
  db.db.prepare(
    `INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
     VALUES ('wf_1', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`
  ).run()
  db.db.prepare(
    `INSERT OR IGNORE INTO workflows (id, name, version, definition, created_at, updated_at)
     VALUES ('wf-1', 'Test', 1, '{}', '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z')`
  ).run()
  return new D1RunStorageClass(db)
}

// Совместимость со старым именем, которое используют тесты
export { SqliteD1Database as SQLiteD1Adapter }
