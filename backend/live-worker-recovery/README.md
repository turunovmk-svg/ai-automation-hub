# Live Cloudflare queue-worker source recovery

This directory is a forensic source snapshot recovered from the deployed `ai-automation-hub-backend` Worker source map on 2026-12-16.

## Scope and safety

- The production Worker, production D1 database, secrets, bindings, and DNS were not changed.
- These files are preserved separately from `backend/src` and `backend/worker/src` because the live queue consumer is a different implementation from the account API.
- This is a source recovery snapshot, **not a deployable Worker package**. The deployed source map did not include type-only modules, package/lock files, or a complete reproducible build manifest. Do not point Wrangler at this directory until missing type definitions and build dependencies are reconstructed and reviewed.
- The isolated account API remains a separate deployment target and must not replace the live queue Worker.
- No deployment, migration, or live write-endpoint test was performed.

## Recovered files

The TypeScript files here are byte-for-byte source text recovered from the live Worker's source map. Compare them with the deployed bundle before any future deployment.