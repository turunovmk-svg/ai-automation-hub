# Free-first Cloudflare backend

This Worker implements the API used by the Android app for account login and workflow sync. It uses Cloudflare Workers + D1; it does not require a paid server, but deployment depends on the account's current Cloudflare free-tier limits.

## API

- `GET /health` — health probe.
- `POST /auth/register` — creates a user (`username`, `password`; password must be at least 12 characters), returns a bearer token.
- `POST /auth/login` — verifies credentials and returns a bearer token.
- `POST /auth/sync` — merges workflows, accepts optional `deletions: [{id, version}]` tombstones, and returns `scripts` plus `deletedScripts`. Deletions are retained server-side so an old device cannot silently resurrect a deleted workflow.
- Equal-version divergent edits return HTTP 409 instead of silently overwriting one device's copy. A workflow can be restored only by sending a version greater than its deletion tombstone.
- Workflow versions must be incremented when editing; same-version byte-different JSON is treated conservatively as a conflict.
- `GET /api/v1/scripts` — fetches workflows.
- `POST /api/v1/scripts` — saves one workflow as `{"script": {...}}`.
- `POST /oauth/tiktok/start` — authenticated PKCE flow initializer; stores one-time state and verifier in D1 and returns the TikTok authorization URL.
- `GET /oauth/tiktok/callback` — exchanges the one-time authorization code server-side using Worker secrets, temporarily encrypts the token response with an AES-GCM key derived from `AUTH_SECRET`, and redirects to the app with a short-lived claim code.
- `POST /oauth/tiktok/claim` — authenticated one-time claim; validates state, decrypts the short-lived token bundle and deletes it.
- `POST /oauth/tiktok/refresh` — authenticated token refresh proxy; `TIKTOK_CLIENT_SECRET` remains server-side.

Passwords are PBKDF2-HMAC-SHA256 hashed with a random per-user salt (210,000 iterations). API tokens are signed HS256 JWTs with a 30-day expiry. Responses are not cacheable, bodies/workflow sizes are bounded, SQL uses prepared statements, and sync is scoped to the authenticated user. This API is intended for the native Android client and does not enable wildcard browser CORS. The Worker also limits each source IP hash to 10 login attempts and 10 registration attempts per 15-minute bucket using D1. Configure Cloudflare edge rate limiting as an additional layer before exposing this endpoint publicly; IP-based limits alone do not prevent distributed abuse.

**Encrypted vault:** `GET /auth/vault` and `PUT /auth/vault` store only an opaque client-encrypted blob (version, salt, IV, ciphertext). The Worker validates size/encoding and rejects stale versions but cannot decrypt it. The Android client must derive a key from a user-held vault passphrase and AES-GCM encrypt the allowlisted settings and secrets before upload. The passphrase and plaintext must never be sent to the Worker. If the user forgets the vault passphrase, the encrypted copy cannot be recovered; the UI must state this clearly and require explicit confirmation before overwrite/restore.

## Deploy

⚠️ **ВАЖНО ПЕРЕД РАЗВЁРТЫВАНИЕМ (déploiement):**

1. `database_id` в `wrangler.toml` сейчас содержит плейсхолдер `REPLACE_ME_WITH_REAL_D1_DATABASE_ID_DO_NOT_DEPLOY`. Перед развёртыванием замените его на реальный UUID базы D1 (получите через `wrangler d1 info <имя>`). Развёртывание с плейсхолдером не удастся.
2. `AUTH_SECRET` (минимум 32 байта, высокая энтропия) обязателен для подписи JWT. Без него `/auth/register`, `/auth/login`, `/auth/sync` и другие эндпоинты не работают.
3. **Схема production D1 не совпадает с `schema.sql` в репозитории.** Продакшн использует таблицы `workflows`, `workflow_runs`, `workflow_run_steps`, `idempotency_keys`, `outbox`, `sessions`, `sync_records`, `users(email,password_hash)`. Репозиторий содержит `scripts`, `deleted_scripts`, `auth_rate_limits`, `user_vaults`, `tiktok_oauth_states`, `tiktok_oauth_claims`, `tiktok_user_tokens`, `users(username,password_salt)`. **Не применяйте миграции репозитория к продакшен-базе без отдельного аудита и согласования.**
4. Не запускайте миграции (`wrangler d1 migrations apply`) на production без явного согласования и резервной копии.

