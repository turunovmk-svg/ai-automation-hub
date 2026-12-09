# CURRENT HANDOFF — AI Automation Hub

**Read first:** `PROJECT_STATUS.md`, then `PROJECT_BACKLOG.md` and `PROJECT_AUDIT.md`.

- Repo: `turunovmk-svg/ai-automation-hub` (GitLab project ID 89953405)
- Branch: `work/recover-local-progress`
- Last verified HEAD/pipeline SHA: `3ac19c52a4ab61667322163d25abf9365896679e`
- Latest known pipeline: #359, ID `3173643212`, **running** at last check. URL: https://gitlab.com/turunovmk-svg/ai-automation-hub/-/pipelines/3173643212
- Recent fixes: duplicate-run guard; correct active-run reporting; preserve pending confirmation; move account/settings network work off UI thread; improve backend error/token validation. See PROJECT_STATUS.md for commit SHAs.
- Next: poll #359 and inspect jobs/traces; add regression coverage; continue code audit; implement real Browser Manager only after reviewing existing architecture.
- Product is NOT declared ready. Do not test on phone yet. Do not merge/release without explicit user approval.
- At every session start, verify actual branch/HEAD/CI. At every session end, update PROJECT_STATUS.md with evidence and next action.
