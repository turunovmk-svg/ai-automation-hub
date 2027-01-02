# Isolated Cloudflare staging E2E

The staging E2E workflow is `.github/workflows/staging-e2e.yml`. It is intentionally scoped to the `fix/p0-main-kotlin-compile-2026-12-22` branch and the dedicated staging account/auth D1, workflow D1, Queue, and DLQ resources declared in that workflow. It must never be pointed at production resources.

## Enablement

Configure the repository Actions secret `CLOUDFLARE_API_TOKEN` with the minimum required permissions to manage Workers scripts, D1 databases/migrations, and Queues in the Cloudflare account. Never commit the token or paste it into logs/chat. The workflow preflight checks only whether the secret is present; the deploy step is the actual permission check.

## What a successful run proves

The workflow generates fresh staging-only JWT and poison-message secrets, applies staging D1 migrations, deploys the account and workflow Workers, binds the same JWT secret to both Workers, checks their health endpoints, and runs `scripts/staging-e2e.mjs` against real HTTP endpoints. The E2E script covers registration/login, authenticated owner isolation, stale lease recovery/redelivery, and poison-message delivery to the DLQ.

A green source/unit-test workflow is not a substitute for this live staging run. If the preflight skips deployment, no end-to-end claim should be made. Keep production Workers, databases, queues, and secrets untouched; do not merge or release as part of staging verification.
