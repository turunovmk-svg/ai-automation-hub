# Live Cloudflare queue-worker source recovery

This directory is a forensic source snapshot recovered from the deployed `ai-automation-hub-backend` Worker source map on 2026-12-16.

## Scope and safety

- The production Worker, production D1 database, secrets, bindings, and DNS were not changed.
- These files are preserved separately from `backend/src` and `backend/worker/src` because the live queue consumer is a different implementation from the account API.
- The source map omitted type-only modules. `src/workflow/types.ts` is a reconstructed contract, not an exact recovered original. It must be checked against the deployed source and runtime behavior.
- A local package manifest and strict TypeScript configuration are provided for follow-up verification. The package is not yet validated by a completed install/typecheck/build in this environment.
- This directory intentionally has no Wrangler production configuration. Do not deploy it or point it at production resources until the recovered code, type contract, dependencies, D1 schema, Queue binding, auth configuration, and tests have been reviewed.

## Recovered runtime source

The eight runtime TypeScript files under `src/` were recovered from the live Worker's source map. Their text lengths were verified against the source map. The type-only source could not be recovered because it is erased from the deployed bundle; the reconstructed type contract is clearly separated from that verified runtime snapshot.

## Next validation steps

1. Install pinned dependencies and run `npm run typecheck`; fix all compiler errors.
2. Add unit tests for queue-message parsing, idempotency, lease claim/renewal, retry/poison handling, outbox publication, and scheduled recovery.
3. Compare every D1 query against the live `ai-automation-hub-db` schema.
4. Perform local tests with isolated D1/Queue resources only.
5. Do not deploy to the existing production Worker without explicit release approval.
