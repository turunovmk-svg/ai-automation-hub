# Progress — AI Automation Hub

## Latest audit batch — 2026-12-30

- Code HEAD: `fb0c36cdca5e7b3b9403be973f926d3fae1b9eaa`; commits `e0e7a07`, `07acd4c`, `9394451`, `fb0c36c`.
- Fixed reset/approval race: checkpoint reset shares the decision lock and fails closed while unresolved confirmation exists.
- Reset API now reports typed outcomes; Routes UI explains when reset is blocked by an active run, unresolved confirmation, or secure-storage failure.
- CI [#52747792602](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52747792602) passed backend and Android compile/JVM unit tests on prior code HEAD `07acd4cd0e9770110138bb5dac97b06583ba2a5f`.
- Follow-up commits `9394451` and `fb0c36c` do not yet have exact-head CI evidence. APK packaging/upload and device tests were not performed.
- PR #23 remains open/Draft/unmerged; main base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Next: obtain exact-head CI for `fb0c36c`, then continue checkpoint recovery and provider/browser audit. No completion percentage asserted.
---

Updated: 2026-12-30 (UTC)

## Latest verified checkpoint

- Code HEAD verified: `a5ec17cf21ce7ec021ad5f8562d646cdc7db6902`.
- Exact-head CI run [#52732733030](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52732733030): backend passed; Android source compile and JVM unit tests passed.
- APK packaging and artifact upload were skipped/not performed. No device test was performed.
- PR #23 is open, Draft, and unmerged; required `main` base SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Latest code batch replaced unbounded per-workflow confirmation monitors with fixed-size lock striping. Regression tests cover deterministic stripe selection, 10,000 workflow IDs, `Int.MIN_VALUE` hash handling, and invalid stripe count.
- Browser automation still has a documented limitation: local proxy socket pinning does not prove that the actual WebView connection used the tunnel or that its socket IP is pinned.
- Documentation checkpoint refresh commits follow the verified code HEAD and can trigger new CI runs. The exact current branch HEAD must be checked before treating the code CI as the latest branch CI.

## Remaining acceptance work

1. Audit pending-confirmation decisions against concurrent active runs, checkpoint reset, rejection, cancellation, and orphan cleanup; add regression tests at reliable test seams.
2. Audit invalid/malformed checkpoint recovery and encrypted-storage failure UX; ensure no automatic replay of side effects.
3. Continue browser/provider, process-death, scheduling, and background execution review.
4. Verify backend deployment/source/config parity and authenticated owner-scoped storage end-to-end before production activation.
5. Recheck PR state, base SHA, and exact-head CI after the documentation commits.
6. Do not package/upload APK, install on a device, run device tests, merge, release, or deploy without explicit user approval.

## Progress accounting

No completion percentage is asserted. CI-green confirms only the source checks and JVM/backend tests that ran; it does not prove device behavior, native llama.cpp inference, production backend isolation, or release readiness.

---

Updated: 2026-12-28 (UTC)
Baseline HEAD before the documentation/safety commit: `27447efa78715e2df82d09989563d53077fd9378`; intermediate documentation HEAD: `0a653b6a8fd905d7a817cbe7cd78f0d5a5c13680`.

## Verified acceptance evidence
- [CI #52349610925](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52349610925): Android source checks and JVM unit tests passed.
- Same run: backend type-check, build, tests, account/sync tests, SQL idempotency check, and HTTP smoke tests passed.
- APK packaging and artifact upload were skipped.
- PR #23 was open and Draft; base SHA was `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.

## Work completed in the latest audited stage
- Added regression guard preventing a WorkManager process-death retry from silently starting over when a checkpoint exists.
- Added explicit-resume policy tests.
- Audited checkpoint validation and foreground browser background-scheduling gates.
- Found and fixed a schedule-state ordering issue: the worker previously marked a pending-network schedule as started before checking whether a checkpoint requires explicit resume. The update now occurs after the recovery gate.
- Further audit found that the foreground Routes UI calls `ScriptRunner.run(script)` directly and could bypass the worker-only checkpoint guard. Added the same fail-closed policy at the shared `ScriptRunner.run` boundary, so a fresh foreground run cannot silently replay a workflow with an existing checkpoint.
- Found that `SecurePreferences.getString` falls back to the default when encrypted storage is unavailable. Changed checkpoint detection to treat unavailable storage as an unknown/present checkpoint and added pure-policy regression tests. This prevents an inaccessible checkpoint from being mistaken for proof that a fresh run is safe. Exact-head CI for these newest changes is pending.

- Added an explicit checkpoint-reset control in the Routes editor, shown only when checkpoint state exists or cannot be read. A confirmation dialog warns that reset does not undo external effects and a new run may repeat them; reset never auto-starts the workflow.
- Changed checkpoint clearing to return success only when encrypted storage confirms durable removal. If storage is unavailable or removal cannot be verified, the UI reports failure and the fresh-run guard remains in place.

## Remaining work (not yet accepted as complete)
1. Verify the new explicit recovery/reset UI and durable-clear path on exact-head CI; check invalid checkpoints and pending confirmations.
2. Continue focused audit of process death, scheduling, browser/provider workflows, and side-effect replay.
3. Fix confirmed issues in coherent batches; run exact-head CI each time.
4. Update PR description with current SHA and latest evidence.
5. Final verification: PR remains open/Draft/unmerged; `main` base SHA unchanged; no APK/device/release/deploy action performed.

## Progress accounting
No percentage is asserted here because the full acceptance checklist has not yet been scored against evidence. CI-green means source checks pass, not that device-level behavior or all release gates are complete.


## Latest verified stage — 2026-12-28
- Commit `643f53286b47200bf4940eca90b0d302ce56db98` serializes pending-confirmation approval/rejection decisions per workflow and claims the same execution slot during rejection.
- CI #52356127802 passed both jobs on this exact SHA: Android compile/JVM unit tests and backend checks/tests. APK packaging and artifact upload were skipped.
- The transition is fail-closed: rejection preserves the pending row when checkpoint deletion cannot be verified; approval requires a valid checkpoint and a concrete pending step ID.
- Follow-up audit still needs dedicated concurrency regression coverage and a review of lock lifecycle. This stage does not constitute device-level or production verification.
