# Cloudflare readiness audit — read-only

No Cloudflare resource, secret, binding, queue, migration, or deployment was changed.

- Live Worker: `ai-automation-hub-backend`.
- Live D1 binding: `ai-automation-hub-db`, ID `b48a0a36-9a8e-4b91-bba3-d2c09f706a21`.
- Live Queue: `workflow-runs`, dead-letter queue `workflow-runs-dlq`.
- Repository Wrangler config previously used a prototype Worker name, empty D1 ID and wrong database name. This branch now reflects observed identifiers and adds Queue producer/consumer and scheduled outbox publisher settings. Repository-only; not deployed.
- Source JWT validation requires `AUTH_SECRET`; live workflow Worker secret inventory showed `API_TOKEN` and did not show `AUTH_SECRET`. Secret values were not read. A read-only account script listing returned only `ai-automation-hub-backend`; the repository's `ai-automation-hub-account-api` config is not deployed in this account, so there is no live issuer Worker here to compare or validate against. Do not substitute `API_TOKEN` or generate a new signing secret: that could invalidate existing tokens or fail to match the issuer.
- Read-only SQL inspection confirmed live `d1_migrations` contains only migrations 001–008; repository migration `009_workflow_ownership.sql` is not recorded as applied.
- Read-only `PRAGMA table_info` confirmed `owner_id` is absent from live `workflows`, `workflow_runs`, and `idempotency_keys`, although current source relies on those columns for owner-scoped queries and inserts. This is a hard runtime/schema blocker, not merely an unverified assumption.

## Deployment blockers
1. Provision/verify `AUTH_SECRET` through approved secret management and confirm it matches the account JWT issuer; never commit its value.
2. Pass exact-head CI: TypeScript build, API tests, SQL atomicity/migration tests and queue tests. The isolated SQLite migration chain is the safe schema-validation environment available without creating/changing Cloudflare resources; it is not a substitute for a separately provisioned non-production D1 database.
3. Reconcile migration 009 and owner columns/indexes in a reviewed migration plan. The live schema currently lacks owner isolation; do not deploy this branch against it or apply a migration blindly.
4. Verify live Worker source/version and binding parity before deployment.
5. Test redelivery, expired-lease recovery, DLQ retry policy and owner isolation end-to-end in non-production. Unit/integration tests cover duplicate delivery, expired-lease recovery, stale-token fencing, transient D1 failures and queue configuration; live end-to-end validation still requires a non-production D1/Queue environment.

Status: **not cleared for deployment**. No deploy or live resource mutation was performed.
