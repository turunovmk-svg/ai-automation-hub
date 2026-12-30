# Package 3 — Persistent Mode runtime contract

## Goal
A user submits one task and the agent continues through bounded multi-step work without requiring a new chat message after every step. This is not equivalent to a recurring WorkManager schedule or a script checkpoint.

## States
`IDLE → RUNNING → PAUSE_REQUESTED → PAUSED`; `RUNNING → WAITING_APPROVAL`; any ambiguous process/storage state enters `RECOVERY_REQUIRED`; terminal states are `COMPLETED`, `FAILED`, and `STOPPED`.

## Safety invariants
- Every state change has a monotonically increasing revision and must be durably persisted before external side effects.
- Resume from PAUSED, WAITING_APPROVAL, or RECOVERY_REQUIRED is an explicit user action and requires a verified checkpoint.
- An approval is bound to the exact pending confirmation ID; approval of one action cannot authorize another.
- Never automatically restart a task after process death when checkpoint state is absent, unreadable, invalidated, stale, or mismatched.
- Enforce a finite step budget and absolute deadline; a retry/failure budget is also part of the task limits.
- Stop is terminal. Starting over creates a new task identity; it is not a resume.
- Do not store secrets or full prompt/action payloads in the lifecycle record. Persist only identifiers, bounded counters, timestamps, state and safe status codes.
- WorkManager is a scheduling mechanism, not proof of a persistent autonomous agent loop. Foreground-only browser/accessibility actions must yield a clear waiting-for-device state rather than pretend to run headlessly.

## Implementation stages
1. **Policy/state machine (current first slice):** pure Kotlin transition contract and JVM tests. Not yet wired to storage or UI.
2. **Durable repository:** encrypted/transactional task-state persistence, optimistic revision checks, recovery inspection, migration and fault-injection tests.
3. **Runner orchestration:** checkpointed bounded task loop; pause/stop cancellation; approval round-trip; no side-effect replay; explicit recovery.
4. **Operator UI:** task detail, current objective, next action, pause/resume/stop, approvals, budget/deadline, recovery reasons. Every button calls the durable repository/runner; no decorative toggles.
5. **Verification:** process-death and storage-failure tests, concurrency/idempotency tests, exact-head Android/backend CI, then device test only under the existing authorization boundary.

## Acceptance gate
Persistent Mode is not complete until stages 2–5 are implemented and tested. The policy introduced in this commit is a foundation only; it must not be exposed as a working feature before runtime wiring.
