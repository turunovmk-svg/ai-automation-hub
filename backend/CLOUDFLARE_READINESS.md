# Cloudflare readiness audit — read-only

No Cloudflare resource, secret, binding, queue, migration, or deployment was changed.

- Live Worker: `ai-automation-hub-backend`.
- Live D1 binding: `ai-automation-hub-db`, ID `b48a0a36-9a8e-4b91-bba3-d2c09f706a21`.
- Live Queue: `workflow-runs`, dead-letter queue `workflow-runs-dlq`.
- Repository Wrangler config previously used a prototype Worker name, empty D1 ID and wrong database name. This branch now reflects observed identifiers and adds Queue producer/consumer and scheduled outbox publisher settings. Repository-only; not deployed.
- Source JWT validation requires `AUTH_SECRET`; live Worker secrets inventory showed `API_TOKEN` and did not show `AUTH_SECRET`. Secret values were not read. Do not substitute `API_TOKEN` without verifying the account JWT issuer contract.
- Read-only SQL inspection confirmed live `d1_migrations` contains only migrations 001–008; repository migration `009_workflow_ownership.sql` is not recorded as applied.
- Read-only `PRAGMA table_info` confirmed `owner_id` is absent from live `workflows`, `workflow_runs`, and `idempotency_keys`, although current source relies on those columns for owner-scoped queries and inserts. This is a hard runtime/schema blocker, not merely an unverified assumption.

## Deployment blockers
1. Provision/verify `AUTH_SECRET` through approved secret management and confirm it matches the account JWT issuer; never commit its value.
2. Pass exact-head CI: TypeScript build, API tests, SQL atomicity/migration tests and queue tests.
3. Reconcile migration 009 and owner columns/indexes in a reviewed migration plan. The live schema currently lacks owner isolation; do not deploy this branch against it or apply a migration blindly.
4. Verify live Worker source/version and binding parity before deployment.
5. Test redelivery, expired-lease recovery, DLQ behavior and owner isolation end-to-end in non-production.

Status: **not cleared for deployment**. No deploy or live resource mutation was performed.
