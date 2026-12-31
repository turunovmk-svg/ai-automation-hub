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

## Latest implementation checkpoint — 2026-12-31

- Runtime is now wired to `ScriptRunner`; Routes starts tasks and History controls the same process-wide runtime instance. History refreshes persisted status while tasks are active.
- Added coordinator regression coverage proving STOPPED is terminal and cannot be transitioned back to RUNNING, even with explicit resume/checkpoint flags.
- Added restart coverage proving a persisted exact approval ID remains bound to the waiting task and cannot resume execution without a verified durable checkpoint.
- The coordinator now reports a duplicate task ID as `ALREADY_EXISTS`, preserving history without mislabeling a normal conflict as storage failure. Reconciliation tests cover interrupted RUNNING/PAUSE_REQUESTED/PAUSED tasks and retry after unreadable storage.
- Cancellation result mapping is a pure policy with regression tests: stop wins over pause, pause requires a verified checkpoint, and all other cancellations resolve to RECOVERY_REQUIRED. This tests the decision function, not Android coroutine/runner lifecycle.
- These tests validate policy/coordinator safety only. They do not prove process-death-safe background execution or full runner integration under real Android lifecycle conditions.
- Source verification gate: run the exact-head GitHub Actions checks after this test commit; process-death/device behavior remains unverified.

## Implementation stages
1. **Policy/state machine — implemented foundation:** pure Kotlin transition contract and JVM tests.
2. **Encrypted metadata repository — implemented foundation:** encrypted document, bounded size/count, optimistic revision checks, read-after-write verification, corrupt/unreadable storage fail-closed tests. No prompt or action payload is stored in the lifecycle record.
3. **Coordinator + in-process runner wiring — PARTIAL:** transitions are policy-checked and persisted before execution; the singleton runtime connects Routes and History to one ScriptRunner instance; approval IDs remain exact-match bound. Runtime cancellation/approval integration tests and run identity remain open.
4. **Runner orchestration — PARTIAL:** bounded runner, pause/stop requests, approval round-trip and explicit process-death recovery are wired. Integration proof for cancellation at every boundary, durable per-run IDs, and no replay of ambiguous external effects is still required. No foreground service/WorkManager guarantee is claimed.
5. **Operator UI — PARTIAL:** History shows persisted task states and clearly flags RECOVERY_REQUIRED; terminal records can be deleted. Task detail, objective, next action, pause/resume/stop and approval controls are still NOT COMPLETE.
6. **Verification — IN PROGRESS:** exact-head CI and tests must pass; process-death/concurrency/idempotency and device validation remain.

## Acceptance gate
Persistent Mode is not complete until runner orchestration, operator UI and recovery verification are implemented and tested. The metadata repository/coordinator are foundations only; they must not be exposed as a working autonomous feature before runtime wiring.
