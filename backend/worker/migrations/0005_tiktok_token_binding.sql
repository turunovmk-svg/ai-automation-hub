CREATE TABLE IF NOT EXISTS tiktok_user_tokens (
  user_id TEXT PRIMARY KEY NOT NULL,
  refresh_token_hash TEXT NOT NULL UNIQUE,
  updated_at TEXT NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
