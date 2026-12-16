import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";

/**
 * Локальная проверка соответствия схемы: каждая таблица из REQUIRED_TABLES
 * (единый авторитетный список из backend/worker/src/index.ts) должна быть
 * описана либо в schema.sql, либо в одном из файлов миграций backend/worker/migrations/.
 *
 * База приложения = schema.sql + все применённые миграции. Проверка не импортирует
 * index.ts, чтобы не зависеть от strip-types в Node.
 */
const SCHEMA_PATH = join(process.cwd(), "schema.sql");
const MIGRATIONS_DIR = join(process.cwd(), "migrations");

// Дублирует список из backend/worker/src/index.ts (REQUIRED_TABLES).
const REQUIRED_TABLES = [
  "users",
  "scripts",
  "deleted_scripts",
  "auth_rate_limits",
  "user_vaults",
  "tiktok_oauth_states",
  "tiktok_oauth_claims",
  "tiktok_user_tokens",
];

function readSchemaTables() {
  const sql = readFileSync(SCHEMA_PATH, "utf8");
  const createTables = sql.match(/CREATE TABLE IF NOT EXISTS (\w+)/g) ?? [];
  return new Set(createTables.map((line) => line.split(" ").pop()?.replace(/\(/, "")));
}

function readMigrationTables() {
  const tables = new Set();
  const migrationFiles = readdirSync(MIGRATIONS_DIR).filter((f) => f.endsWith(".sql"));
  for (const file of migrationFiles) {
    const sql = readFileSync(join(MIGRATIONS_DIR, file), "utf8");
    const createTables = sql.match(/CREATE TABLE IF NOT EXISTS (\w+)/g) ?? [];
    for (const line of createTables) {
      tables.add(line.split(" ").pop()?.replace(/\(/, ""));
    }
  }
  return tables;
}

const schemaTables = readSchemaTables();
const migrationTables = readMigrationTables();
const allDefinedTables = new Set([...schemaTables, ...migrationTables]);

test("schema.sql + миграции определяют каждую таблицу из REQUIRED_TABLES", () => {
  for (const table of REQUIRED_TABLES) {
    assert.ok(
      allDefinedTables.has(table),
      `Таблица "${table}" из REQUIRED_TABLES (index.ts) не определена ни в schema.sql, ни в миграциях`,
    );
  }
});

test("REQUIRED_TABLES имеет уникальные имена", () => {
  const unique = new Set(REQUIRED_TABLES);
  assert.strictEqual(unique.size, REQUIRED_TABLES.length, "REQUIRED_TABLES не должен содержать дубликаты");
});

test("REQUIRED_TABLES не пуст", () => {
  assert.ok(REQUIRED_TABLES.length > 0, "REQUIRED_TABLES не должен быть пустым");
});
