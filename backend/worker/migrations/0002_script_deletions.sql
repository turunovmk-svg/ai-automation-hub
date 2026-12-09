PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS deleted_scripts (
  user_id TEXT NOT NULL,
  script_id TEXT NOT NULL,
  version INTEGER NOT NULL,
  deleted_at TEXT NOT NULL,
  PRIMARY KEY (user_id, script_id),
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_deleted_scripts_user_deleted
  ON deleted_scripts(user_id, deleted_at DESC);
