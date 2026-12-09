# Free-first Cloudflare backend

This Worker implements the API used by the Android app for account login and workflow sync. It uses Cloudflare Workers + D1; it does not require a paid server, but deployment depends on the account's current Cloudflare free-tier limits.

## API

- `GET /health` — health probe.
- `POST /auth/register` — creates a user (`username`, `password`; password must be at least 12 characters), returns a bearer token.
- `POST /auth/login` — verifies credentials and returns a bearer token.
- `POST /auth/sync` — merges workflows and returns the server's workflow list.
- `GET /api/v1/scripts` — fetches workflows.
- `POST /api/v1/scripts` — saves one workflow as `{"script": {...}}`.

Passwords are PBKDF2-HMAC-SHA256 hashed with a random per-user salt (210,000 iterations). API tokens are signed HS256 JWTs with a 30-day expiry. Responses are not cacheable, bodies/workflow sizes are bounded, SQL uses prepared statements, and sync is scoped to the authenticated user. This API is intended for the native Android client and does not enable wildcard browser CORS. The Worker also limits each source IP hash to 10 login attempts and 10 registration attempts per 15-minute bucket using D1. Configure Cloudflare edge rate limiting as an additional layer before exposing this endpoint publicly; IP-based limits alone do not prevent distributed abuse.

**Important limitations:** this API currently syncs workflows only. It does not sync settings or API secrets, and the app must never send plaintext secrets to this server. Cross-device secret sync requires a separately designed client-side encrypted vault and explicit user consent.

## Deploy

1. Install Node.js and Wrangler on any available device/environment.
2. From this directory, create a D1 database and note its ID:
   `wrangler d1 create ai-automation-hub`
3. Replace `database_id` in `wrangler.toml` with the returned ID.
4. Apply the schema:
   `wrangler d1 migrations apply ai-automation-hub --remote`
5. Set a strong signing secret (at least 32 random bytes):
   `wrangler secret put AUTH_SECRET`
6. Deploy:
   `wrangler deploy`
7. Set the deployed HTTPS Worker URL in Integrations inside the Android app.

Do not commit `AUTH_SECRET`, passwords, access tokens, or the D1 database ID for a real deployment. Keep the Worker URL on HTTPS.
