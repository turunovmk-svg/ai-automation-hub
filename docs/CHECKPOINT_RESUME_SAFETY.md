# Checkpoint/resume safety contract

Status: source-level hardening; not runtime-verified until Android unit tests and compilation pass.

## Safety rules

- A checkpoint is bound to the exact saved workflow snapshot (ID, name, version, executable steps, and connections). A mismatch is rejected.
- Every step ID, including nested branch/loop IDs, must be nonblank and unique before a checkpoint can be resumed.
- Completed IDs inside mutually exclusive `Condition` or `UserConfirmation` branches must be compatible with a single selected branch. A checkpoint claiming progress in both sides is rejected, because global step IDs alone cannot safely represent two contradictory execution paths.
- Within every ordered step list, completed direct-child IDs must form a prefix. A checkpoint that marks a later nested sibling complete while an earlier sibling is incomplete is rejected; otherwise the engine's ID-based skip could silently omit unfinished work.
- Checkpoints inside `Foreach` or `Loop` are marked `resumeSafe=false`. These bodies do not persist a durable iteration cursor, so resuming from the middle could repeat external side effects. The runner must stop rather than silently restart from the beginning.
- `ModelGson` explicitly deserializes `resumeSafe`. If the field is absent or null, it defaults to `false`: old checkpoint formats cannot prove that a loop cursor is safe.
- Checkpoint persistence failure must fail the execution rather than continue as though progress were durable. Both storage APIs that return `false` and storage APIs that throw are treated as failures; cleanup is best-effort and does not expose storage exception text.
- Checkpoint replacement and deletion use a synchronous invalidation marker (`cp_invalid_<scriptId>`). The marker is written before replacing/removing the snapshot and cleared only after the operation commits. If the process dies mid-operation or cleanup fails, resume rejects the stale checkpoint rather than trusting the previous value.
- Legacy plaintext checkpoint migration is isolated per entry. A malformed legacy value must not crash runner initialization; valid checkpoint data is removed from plaintext storage only after an encrypted copy is already present or synchronously committed. A malformed invalidation marker is migrated as an invalid marker, preserving fail-closed behavior.
- A fresh (non-resume) run must successfully invalidate any checkpoint from an earlier invocation before it can start executing steps. The UI's `hasCheckpoint` check also treats an invalidation marker as no resumable checkpoint.


- Pending confirmations are claimed by re-reading the exact record and synchronously removing it while holding the repository monitor. The claim verifies the script ID, unresolved state, and expected step ID. Concurrent approve/reject requests for the same pending record must not both proceed; a failed commit grants no approval.
- Rejection claims the pending record before invalidating its checkpoint and serializes that operation with execution-start registration, so it cannot clear a checkpoint while a new run is acquiring ownership of the same script ID. If checkpoint invalidation fails, it attempts to restore the pending record so the user can retry. These guarantees are process-local and rely on the runner's shared execution map, singleton repository, and SharedPreferences' synchronous commit; multi-process writers would need a cross-process transactional store.

## Persistence exception handling

Execution failures from `ScriptExecutionException` also use a fixed public error code and omit free-form exception text and classifier explanations from persisted logs/results. The classifier still receives the exception internally, but only its bounded category and transient flag are recorded.

Saving execution history and pending confirmations treats storage exceptions the same as a failed synchronous commit and returns `false`. This lets the runner surface a persistence failure instead of allowing a storage exception to escape after workflow side effects may already have happened. This does not make a failed history write recoverable; the UI must warn the user to verify external effects before retrying.


Execution-history reads skip malformed or wrongly typed individual records and return an empty list if the backing storage itself cannot be enumerated. Clearing history returns `false` on storage exceptions. Retention calculations likewise ignore invalid records so one corrupt item does not prevent new valid history from being saved; invalid entries are not automatically deleted by this recovery path.

Pending-confirmation storage reads, consume/removal operations and listing now fail closed on storage exceptions: a failed consume returns no claim, so the approval path must not execute the protected action. Malformed individual pending records are skipped without crashing the list screen. The in-process repository monitor does not provide a cross-process transaction guarantee.
## Pending approval / execution reservation race

The runner reserves the per-script execution slot under the same `running` monitor **before** consuming a pending confirmation. The reserved token is passed to the internal resume path, which verifies that it still owns that exact token; cleanup uses conditional map removal so it cannot remove a newer run's token. A competing fresh run or second approval must fail before the pending record is consumed. The execution-start marker is emitted immediately before the first not-yet-completed step, rather than during preflight. For any failed/cancelled resume result before that marker, the runner attempts to restore the consumed approval; this uses the execution boundary instead of a short allowlist of error codes. Restoration is a separate synchronized repository operation: it writes only when the original key is absent, or succeeds idempotently if the exact serialized record is already present; it never overwrites a different record under that key. Unexpected exceptions are converted to a fixed safe error. If restoration fails, the runner reports the failure explicitly; on cancellation it also attempts to write a non-sensitive history record while preserving cancellation semantics. Once the marker fires, automatic restoration is forbidden because an external effect may have occurred. The remaining storage-failure and exact-boundary cases require fault-injection tests before release. These locks are process-local, not cross-process.

Still required before release: regression tests for approve-vs-fresh-run, approve-vs-approve, approve-vs-reject, cancellation around reservation/claim, and confirmation that a consumed approval cannot be restored after the resumed action may have run. Static source review is not a substitute for those tests.

## Deliberate limitation

Iteration-aware resume is not implemented. The safe behavior is to reject a checkpoint written while executing a repeated body. A future implementation must persist and validate the loop/foreach step ID, iteration cursor, collection identity/snapshot, variables, completed nested step IDs, and workflow fingerprint before allowing resume.

## Exactly-once caveat

There is still a general crash window between an external side effect completing and its checkpoint being durably written. Without idempotency support from the external service, the app cannot guarantee exactly-once delivery. The UI and logs must not promise exactly-once behavior.

## Verification required

Before release, run on the final integrated branch:

- `./gradlew :app:compileDebugKotlin --no-daemon`
- `./gradlew :app:compileDebugUnitTestKotlin --no-daemon`
- `./gradlew :app:testDebugUnitTest --no-daemon`

Regression tests must cover unsafe checkpoint serialization, missing `resumeSafe` metadata, loop resume rejection, workflow fingerprint mismatch, duplicate IDs, invalid-checkpoint rejection before the execution-start marker, and normal top-level/conditional resume. The current regression source includes a check that a fingerprint-mismatched checkpoint fails before the listener or external action runs; it has not been executed yet. Source inspection is not a substitute for these results.
