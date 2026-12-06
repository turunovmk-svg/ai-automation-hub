CREATE TABLE IF NOT EXISTS browser_sessions (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  runner_url TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('created', 'opened', 'closed')),
  url TEXT,
  created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_browser_sessions_user_created
  ON browser_sessions(user_id, created_at DESC);
