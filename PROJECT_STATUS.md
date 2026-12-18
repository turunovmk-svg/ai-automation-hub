# AI Automation Hub — Project Charter

Updated: 2026-12-18  
Active working branch: `fix/usability-navigation-2026-12-17`

## Product goal

Build one polished, free-first Android application combining AI Automation Hub and diagnostic capabilities in the same app. It should support phone-first creation and execution of editable automation workflows, deterministic execution without AI, templates, schedules, logs/history, secure secrets, integrations, natural-language workflow generation, and an AI browser agent operating only in a user-authorized session.

## Non-negotiable working rules

- Work on `fix/usability-navigation-2026-12-17` unless the user explicitly changes the branch.
- Do not merge to `main`, publish, or release without explicit approval.
- Do not run builds, tests, Gradle commands, or device checks unless the user explicitly authorizes them. Source-only work must continue without waiting for build logs.
- Do not test on the user's phone until the user agrees the app is ready.
- Prefer free services and avoid unnecessary paid subscriptions/API dependencies.
- Never claim a feature works merely because a class, screen, placeholder, test, or commit exists. Track implementation and runtime verification separately.
- Keep a single current feature ledger in `PROJECT_BACKLOG.md`; update it when implementation changes.
- Preserve historical findings in `docs/archive/`, but never treat archived branch names, SHAs, quotas, or statuses as current facts.
- Browser actions must respect user authorization, isolate secrets, defend against prompt injection and unsafe destinations, and require confirmation before consequential writes/actions.

## Current state and verification boundary

Use `PROJECT_BACKLOG.md` for the current requirement-by-requirement status and next work. Use `PROJECT_DOCS_INDEX.md` to navigate documentation. Current repository source has not been build/test/device-verified in this source-only cleanup. No merge or release was performed.

## Historical material

The former long-form status journal is preserved verbatim in `docs/archive/PROJECT_STATUS_HISTORY_2026-12-09.md`. It contains historical findings only and is not a live instruction list.
