# AI Automation Hub — Current Handoff

Updated: 2026-12-18  
Active branch: `fix/usability-navigation-2026-12-17`

## Continue from here

1. Read `PROJECT_BACKLOG.md` for the current requirement ledger and next work.
2. Read `PROJECT_STATUS.md` for product goals and working rules.
3. Read `PROJECT_DOCS_INDEX.md` before consulting historical reports.
4. Work only on `fix/usability-navigation-2026-12-17` unless explicitly instructed otherwise.

## Hard constraints

- No build, test, Gradle command or phone/device test unless explicitly authorized by the user.
- No merge to `main`, release, or publication without explicit approval.
- Continue source-only review and fix confirmed problems directly; do not stop merely because verification logs are unavailable.
- Preserve all requirements and audit history. Do not infer implementation from UI placeholders or historical passing reports.
- Prefer free-first, phone-oriented solutions and avoid unnecessary CI runs.

## Latest source-only implementation checkpoint (2026-12-18)

- Added relative and absolute date/time reminders, note completion/reopen and overdue state, safer form limits and shared editorial layout to `NotesScreen.kt`; `AppNavigator.kt` passes the Activity context needed by date/time dialogs.
- Added local workflow preflight analysis in `script/WorkflowPreflight.kt`, integrated it into `ScenarioDetailScreen.kt` and `RoutesScreen.kt`, and authored `WorkflowPreflightTest.kt` cases. The report provides step-numbered risk explanations, counts network/browser/Android actions, potential external writes, confirmations and secret references without exposing names or values. UI run entry points and `ScriptRunner` block on preflight errors, including scheduled/background runs.
- Added runtime confirmation gates before non-safe HTTP methods, external URL navigation, and state-changing Android actions. Confirmation prompts show only a validated origin or action/package and redact URL paths/query parameters, request bodies, headers and typed input. `ScriptRunner` enforces preflight at the execution boundary, including background/scheduled runs. Added regression tests for confirmation pausing and redaction; tests remain unrun.
- Improved light-theme warning/error contrast, made typography selection theme-aware, removed an unused private screen placeholder, fixed compressed callback formatting and removed a duplicate CircleCI entry from the docs index.
- Updated `PROJECT_BACKLOG.md` as the single feature ledger with implementation evidence and remaining verification limits.
- Prior hygiene remains: APK workflow is manual-dispatch only; CI documentation is synced; historical status/backlog/handoff journals are preserved under `docs/archive/`.
- No build/test/Gradle/device verification, deployment, merge or release was performed. All new Kotlin code and tests are source-reviewed only.

## Historical handoff archive

The previous long handoff is preserved verbatim in `docs/archive/CURRENT_HANDOFF_HISTORY.md`. Its branch names, SHAs, pipeline states and next-step instructions are historical.
