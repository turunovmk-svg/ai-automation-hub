# AI Automation Hub — requirements ledger

Last reviewed: 2026-12-22  
Legend:
- **VERIFIED** — implementation and relevant verification evidence are available.
- **PARTIAL** — some implementation exists, but scope or integration is incomplete.
- **MISSING** — required implementation is known to be absent.
- **UNVERIFIED** — insufficient evidence to decide; never interpret as complete.

This is the authoritative ledger. Update the status only with exact file paths, branch/commit SHAs, test names/results, and the scope of verification. “Code exists” and “PR exists” alone do not mean end-to-end verification.

| ID | Requirement | Current evidence / location | Status | Evidence needed / next action |
|---|---|---|---|---|
| CORE-01 | One user-facing Android app; Llama Diagnostic is technical module only | `fix/usability-navigation-2026-12-17` app Gradle config; main `settings.gradle.kts` includes `:app` | PARTIAL | Reconcile module graph across candidate branches; confirm only intended launcher/app packaging |
| CORE-02 | Reproducible consolidated Android build | Main runs 48332147111 and 48332147316 failed; branch e54491b reports assembleDebug success | UNVERIFIED | Inspect failure logs, reconcile branches, later run authorized CI on exact SHA |
| WF-01 | Deterministic workflow engine | ScriptEngine/ScriptRunner and workflow-step code on branches | PARTIAL | Inventory step types; unit/regression matrix and end-to-end workflow |
| WF-02 | Variables, conditions, loops, delays and notifications | Code and format documentation referenced in project history | PARTIAL | Validate editor→serialization→validator→runtime round-trip |
| WF-03 | Background schedules, locks and checkpoints | WorkManager/SQLite/lease/checkpoint code on branches | PARTIAL | Test process death, reboot, lock expiry, duplicate runs, cancellation and migrations |
| WF-04 | Execution history and recovery | SQLite/history/checkpoint work described in branches | PARTIAL | Verify success/failure/cancel/continue paths and no duplicate side effects |
| UI-01 | Polished Compose navigation and settings | Compose recovery and usability branches; PR #3 is open draft | PARTIAL | Reconcile branch, inspect all screens, later UI/device tests |
| UI-02 | Visual graph editor with correct edges/cycles | Graph/editor/validator branches | PARTIAL | Static audit then graph round-trip, invalid edge, cycle and render tests |
| AI-01 | AI provider configuration and workflow draft generation | HttpAiProvider/OpenAI-compatible endpoint work on branches | PARTIAL | Verify secrets, consent, malformed output, cancellation, failure recovery and UX |
| AI-02 | Autonomous plan→act→observe→verify→recover loop | Browser AI currently described as proposing one next action | PARTIAL | Implement/verify orchestration, bounded retries, stop conditions and proof of success |
| AI-03 | Local model integration | Local model ambitions exist; integrated adapter not confirmed | UNVERIFIED | Trace current modules/dependencies and test a target-compatible model only after build authorization |
| BR-01 | Browser uses user's manually authenticated session | Android System WebView and Browser Manager foundations | PARTIAL | Verify cookie/session behavior, profile boundaries and user-visible authorization |
| BR-02 | Browser safe actions, prompt-injection defense and origin-bound consent | PR #9 security changes described; branch-specific | PARTIAL | Reconcile with engine/graph branches and run regression tests |
| BR-03 | Browser profile isolation and file upload/download | Not proven in reviewed evidence | UNVERIFIED | Inspect current implementation; explicitly mark missing if absent |
| SEC-01 | SSRF/DNS/redirect/URL credential protections | e54491b and PR #9/related security branches | PARTIAL | Review final merged-equivalent code and run full URL/DNS regression suite later |
| SEC-02 | Sensitive HTTP header policy is consistent across editor/graph/backend/runtime | commit 7f1fd70 reports shared HeaderSecretValidator and 89 tests | PARTIAL | Confirm exact source ancestry and test coverage in candidate branch |
| SEC-03 | Secrets protected and never logged/exported | AES-GCM/Keystore foundation; sanitization work on branches | PARTIAL | Audit full lifecycle, backups, exports, exceptions, provider requests and crash/log paths |
| SEC-04 | Accessibility automation cannot type passwords or leak sensitive text | Security PR describes runtime/service enforcement | PARTIAL | Reconcile code, imported workflow validation, direct service calls and regression cases |
| ACC-01 | Account/authentication and cross-device sync/restore | Backend PR #12 says account API not deployed/end-to-end verified | UNVERIFIED | Specify contract, audit auth/storage, deploy only with authorization, end-to-end verification |
| INT-01 | Telegram search subscribed channels and save matching posts to Saved Messages with dedupe | User requirement from project history; current implementation not proven | UNVERIFIED | Map auth/API feasibility, search semantics, dedupe keys, safe save operation and tests |
| INT-02 | X/Twitter integration | Publisher/integration code exists on branches | PARTIAL | Verify current API/platform access, credentials, publishing confirmation and failure handling |
| INT-03 | TikTok integration | TikTok publisher/OAuth code mentioned in branches | PARTIAL | Verify supported API scope, auth flow, permissions and real end-to-end behavior |
| BE-01 | Cloudflare Worker/D1 queue/storage/idempotency/outbox | Backend commits/branches; PR #12 open | PARTIAL | Audit schema migration order, transaction/lease semantics, deploy config, type checks and HTTP tests |
| BE-02 | Account API and production backend deployment | PR #12 says not deployed/end-to-end verified | UNVERIFIED | Confirm target environment and credentials; no production mutation without explicit approval |
| CI-01 | CI quality gates provide trustworthy results | Main Android/backend workflows failed; quality gate branch exists | PARTIAL | Inspect logs/config, ensure failure is not masked, run on exact reviewed SHA when authorized |
| REL-01 | Signed release APK, install/update/data migration | No confirmed release artifact/device evidence | UNVERIFIED | Build after authorization, verify signature/install/upgrade and data retention |
| REL-02 | Real-device performance, reliability and UX | User target is POCO M5; no current final-device test evidence | UNVERIFIED | After APK exists, measure memory/heat/battery, background reliability, recovery and screen rendering |
| DOC-01 | Durable project memory and contributor/agent workflow | This ledger plus AGENTS/GOALS/BACKLOG and no-build plan are being added on docs branch | PARTIAL | Review and keep synchronized with source facts and later MiniS reports |

## Change log rule
Each ledger update should record:
- date;
- source branch and full SHA;
- exact files changed;
- commands actually run and exit codes;
- tests passed/failed/skipped;
- what remains unverified;
- next action and phase completion percentages.
