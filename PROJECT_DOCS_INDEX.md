# Project documentation index

Updated: 2026-12-18  
Active working branch: `fix/usability-navigation-2026-12-17`

This index prevents old reports from being mistaken for the current state. Documentation is evidence/context; source files and current verification results determine whether a feature actually works.

## Read these first

1. **`PROJECT_BACKLOG.md` — current implementation ledger.** Start here for implemented / partial / missing / unverified features and remaining work. Its dated checkpoint supersedes conflicting older status notes below it.
2. **`PROJECT_STATUS.md` — product goals and working rules.** Goal and constraints; not proof of completion.
3. **`README.md` — repository layout and CI overview.**
4. **`QUALITY_GATES.md` — intended quality checks.** A plan, not evidence that checks passed.
5. **This file — source-of-truth map and historical-document warnings.**

## Current evidence boundaries

- Current source branch: `fix/usability-navigation-2026-12-17`.
- Current source-only checkpoint at index creation: HEAD was updated through the latest documentation cleanup commit; inspect the branch page for the exact current SHA.
- No Android build, Gradle command, JVM test, Worker test, emulator/device run, APK generation, deployment, merge, or release was performed as part of this cleanup.
- Do not infer current readiness from a historical passing test report or old branch snapshot.
- Do not merge to `main`, release, or test on the user's phone without explicit approval.

## Document map

| File | Role | Status |
|---|---|---|
| `PROJECT_BACKLOG.md` | Feature ledger and current remaining gaps | Current source-of-truth for implementation status |
| `PROJECT_STATUS.md` | Current product charter and collaboration rules | Current concise entry point; detailed old status history is archived |
| `README.md` | Repository entry point, modules, CI overview | Current entry point |
| `QUALITY_GATES.md` | Quality-check design | Instructions only; no current pass implied |
| `PROJECT_AUDIT.md` | Broad audit from 2026-12-09 | Historical; older branch/repository snapshot |
| `PROJECT_COMPLETION_PLAN_2026-12-16.md` | Completion plan | Historical branch/CI assumptions; reconcile before use |
| `STATIC_SOURCE_AUDIT_FOLLOWUP_2026-12-16.md` | Source audit follow-up | Historical; inspected another branch |
| `FACTUAL_UI_DESIGN_AUDIT_2026-12-16.md` | UI source/design review | Historical; not current device evidence |
| `FACTUAL_UX_AUDIT_2026-12-16.md` | UX review | Historical; commit/branch references are snapshots |
| `PREBUILD_READINESS.md` | Older readiness snapshot | Historical; not current readiness proof |
| `quality-gates-report.md` | Past quality report | Historical; applies only to its recorded branch/commit |
| `CURRENT_HANDOFF.md` | Current continuation note | Current constraints and starting point; detailed old handoff is archived |
| `REMOTE_BUILD.md` | Cloud-build research | Historical; service/quota status may have changed |
| `MINIS_AUTONOMOUS_BUILD_TASK.md` | Earlier MiniS task | Historical; do not execute without reconciling branch and service assumptions |
| `MINIS_STORAGE_AUDIT.md` | Machine storage snapshot | Historical and time-bound; not current storage information |

## Preserved historical journals

- `docs/archive/PROJECT_STATUS_HISTORY_2026-12-09.md`: verbatim former long-form project status journal.
- `docs/archive/PROJECT_BACKLOG_HISTORY_2026-12-09.md`: verbatim former long-form backlog and dated engineering entries.
- `docs/archive/CURRENT_HANDOFF_HISTORY.md`: verbatim former long handoff.

These files preserve context and findings. Their branch names, SHAs, CI states, and instructions are historical; use the concise root documents for current direction.

## CI configurations

- `.github/workflows/android-validation.yml`: GitHub Actions Android validation on pull requests or manual dispatch.
- `.github/workflows/build-apk.yml`: APK build is manual-dispatch only; pushes do not automatically consume CI minutes.
- `.gitlab-ci.yml`: gated GitLab pipeline (`RUN_VERIFICATION=true`, `[verify]` commit marker, or tag).
- `.circleci/config.yml`: gated CircleCI workflow (`run_verification: false` by default).
- `.circleci/config.yml`: CircleCI pipeline gated by the `run_verification` boolean, default `false`.

These are separate provider integrations, not proof of a working or successful CI run. Keep them only while their intended provider-specific use is understood; do not trigger them during source-only work.

## Cleanup policy

- Do not delete historical audits merely because they are old: they may contain unique findings or user requirements.
- Historical reports must be labelled and must not be treated as current verification.
- Generated artifacts, local IDE state, build output and secrets must remain untracked; see `.gitignore`.
- When a feature changes, update `PROJECT_BACKLOG.md` with implementation evidence and verification status rather than creating another overlapping status report.
