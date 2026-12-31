# Final Stage 9 — End-to-End Validation and Release Readiness

Last updated: 2026-12-31  
Repository: `turunovmk-svg/ai-automation-hub`  
Branch: `fix/p0-main-kotlin-compile-2026-12-22`  
PR: [#23](https://github.com/turunovmk-svg/ai-automation-hub/pull/23) — must remain open, Draft, and unmerged  
Required `main` base SHA: `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`

## Gate rules

Stage 9 is a verification and evidence package, not permission to ship. No merge, release, deployment, production configuration change, APK packaging/upload, installation, or physical-device testing is authorized by this checklist. CI must run compile/tests only.

A green CI run proves only the code and tests at that exact SHA. It does not prove physical-device behavior, real on-device inference, deployed backend parity, TalkBack usability, OEM background execution, or production readiness.

## Exact-head evidence

- Previous verified code head: `77a49ad9ad794b55334271866f41f814ce0c8b46`.
- GitHub Actions run [#52987994947](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52987994947) passed both Android compile/JVM tests and backend checks/tests on that exact head. APK packaging/upload steps were skipped.
- Follow-up test change adds a runtime integration regression proving that a denied foreground-service start prevents the script runner from starting and persists `RECOVERY_REQUIRED`. Source SHA at checklist creation: `2dc68ae98fed24ba66a6c7f1f86e56e30bc8f477`.
- The follow-up change is **UNVERIFIED** until exact-head CI passes.

## Validation matrix

| Area | Current status | Evidence required to close |
|---|---|---|
| Android compile and JVM/Robolectric tests | UNVERIFIED for current follow-up SHA | Green Android job on exact HEAD |
| Backend type-check/tests/smoke checks | UNVERIFIED for current follow-up SHA | Green backend job on exact HEAD |
| Persistent Mode service-start failure | UNVERIFIED | New integration test passes; runner call count remains zero and task is RECOVERY_REQUIRED |
| Process death and restart recovery | PARTIAL | Test each crash window; ambiguous external effects never auto-replay |
| Loop/Foreach/nested checkpoint cursor | MISSING/PARTIAL | Exact control-flow cursor, variables and completed/in-flight effects round-trip; stale checkpoints fail closed |
| Workflow import/export and restore preview | PARTIAL | Malformed/oversized/deep documents, duplicates, schema mismatch, hostile permissions, stale overwrite preview, and no secret leakage tested |
| Workflow dry-run and trigger deduplication | PARTIAL | Demonstrate dry-run cannot touch device/network; bounded retries, deduplication and loop prevention |
| Tool permissions and stale approvals | PARTIAL | Exact action/target snapshot binding and execution-boundary enforcement across tools |
| Real local LLM inference | UNVERIFIED | Reproducible authorized physical-device inference and resource profile; unavailable states stay explicit until then |
| Browser/provider integrations | PARTIAL | Happy/failure/timeout/offline paths, redirect/origin drift, prompt-injection containment, secret-safe logs |
| Backend production parity and owner isolation | UNVERIFIED | Authenticated owner-scoped end-to-end evidence against deployed configuration; deployment is separately gated |
| UX, accessibility and responsive layouts | PARTIAL | Compose semantics/large-font/narrow-width automated checks; TalkBack, service notification and OEM behavior need authorized device testing |
| Release notes, limitations and rollback/recovery instructions | IN PROGRESS | Reconcile requirements ledger, known limitations and actual verified capabilities |

## Required test scenarios

- Provider/API timeout, offline and malformed response.
- Permission denial and stale/mismatched action approval.
- Process interruption before an effect, during an ambiguous effect, and after effect/checkpoint persistence.
- Duplicate trigger and duplicate request; retries must respect idempotency.
- Invalid, duplicate-ID, oversized and deeply nested imports.
- Import overwrite race: reject if any reviewed existing workflow changes before commit.
- Unreadable/corrupt storage and read-after-write mismatch.
- Persistent Mode foreground-service start denied; no runner invocation.
- Pause/stop race, approval continuation and exact checkpoint/workflow fingerprint validation.
- Redaction of secrets and sensitive payloads from logs, errors, notifications and exports.

## Exit criteria

Stage 9 may be marked VERIFIED only when:
1. Every critical/high-risk requirement has a status and exact evidence.
2. No critical defect remains hidden behind a green build.
3. Exact-head Android and backend CI pass.
4. Device-only, local-inference and deployed-service checks are explicitly marked unverified if not authorized/performed.
5. PR #23 remains open/Draft/unmerged and the required base SHA is unchanged.
6. No prohibited packaging, device, release, merge or deployment action occurred.

## Current decision

**Stage 9: IN PROGRESS — not release-ready.** The previous exact-head CI was green, but the newest Persistent Mode regression test needs its own CI result. Package-level gaps remain; do not mark packages 1–8 complete solely to advance the roadmap.