1. Install Node.js and Wrangler on any available device/environment.
2. From this directory, create a D1 database and note its ID:
   `wrangler d1 create ai-automation-hub`
3. Replace `database_id` in `wrangler.toml` with the returned ID.
4. Apply all schema migrations (including workflow deletion tombstones, encrypted-vault and TikTok OAuth tables, plus vault AEAD-format metadata):
   `wrangler d1 migrations apply ai-automation-hub --remote`
5. Set a strong signing secret (at least 32 random bytes):
   `wrangler secret put AUTH_SECRET`
6. Deploy once to obtain the Worker HTTPS hostname:
   `wrangler deploy`
7. In TikTok Developer Portal, register the exact HTTPS callback:
   `https://<worker-host>/oauth/tiktok/callback`
8. Set TikTok credentials as Worker secrets (never in the Android app):
   `wrangler secret put TIKTOK_CLIENT_KEY`
   `wrangler secret put TIKTOK_CLIENT_SECRET`
   `wrangler secret put TIKTOK_REDIRECT_URI`
   Set `TIKTOK_REDIRECT_URI` to the exact callback URI from step 7, then deploy again:
   `wrangler deploy`
9. Set the deployed HTTPS Worker root URL in Integrations inside the Android app.

Do not commit `AUTH_SECRET`, passwords, access tokens, or the D1 database ID for a real deployment. Keep the Worker URL on HTTPS.


## Local smoke-test checklist (after configuring D1 and AUTH_SECRET)

1. GET /health should return HTTP 200 and a JSON success response.
2. Register a disposable test account through POST /auth/register using a unique username and a long test password.
3. Confirm the response contains a bearer token; do not paste it into issues, logs, or chat.
4. Send POST /auth/sync with Authorization: Bearer TOKEN and JSON body {"scripts":[]}; expect success and an empty scripts array.
5. Send 11 registration or login requests from the same source IP in a 15-minute bucket; the last request should receive HTTP 429.
6. Use a dedicated test database. This backend does not implement account deletion or password reset, so do not use production data for smoke tests.
7. Apply all migrations, including `0003_encrypted_vault.sql`, `0004_tiktok_oauth.sql`, `0005_tiktok_token_binding.sql`, and `0006_vault_aad_version.sql`, before testing vault or TikTok OAuth endpoints. Migration `0006` is required for the authenticated-encryption format marker; `/health` intentionally returns HTTP 503 until this column exists.
8. `GET /auth/vault` for a newly registered test account should return `{"success":true,"vault":null}`.
9. Use the Android client to upload and restore a vault with a disposable account and a separate 12+ character passphrase; never manually submit plaintext secrets or real credentials to the Worker.


Workflow payloads are also checked server-side for obvious literal credentials inside HTTP-step headers, query parameters, URLs and request bodies. Sensitive values must be exact `{{secret:NAME}}` references (or `Bearer {{secret:NAME}}` for Authorization). This is defense-in-depth; body scanning is heuristic and does not guarantee detection of arbitrary secrets in free-form content.


## Backend unit-test harness — 2026-12-09
- Added `backend/worker/package.json` and Node 22 built-in tests for `containsInlineWorkflowCredential`, and added a dedicated `backend_unit_tests` CI job that does not install Android SDK packages.
- Tests cover literal sensitive headers, exact secret placeholders, URL/query/body credentials, nested branches, malformed query values and avoiding false positives on unrelated workflow data. Not run in this environment; Node's built-in TypeScript stripping is used to avoid external dependencies.


## Vault encryption compatibility

- New Android vault payloads set `aadVersion: 1`; AES-GCM authenticates the vault version as additional authenticated data. The Worker persists and returns `aad_version` so another device knows which decrypt mode to use.
- Payloads missing `aadVersion` are treated as legacy format `0` for backwards compatibility. Do not fall back to legacy decryption after an authenticated-format tag failure.
- Apply migration `0006_vault_aad_version.sql` to existing D1 databases before deploying this Worker revision. For a new D1 database, use the normal ordered migrations command above; do not manually apply `schema.sql` and then replay migrations on the same database, because the baseline schema already contains the migrated tables/columns.
