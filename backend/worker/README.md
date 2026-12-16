# Free-first Cloudflare backend

This Worker implements the API used by the Android app for account login and workflow sync. It uses Cloudflare Workers + D1 and is designed for the Cloudflare free tier, subject to current account limits.

## Deployment configuration — important

The canonical Wrangler configuration is `backend/worker/wrangler.toml`. The legacy `backend/wrangler.toml` is kept as a compatible entry point for commands run from `backend/`; both configs must use the same D1 database ID and database name.

The repository intentionally does **not** contain the live D1 database UUID or any Cloudflare secrets. Before deploying:
1. In Cloudflare Dashboard → Workers & Pages → D1, open the existing database **ai-automation-hub-db** and copy its database UUID.
2. Replace `REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID` in both Wrangler files with that UUID. Do not create a second database just to satisfy this template.
3. From `backend/worker/`, run `npx wrangler d1 migrations list ai-automation-hub-db --remote` and inspect the existing migration state before applying anything. Back up production data first. Do not apply the baseline schema on top of an already-migrated database.
4. Set the Worker secret interactively: `npx wrangler secret put AUTH_SECRET`. Use at least 32 bytes of cryptographically random data. Never commit it or paste it into chat.
5. Configure TikTok secrets only if the feature is enabled and the developer app/callback are ready: `TIKTOK_CLIENT_KEY`, `TIKTOK_CLIENT_SECRET`, and `TIKTOK_REDIRECT_URI`. The redirect URI must exactly match the HTTPS callback registered with TikTok.
6. Deploy from `backend/worker/` with `npx wrangler deploy`, then verify `GET /health` returns HTTP 200. Do not run migrations or deploy until the database UUID and current migration state have been verified.

**Important:** this repository change prepares consistent deployment configuration, but cannot populate the real database UUID, set account secrets, apply remote migrations, or deploy to your Cloudflare account without authenticated Cloudflare access. A public health response alone is not proof that every Android integration works.

## API

- `GET /health` — health/schema readiness probe.
- `POST /auth/register` — creates a user (`username`, `password`; password must be at least 12 characters), returns a bearer token.
- `POST /auth/login` — verifies credentials and returns a bearer token.
- `POST /auth/sync` — merges workflows and deletion tombstones; conflicting same-version edits return HTTP 409.
- `GET /api/v1/scripts` and `POST /api/v1/scripts` — fetch/save workflows.
- `GET /auth/vault` and `PUT /auth/vault` — store an opaque client-encrypted vault blob.
- `POST /oauth/tiktok/start`, `GET /oauth/tiktok/callback`, `POST /oauth/tiktok/claim`, `POST /oauth/tiktok/refresh` — server-side TikTok OAuth flow.

Passwords are PBKDF2-HMAC-SHA256 hashed with a random per-user salt (210,000 iterations). API tokens are signed HS256 JWTs with a 30-day expiry. Responses are not cacheable, request/workflow sizes are bounded, SQL uses prepared statements, and sync is scoped to the authenticated user. The Worker does not enable wildcard browser CORS. Rate limits use hashed source IPs in D1; configure Cloudflare edge rate limiting as an additional layer before public production use.

## Vault safety

The Worker stores only an opaque client-encrypted blob and cannot decrypt it. The Android client must derive a key from a user-held passphrase and AES-GCM encrypt the allowlisted settings/secrets before upload. The passphrase and plaintext must never be sent to the Worker. If the passphrase is lost, the encrypted copy cannot be recovered; clearly disclose this before overwrite/restore.

## Local smoke-test checklist

Use a dedicated test database and disposable account (the backend does not implement account deletion/password reset):
1. Confirm all ordered migrations are applied; migration `0006_vault_aad_version.sql` is required before vault/TikTok use.
2. Verify `GET /health` returns HTTP 200.
3. Register a disposable account with a unique username and a 12+ character test password.
4. Call `POST /auth/sync` with `Authorization: Bearer TOKEN` and body `{"scripts":[]}`; verify the returned scripts/deletions fields.
5. Verify invalid credentials return 401 and repeated login/register attempts are rate-limited with 429.
6. Verify a new test account's `GET /auth/vault` returns `{"success":true,"vault":null}`; upload and restore only a disposable encrypted vault.
7. Test Android login, sync, conflict handling, and vault restore against the test environment before production use.

Workflow payloads are checked server-side for obvious literal credentials in HTTP-step headers, query parameters, URLs and request bodies. This is defense-in-depth, not a guarantee that arbitrary secrets in free-form content are detected.

## Production account API database (isolated from workflow queue DB)

The account/sync/vault API is intentionally configured as a separate Worker named `ai-automation-hub-account-api` and uses the dedicated D1 database `ai-automation-hub-accounts`. It must **not** be pointed at the existing `ai-automation-hub-db`: that database belongs to the queue-based workflow runner and has a different schema.

The dedicated database has been created in Cloudflare (EU jurisdiction), and migrations `0001_initial.sql` through `0006_vault_aad_version.sql` have been applied. The `d1_migrations` table is seeded with those migration names to prevent a future Wrangler migration run from attempting the non-idempotent `0006` ALTER twice. The schema check confirms all eight required tables and the `user_vaults.aad_version` column.

Configured D1 UUID: `b15c4b73-767f-4a44-bc15-9a492625ae75`.

Before this Worker can serve requests, deploy the code from this directory and set the signing secret through Wrangler (never put it in TOML or Git):

```sh
cd backend/worker
npx wrangler secret put AUTH_SECRET
npx wrangler deploy
```

Use a unique, high-entropy random value of at least 32 bytes for `AUTH_SECRET`. If enabling TikTok OAuth, separately set `TIKTOK_CLIENT_KEY`, `TIKTOK_CLIENT_SECRET`, and `TIKTOK_REDIRECT_URI`. Verify `GET /health` returns HTTP 200 before configuring the Android client to use `https://ai-automation-hub-account-api.<your-workers-subdomain>.workers.dev`.

The existing queue-based Worker `ai-automation-hub-backend` was inspected read-only and has been left untouched. The source currently in `backend/src` is not identical to its deployed queue-consumer bundle; the root `backend/wrangler.toml` carries an explicit no-deploy warning until that source discrepancy is resolved.
