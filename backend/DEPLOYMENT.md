# Backend and browser runner deployment checklist

The account-sync and browser-runner code is implemented, but it is **not deployed by CI**. The current Wrangler config still has an empty D1 `database_id` and `ENVIRONMENT=development`; do not treat the backend as production-ready until the steps below are completed.

## Cloudflare Worker + D1

1. Authenticate Wrangler with the Cloudflare account that owns the project.
2. Create the database: `npx wrangler d1 create ai-automation-hub-db`.
3. Copy the returned database ID into `backend/wrangler.toml` at `[[d1_databases]].database_id`. Never guess this ID.
4. Apply the complete migration set to the remote database from `backend/`: `npx wrangler d1 migrations apply ai-automation-hub-db --remote`.
5. Set a high-entropy API token: `npx wrangler secret put API_TOKEN`.
6. Configure the production environment as `ENVIRONMENT=production`; never deploy with the development default.
7. Set `BROWSER_RUNNER_URL` to the runner's HTTPS URL and `BROWSER_RUNNER_TOKEN` as a Worker secret.
8. Deploy only after type-check, unit tests, SQL atomicity checks, and a smoke test against the production D1 binding pass.

## Browser runner

Build and run the dedicated container described in `browser-runner/README.md`. Keep it behind HTTPS, use the same randomly generated token on the Worker and runner, and block private/internal networks at the hosting firewall. Do not deploy the runner with a guessed URL or a weak token.

## X OAuth

Create an X developer app and register the callback URI shown in the app's Integrations screen. Enter its public Client ID in the app. Never put an X client secret into the Android APK. The exact callback URI must be accepted by X for the selected app type; if the developer portal rejects the custom URI, register a supported HTTPS callback and update the app URI consistently before enabling it for users.
