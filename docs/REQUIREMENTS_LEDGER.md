## Active batch — 2026-12-24 (backend condition semantics; CI pending)

- Source change: `backend/src/workflow/engine.ts`, commit `3604e9d1fd2da6395a56f0799adb41fd05b5029d`.
- Regression tests: `backend/tests/engine-condition.test.js`, commit `2662635b6e8f5a295b1f9b40531071b35412b67e`.
- Condition comparisons now parse JSON primitive literals (`true`, `false`, `null`, finite numbers) as their actual types while preserving legacy quoted and unquoted string comparisons.
- Graph propagation retains each `WorkflowConnection` rather than looking up a connection by source/target pair. This prevents a false branch from being treated as the first true edge when both branch edges converge on the same target. Skipped-node propagation now consumes connection objects consistently.
- Regression tests cover numeric comparison, boolean comparison, legacy string comparison and true/false convergence to one node.
- Verification: **UNVERIFIED**. GitHub Actions run `51588468333` was cancelled before Android SDK setup on an earlier SHA; its backend steps completed, but it is not evidence for this new source. No exact-head run has been returned for the new batch. Do not upgrade this to VERIFIED until backend tests/type-check and Android compile/unit tests complete on the intended branch head.
- Documentation updates: README commit `1509a0b76ef76eebd318d01adc34992bd1db1dcf`; PROJECT_INDEX commit `108938d66454741ac2988c782b310a14912814b9`.
- Current product readiness remains a planning estimate of `~49%`, remaining work `~51%`; this fix improves correctness but does not close the largest product gaps.
- Safety boundary unchanged: PR #23 draft/open/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, POCO M5 testing, merge, deployment or release.

### План следующих действий

1. Obtain exact-head CI for the current branch and fix any actual compiler/test failure; do not claim green based on an older SHA.
2. Continue the highest-impact runtime gap: iteration-aware Loop/Foreach checkpoint/resume and no-replay guarantees.
3. Implement durable backend dispatch/status and outbox publication with explicit owner-scoped idempotency; keep production activation fail-closed until Worker/D1/auth config is independently verified.
4. Complete managed browser plan-act-observe-verify and prompt-injection containment.
5. Verify provider/social flows, cross-device sync and optional native llama.cpp inference.
6. Continue accessibility and narrow-screen UX review while preserving “Оперативный лист” design and bundled Archivo/IBM Plex Mono.
7. Keep PR #23 draft and `main` unchanged; no APK, device test, merge, deployment or release without explicit approval.

---

## Current implementation checkpoint — 2026-12-24 (approval recovery + confirmation UX)

- Latest functional implementation SHA: `b71322045b6d67ad4d5267a35b8b507c8fa5ac90`. Exact-head GitHub Actions run [#51588468333](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51588468333) is running Android Kotlin compilation/JVM unit tests and backend checks/tests. Treat the SHA as unverified until both jobs complete. Normal CI does not package an APK.
- Approval recovery: `ScriptRunner.approvePending()` restores a consumed one-time confirmation only for known failures before execution begins (already-running, missing/unreadable secrets, graph validation failure, or invalid resume checkpoint). Ambiguous failures after engine entry do not automatically restore approval, avoiding unsafe side-effect replay. Regression coverage was added.
- Confirmation UX: the queue now disables both actions for a scenario while its decision is running, refreshes only after the runner completes, and surfaces safe error codes/messages instead of silently refreshing immediately while the async action is still pending. Exception/cancellation paths clear the busy state; execution logs are not shown in the feedback message.
- Home dashboard: the pending-confirmation banner shows the actual pending count and allows its main label to shrink/ellipsize on narrow layouts.
- Orphan confirmation cleanup: the queue now identifies rows whose script was deleted and offers `ОЧИСТИТЬ УСТАРЕВШЕЕ`. The runner accepts cleanup only for an unresolved row tied to a missing script, clears the checkpoint before deleting the row, rechecks that the script remains absent, and leaves the row visible if cleanup fails. This avoids silently approving or replaying an action against a deleted workflow. Pure policy tests cover missing-script, exact-ID, cross-script and resolved-row cases.
- Tests added: confirmation decision feedback policy tests cover successful completion/re-pause, safe failure feedback without execution-log disclosure, and persisted rejection outcomes.
- Existing safety work remains: bounded/cancellable AI requests, quote-aware JSON extraction, invalidated checkpoint tombstones, graph validation before execution, browser write confirmation bound to page/action state, SSRF guards, owner-scoped account/sync APIs and stale-version conflict handling.
- Design remains the existing Compose “Оперативный лист”: graphite `#0A0B0C`, lime `#C6F24E`, paper `#F3F0E8`, Archivo + IBM Plex Mono, restrained motion and no gradients.
- Branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- No APK packaging, POCO M5 device testing, merge, deployment or release. Overall readiness remains a rough planning estimate of `~49%`; remaining work `~51%`. This is not a release-readiness certification.

### План следующих действий

1. Implement and verify durable workflow dispatch/status/idempotency against real authenticated owner-scoped persistence; production backend activation stays blocked until deployed Worker/D1/auth configuration is verified.
2. Complete iteration-aware Loop/Foreach checkpoint recovery and cancellation without replaying completed side effects.
3. Complete the managed browser plan-act-observe-verify loop, including prompt-injection isolation, URL/SSRF policy, document-bound write confirmation and secret-safe logs.
4. Verify provider/social integration contracts and native Llama Diagnostic inference inside the single `:app` module.
5. Review professional/beginner UX, accessibility, large fonts and narrow-screen layout; device validation remains separately gated.
6. Keep PR #23 draft and `main` unchanged; no APK, device test, merge, deployment or release without explicit approval.
## Current implementation checkpoint — 2026-12-23, source HEAD `b8e53cea3882a02a6bca9f29eface64e09811dc7`

- Exact-head CI run [#1088](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51442277795) was in progress at checkpoint creation. Do not mark this SHA verified until both jobs complete.
- Last confirmed source gate: [run #1087](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51441892130), SHA `a55114307d682b2f37bd2fd325b98104223d57fc`, passed Android Kotlin compilation/JVM unit tests and backend checks/tests; no APK packaging.
- UI files changed on current source: `app/src/main/java/com/minis/aiautomationhub/ui/GraphEditor.kt` (curved Bézier edges, animated selected-node border, animated active-port border), `app/src/main/java/com/minis/aiautomationhub/ui/HomeScreen.kt` (live runner state panel and reduced-motion aware transitions), `app/src/main/java/com/minis/aiautomationhub/ui/CommonComponents.kt` (staggered list and telemetry transitions), `app/src/main/java/com/minis/aiautomationhub/ui/HubMotion.kt` (Android animator setting respected).
- Motion references and verification checklist: `docs/design/OPEN_UI_MOTION_REFERENCES.md`. Existing graphite/lime/paper palette and technical typography are preserved; no gradients or unrelated design system introduced.
- Branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 remains open/draft/unmerged; `main` stays `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK, device test, merge, deploy or release.
- Known unverified UI behaviors: actual narrow-device/large-font visual review; completion/cancel/failure run-panel transitions on device; graph curve alignment during live drag/zoom/pan. CI is source verification, not device proof.
- Product-level blockers remain production D1/Worker configuration and ownership verification, durable workflow dispatch/status, full graph/runtime semantics and iteration-aware resume, managed browser agent loop, provider/social integrations and native llama.cpp inference validation.

### План следующих действий

1. Confirm exact-head CI run #1088 on `b8e53cea3882a02a6bca9f29eface64e09811dc7`; fix any failure at source.
2. Add/verify focused graph/runtime parity regression cases before expanding supported graph semantics; do not permit ambiguous custom graph execution to trigger side effects.
3. Continue the highest-value functional slice (workflow preflight/engine/checkpoint consistency), then one combined CI gate after the coherent batch.
4. Reconcile production Worker/D1 configuration and cross-owner tests without deploying or pasting credentials.
5. Verify screen motion on an actual device only after separate user authorization; do not package APKs or run POCO M5 tests now.
6. Keep PR #23 open and `main` unchanged.

---

## Latest continuation checkpoint — 2026-12-23

- Current in-progress API hardening: `readJsonBody` now counts bytes from the request stream and returns 413 once the configured cap is exceeded, even if Content-Length is absent or misleading. Malformed Content-Length returns 400. JSON media type matching rejects `application/jsonp` while allowing `application/json` parameters and structured `+json` types. Regression coverage added in `backend/tests/api-errors.test.js`. Source commit `1d8a6ee84582ac43f4dbd84671995c5d578b6e53`; tests commit `75a5c8223da76a8392c06f9345b863f0a98bafda`; exact-head CI pending.

- Latest source commit: `61759a5a4ad3ff7c135442b6941850ae5d1efa05` ([commit](https://github.com/turunovmk-svg/ai-automation-hub/commit/61759a5a4ad3ff7c135442b6941850ae5d1efa05)). It corrects the backend's local test-workflow fixture so invalid input fails fast, transient failure actually retries, exhausted retries fail the workflow, and finalization never runs after a failed step. Regression tests cover these contracts.
- Previous exact-head commit `4bb35806465e082318d16bc9043c3383a663dee8` passed GitHub Actions run [#1006](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51389109662): Android Kotlin compilation/JVM unit tests and backend checks/tests succeeded. This is verified for `4bb3580`, not the newer workflow-fixture change.
- Exact-head CI for `61759a5a4ad3ff7c135442b6941850ae5d1efa05` is pending. The fixture is not the production workflow-dispatch path; real durable Cloudflare Workflow dispatch/status is still missing. No device test has been performed.
- PR #23 remains open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, merge, deployment or release.
- Production backend remains blocked on real shared D1 configuration, Worker auth secret setup, durable workflow dispatch/status and verified cross-owner isolation. No credentials should be pasted into chat.

### План следующих действий

1. Obtain exact-head CI evidence for source commit `98463b0c1eee841bd528647a2284edef88a2980c`; fix any compile/test failure before stacking more source changes.
2. Harden the full secret lifecycle: delete/read/write/corrupt-secret recovery and safe logs, then add tests where the underlying store contract allows deterministic failure injection.
3. Implement real durable Cloudflare Workflow dispatch/status/idempotency/retry semantics; keep production routes fail-closed until that exists.
4. Add D1-backed cross-owner and persistence tests; keep production activation blocked until shared database and auth configuration are verified outside chat.
5. Complete structured graph execution/resume (Condition/Loop/Foreach/UserConfirmation) with iteration-aware checkpoints and no-replay guarantees where destination idempotency permits.
6. Integrate Llama Diagnostic into the single `:app` module and remove the separate-app shape only after useful diagnostic code is migrated and references are reconciled.
7. Continue managed browser isolation/SSRF and AI plan-act-observe-verify implementation, then provider profiles/skills/MCP and social integration contract tests.
8. Only after development readiness gates pass, request separate approval for APK packaging and POCO M5 testing. Never merge/deploy/release without explicit approval.

---

## Current hardening batch — 2026-12-23

- Source branch head at start of this checkpoint: `e57b84c0aa3b5351860ff641cc1dd3881a74bc4f`; PR #23 remains draft/open/unmerged and `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Template parameter dialog now ignores outside/back dismissal and disables parameter edits while an asynchronous save is active, avoiding an ambiguous close/edit state during persistence.
- Safe import now validates the entire nested step tree iteratively, rejects missing/duplicate step IDs, enforces the execution step budget, verifies every legacy and port-aware edge endpoint references a known step, and rejects non-finite/out-of-range canvas coordinates and invalid node dimensions.
- Added serialization tests for duplicate IDs, dangling legacy/port-aware edges, non-finite coordinates and invalid dimensions; earlier additions also cover oversized step trees and malformed nested branch entries.
- CI concurrency now cancels superseded source-check runs on the same branch/PR to reduce duplicate CI work. The Android job is limited to Kotlin compilation and JVM unit tests; no APK packaging.
- Exact-head verification for the newest code/tests is pending. Do not treat this batch as green until the matching GitHub Actions run completes successfully. This import validation is not a substitute for implementing structured manual-graph execution, provider portability, durable backend execution or device validation.
- No APK, device test, merge, deployment or release. No secrets requested or changed.

### План следующих действий

1. Complete and inspect exact-head GitHub Actions for the source-check workflow; fix any compile or unit-test failures before stacking more code.
2. Complete the graph-editor/runtime contract, including explicit handling of structured control-flow connections rather than silently claiming parity.
3. Close runtime lifecycle gaps: cancellation, durable recovery, idempotent external side effects, secret-safe logs, and persistence behavior under process death.
4. Complete and verify provider profiles and AI capability normalization; deterministic workflows must continue to work without a model.
5. Finish backend owner/auth/database configuration checks and document the user-controlled Cloudflare setup required before deployment.
6. Complete UX crash-path evidence, accessibility, browser isolation/SSRF and integration contract checks.
7. Reconcile stale PRs and update the canonical index only from verified source evidence.
8. When the software is genuinely ready, request separate approval for APK packaging and device validation. Never merge/deploy/release without approval.

# AI Automation Hub — requirements ledger


## Active development checkpoint — 2026-12-23 (no APK packaging)

- Current branch: `fix/p0-main-kotlin-compile-2026-12-22`; latest recorded commit before this ledger update: `48aa60178af3916e6eaa7596ffecf8204ff58be6`.
- PR #23 remains open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Enforced build boundary: GitHub Actions runs `:app:compileDebugKotlin :app:testDebugUnitTest` plus backend checks; the Android workflow must not run `assembleDebug` or upload APK artifacts before the user-authorized real-test readiness gate.
- Latest UI fixes in this batch: template parameter form is scroll-bounded for small displays; template save runs on IO, prevents duplicate submission, and presents recoverable failure state; generated variable names in built-in templates are constrained to the same ASCII identifier grammar used by the runtime; shared mastheads ellipsize long labels; duplicate legacy “Маршруты” destination is hidden from overflow.
- Added JVM tests for invalid template variable identifiers and for every built-in template producing a non-empty scenario from declared defaults.
- CI evidence remains behind the latest source: run [#51359299112](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51359299112) passed on earlier SHA `5ad7436992ba69b434b0b5be66109f8fb0ec3091`; run [#51359832296](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51359832296) had backend success and Android source compile/unit tests still in progress at last inspection. Latest commits are **not yet exact-head verified**; do not claim the template crash is fixed until logs or a reproducible test prove it.
- No APK packaging, device testing, merge, deployment or release. Do not use POCO M5 testing until the user separately authorizes it after development is ready.


## New product requirements — provider portability, environment profiles, skills and MCP (2026-12-23)

These requirements are now part of the canonical product plan. They are planned work, not claims that the features are already implemented.

### A. Provider portability
- Define a provider-neutral AI request/result contract and a capability registry; keep deterministic workflows usable without any AI provider.
- Support provider profiles with endpoint, model, auth-secret reference, request timeout, token/output limits, and per-provider capability flags.
- Prioritize OpenAI-compatible chat-completions endpoints as the initial compatibility baseline, then add explicit adapters for materially different APIs and local runtimes (for example, Ollama-style local endpoints) only with contract tests.
- Normalize text responses, structured JSON, tool calls, cancellation, timeouts, rate-limit errors and usage metadata where available. Do not pretend unsupported capabilities are portable.
- Allow per-task provider selection and optional fallback only for retry-safe operations. Never automatically replay a side-effecting tool/action just because an AI provider failed.
- Add a connection-test path that redacts credentials and reports endpoint/model/capability compatibility without exposing keys in logs.

### B. Environment variables and secret profiles
- Add scoped variable sets for app-wide, workflow, and run-level values, with deterministic precedence: run override > workflow profile > app profile.
- Separate ordinary configuration from secret references. Secrets must resolve only at execution time through SecretStore/Android Keystore, never be copied into prompts, exported workflows, execution logs or sync payloads in plaintext.
- Support validation of missing/unused variables, typed values where practical, and explicit preview of resolved non-secret values before running.
- Imported templates/skills must declare required variable names and types, not embed user credentials. Export/import must preserve secret references without exporting secret values.
- Keep device-local secrets distinct from syncable configuration; any future cross-device secret transfer must use explicit user authorization and a separately reviewed encryption design.

### C. Skills / reusable capabilities
- Define a versioned skill manifest with stable id, name, version, description, input/output schema, required permissions, dependencies, and declared secret/environment references.
- A skill must compile to existing deterministic workflow steps or a bounded, auditable tool invocation; no unrestricted code execution or arbitrary dynamic class loading.
- Validate schema, size, version, dependency graph, permissions and source provenance before installation. Support disable, remove, update, and rollback.
- Show the user which capabilities and permissions a skill requests. Dangerous actions (publishing, sending, deleting, purchases, changing account settings) require explicit confirmation at the execution boundary.
- Include a small built-in skill catalogue first; community/imported skills follow only after signature/provenance and sandboxing policy is defined.

### D. MCP integration
- Treat MCP servers as untrusted tool providers. Start with a minimal client-side transport abstraction and a tool registry; do not assume every MCP server can safely run on Android.
- Prefer remote HTTPS MCP endpoints for the initial Android MVP. Any local stdio-based MCP bridge would require a separately reviewed companion/runtime architecture and is not implied by this requirement.
- Discover tools/resources/prompts, normalize JSON schemas, enforce per-server allowlists, timeouts, output-size limits, cancellation, and secret redaction.
- Apply URL/SSRF protections to remote server endpoints and redirects. Keep authentication in SecretStore, scope credentials per server, and never pass app-wide credentials to a server unless explicitly configured.
- Require user approval before enabling a server, granting tool permissions, or invoking high-impact actions. Present tool name, arguments and expected side effect in the approval UI.
- Defend against prompt injection: tool descriptions and returned resources are untrusted data, not instructions. The model may propose calls, but a deterministic policy gate validates each call before execution.
- Maintain audit records of server identity, tool name, redacted arguments, outcome and duration; never log credential values or sensitive response bodies by default.

### Implementation order and acceptance criteria
1. Finish the current graph/runtime safety work and get exact-head CI evidence.
2. Harden SecretStore initialization and define environment/profile models with unit tests.
3. Refactor the current OpenAI-compatible implementation behind provider profiles and capability contracts; prove that a provider switch does not alter deterministic workflow behavior.
4. Add a versioned skill manifest and validator, then built-in skills only.
5. Add the remote HTTPS MCP client and policy gate; test hostile tool metadata, oversized output, timeout/cancellation, SSRF/redirect rejection and secret redaction.
6. Add UI only after the core contracts and failure cases are tested.

Acceptance: all four systems share one permission/secret boundary, can be disabled independently, and fail closed when configuration or provider capabilities are missing.



## Latest verified source checkpoint — 2026-12-23

- Repository: `turunovmk-svg/ai-automation-hub`; active branch: `fix/p0-main-kotlin-compile-2026-12-22`; verified source HEAD: `d3e441c5d86c4029e82ad17c8ec05d73e8a9774c`.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, deployment, release, APK packaging or device testing.
- Exact-head GitHub Actions run [51327073603](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51327073603) passed both Android compile/unit tests (no APK packaging) and backend checks on the source HEAD above.
- Graph/editor/runtime scope is unchanged: deterministic flat connected leaf graphs and checkpoint resume are supported; structured manual graph nodes (`Condition`, `Loop`, `Foreach`, `UserConfirmation`) remain unsupported and full editor/runtime parity is not established.
- Template discovery now has text search and `Все / Новичкам / Профи` filters, with unit tests.
- Backend workflow/run API now validates HS256 bearer JWTs, verifies that the account subject exists, and applies owner scoping to workflow/run/step/idempotency access. Migration `006_workflow_ownership.sql` keeps legacy ownerless rows inaccessible; backend tests include missing/invalid-token and cross-owner cases.
- CI evidence on this SHA: 247 backend tests, 24 account/sync Worker tests, SQL idempotency/ownership migration check, Wrangler readiness and HTTP smoke tests passed. Android `:app:compileDebugKotlin :app:testDebugUnitTest` also passed. No APK packaging.
- Production activation is still blocked on configuration: the workflow Worker D1 ID is empty, the account Worker D1 ID remains a placeholder, and `AUTH_SECRET` must be configured as a Worker secret matching the account Worker’s signing key. Do not deploy either Worker. Issue [#24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24) remains open until shared-D1 configuration and controlled production-path verification are complete.
- Overall product readiness: **45%** (scope estimate, not test coverage); remaining work: **55%**. Remaining engineering estimate: **140–250 hours / 6–11 weeks**.
- Priorities: (1) configure and verify the shared D1/auth trust boundary when authorized; (2) graph/editor/runtime semantics and recovery; (3) URL/SSRF/WebView and secret/header lifecycle; (4) managed browser loop/profile isolation; (5) provider profiles, environment secrets, skills and MCP; (6) Telegram/X/TikTok integration scope; (7) PR reconciliation; (8) separate approval before any APK/device validation.

---

Last reviewed: 2026-12-23 (source HEAD d3e441c5d86c4029e82ad17c8ec05d73e8a9774c; GitHub Actions run 51327073603 passed Android compile/unit tests without APK packaging and backend checks).
Legend:
- **VERIFIED** — implementation and relevant verification evidence are available.
- **PARTIAL** — some implementation exists, but scope or integration is incomplete.
- **MISSING** — required implementation is known to be absent.
- **UNVERIFIED** — insufficient evidence to decide; never interpret as complete.

This is the authoritative ledger. Update the status only with exact file paths, branch/commit SHAs, test names/results, and the scope of verification. “Code exists” and “PR exists” alone do not mean end-to-end verification.

| ID | Requirement | Current evidence / location | Status | Evidence needed / next action |
|---|---|---|---|---|
| CORE-01 | One user-facing Android app; Llama Diagnostic is technical module only | Main `settings.gradle.kts` includes only `:app`; main manifest still has old label. PR #23 candidate manifest commit `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` sets label to `AI Automation Hub`; obsolete standalone diagnostic workflow removed in PR #23. PR #23 Android compile/unit tests passed on prior SHA `acd39b21...`; latest label SHA CI run `51109365022` passed both Android compile/unit tests and backend checks. | PARTIAL | Confirm CI on latest SHA; reconcile candidate branch and verify final app packaging has only the intended app |
| CORE-02 | Reproducible consolidated Android build | Main runs 48332147111 and 48332147316 failed on SHA `991d9fb1...`; job metadata has empty steps and log endpoint returned 404/BlobNotFound; root cause unknown. Branch e54491b reports assembleDebug success | UNVERIFIED | Inspect failure logs, reconcile branches, later run authorized CI on exact SHA |
| WF-01 | Deterministic workflow engine | Current candidate `app/src/main/java/com/minis/aiautomationhub/script/ScriptEngine.kt`: deterministic topological ordering for flat connected leaf graphs, reachable-cycle rejection, execution-budget preflight, per-node checkpoints and fingerprint-gated resume; exact-head CI run [51318563759](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51318563759) passed at code SHA `676d7e00a337d4309be45ab809547225d1bbc3ba`. Structured manual-graph nodes remain unsupported. | PARTIAL | Implement and test Condition/Loop/Foreach/UserConfirmation graph semantics, nested steps, cancellation and process-death recovery before claiming full editor/runtime parity |
| WF-02 | Variables, conditions, loops, delays and notifications | Code and format documentation referenced in project history | PARTIAL | Validate editor→serialization→validator→runtime round-trip |
| WF-03 | Background schedules, locks and checkpoints | WorkManager/SQLite/lease/checkpoint code on branches | PARTIAL | Test process death, reboot, lock expiry, duplicate runs, cancellation and migrations |
| WF-04 | Execution history and recovery | SQLite/history/checkpoint work described in branches | PARTIAL | Verify success/failure/cancel/continue paths and no duplicate side effects |
| WF-05 | Safe workflow import/export with bounded resource use and unambiguous IDs | Main ScriptTransfer lacks outer size/count limits and accepts duplicate IDs; draft PR #21 adds 5,000,000-character/500-script bounds, nesting checks, export validation and duplicate-ID rejection; sampled UI screens do not reference ScriptTransfer | PARTIAL | Audit remaining UI paths for import/export entry points; add safe error handling and test malformed/oversized input and round-trip behavior on authorized CI |
| UI-01 | Polished Compose navigation and settings | Compose recovery and usability branches; PR #3 is open draft | PARTIAL | Reconcile branch, inspect all screens, later UI/device tests |
| UI-02 | Visual graph editor with correct edges/cycles | `GraphEditor.kt`, `GraphDragPolicy.kt`, `GraphDragPolicyTest.kt`; fit-to-viewport geometry extracted to a JVM-testable helper; run #918 passed on code SHA `676d7e00...` without APK packaging. | PARTIAL | Continue touch/port/edge persistence and restore tests; validate on device only after separate approval |
| AI-01 | AI provider configuration and workflow draft generation | HttpAiProvider/OpenAI-compatible endpoint work on branches | PARTIAL | Verify secrets, consent, malformed output, cancellation, failure recovery and UX |
| AI-02 | Autonomous plan→act→observe→verify→recover loop | Browser AI currently described as proposing one next action | PARTIAL | Implement/verify orchestration, bounded retries, stop conditions and proof of success |
| AI-03 | Local model integration | Local model ambitions exist; integrated adapter not confirmed | UNVERIFIED | Trace current modules/dependencies and test a target-compatible model only after build authorization |
| BR-01 | Browser uses user's manually authenticated session | Android System WebView and Browser Manager foundations | PARTIAL | Verify cookie/session behavior, profile boundaries and user-visible authorization |
| BR-02 | Browser safe actions, prompt-injection defense and origin-bound consent | PR #9 security changes described; branch-specific | PARTIAL | Reconcile with engine/graph branches and run regression tests |
| BR-03 | Browser profile isolation and file upload/download | Current PR source includes `BrowserSession.kt` profile catalog/isolation policy and `BrowserAutomationTest.kt` coverage for profile identity and result attribution; CI #1971 passed on source HEAD `0e2efbc78fbda3c75e20d6ab0b7b69e66d311741`. File upload/download and real WebView cookie/session isolation are not established by those JVM tests. | PARTIAL | Verify actual session isolation and upload/download support in an authorized runtime; do not infer network socket/IP pinning from proxy/CONNECT evidence |
| SEC-01 | SSRF/DNS/redirect/URL credential protections | PR #23 source `79d3f97248da5ce483bcb1b2b02a52f00945108b`: `app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt` and `UrlGuardTest.kt` cover non-canonical numeric IPv4, private/reserved IPv6, mixed DNS answers, DNS failure, and redirect protections; exact-head GitHub CI passed source compile/tests. External `ACTION_VIEW` DNS preflight is not DNS pinning. | PARTIAL | Continue DNS rebinding/redirect/subresource and external-browser TOCTOU review; device/network behavior remains unverified |
| SEC-02 | Sensitive HTTP header policy is consistent across editor/graph/backend/runtime | commit 7f1fd70 reports shared HeaderSecretValidator and 89 tests | PARTIAL | Confirm exact source ancestry and test coverage in candidate branch |
| SEC-03 | Secrets protected and never logged/exported | AES-GCM/Keystore foundation; sanitization work on branches | PARTIAL | Audit full lifecycle, backups, exports, exceptions, provider requests and crash/log paths |
| SEC-04 | Accessibility automation cannot type passwords or leak sensitive text | Security PR describes runtime/service enforcement | PARTIAL | Reconcile code, imported workflow validation, direct service calls and regression cases |
| ACC-01 | Account/authentication and cross-device sync/restore | Backend PR #12 says account API not deployed/end-to-end verified | UNVERIFIED | Specify contract, audit auth/storage, deploy only with authorization, end-to-end verification |
| INT-01 | Telegram search subscribed channels and save matching posts to Saved Messages with dedupe | User requirement from project history; current implementation not proven | UNVERIFIED | Map auth/API feasibility, search semantics, dedupe keys, safe save operation and tests |
| INT-02 | X/Twitter integration | Publisher/integration code exists on branches | PARTIAL | Verify current API/platform access, credentials, publishing confirmation and failure handling |
| INT-03 | TikTok integration | TikTok publisher/OAuth code mentioned in branches | PARTIAL | Verify supported API scope, auth flow, permissions and real end-to-end behavior |
| BE-01 | Cloudflare Worker/D1 queue/storage/idempotency/outbox | Backend commits/branches; PR #12 open | PARTIAL | Audit schema migration order, transaction/lease semantics, deploy config, type checks and HTTP tests |
| BE-02 | Account API and production backend deployment | Checked-in `backend/src/index.ts`, `backend/src/workflow/storage.ts` and `backend/src/workflow/d1-storage.ts` implement JWT/owner-scoped operations and tests; however, `backend/CLOUDFLARE_READINESS.md` records a live hard blocker: observed workflow Worker secret inventory lacked `AUTH_SECRET`, the repository's account issuer Worker was not deployed in the inspected account, migration `009_workflow_ownership.sql` was not recorded as applied, and live workflow/run/idempotency tables lacked `owner_id`. Source CI is not production evidence. | PARTIAL — production activation blocked | Only after explicit authorization, reconcile the intended issuer and matching secret, Worker bindings, D1 migration/schema and authenticated owner-isolation flow. Do not deploy, alter live resources or change secrets without approval. |
| CI-01 | CI quality gates provide trustworthy results | Exact-head GitHub Actions run [#1971](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53132599330) passed Android compile/JVM tests and backend CI on source HEAD `0e2efbc78fbda3c75e20d6ab0b7b69e66d311741`. The subsequent audit-only HEAD `957e198b306aadc0ccf0a17abe6943f485358378` is pending its own CI at the time of this update. Normal PR CI does not package an APK. | VERIFIED for source HEAD `0e2efbc...`; audit HEAD UNVERIFIED pending CI | Require exact-head CI after source changes; keep APK packaging/upload manual opt-in and do not treat source CI as device or production-service verification. |
| REL-01 | Signed release APK, install/update/data migration | No confirmed release artifact/device evidence | UNVERIFIED | Build after authorization, verify signature/install/upgrade and data retention |
| REL-02 | Real-device performance, reliability and UX | User target is POCO M5; no current final-device test evidence | UNVERIFIED | After APK exists, measure memory/heat/battery, background reliability, recovery and screen rendering |
| DOC-01 | Durable project memory and contributor/agent workflow | `PROJECT_INDEX.md` was consolidated to one current checkpoint and canonical links at commit `87d6053d9a5bd83703d4676d5ae2d4438abfb9b6`; this ledger records exact source SHA/CI evidence and remains the canonical requirement/status matrix. | PARTIAL | Keep only one current checkpoint in the index; update ledger evidence and status rows when implementation/CI changes; avoid new duplicate status documents |

## Latest source checkpoint — 2026-12-22 (continued)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Latest source commit: `d1e171ca6e060dfbe374cc8f63ffa150686a73dc`.
- The immediately preceding source commit `c15b4949c0372a4a6f0c4b6e3ddf863783eaab12` passed exact-head GitHub Actions run [51159103252](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51159103252): backend success and Android compile/unit tests success; Android log reported `BUILD SUCCESSFUL in 1m 38s`. No APK packaging.
- Latest test-only change adds `overwrite false rejects mixed batch before writing any new script` in `app/src/test/java/com/minis/aiautomationhub/script/ScriptRepositoryBatchPersistenceTest.kt`. It asserts a batch with one new ID and one existing ID is rejected before partial writes and preserves existing name/version. **This new commit's CI result remains unverified**; do not treat the preceding green run as validation of the new test.
- Current source PR #23 remains open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, deployment, merge or release.

## Current baseline and workflow status — refreshed 2026-12-22

### Repository baseline

- Repository: turunovmk-svg/ai-automation-hub
- Main SHA last confirmed: 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd
- Product: one user-facing Android app, AI Automation Hub. Llama Diagnostic is a technical component, not a second app.
- Latest candidate PR #23 SHA `79d3f97248da5ce483bcb1b2b02a52f00945108b`: GitHub exact-head CI passed source compile/unit tests and backend checks; separate CircleCI status still reports `backend_tests` failure, which remains unresolved. No APK packaging, device test, deployment, merge or release was performed.
- Do not merge to main, deploy or release without explicit user approval. Avoid local builds on the POCO M5; prefer controlled remote/free CI only after authorization.

### Canonical navigation

- Repository landing page: [README.md](../README.md)
- Start-of-session index: [PROJECT_INDEX.md](../PROJECT_INDEX.md)
- Static findings: [docs/STATIC_SOURCE_AUDIT_2026-12-22.md](STATIC_SOURCE_AUDIT_2026-12-22.md)
- Branch topology: [docs/BRANCH_RECONCILIATION_2026-12-22.md](BRANCH_RECONCILIATION_2026-12-22.md)
- No-build gates: [docs/NO_BUILD_READINESS_PLAN.md](NO_BUILD_READINESS_PLAN.md)
- Priorities: [BACKLOG.md](../BACKLOG.md)
- Working rules: [AGENTS.md](../AGENTS.md)

### Current draft PR inventory

At the refreshed status check on 2026-12-22, PRs #14–#21 are open, draft and unmerged; older open PRs #1, #3–#9 and #12 also remain. PR #14 currently reports mergeable=true, but compare reports 89 commits ahead, 0 behind and a documentation-only 10-file diff. Investigate its unusually long history before integration; mergeability is not approval to merge.

| PR | Branch / HEAD | Scope | Verification |
|---|---|---|---|
| [#14](https://github.com/turunovmk-svg/ai-automation-hub/pull/14) | docs/project-memory-and-no-build-plan-2026-12-22 / live head in PR metadata | Project index, ledger, audit, reconciliation, no-build plan | Docs read back; 89 commits ahead/0 behind, 10-file diff; history requires investigation |
| [#15](https://github.com/turunovmk-svg/ai-automation-hub/pull/15) | fix/p0-single-app-ci-config-2026-12-22 / fe1b989ec8a473652ba1554878c79387086175f0 | App label and diagnostic workflow/config comment | Diff/read-back only |
| [#16](https://github.com/turunovmk-svg/ai-automation-hub/pull/16) | fix/browser-manual-action-confirmation-guard-2026-12-22 / 31b5a97137b411ea7831e65072d32efc6d114047 | Bind browser manual action to confirmed page/origin | Diff/read-back only |
| [#17](https://github.com/turunovmk-svg/ai-automation-hub/pull/17) | fix/p0-urlguard-noncanonical-ipv4-2026-12-22 / 73ca6762a03b44cafec8fb78f6ca2f6e98fe4d32 | Reject browser-special numeric IPv4 spellings | Diff/read-back only |
| [#18](https://github.com/turunovmk-svg/ai-automation-hub/pull/18) | fix/p0-sensitive-http-header-policy-2026-12-22 / 471b55a65ebf3c4f58c25d5f2e1a4644abbbc5d3 | Runtime sensitive-header policy before substitution | Diff/read-back only |
| [#19](https://github.com/turunovmk-svg/ai-automation-hub/pull/19) | fix/background-worker-secret-store-init-2026-12-22 / 83137763b264ebbdddb5e5894f0d2c0829833225 | Initialize persistent secret store in background worker | Diff/read-back only |
| [#20](https://github.com/turunovmk-svg/ai-automation-hub/pull/20) | fix/graph-validator-iterative-cycle-detection-2026-12-22 / bd395cb00ec22d578231d25a8393faec4327fed2 | Iterative DFS cycle detection; 12,000-step test authored | Diff/read-back only |
| [#21](https://github.com/turunovmk-svg/ai-automation-hub/pull/21) | fix/script-transfer-import-size-guard-2026-12-22 / 3000daebe09e9e7c7531a3c2d47103119764e790 | Import/export size/count/nesting bounds; export validation; duplicate ID rejection | Diff/read-back only |

No tests were executed. The PRs are proposals, not verified fixes. PR #18 uses a strict credential policy; migration messaging and compatibility with existing workflows need review.

### Confirmed static findings and evidence

1. **Browser manual-action confirmation:** main BrowserScreen.kt called the browser request directly from Fill/Click/Submit confirmation, bypassing coordinator proxy/origin/navigation guards. PR #16 proposes binding confirmation to origin, URL and page generation, then using the coordinator.
2. **Numeric IP URL syntax:** AndroidScriptHost.openUrl() checks syntax before launching ACTION_VIEW, while DNS validation in HttpEngine is not on that path. PR #17 rejects non-canonical numeric host forms and adds tests.
3. **Sensitive HTTP headers:** main lacked runtime enforcement of secret placeholders before substitution/dispatch. PR #18 validates stored templates; Authorization/Proxy-Authorization require Bearer {{secret:NAME}}, and other sensitive values require a secret or secret-derived variable.
4. **Background secret store:** AppSecrets defaults to in-memory storage and MainActivity initializes AndroidSecretStore. WorkManager can run without MainActivity; PR #19 initializes the persistent store before execution.
5. **Graph cycle detection:** main uses recursive DFS; PR #20 replaces it with iterative three-state DFS and adds a 12,000-step test. Test is authored, not run.
6. **Workflow transfer:** main's wrapped import has no overall size/script-count bound and accepts duplicate valid IDs. PR #21 limits documents to 5,000,000 characters and 500 scripts, rejects duplicate IDs, validates export records, bounds nesting, and adds ten tests (authored, not run). Inspected SettingsScreen, HomeScreen, ScenarioDetailScreen, TemplatesScreen and AppNavigator contain no ScriptTransfer references; audit remaining UI paths before claiming user-facing import/export is integrated.
7. **Backend contract/configuration:** there are two separate Worker projects with the same configured name, ai-automation-hub-backend, but different route contracts. Android BackendClient calls account/sync/vault/TikTok endpoints implemented in backend/worker/src/index.ts; backend/src/index.ts implements a separate /workflows and /runs API. backend/worker/wrangler.toml contains a D1 placeholder, while backend/wrangler.toml has an empty database_id. Canonical roles/names and bindings must be reconciled before any deployment; do not assume the root backend is obsolete or deploy either blindly.
8. **Graph/editor consistency:** visual graph builder explicitly materializes top-level and Condition branch nodes, while validator recursively checks nested Condition/UserConfirmation/Loop/Foreach. Needs deeper parity review; not yet a confirmed defect.
9. **Runtime reliability:** ScriptRunner has concurrent running/cancellation state and checkpoint validation; ScheduleManager bounds intervals to 15 minutes–7 days and uses unique jobs. Restart/cancellation/lock races remain untested.
10. **Secret recovery:** AndroidSecretStore uses Android Keystore AES-GCM and records failed decryptions, but key-loss recovery UX, damaged data and import/export edge cases remain unverified.

### Branch ancestry and integration constraints

- First-pass branch inventory captured 40 branch names and 10 open PRs; this does not mean every branch's ancestry is reconciled.
- Fourteen candidate branches previously returned “No common ancestor” against main. Inspect commit parents/tree and manually port only reviewed patches where ancestry is absent.
- PRs #3/#4/#5/#8/#9/#12 have large or stacked diffs and must not be treated as independent merge candidates. Build an exact dependency DAG and inspect overlaps first.
- PR #14's mergeability flag has fluctuated across refreshes while compare reports zero commits behind; reason unknown. PRs #15–#21 most recently reported mergeable=true. Recheck before integration; do not assume the #14 flag is harmless.

### Progress snapshot

These are expert phase estimates, not test results or overall app readiness:

- Documentation and navigation index: **100%** of current docs set created; consistency maintenance remains ongoing.
- First-pass branch/PR inventory: **100%** of initial captured list.
- Full ancestry and patch-overlap reconciliation: **35%**.
- Static configuration/source audit: **42%**.
- Full source defect audit: **29%**.
- Security patch preparation: **100% prepared**, **0% execution verification**.
- Test/build/CI verification: **0%**.
- Integrated Android app/device verification: **0%**.
- Signed release APK/release readiness: **0%**.

### Change log requirements

After each meaningful work block, update this ledger, the static audit and branch reconciliation with the date, exact source SHA, changed files/PRs, checks actually performed, tests/build/CI performed or explicitly not run, remaining unknowns, completion percentages and next action.

## План следующих действий

1. Refresh main SHA and PR #14–#21 heads/bases/statuses before integration.
2. Finish source-level review of PR #16–#21 and test coverage; resolve UI error handling for PR #21 and migration compatibility for PR #18.
3. Continue security audit: URLGuard call sites, redirects/DNS pinning, secret key loss/import/export, redaction, browser proxy/session lifecycle.
4. Continue engine audit: graph/editor/runtime parity, nested steps, checkpoint consistency, cancellation and duplicate execution.
5. Audit schedule/locks and backend contracts/migrations; resolve the real Cloudflare D1 binding only when authorized.
6. Reconcile large/stacked PRs and no-common-ancestor branches; document a safe integration DAG without merging.
7. Once the no-build audit and patch review are sufficiently complete, request explicit approval for one quota-safe remote CI build/test pass.
8. Only after successful build/tests and further explicit approval, proceed to device checks, signing, release candidate and release.

Phase completion: static audit **42%**; full source audit **29%**; branch ancestry reconciliation **35%**; tests/build/CI **0%**; integration **0%**; device/release **0%**.


## Static review continuation — refreshed 2026-12-22

This section records source-level inspection performed after the initial ledger draft. It is not test/build evidence.

- PR inventory refreshed from GitHub: PRs #14–#21, #12, #9, #7, #8, #6, #5, #4, #3 and #1 are open; #14–#21 and #12/#9/#7/#8/#6/#5/#4 are draft, while #3 and #1 are open non-draft. None of these PRs is merged in the refreshed metadata.
- PR #14 current head is `2158f9ef2816c3a14176609820096fe499ca52b1`, base is `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`, and current metadata says mergeable=true. Compare still reports 89 commits ahead, 0 behind and a 10-file documentation-only diff. This unusual commit count must be understood before integration; do not merge based only on the current mergeable flag.
- PR #18 current head is `471b55a65ebf3c4f58c25d5f2e1a4644abbbc5d3`; runtime validation occurs against stored header templates before substitution. The validator permits Authorization/Proxy-Authorization only as a whole-value Bearer secret placeholder; other sensitive headers require a whole-value secret placeholder or a variable explicitly marked secret-derived. Tests are authored, not run. Review found no direct evidence yet of a bypass, but compatibility with old workflows and all variable-taint paths remain unverified.
- PR #19 current head is `83137763b264ebbdddb5e5894f0d2c0829833225`; its Worker entry point initializes `AndroidSecretStore(applicationContext)` before workflow loading. Main `AppSecrets` still defaults to an in-memory delegate until initialized, and `AndroidSecretStore.get()` catches decryption/key errors, returns null, and records only the secret name as corrupted in the current store instance. Recovery/UX and all non-Activity entry points remain unverified.
- PR #20 current head is `bd395cb00ec22d578231d25a8393faec4327fed2`; the iterative graph validator avoids recursive DFS stack growth. However, the visual graph builder still explicitly creates top-level nodes and Condition branch children, while validator traversal also descends into UserConfirmation and Loop children. Visual node/edge/ID consistency for nested structures remains an independent open audit item. Regression test authored, not run.
- PR #21 current head is `3000daebe09e9e7c7531a3c2d47103119764e790`; import/export limits and duplicate-ID rejection are present in the candidate code, but code search on the default branch returned no indexed ScriptTransfer references, and the sampled UI screens previously inspected had no references. Do not claim user-facing import/export integration; locate a real entry point and define user-safe error handling before release. Ten tests authored, not run.
- Static review of `AndroidSecretStore.kt` confirms AES/GCM encryption and a Keystore-backed master key, but not key-loss recovery, migration, backup behavior, or device-level correctness.
- All source PRs remain proposals. No tests, builds, CI, deployments, merges, or releases were performed.


## Branch reconciliation findings — 2026-12-22

- **CORE-02 / CI-01:** PR #1 is based on old SHA `8672e0f7fcc07821d4c77077523cb0dc6b59061c` and reports `mergeable=false`; it changes only `.github/workflows/build-apk.yml`. PR #3 uses the same old base and is 250 commits ahead/1 behind current main by compare, with a very broad 143-file final diff. Neither is a safe direct integration candidate.
- **SEC-01 / SEC-02:** PR #4, #5 and #8 are based on current main but overlap in CI/UrlGuard and runtime files. PR #9 is based on #8 and overlaps focused PRs #16/#17/#18. Do not merge these branches in parallel without a file-level integration plan.
- **ACC-01 / BE-01 / BE-02:** PR #6 is based on PR #5 and changes backend credential checks; PR #7 is main-based and includes overlapping backend checks plus an Android sync guard. Compare exact final semantics and avoid duplicating or weakening checks. PR #12 is declared based on PR #9, but explicit compare against the reported #9 head shows 22 commits ahead/1 behind and a different merge base; investigate ancestry before integration.
- **WF-03 / UI-02:** PR #5 changes scheduling/worker code; PR #19 changes the worker's secret-store initialization. PR #20 addresses recursive cycle detection but does not establish visual graph/editor/runtime parity. PR #21 addresses parser resource bounds but no user-facing import/export entry point has been confirmed in the sampled screens.
- No tests/build/CI/deployment/merge/release were run in this reconciliation pass. Statuses remain PARTIAL or UNVERIFIED until exact tests and end-to-end evidence exist.


### Documentation branch history caveat

During documentation maintenance, six sequential per-file Contents API updates created six separate commits; this unnecessarily increased PR #14's history from 89 to 95 commits, and the later bundled Git-data commit increased it to 96 before the present status note. The final diff still contains only the ten intended documentation files. This was a workflow inefficiency, not application work. PR #14's mergeability metadata most recently returned false after previously returning true. Keep the PR draft and do not merge/rebase/force-push; investigate history and ask before any rewrite. No source code was changed by this documentation-only maintenance.

## Continuation update — static review of PR #17 and #18 (2026-12-22)

This entry supersedes earlier head-SHA snapshots for PRs #17 and #18 below. It records source changes only; no tests/build/CI were run.

### SEC-URL — PR #17: numeric URL-host syntax guard

- Reviewed the proposed UrlGuard.kt implementation and regression tests.
- Found a concrete defect during review: the dotted-host regular expression used a double backslash inside a Kotlin raw string, so dotted numeric hosts would not match as intended. Corrected the pattern to use a literal-dot character class [.] .
- Found a second bypass: trailing-dot numeric hostnames such as 127.0.0.1. could pass the syntax-stage numeric-host check even though browser URL parsers may interpret them as IPv4 literals. The branch now rejects trailing-dot numeric forms before an external browser handoff.
- Added regression cases for private loopback with a trailing dot, public IPv4 with a trailing dot, and hexadecimal numeric host with a trailing dot. These tests are authored but NOT executed.
- Latest reviewed branch head: fd5a5c6cf9ed2214c1882a6b0570823d0b8a8602; current compare against main reports 5 commits ahead, 0 behind, and two changed files.
- Status: PATCHED / STATIC REVIEW ONLY / UNVERIFIED BY TESTS. Do not merge until the approved CI pass confirms the tests and other URLGuard call paths are reviewed.

### SEC-HEADER — PR #18: sensitive HTTP header templates

- Reviewed runtime enforcement before substitution/network dispatch. The validator correctly checks stored templates and uses the engine's secret-derived-variable taint state for whole-value variable placeholders.
- Found a classification gap for compact header aliases such as X-ApiKey, XAccessKey, XClientKey, and XPrivateKey: the original classifier normalized hyphens but did not recognize these forms consistently. Added compact-name matching and regression assertions for these aliases.
- Latest reviewed branch head: d64df5ea917a083bf4c4c7dccb2c938f72f5da87; current compare against main reports 9 commits ahead, 0 behind, and four changed files.
- Status: PATCHED / STATIC REVIEW ONLY / UNVERIFIED BY TESTS. Compatibility with existing saved/imported workflows and consistency with the broader URL/header credential policy remain open.

### Current refreshed state

- Main remains 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd.
- PRs #14–#21 remain open/draft/unmerged at the latest metadata check; do not merge, deploy or release without explicit approval.
- PR #14 head at the last refresh was 1214c8aeda8f4d2e9b168dd4befdba1d363eec44. Its mergeability flag has fluctuated, and its history is disproportionately long for a 10-file documentation diff. Investigate parent ancestry before any integration.
- PR #19 worker initialization, PR #20 iterative graph traversal and PR #21 bounded transfer parsing were statically inspected. No new test/build evidence was produced. PR #21 still has 13 commits for two changed files and needs history hygiene before any merge decision.
- Further static review identified residual risks: PR #21 export serializes each individual script to a full string before checking that script's size, so a very large in-memory script can allocate a large string before rejection; and user-facing import/export wiring and error handling remain unconfirmed.
- PR #20's long-graph regression test uses a 12,000-step script, but test execution and visual editor/runtime graph parity remain unverified.
- PR #19 only initializes the secret store in the WorkManager entry point; other non-Activity entry points and key-loss recovery UX still need review.

## Updated phase estimates after this continuation

- Documentation set: 100% created, ongoing synchronization still required.
- Static source/config audit: 51%.
- Full source defect audit: 36%.
- Branch ancestry/patch-overlap reconciliation: 43%.
- Tests/build/CI: 0% (not run).
- Integration: 0% (no merges).
- Device/release verification: 0%.

## Next work block

1. Continue static audit of key-loss recovery, secret-store initialization entry points, sensitive-header compatibility and redirect/header stripping parity.
2. Review BrowserScreen confirmation state against navigation, selector/value changes, and coordinator revalidation.
3. Continue graph/editor/runtime parity, nested steps, checkpoint recovery, cancellation, scheduler locks and duplicate execution review.
4. Locate every actual import/export call site and define UI-safe error handling before treating PR #21 as a user feature.
5. Continue backend API/migration reconciliation and inspect PR #12 versus #9 ancestry.
6. Refresh PR heads and update the central index/audit/reconciliation together after the next review block.
7. Do not run tests/build/CI until static review is sufficiently complete and the user explicitly authorizes one controlled remote CI pass.
8. Do not merge, deploy or release without explicit approval.

## Continuation update 2 — browser confirmation and secret-store review (2026-12-22)

### BROWSER-ACTION — PR #16

- Reviewed the manual browser confirmation dialog and the coordinator handoff. The original branch captured origin/URL/page generation but read selector/value from mutable UI state at confirmation time, and the cancel button did not clear all pending confirmation fields.
- Updated the branch to snapshot selector and fill value when the user opens the confirmation dialog, execute with those exact captured values, clear pending fields on both cancel and dismissal, and display a bounded 300-character fill-value preview before confirmation.
- Latest branch head: 7d7f40c5a3f5262007a91b14eaeb37d2be8be371; PR remains open/draft/unmerged and is 3 commits ahead of main. Only BrowserScreen.kt is changed.
- Residual limitation: when a fill value exceeds 300 characters, the confirmation preview is truncated; the UI explicitly marks the preview as limited. No UI test, build or runtime test was run. Coordinator revalidation and browser lifecycle races remain unverified.

### SECRETS — persistent store and key-loss behavior

- Re-read main AndroidSecretStore.kt and AppSecrets.kt. AndroidSecretStore encrypts values with AES/GCM and an Android Keystore key; decryption failures are caught and the secret name is marked corrupted in that store instance, while the failed value remains stored.
- If the Keystore alias is absent, masterKey() creates a new key. Existing ciphertext encrypted by the lost key then becomes unreadable and is marked corrupted when accessed. This is fail-closed for use of the value, but the current review found no durable recovery/migration UX proving users can identify all affected entries and re-enter them safely.
- The corrupted-name set is in-memory per AndroidSecretStore instance. AppSecrets.init replaces the global delegate, so initializing another store instance can discard the previous instance's corruption markers. This is a recovery/diagnostic limitation, not proof of ciphertext disclosure.
- PR #19 fixes the known WorkManager entry path by initializing AndroidSecretStore at the start of ScriptRunnerWorker.doWork(); it does not prove all non-Activity entry points are covered. Latest PR #19 head remains 83137763b264ebbdddb5e5894f0d2c0829833225.

### Updated PR heads and review status

- Main SHA: 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd.
- PR #14 documentation branch head before this ledger update: dc4886eeca35093fa5d367df03b71e8e3cdb589d; latest metadata reports 100 commits ahead, 0 behind, 10 changed files, mergeable=true. This remains an anomalously long history for a docs-only diff; do not merge or rewrite without explicit approval.
- PR #16 latest head: 7d7f40c5a3f5262007a91b14eaeb37d2be8be371 (3 commits ahead / 0 behind).
- PR #17 latest head: fd5a5c6cf9ed2214c1882a6b0570823d0b8a8602 (5 commits ahead / 0 behind).
- PR #18 latest head: d64df5ea917a083bf4c4c7dccb2c938f72f5da87 (9 commits ahead / 0 behind).
- PR #19 latest head: 83137763b264ebbdddb5e5894f0d2c0829833225 (1 commit ahead / 0 behind).
- PR #20 latest head: bd395cb00ec22d578231d25a8393faec4327fed2 (2 commits ahead / 0 behind).
- PR #21 latest head: 3000daebe09e9e7c7531a3c2d47103119764e790 (13 commits ahead / 0 behind).
- All PRs #14–#21 were open, draft, unmerged and flagged mergeable=true at the latest metadata refresh. Mergeable is a point-in-time GitHub flag, not a review or test result.

## Updated phase estimates

- Documentation set created: 100%; synchronization remains ongoing.
- Static source/config audit: 53%.
- Full source defect audit: 37%.
- Branch ancestry/patch-overlap reconciliation: 43%.
- Tests/build/CI: 0% (not run).
- Integration: 0% (no merges).
- Device/release verification: 0%.

## Next actions after continuation update 2

1. Continue audit of URLGuard call sites and credential/header stripping parity between HttpEngine, external ACTION_VIEW and the managed browser proxy.
2. Inspect secret-store initialization and corrupted-secret handling across all entry points; define a safe recovery UX without logging secret values.
3. Finish static review of PR #20 graph/editor/runtime consistency and PR #21 import/export bounds, UI entry points and error presentation.
4. Reconcile backend PR #12 with PR #9 ancestry and compare the recovered production Worker snapshot with the intended root/account API roles; do not deploy.
5. Inspect old PR #1/#3/#4/#5/#6/#7/#8/#9/#12 ancestry and overlapping file semantics to produce a safe integration order.
6. Refresh all current PR heads and update this ledger plus PROJECT_INDEX/audit/reconciliation in a controlled documentation batch.
7. Do not run tests/build/CI until static review is sufficiently complete and the user explicitly authorizes one controlled remote CI pass. Never build locally on the POCO M5.
8. No merge, deployment, destructive branch operation or release without explicit approval.

## CI evidence refresh — 2026-12-22 (late pass)

This section supersedes earlier statements in this ledger that CI/build/test had not been run, but only for the exact PR branch SHAs and workflow runs below. It does not establish that `main` is green.

- PR #23 / branch `fix/p0-main-kotlin-compile-2026-12-22`: workflow run `51106887621` completed successfully. Android job `157816551095` ran `:app:compileDebugKotlin :app:testDebugUnitTest` and ended with `BUILD SUCCESSFUL in 2m 34s`; backend job also succeeded. No APK was packaged by this workflow. The job log does not expose a test count in the captured summary.
- PR #15 / branch `fix/p0-single-app-ci-config-2026-12-22`: workflow run `51106975153` — backend succeeded, Android failed at `:app:compileDebugKotlin` before unit tests ran. Compiler reported errors in VaultCrypto.kt, IntegrationChecker.kt, TikTokPublisher.kt, HttpEngine.kt, ScriptRunnerWorker.kt, AiScreen.kt, BrowserScreen.kt, HomeScreen.kt, IntegrationsScreen.kt and StepEditDialog.kt. This is a branch/source snapshot discrepancy relative to PR #23's successful compile; do not blindly port edits or infer identical source. PR #15 remains unmerged.
- PR #15 older run `51106872958` completed with Android failure using the legacy `Build Debug APK` step; it is not evidence of a successful or desired APK build.
- PR #15 deleted the obsolete `.github/workflows/build-llama-diagnostic.yml` and changed the main Android workflow to compile/test without APK packaging. PR #23 also deletes the obsolete workflow. These changes exist only on draft branches until explicitly integrated.
- No merge, deployment, release, or device test was performed. Main SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` as last confirmed; do not generalize branch CI results to main.

### Updated verification status

- Exact PR #23 compile + unit-test task: passed for that run/SHA.
- PR #15 compile + unit-test task: failed before tests; compiler findings need source/branch reconciliation.
- Backend workflow checks: passed in runs `51106887621` and `51106975153`.
- Main-branch verification, app integration, device validation and release verification: not established.

### Next steps from this evidence

1. Inspect exact PR #15 and #23 head/base SHAs and compare the ten compiler-error files before editing. Determine why their source snapshots differ.
2. Preserve PR #23's passing compile/test evidence; re-run after any changes to its source.
3. Keep PR #15 focused on single-app/CI workflow cleanup; do not merge it while its current Android job is red. Reconcile it against the intended integration order after PR #23 is reviewed.
4. Update PROJECT_INDEX.md and the static audit to point to this section and remove stale blanket claims that no CI run occurred.
5. Continue static security and branch-overlap audit. No merge, deploy, release, or device build without explicit approval.


### Cancellation race follow-up — 2026-12-22 (late pass)

- PR #23 branch `fix/p0-main-kotlin-compile-2026-12-22`: `app/src/main/java/com/minis/aiautomationhub/script/ScriptRunner.kt` now captures the coroutine `Job` inside `withContext(Dispatchers.IO)` and supplies `cancelFlag || !executionJob.isActive` to `ScriptEngine`. This closes the identified gap where the worker's later `runner.cancel(scriptId)` could occur after `ScriptRunner.run()` had removed its running-map entry.
- Regression test file added: `app/src/test/java/com/minis/aiautomationhub/script/ScriptRunnerCancellationTest.kt`; four cases cover explicit flag, inactive job, active job, and absent job.
- Source commit: `3ba60d017039292b2f4d8e528270318f3e528c61`; test commit: `acd39b21aedc626a9dacc4cfb9251c4ff09b17ed`. This is branch-only; no merge.
- Verification: CI run `51108736598` passed `:app:compileDebugKotlin :app:testDebugUnitTest` and the backend job on source/test SHA `acd39b21aedc626a9dacc4cfb9251c4ff09b17ed`. A later launcher-branding commit `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` changed the manifest label to `AI Automation Hub`; exact-head CI run `51109365022` passed both Android compile/unit tests and backend checks.
- Scope limitation: this addresses cancellation observation between engine steps; it does not prove that a blocking synchronous host operation can be interrupted immediately. Test cancellation during/after HTTP and Worker stop lifecycle separately.
- Scope limitation: this addresses cancellation observation between engine steps; it does not prove that a blocking synchronous host operation can be interrupted immediately. Test cancellation during/after HTTP and Worker stop lifecycle separately.


## Exact-head CI confirmation — 2026-12-22 (run 51109365022)

This entry supersedes earlier statements that the latest PR #23 branding commit was still awaiting CI.

- PR #23 candidate SHA: `631bf03e773a80dbcc9aae0a597bd5236e5b28a9`.
- Workflow run: [51109365022](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51109365022).
- Android job `157825269794`: **success**; step “Compile Android Kotlin and run unit tests (no APK packaging)” completed successfully.
- Backend job `157825270665`: **success**; TypeScript type-check, backend build/tests, SQL idempotency atomicity check, Wrangler readiness and three HTTP smoke tests passed.
- No APK was packaged. No merge, device test, deployment or release occurred. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` as last confirmed.
- PR #23 is 18 commits ahead of main and 0 behind, based on the current compare. PR #15 is divergent from PR #23 (9 commits ahead of PR #23 and 18 behind, with main as merge base); do not stack or merge blindly.
- Cancellation coverage remains limited to the four predicate tests in `ScriptRunnerCancellationTest.kt`; real cancellation during blocking HTTP and Worker stop lifecycle are still unverified.

### Updated phase estimates (scope estimates, not test coverage)

- Canonical docs/navigation: 95% (created; synchronization continues).
- Initial branch/PR inventory: 100%.
- Full branch ancestry and overlap reconciliation: 45%.
- Static source/config audit: 55%.
- Full defect/security audit: 38%.
- Candidate compile/unit-test CI: 80% (latest PR #23 head passed; main and APK packaging not verified).
- Integrated source reconciliation: 18%.
- Security regression verification: 10% (some tests authored; not all executed).
- Runtime/background cancellation and recovery: 35%.
- UI/editor integration: 25%.
- AI/browser agent: 25%.
- Integrations/backend account/sync end-to-end: 20%.
- Device/release readiness: 0%.
- Overall product completion estimate: 32% (scope-based, not an automated metric).

## План следующих действий

1. Review the full diff and CI evidence for PR #23 at exact head `631bf03e773a80dbcc9aae0a597bd5236e5b28a9`; keep it draft and unmerged pending authorization.
2. Continue source review of PRs #16–#21, prioritizing URL/SSRF and sensitive-header enforcement; test authored changes only after a quota-safe CI pass is authorized.
3. Fix the known export-size issue: PR #21 serializes each individual script to a complete string before enforcing the aggregate limit, so one extremely large script can allocate heavily before rejection. Prefer a bounded streaming/counting strategy or a per-script preflight limit, with regression tests.
4. Test cancellation during a real in-flight HTTP call and worker stop lifecycle; ensure the cancellation watcher exits and side effects are not misreported.
5. Reconcile PR #15 and #23 using their exact current heads; preserve source compiler fixes from #23 and avoid blind stacking because branches diverge.
6. Audit UI import/export wiring and graceful error reporting; current SettingsScreen snapshot shows professional-mode copy describing import/export, but the inspected file excerpt does not prove a user-facing transfer flow.
7. Continue full security review: redirect/DNS/URL edge cases, sensitive headers across import/sync/runtime, secret-store initialization/key-loss, redaction, browser session/origin consent.
8. Reconcile backend Worker projects, D1 bindings, auth/sync contracts and migrations; do not deploy.
9. Refresh PROJECT_INDEX and branch reconciliation after each meaningful source-review block; keep this ledger canonical and avoid duplicate status files.
10. After the no-build audit and patch review, request explicit approval for a quota-safe remote CI verification pass. Never build locally on the POCO M5.
11. Only after approval and successful exact-head verification, proceed to controlled APK packaging, device validation, signing and release candidate. No merge, deploy, release or destructive branch action without explicit approval.

Remaining time estimate: candidate branch reconciliation and P0 fixes 2–5 working days; a verified controlled APK MVP 1–2 weeks; full product 6–12 weeks (approximately 160–280 engineering hours), subject to backend/API and integration blockers.


## CI guardrail follow-up — 2026-12-22

### Exact failure diagnosis

- PR #21 workflow run `51109936546` Android job `157827309908` failed during Gradle dependency resolution because Maven Central returned HTTP **429 Too Many Requests** for numerous artifacts (including javax.inject, kxml2, bcprov, commons-compress, httpcore, jimfs, and others). Backend job passed. This is an external repository rate-limit failure; it does **not** establish that the source code compiles or fails to compile.
- PR #21 run `51110023408` backend passed; Android was still on the legacy “Build Debug APK” step at last check. The run is not a valid final verification of the new bounded-serialization fix until it reaches a terminal result.

### Workflow correction committed (verification pending)

- PR #21 branch `fix/script-transfer-import-size-guard-2026-12-22`: commit `7d57dd7f18602f760118ce556b886d60823e4761` replaces the old APK-building workflow with the PR #23 compile + unit-test workflow and removes the separate Llama Diagnostic workflow file.
- Documentation branch `docs/project-memory-and-no-build-plan-2026-12-22`: commit `4d8cc8e553f32bee3913192eaee9eb5422aa1f08` makes the same workflow correction. Exact-head CI run `51110730223` was queued at the time of recording.
- Goal: normal PR checks run Android Kotlin compile + unit tests and backend tests without packaging APKs; Llama Diagnostic is not a separate application target. **Do not mark this verified until new exact-head runs complete.**
- Important limitation: the default branch still contains the old workflow until an authorized merge; open PRs may continue to invoke the default-branch workflow definition. No PR was merged and main was not modified.

### Current checkpoint and remaining time

- PR #23 exact-head CI run `51109365022` remains the last confirmed successful Android compile/unit test + backend checkpoint.
- PR #21 bounded-export code/test remains pending exact-head successful CI; earlier failure was Maven 429, not a source diagnostic.
- Overall product completion estimate: **32%** (scope estimate). P0 branch reconciliation and fixes: **2–5 working days**; verified controlled APK MVP: **1–2 weeks**; full product: **6–12 weeks / 160–280 engineering hours**.

## План следующих действий

1. Recheck run `51110730223` and the latest PR #21 workflow runs; record success/failure per exact commit SHA.
2. If Maven Central 429 repeats, avoid repeated immediate retries; use a single quota-conscious rerun after the rate limit window, or configure a reliable repository mirror only if allowed and compatible with project policy. Do not claim a source failure from a 429-only log.
3. Confirm PR #21 head has no APK-packaging step and no standalone Llama Diagnostic workflow; confirm the bounded serialization test is included in the exact tested commit.
4. Continue P0 security audit: URL/SSRF/redirect handling, sensitive headers, secret redaction, browser origin consent.
5. Test cancellation during a real in-flight HTTP operation and Worker stop lifecycle.
6. Reconcile PR #15 and #23 without blind stacking; preserve the confirmed source fixes and keep main unchanged.
7. Continue UI/editor, managed-browser agent, Telegram/X/TikTok, backend auth and sync audits with requirement-to-code-to-evidence entries.
8. Keep PROJECT_INDEX, REQUIREMENTS_LEDGER and BRANCH_RECONCILIATION synchronized; avoid duplicate status files.
9. After audit and explicit approval, run one controlled remote compile/test verification, then separately request approval for APK packaging/device verification. Never build locally on POCO M5.
10. No merge, deployment, release or destructive branch operation without explicit approval.

Remaining time estimate: **2–5 working days** for candidate reconciliation and P0 fixes; **1–2 weeks** for verified controlled APK MVP; **6–12 weeks / 160–280 engineering hours** for full product, subject to external API and integration blockers.


## Correction: CI failures and exact candidate SHA — 2026-12-22

This correction supersedes any ambiguous attribution in the earlier “CI guardrail follow-up” section.

- PR #21 export-fix branch head `0d4ceb6305fdb044d6e750f9250841e4413fb1dc`, workflow run `51110023408`, Android job `157827621770`: **source compilation failed** in the old/divergent source snapshot. The log reports errors in `IntegrationChecker.kt`, `TikTokPublisher.kt`, `HttpEngine.kt`, `ScriptRunnerWorker.kt`, `AiScreen.kt`, `BrowserScreen.kt`, `HomeScreen.kt`, `IntegrationsScreen.kt`, and `StepEditDialog.kt`. This branch is not a clean merge candidate and must not be treated as a test of the isolated export fix.
- Run `51109936546` was on the documentation branch at SHA `7909ba8fed0030317a1116269a7f6d567622a9e4`; its Android failure included Maven Central HTTP 429 rate limiting. It was **not** the PR #21 export branch run.
- The bounded-export fix was therefore ported selectively onto the known compile/test candidate branch `fix/p0-main-kotlin-compile-2026-12-22` as commit `c9fbcee7355f558a4ba1ecbca203366bef50f5ab`, changing only `ScriptTransfer.kt` and `ScriptTransferTest.kt`. This preserves the compile-fix source base instead of copying the divergent PR #21 snapshot.
- Exact-head CI for `c9fbcee7355f558a4ba1ecbca203366bef50f5ab` is **not yet confirmed**. The last confirmed passing SHA remains `631bf03e773a80dbcc9aae0a597bd5236e5b28a9` / run `51109365022`.
- Workflow-only changes on the docs branch add path-ignore filters so documentation-only changes and workflow maintenance do not repeatedly run stale Android source builds. This branch's source snapshot itself is not a valid product build candidate; its role is documentation only.

Current overall product estimate remains **32%** (scope estimate). Exact-head verification of the latest candidate is pending; do not raise the verified compile/test percentage until its exact commit passes.

## План следующих действий

1. Verify whether GitHub Actions has produced a run for candidate commit `c9fbcee7355f558a4ba1ecbca203366bef50f5ab`; if absent, use a supported safe workflow trigger or a single controlled PR update, not repeated blind retries.
2. Inspect any compile/test failure on that exact commit and fix root cause before claiming the bounded-export fix verified.
3. Keep PR #21 as an unmerged, divergent investigation branch; do not copy its whole source snapshot into the candidate branch.
4. Confirm the new CI workflow configuration suppresses APK packaging and the standalone Llama Diagnostic job on the candidate branch.
5. Continue HTTP/URL/SSRF/header/secret audits and runtime cancellation testing after the source candidate is stable.
6. Reconcile PR #15/#23 ancestry and prepare a reviewed integration plan; main remains unchanged.
7. Continue UI/editor, managed browser, integrations, backend auth/sync, and requirement-ledger evidence work.
8. Keep the project index, requirements ledger, and branch reconciliation synchronized; no duplicate reports.
9. Estimated remaining time: P0 reconciliation/fixes **2–5 working days**; controlled verified APK MVP **1–2 weeks**; full product **6–12 weeks / 160–280 engineering hours**.
10. No merge, deployment, release, local POCO build, or destructive branch action without explicit authorization.

## Continuation checkpoint — 2026-12-22 (latest exact-head verification)

- PR #23 head c9fbcee7355f558a4ba1ecbca203366bef50f5ab completed workflow run 51111105829: Android :app:compileDebugKotlin and :app:testDebugUnitTest passed; backend type-check/build/tests/SQL atomicity/HTTP smoke tests passed. No APK was packaged.
- Continued P0 URL validation on PR #23 branch. New commit d11d6ea2a6724359310d6250435dea88497cfa9c, parent c9fbcee7355f558a4ba1ecbca203366bef50f5ab.
- The new commit selectively ports numeric IPv4 URL hardening from PR #17 and adds syntax-stage IPv6 literal validation for syntax-only callers such as ACTION_VIEW. Regression tests cover integer/hex/octal/abbreviated/trailing-dot IPv4 forms, private/reserved IPv4 literals, private IPv6 literals (link-local, unique-local, loopback, documentation range), and a public IPv6 literal.
- Changed candidate files: app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt and app/src/test/java/com/minis/aiautomationhub/script/UrlGuardTest.kt. GitHub read-back confirms both changes in the exact commit.
- No Actions run is associated with d11d6ea2a6724359310d6250435dea88497cfa9c for push or pull_request events. The new URL guard patch is not CI-verified. Do not treat the previous passing run as verification of this commit. Investigate the trigger path or request one controlled remote verification; do not repeatedly retry or claim success without exact-head evidence.
- Main remains 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd as last confirmed. PR #23 remains open, draft and unmerged. No APK packaging, device test, deployment, release or merge occurred.
- Overall product completion remains an estimated 32%. Candidate compile/unit-test CI is verified through the prior exact head only; current candidate verification is pending. Estimates are scope estimates, not test coverage.

### Updated ordered continuation plan

1. Get exact-head CI for d11d6ea2a6724359310d6250435dea88497cfa9c; diagnose why no workflow run is associated with the update. If a manual/remote run requires user authorization, ask before consuming more CI quota.
2. Inspect results for numeric IPv4 and IPv6 regression tests; fix compilation/test failures before further candidate edits.
3. Audit URL/SSRF paths: redirect hop revalidation, DNS rebinding, IPv6 and zone identifiers, URL credentials/query secrets, ACTION_VIEW vs HttpEngine vs browser proxy parity.
4. Audit sensitive-header rules across editor, import/export, sync, graph serialization and runtime; preserve exact Bearer-secret policy for Authorization and Proxy-Authorization.
5. Verify secret-store initialization/recovery and redaction across Activity, WorkManager, import/export and provider calls.
6. Verify real in-flight HTTP cancellation and WorkManager stop lifecycle; predicate tests do not prove immediate interruption of blocking I/O.
7. Finish graph/editor/runtime parity and bounded import/export UI wiring/error handling.
8. Reconcile PR #15/#23 ancestry and older overlapping branches without blind merge, rebase or force-push.
9. Reconcile the two backend Worker projects, D1 bindings, account/auth/sync contract and migrations; do not deploy.
10. Continue managed browser plan-act-observe-verify, session isolation, origin-bound write consent and prompt-injection defense audit.
11. Audit Telegram Saved Messages search/save/dedupe, X/Twitter and TikTok API/auth constraints; update each ledger row with code paths and exact verification evidence.
12. Keep PROJECT_INDEX.md, docs/REQUIREMENTS_LEDGER.md, and docs/BRANCH_RECONCILIATION_2026-12-22.md canonical and synchronized; no duplicate status documents.
13. Only after static review and explicit approval, run one controlled remote compile/test verification. APK packaging, device validation, signing and release candidate are separate approval gates. Never build locally on POCO M5. No merge, deployment, release or destructive branch operation without explicit approval.

Remaining time estimate: P0 candidate reconciliation/fixes 2–5 working days; verified controlled APK MVP 1–2 weeks; full product 6–12 weeks / 160–280 engineering hours, subject to external API and integration blockers.


## Latest continuation — exact-head CI and two-audience UX audit (2026-12-22)

### Verification
- Candidate branch `fix/p0-main-kotlin-compile-2026-12-22`, exact HEAD `d11d6ea2a6724359310d6250435dea88497cfa9c`.
- Workflow run `51111870989` passed Android Kotlin compile + unit tests and backend checks. No APK packaging or device validation. URL guard patch is verified only to this scope.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged.

### New requirement UX-03 — comfortable and compelling for both beginners and professionals
- Canonical assessment: `docs/UX_AUDIT_2026-12-22.md`.
- Source review of `HomeScreen.kt`, `OnboardingScreen.kt`, `DesignSystem.kt`, `RoutesScreen.kt`, `GraphEditor.kt`, `TemplatesScreen.kt`, and `HistoryScreen.kt` shows a distinctive graphite/paper/lime design system, Simple/Pro modes, local demo, templates, list/graph editing and real execution history foundations.
- Provisional source-only score: beginner overall 2/5; professional overall 3/5; visual identity 4/5. Not a device/user study and not a statement of tested usability.
- Confirmed source risks: Home script/mode snapshots are read once and can become stale after navigation; template save failure has no visible feedback; Home creates a blank “Новый сценарий”; graph ports/gestures have discoverability/touch precision risks; technical uppercase labels may confuse beginners; sample placeholders must not look runnable. See UX audit for exact paths and acceptance criteria.
- Status: PARTIAL. Do not mark UI/UX complete because the screens exist or CI passes. Require Compose/UI tests, authorized remote APK and real-device walkthroughs of both paths.

### Updated full continuation order
1. Preserve the successful exact-head CI evidence; no APK/device claim.
2. Fix P0 UX correctness: Home refresh on resume/observable repository, mode refresh, visible template-save errors and preserved inputs.
3. Guard empty/unconfigured workflows; ensure validation routes to the exact step and run status is real.
4. Finish URL/SSRF redirect/DNS/IPv6/zone identifier and browser-proxy parity audit.
5. Enforce sensitive-header template policy consistently; verify secret-store lifecycle and redaction.
6. Test real HTTP cancellation and WorkManager lifecycle, process death, lock expiry and duplicate runs.
7. Finish graph/editor/runtime parity, bounded import/export UI wiring and validation recovery.
8. Reconcile PR #15/#23 ancestry and overlapping PRs without blind merge/rebase/force-push.
9. Reconcile backend Worker roles, names, D1 bindings, auth/sync contract and migrations; no deployment.
10. Continue managed-browser observe/act/verify, session isolation, origin-bound consent and prompt-injection defenses.
11. Audit Telegram Saved Messages search/save/dedupe and X/TikTok platform/auth paths.
12. Implement beginner guided demo/template/AI draft path and professional run trace, graph/list parity, retries and cancellation visibility.
13. Maintain only canonical docs and ledger entries with source/SHA/evidence/status; update index and branch matrix.
14. After static and automated gates, seek explicit approval for one controlled remote APK build, then separately for device validation. Never build locally on POCO M5; no merge/deploy/release without approval.

Current estimates: overall product 33% (scope estimate). P0 candidate reconciliation/security: 2–5 working days; controlled APK MVP: 1–2 weeks; full product: 6–12 weeks / 160–280 engineering hours. UX correctness first slice 1–2 days; broader UX refinement 1–2 weeks, included as work in the overall product estimate.


## Latest code follow-up — 2026-12-22

- Candidate PR #23 head: 81c47df01fd47b77e0667d2ed6b6a938f622a7c3, parent d11d6ea2a6724359310d6250435dea88497cfa9c.
- Changed only HomeScreen.kt and TemplatesScreen.kt.
- HomeScreen now refreshes scripts, experience mode and execution history on Lifecycle ON_RESUME. TemplatesScreen now reports save failures inside the parameter dialog and keeps it open so entered parameters are not lost.
- These are source-level changes read back from GitHub; no exact-head CI run exists yet. Previous successful run 51111870989 applies only to parent SHA d11d6ea2a6724359310d6250435dea88497cfa9c.
- UX-03 remains PARTIAL. These two defects have candidate fixes pending verification; still open: empty workflow guidance/guard, graph port discoverability and touch targets, accessibility/font scaling, AI failure recovery and end-to-end device testing.
- Overall product estimate remains 33%; P0 security/branch reconciliation 2–5 working days; controlled APK MVP 1–2 weeks; full product 6–12 weeks / 160–280 engineering hours.


## Exact-head CI checkpoint — 2026-12-22, latest candidate

- Candidate PR #23 head `81c47df01fd47b77e0667d2ed6b6a938f622a7c3`; parent `d11d6ea2a6724359310d6250435dea88497cfa9c`.
- Workflow run `51113016559`: Android job `157838113732` completed successfully, including SDK setup and `Compile Android Kotlin and run unit tests (no APK packaging)`; backend job `157838113281` passed type-check, build, tests, SQL atomicity and HTTP smoke tests.
- Therefore the two UX fixes in `HomeScreen.kt` (refresh scripts/mode/history on ON_RESUME) and `TemplatesScreen.kt` (show save errors and preserve entered parameters) are verified to compile and pass the branch's unit tests on this exact SHA. This does not prove usability or device behavior.
- PR #23 remains open/draft/unmerged; main SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK, device test, deployment, merge or release.

### Current scope estimates (updated after exact-head CI)

- Canonical documentation/index: 96% (canonical files exist; continuous sync remains).
- Branch inventory: 100%; ancestry/overlap reconciliation: 45%.
- Static source audit: 60%; security/defect audit: 42%.
- Candidate compile/unit CI: 90% for the current candidate branch only; main and APK packaging are unverified.
- UX correctness: beginner 35%, professional 38%; source-only audit, not device/user testing.
- Security regression coverage: 20%; runtime cancellation/lifecycle: 35%.
- Editor/runtime parity and import/export: 35%; managed AI browser: 25%; integrations/auth/sync: 20%.
- APK/device/release readiness: 0%; overall product scope estimate: 34%.

### Remaining time estimate

- P0 security fixes and branch reconciliation: 2–5 working days.
- Controlled, verified APK MVP after explicit approval: 1–2 weeks.
- Full product: 6–12 weeks (approximately 160–280 engineering hours), depending on external API/access constraints and integration gaps. These are estimates, not guarantees.

## План следующих действий

1. Continue source-level UX P0: explain/guard empty workflows, improve graph connection discoverability, selected-port feedback, cancel/undo pending connection and accessibility/touch targets.
2. Continue URL/SSRF parity audit across redirects, DNS rebinding, IPv6 zone identifiers, URL credentials and ACTION_VIEW/HttpEngine/browser proxy.
3. Verify sensitive-header enforcement across editor, import/export, sync and runtime; audit secret-store initialization/key-loss and redaction.
4. Test actual in-flight HTTP cancellation, Worker stop, process death, lock expiry and duplicate runs.
5. Complete bounded import/export UI/error handling and graph/editor/runtime parity.
6. Reconcile PR #15/#23 and overlapping branches by exact ancestry/diff; keep main unchanged and do not blind-merge.
7. Audit backend Worker roles, D1 bindings, auth/sync contracts and migrations; do not deploy.
8. Continue managed browser observe/act/verify, session isolation, origin-bound consent and prompt-injection defense; then Telegram Saved Messages search/save/dedupe and X/TikTok constraints.
9. Keep only the canonical index, requirements ledger, UX audit and branch reconciliation; update exact SHA/evidence/status in one focused documentation commit.
10. After source/automated gates, request explicit approval for controlled remote APK packaging, then separate approval for device validation. Never build locally on POCO M5; no merge/deploy/release without approval.


## Graph editor discoverability fix — 2026-12-22 (verification pending)

- Candidate branch `fix/p0-main-kotlin-compile-2026-12-22`, commit `ef8ac060661425f600595e6285fe4b803c41cedb`, parent `81c47df01fd47b77e0667d2ed6b6a938f622a7c3`.
- Changed `app/src/main/java/com/minis/aiautomationhub/ui/GraphEditor.kt`: added persistent on-canvas guidance for connecting a port to a target node and cancelling the pending selection by tapping the same port again. This addresses one part of UX-03 without changing graph connection logic.
- Exact-head CI queries for both `pull_request` and `push` returned no workflow runs for this SHA. Status: source change read-back only; compile/unit tests pending. Do not claim this commit is verified based on its parent’s run.
- PR #23 remains draft/unmerged; main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK/device build.

### Updated ordered plan and estimates

1. Obtain supported exact-head CI for `ef8ac060661425f600595e6285fe4b803c41cedb`; diagnose absent workflow trigger before more candidate changes. If no safe trigger is available, retain explicit unverified status rather than claiming success.
2. Add/verify UX tests and finish empty-workflow guard, graph touch targets/accessibility, validation feedback and actionable failures.
3. Complete URL/SSRF redirect/DNS/IPv6-zone/credentials parity review across ACTION_VIEW, HttpEngine and browser proxy.
4. Verify sensitive-header enforcement across editor/import/export/sync/runtime; secret store lifecycle and redaction.
5. Test real HTTP cancellation, WorkManager stop/process death, lock expiry and duplicate execution.
6. Complete bounded import/export user flow, graph/editor/runtime parity and recovery UX.
7. Reconcile PR #15/#23 and older overlapping branches with exact ancestry and patch comparison; keep main unchanged.
8. Reconcile backend Worker roles, D1, auth/sync and migrations; do not deploy.
9. Audit managed browser session isolation, prompt injection, origin-bound write confirmation and observe/act/verify loop; then Telegram, X and TikTok integrations.
10. Update canonical index/ledger/branch matrix together after each significant block; no duplicate report files.
11. After automated/static gates, request explicit approval for remote APK packaging and separately for device validation. No local POCO build, merge, deploy or release without approval.

Current scope estimates: overall product 34%; P0 candidate reconciliation/security 2–5 working days; controlled verified APK MVP 1–2 weeks; full product 6–12 weeks / 160–280 engineering hours. Estimates depend on platform API access and integration gaps.


## Exact-head verification update — 2026-12-22

- Commit `ef8ac060661425f600595e6285fe4b803c41cedb`, workflow run `51113807062`: Android job `157840878342` and backend job `157840878816` both completed successfully. Android step `Compile Android Kotlin and run unit tests (no APK packaging)` passed; backend type-check, build, tests, SQL idempotency atomicity and HTTP smoke tests passed.
- GraphEditor connection/cancel instruction is now CI-verified at this exact SHA. It is not device/usability verified.
- Static follow-up inspection confirms RoutesScreen toggles pending port selection off when the same port is tapped. It also reveals a remaining beginner UX issue: no clear first-step/empty-workflow guidance was found in the inspected screen. Track as open, not fixed.
- PR #23 remains open/draft/unmerged; main unchanged; no APK/device testing.

### Updated estimates

- Documentation/navigation: 98%; branch inventory: 100%; branch ancestry/overlap reconciliation: 45%.
- Static source audit: 62%; security/defect audit: 43%.
- Candidate branch compile/unit CI: 95% for the currently verified head only; main CI and APK packaging remain unverified.
- Beginner UX: 36%; professional UX: 40%; security regression coverage: 20%; cancellation/worker lifecycle: 35%; editor/runtime parity and import/export: 35%; managed browser: 25%; integrations/auth/sync: 20%; APK/device/release readiness: 0%.
- Overall product scope estimate: 35%.

### Remaining time

- P0 candidate/security and branch reconciliation: 2–5 working days.
- Controlled remote APK MVP after explicit user approval: 1–2 weeks.
- Full product: 6–12 weeks (160–280 engineering hours). Estimates remain conditional on integration/API access and further test findings.

## План следующих действий

1. Add/verify first-run and empty-workflow guidance, prevent unsafe run of blank/invalid workflows, preserve user input on errors.
2. Add graph editor interaction tests for selecting/cancelling ports, connecting nodes, touch targets and accessibility; device UX remains unverified.
3. Complete URL/SSRF parity review: redirects, DNS rebinding, IPv6 zone identifiers, URL credentials and ACTION_VIEW/HttpEngine/browser proxy.
4. Verify sensitive-header policy across editor/import/export/sync/runtime; audit secret-store initialization, corruption/key-loss and redaction.
5. Test actual HTTP cancellation, Worker stop, process death/recovery, lock expiry and duplicate runs.
6. Complete import/export UX and editor/graph/runtime parity.
7. Reconcile PR #15/#23 and overlapping branches by ancestry and patch diff; keep main unchanged.
8. Audit backend Worker roles, D1 configuration/migrations, auth and sync contracts without deploying.
9. Audit managed browser session isolation, origin-bound consent, prompt injection and plan-act-observe-verify; then Telegram Saved Messages search/dedupe and X/TikTok constraints.
10. Keep canonical index/ledger/UX/branch reconciliation documents synchronized in focused commits; do not scatter reports.
11. After all gates, ask separately for remote APK packaging approval and device validation. No local POCO M5 build, merge, deploy or release without explicit approval.


## Empty workflow execution guard — 2026-12-22 (verification pending)

- Commit `aaff04eeebb08c1652286c1387a0e3b3b4b85b21`, parent `ef8ac060661425f600595e6285fe4b803c41cedb`.
- File: `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`. The run action now checks `script.steps.isEmpty()` before validation/execution and displays `Добавьте хотя бы один шаг в сценарий перед запуском` rather than invoking the runner.
- This is source-readback verified only. Exact-head CI query has not returned a run; parent CI `51113807062` must not be used as proof for this change.
- PR #23 stays draft/unmerged; main unchanged; no APK/device test.


## Current continuation checkpoint — 2026-12-22 (supersedes older snapshots)

### Exact-head verification
- Candidate `aaff04eeebb08c1652286c1387a0e3b3b4b85b21`, workflow run [51114540143](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51114540143): Android compile + unit tests and backend checks both passed. This verifies the empty-workflow guard at that SHA. No APK packaging or device test.
- Follow-up commit `8c9eeedcbe56303853d9c0d0921419291d7df4d7` changes the condition boundary in `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`: only import/export remains professional-only; run/stop and save actions are now outside that condition and should be available in Simple mode too. GitHub read-back confirms the source structure. No exact-head workflow run was returned yet; status is pending CI, not verified.
- PR #23 remains draft/unmerged. Main last confirmed at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK, device test, merge, deploy or release.

### Current estimates
- Overall product completion: 35% (scope estimate, not test coverage).
- Documentation/navigation 98%; branch inventory 100%; branch reconciliation 45%; static source audit 62%; security/defect audit 43%; candidate compile/unit CI 98% for the prior verified SHA, latest follow-up pending; security regression coverage 20%; editor/runtime 38%; beginner UX 40%; professional UX 42%; cancellation/background tasks 35%; managed AI browser 25%; integrations/auth/sync 20%; APK/device/release readiness 0%.
- Remaining time: P0 fixes and branch reconciliation 2–5 working days; controlled remote APK MVP 1–2 weeks after explicit approval; full product 6–12 weeks / 160–280 engineering hours, dependent on further findings and platform API access.

### Full ordered remaining plan
1. Obtain exact-head CI for `8c9eeedcbe56303853d9c0d0921419291d7df4d7`; if it fails, inspect logs, fix the cause and rerun on the corrected SHA.
2. Add/verify UI tests for Simple-mode run/save availability, blank-workflow guidance, graph port selection/cancellation, accessibility and touch targets.
3. Complete URL/SSRF audit for redirects, DNS rebinding, IPv6 zone identifiers, URL credentials, and parity among ACTION_VIEW, HttpEngine and browser proxy.
4. Verify sensitive-header policy across editor/import/export/sync/runtime; audit secret-store initialization, corruption/key-loss recovery and redaction.
5. Test in-flight HTTP cancellation, Worker stop, process death/recovery, lock expiry and duplicate execution.
6. Complete bounded import/export user flow, graph/editor/runtime parity, validation and error recovery.
7. Reconcile PR #15/#23 and overlapping branches by exact ancestry and patch comparison; do not blindly merge/rebase/force-push and keep main unchanged.
8. Audit backend Worker roles, D1 bindings/migrations, auth and sync contracts; do not deploy.
9. Audit managed-browser plan-act-observe-verify, session isolation, origin-bound write consent and prompt-injection defense; then Telegram channel search/save-to-Saved-Messages/deduplication and X/TikTok constraints.
10. Keep `PROJECT_INDEX.md`, this ledger, the UX audit and branch reconciliation as canonical documentation; record every material change with code path, SHA, exact evidence and status. Do not create duplicate status files.
11. After source and automated gates pass, request explicit approval for one controlled remote APK build, then separately request device validation. Never build locally on POCO M5; no merge/deploy/release without explicit approval.

No claim of complete product readiness: backend and candidate CI success are scoped evidence only. The latest Simple-mode action fix remains unverified until exact-head CI completes.


## Latest work checkpoint — 2026-12-22 (supersedes earlier progress snapshots)

### Changes and verification
- Run [51115270655](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115270655): backend type-check/build/tests, SQL atomicity, Wrangler startup/readiness and HTTP smoke tests all passed. Android Kotlin compile + unit tests were in progress at last poll.
- Commit `8c9eeedcbe56303853d9c0d0921419291d7df4d7` adjusts `RoutesScreen.kt` so the professional-mode condition wraps import/export only; run/stop and save actions remain available in simple mode. Exact-head CI pending.
- Commit `0d2490582903028798f9ae0003db12de176fa373` in the same candidate branch prevents opening the step-property editor if step persistence fails, and keeps that dialog open on save failure to preserve user input and permit retry. The exact-head workflow had not yet appeared when checked; status pending, not verified.
- PR #23 stays open/draft/unmerged. No merge, APK packaging, device test, deployment or release.

### Current estimates
- Overall product completion: 35% (scope estimate, not test coverage).
- Documentation/navigation 98%; branch inventory 100%; branch reconciliation 45%; static source audit 62%; security/defect audit 43%; compile/unit CI for previous candidate 100%, current source head pending; security regression tests 20%; editor/runtime 40%; beginner UX 43%; professional UX 42%; cancellation/background tasks 35%; managed AI browser 25%; integrations/auth/sync 20%; APK/device/release readiness 0%.
- Remaining time: P0 fixes and branch reconciliation 2–5 working days; controlled remote APK MVP 1–2 weeks after explicit approval; full product 6–12 weeks / 160–280 engineering hours.

### Full ordered remaining plan
1. Check Android and backend CI for current source head `0d2490582903028798f9ae0003db12de176fa373`; inspect logs and fix any failure before proceeding.
2. Add/verify UI tests for simple-mode run/save visibility, empty-workflow guidance, graph port selection/cancellation, accessibility and touch targets.
3. Finish URL/SSRF audit: redirects, DNS rebinding, IPv6 zone identifiers, URL credentials, and parity among ACTION_VIEW, HttpEngine and browser proxy.
4. Verify sensitive-header rules across editor/import/export/sync/runtime; audit secret-store initialization, corruption/key-loss recovery and redaction.
5. Test HTTP cancellation, Worker stop, process death/recovery, lock expiry and duplicate execution.
6. Finish editor/runtime parity, bounded import/export, validation and error recovery.
7. Reconcile PR #15/#23 and overlapping branches by ancestry and patch comparison; no blind merge/rebase/force-push, keep main unchanged.
8. Audit backend Worker roles, D1 bindings/migrations, authentication and sync contracts; no deployment.
9. Audit managed browser plan-act-observe-verify, session isolation, origin-bound write consent and prompt-injection defense; then Telegram channel search/save-to-Saved-Messages/deduplication and X/TikTok API/auth constraints.
10. Keep `PROJECT_INDEX.md`, this ledger, UX audit and branch reconciliation as canonical docs; record requirement → path/SHA → exact verification evidence → status; avoid duplicate files.
11. After static and automated gates pass, request explicit approval for controlled remote APK build, then separately request device validation. Never build locally on POCO M5; no merge/deploy/release without explicit approval.

No claim of full product readiness: backend checks passed, but latest Android compile/unit CI and the newest save-failure fix remain unverified until exact-head CI completes. No APK or device validation.


## Latest continuation checkpoint — 2026-12-22

### Source changes / evidence
- Current PR #23 source head: `3d5c2cf0147278e8d040843806d043a2e0dce983`, open/draft/unmerged. Main remains unchanged. No APK packaging or device testing.
- Run [51115270655](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115270655) passed both backend and Android compile/unit tests for `8c9eeedcbe56303853d9c0d0921419291d7df4d7`; this does not verify subsequent commits.
- `0d2490582903028798f9ae0003db12de176fa373`: step editor stays open after save failure, and an editor is not opened for a step that failed to persist. CI was still running for this head at last poll.
- `cfab43957804c61880fa614cfbbb7652d252598d`: touch targets increased for mode/add-step/reorder controls; graph output ports use a 48dp hit area and accessible descriptions; selecting a self-connection now shows an explanation and clears pending state. Exact-head CI pending.
- `3d5c2cf0147278e8d040843806d043a2e0dce983`: import now rejects JSON over `MAX_IMPORT_CHARS` before decoding, enforces `MAX_SCRIPTS_PER_DOCUMENT` before mapping, and no longer echoes untrusted app metadata in error text. Added regression tests for oversize input, excessive scripts and error redaction. Exact-head CI pending.

### Current estimates
- Overall product completion: 35% (scope estimate, not coverage).
- Documentation/navigation 98%; branch inventory 100%; branch reconciliation 45%; static source audit 64%; security/defect audit 46%; previous candidate compile/unit CI 100%, latest source head pending; security regression coverage 24%; editor/runtime 42%; beginner UX 45%; professional UX 45%; cancellation/background tasks 35%; managed AI browser 25%; integrations/auth/sync 20%; APK/device/release readiness 0%.
- Remaining time: P0 fixes and branch reconciliation 2–5 working days; controlled remote APK MVP 1–2 weeks after explicit approval; full product 6–12 weeks / 160–280 engineering hours.

### Full ordered remaining plan
1. Obtain exact-head CI for `3d5c2cf0147278e8d040843806d043a2e0dce983`; if Android or backend fails, inspect logs, fix the cause and rerun.
2. Add/verify UI tests for simple-mode run/save visibility, empty workflow guidance, graph connection selection/cancellation, accessible descriptions and touch targets.
3. Review bounded import/export end to end: malformed JSON, one huge script, aggregate size, script-count cap, duplicate IDs, partial-save behavior, and user-visible recovery.
4. Complete URL/SSRF audit: redirects, DNS rebinding, IPv6 zone identifiers, URL credentials, ACTION_VIEW/HttpEngine/browser proxy policy parity.
5. Verify sensitive-header policy across editor/import/export/sync/runtime; audit secret-store initialization, corruption/key-loss recovery and redaction.
6. Test HTTP cancellation, Worker stop, process death/recovery, lock expiry and duplicate execution.
7. Finish editor/runtime parity, graph/list validation, template and save failure recovery.
8. Reconcile PR #15/#23 and overlapping branches by ancestry/patch comparison; no blind merge/rebase/force-push, keep main unchanged.
9. Audit backend Worker roles, D1 bindings/migrations, auth and sync contracts; no deployment.
10. Audit managed-browser plan-act-observe-verify, session isolation, origin-bound write consent and prompt-injection defense; then Telegram search/save-to-Saved-Messages/deduplication and X/TikTok API/auth constraints.
11. Keep `PROJECT_INDEX.md`, this ledger, UX audit and branch reconciliation as canonical docs. Every material requirement update records path, SHA, exact verification evidence and status; no duplicate report files.
12. After automated/source gates pass, request explicit approval for controlled remote APK build, then separately for device validation. Never build locally on POCO M5; no merge/deploy/release without explicit approval.

Full product readiness is not established. CI evidence for the latest three follow-up commits is pending; APK and device validation remain not done.


## Newest checkpoint — 2026-12-22 (current head `914c9d99a0fabebedc2f22f38c0ebf98abbe9d84`)

### Verification evidence
- [Run 51115270655](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115270655) passed for SHA `8c9eeedc...`; [run 51115676364](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115676364) passed for `0d249058...`; [run 51115906675](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51115906675) passed for `cfab4395...`. These verify the simple-mode action visibility, step-editor save retry behavior, and editor touch-target/self-connection changes respectively. Backend checks passed in these runs; Android compile/unit tests passed as well.
- Current source head `914c9d99a0fabebedc2f22f38c0ebf98abbe9d84` includes bounded import document length and script-count enforcement plus tests; app mismatch errors no longer echo untrusted metadata. It also rejects IPv6 zone identifiers and adds a regression test. Read-back confirmed all four source/test files are present in the current tree. Exact-head CI has not yet appeared; these changes remain pending verification.
- PR #23 is open/draft/unmerged; main unchanged. No APK packaging, device test, deployment or release.

### Updated estimates
- Overall product completion: 35% (scope estimate, not test coverage).
- Documentation/navigation 98%; branch inventory 100%; branch reconciliation 45%; static source audit 65%; security/defect audit 48%; compile/unit CI prior verified source commits 100%, current head pending; security regression coverage 27%; editor/runtime 43%; beginner UX 46%; professional UX 46%; cancellation/background tasks 35%; managed AI browser 25%; integrations/auth/sync 20%; APK/device/release readiness 0%.
- Remaining time: P0 fixes and branch reconciliation 2–5 working days; controlled remote APK MVP 1–2 weeks after explicit approval; full product 6–12 weeks / 160–280 engineering hours.

### Full ordered remaining plan
1. Obtain exact-head CI for `914c9d99a0fabebedc2f22f38c0ebf98abbe9d84`; if it fails, inspect logs, correct the source/test issue and rerun.
2. Verify import/export limits and recovery end-to-end: oversized JSON, script-count cap, malformed payloads, duplicate IDs, partial-save behavior and errors that never echo imported secrets.
3. Add/verify UI tests for simple-mode run/save visibility, blank-workflow guidance, graph connection selection/cancellation, accessible descriptions and touch targets.
4. Complete URL/SSRF audit: redirects, DNS rebinding, IPv6 zone identifiers, URL credentials, and policy parity among ACTION_VIEW, HttpEngine and browser proxy.
5. Verify sensitive-header rules across editor/import/export/sync/runtime; audit secret-store initialization, corruption/key-loss recovery and redaction.
6. Test HTTP cancellation, Worker stop, process death/recovery, lock expiry and duplicate execution.
7. Finish editor/runtime parity, graph/list validation, template and save-failure recovery.
8. Reconcile PR #15/#23 and overlapping branches by ancestry and patch comparison; no blind merge/rebase/force-push, keep main unchanged.
9. Audit backend Worker roles, D1 bindings/migrations, authentication and sync contracts; no deployment.
10. Audit managed-browser plan-act-observe-verify, session isolation, origin-bound write consent and prompt-injection defense; then Telegram channel search/save-to-Saved-Messages/deduplication and X/TikTok API/auth constraints.
11. Keep `PROJECT_INDEX.md`, this ledger, UX audit and branch reconciliation canonical. Every material change records requirement → path/SHA → exact verification evidence → status; avoid duplicate report files.
12. After source and automated gates pass, request explicit approval for controlled remote APK build, then separately request device validation. Never build locally on POCO M5; no merge/deploy/release without explicit approval.

No claim of full product readiness: current source head is not yet verified by CI; no APK or device validation.


## Branch reconciliation evidence — 2026-12-22

### Exact compare results
- `main` SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` is the common merge base for PR #15, #21 and #23 at the time of comparison.
- PR #23 `fix/p0-main-kotlin-compile-2026-12-22`: 29 commits ahead of main, 0 behind; 26 changed files in PR metadata.
- PR #15 `fix/p0-single-app-ci-config-2026-12-22`: 9 commits ahead of main, 0 behind; 5 changed files in PR metadata.
- #15 vs #23 compare status is `diverged`, with 29 commits on #23 side and 9 on #15 side. Do not merge or stack the branches wholesale; compare the overlapping workflow/manifest changes individually.
- PR #21 `fix/script-transfer-import-size-guard-2026-12-22`: 16 commits on the side opposite #23; compare status is `diverged`. Avoid cherry-picking its whole branch; selectively inspect import size guard changes and tests.

### Current source verification
- Latest source head `914c9d99a0fabebedc2f22f38c0ebf98abbe9d84`: CI run [51116305270](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51116305270) backend job success; Android Kotlin compile/unit tests in progress at last poll. Exact-head status remains pending.
- Previous source commits `8c9eeedc...`, `0d249058...`, `cfab4395...` have passing CI runs `51115270655`, `51115676364`, and `51115906675` respectively.

### Remaining plan (ordered)
1. Poll exact-head CI `51116305270`; fix any failure and verify latest source head, including bounded import and IPv6 zone-identifier tests.
2. Verify UI behavior and tests for simple mode, save retries, graph port accessibility/cancellation, and empty workflow guard.
3. Continue URL/SSRF and sensitive-header/secret lifecycle audits, then cancellation/background worker regression testing.
4. Review import/export edge cases and graph/runtime parity.
5. Resolve PR #15/#23 overlap with file-level comparison only; review PR #21 import patch selectively. Keep main unchanged without explicit approval.
6. Audit backend auth/sync and managed browser; validate Telegram/X/TikTok integration requirements.
7. Keep canonical index/ledger/UX/branch docs updated with exact paths, SHAs and evidence. Do not add duplicate reports.
8. After source and automated gates pass, request separate approval for remote APK packaging and device validation.

No merge, deployment, release, APK packaging or device test has been performed.


## Latest continuation checkpoint — 2026-12-22 (source head `79d3f97248da5ce483bcb1b2b02a52f00945108b`)

### Exact verification
- Exact-head workflow run [51121595233](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51121595233) passed Android Kotlin compilation + unit tests and backend type-check/build/tests/SQL atomicity/HTTP smoke checks for `79d3f97248da5ce483bcb1b2b02a52f00945108b`.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; no merge, APK, device test, deployment or release.
- Docs PR #14 head `b80753e6e0009c5db14fdcef35e34e3b40619d32` had failing Android compile in run [51119426443](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51119426443), because its source tree is based on old `main`; backend passed. This is separate from the exact-head passing PR #23 run. `main` has not been verified by PR #23 CI.

### Requirement evidence updated
- **Runtime sensitive HTTP headers** — `app/src/main/java/com/minis/aiautomationhub/script/HeaderSecretValidator.kt` and `ScriptDefinition.kt`; regression tests in `HeaderSecretValidatorTest.kt` and `ScriptEngineTest.kt`. Policy is enforced against stored templates before substitution; Authorization/proxy-authorization require exact `Bearer {{secret:NAME}}`; other sensitive headers require a whole-value secret or a secret-derived variable. Status: implemented; exact-head CI passes.
- **Sensitive-header sync guard** — `app/src/main/java/com/minis/aiautomationhub/backend/BackendClient.kt`, tests in `app/src/test/java/com/minis/aiautomationhub/backend/InlineCredentialSyncGuardTest.kt`. Detects custom auth/key/session/credential headers while preserving ordinary `Idempotency-Key`. Status: implemented; exact-head CI passes.
- **Cross-origin redirect header stripping** — `HttpEngine.kt`, `HttpEngineTest.kt`: strip custom key/auth/session/credential/password/cookie/token/secret headers across origin changes. Status: implemented; exact-head CI passes.
- **Browser write consent binding** — `app/src/main/java/com/minis/aiautomationhub/ui/BrowserScreen.kt`: snapshot secure origin, exact URL, page generation, selector and fill value at confirmation prompt; re-check URL/generation/proxy verification before action; keep fill value hidden. Status: implemented in source; compile/unit tests pass, UI/device race validation remains outstanding.
- **Large graph validation** — `ScriptGraph.kt` replaces recursive cycle DFS with iterative three-state DFS; `ScriptGraphValidatorTest.kt` includes a 12,000-step sequence. Status: implemented; exact-head CI passes.
- **Transfer bounds** — `ScriptTransfer.kt` and `ScriptTransferTest.kt`: size/count/nesting/version/schema/duplicate-ID limits and safe error redaction. Status: implemented; exact-head CI passes.
- **Background secret initialization** — `ScriptRunnerWorker.kt` initializes `AndroidSecretStore(applicationContext)` before script lookup/execution. Status: implemented; device validation after reboot/headless start still pending.
- **URL/SSRF** — `UrlGuard.kt`, `AndroidScriptHost.kt`, `HttpEngine.kt` and tests cover non-canonical numeric IPs, scoped IPv6, special-use IPv6, external ACTION_VIEW DNS preflight, redirect-to-local blocking and per-hop DNS validation. Status: implemented; external browser DNS cannot be pinned by the app-side preflight, so TOCTOU limitation remains.

### Branch reconciliation update
- PR #15: obsolete standalone Llama Diagnostic workflow removed; single-app CI retained.
- PR #16: manual browser confirmation is now bound to the exact page state in PR #23; the secret fill value remains hidden (the upstream branch's value preview was not copied).
- PR #17: numeric URL canonicalization already represented in PR #23.
- PR #18: runtime sensitive-header policy and tests selectively ported.
- PR #19: persistent secret-store initialization in background Worker selectively ported.
- PR #20: iterative graph cycle detection selectively ported.
- PR #21: bounded import/export safeguards selectively adapted.
- No divergent branch merged wholesale; `main` unchanged.

### Progress and remaining work
- Overall product scope ~37%; documentation/navigation 99%; branch inventory 100%; branch reconciliation 75%; static audit 75%; security/defect audit 65%; current PR #23 exact-head CI 100%.
- Import/export 75%; URL/SSRF 68%; secret lifecycle 58%; cancellation/background recovery 40%; editor/runtime parity 48%; beginner UX 50%; professional UX 50%; managed browser 35%; integrations/auth/sync 20%; APK/device/release 0%.
- Remaining time: P0 audit/reconciliation 2–4 working days; controlled remote APK MVP 1–2 weeks after explicit approval; full product 6–12 weeks / 160–280 engineering hours.

### План следующих действий
1. Continue URL/SSRF review, including DNS rebinding, redirects, subresources and external-browser TOCTOU.
2. Complete secret/header audit across runtime, sync, checkpoints, import/export and execution history.
3. Verify cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs and headless secret access.
4. Complete editor/runtime parity and UX P0 tests.
5. Reconcile remaining PRs file-by-file without blind merges.
6. Audit backend authorization, D1/migrations, vault/sync and integration contracts.
7. Continue managed browser isolation/plan-act-observe-verify and Telegram/X/TikTok integration audit.
8. Keep canonical docs synchronized with exact SHA/path/evidence/status; no duplicate report files.
9. Request explicit approval before remote APK packaging; request separate approval before device validation. No main merge/deploy/release without approval.


## Follow-up security review — account Worker vs workflow Worker (2026-12-22)

- Inspected `backend/worker/src/index.ts` at candidate source ref `fix/p0-main-kotlin-compile-2026-12-22` (blob SHA `27abf4d46e2b4624275b81c98441e00dc9c57788`). The account/sync/vault/TikTok routes call `authorizedUser()`, which validates the bearer JWT with HMAC and expiry and checks the subject still exists in `users`. The `AUTH_SECRET` validator rejects short, placeholder, whitespace-padded, and very low-character-diversity values. Health check returns 503 if auth configuration or required schema is invalid.
- This narrows, but does not close, the backend auth finding: Issue #24 applies to the distinct `backend/src/index.ts` workflow/run API, where the inspected router does not visibly enforce application-level auth. Verify external access controls and intended API exposure before choosing a fix; do not add a shared hard-coded key or rely on CORS.
- `backend/worker/wrangler.toml` still has placeholder `database_id = "REPLACE_WITH_YOUR_CLOUDFLARE_D1_DATABASE_ID"`; `backend/wrangler.toml` has an empty D1 ID. Neither Worker is deploy-ready from checked-in config.
- Exact-head GitHub Actions run `51121595233` contains successful backend and Android jobs. A separately fetched combined status for the same SHA reported CircleCI `backend_tests=failure`, `android_build=success`; CircleCI logs are not exposed by the available connector in this session, so that failure remains unclassified and must not be described as fixed.
- No source code, deployment, merge, APK packaging or device testing was changed/performed during this follow-up; this update records reviewed evidence only.


## Latest verified checkpoint — 2026-12-22 (PR #23 SHA `ffb5c42ccc4cf376188ccf12c197c6e1cf0fefeb`)

- **URL/SSRF:** `UrlGuard.kt` normalizes trailing dots before local-hostname policy checks. `UrlGuardTest.kt` covers `localhost.`, `localhost.localdomain.`, `router.local.`, `service.internal.`, and `device.home.arpa.`. The immediately preceding source SHA `bf1b7c88...` passed exact-head GitHub Actions run [51126431281](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51126431281); current SHA contains only subsequent test/CI changes beyond that Android code.
- **CircleCI backend root cause fixed:** the health test fixture `healthyEnv` mocked only `prepare().bind().all()`; `databaseSchemaIsReady()` uses direct `prepare().all()` for the vault-column probe, so the mock threw and health returned 503 instead of expected 200. Updated `backend/worker/tests/credential-guard.test.mjs` to mock both D1 call shapes. CircleCI `backend_tests` now reports success on `ffb5c42...`.
- **CI coverage gap fixed:** `.github/workflows/build-apk.yml` now runs `npm test` in `backend/worker` as well as tests in `backend/`. On exact-head GitHub Actions run [51127432782](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127432782), backend type-check/build, both test suites, SQL atomicity and HTTP smoke tests passed. Android compile/unit-test job was still in progress at the last poll; no APK/device test.
- **Live Worker evidence:** read-only Cloudflare API inspection shows deployed `ai-automation-hub-backend` has production environment, `API_TOKEN` secret binding, D1 binding and enabled `workers.dev`. Downloaded deployed bundle has central Bearer auth except `GET /health`; Cloudflare Access is not enabled. No secret value was read.
- **Source/deployment drift remains P0:** deployed bundle auth/routes do not match checked-in `backend/src/index.ts`. Shared service-token auth does not establish per-user ownership. Issue #24 remains open. Do not deploy either Worker until source, route contract, trust model and negative tests are reconciled.
- CircleCI `backend_tests=success`, `android_build=pending` at last status poll for `ffb5c42...`. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open/unmerged. No merge/deployment/release/APK/device test.

### План следующих действий
1. Verify exact-head GitHub Actions Android compile/unit tests and CircleCI Android build for `ffb5c42...`; diagnose any failure from logs before patching.
2. Reconcile the deployed Worker bundle and route contract with a reviewed source commit; determine which Worker project owns the live Worker name.
3. Choose and enforce the authorization trust model. If multi-user, enforce owner-scoped workflow/run access and cross-user negative tests; do not rely on a shared token alone for account isolation.
4. Continue URL/SSRF review, including DNS rebinding, subresources, redirects and external-browser DNS TOCTOU.
5. Complete secret/header lifecycle review across editor, import/export, sync, runtime, checkpoints, execution history and provider adapters.
6. Test cancellation, Worker stop, blocking HTTP interruption, process death/recovery, lock expiry, duplicate runs and headless secret access.
7. Finish editor/runtime parity and UX P0 tests; reconcile PRs #15–#21 by file-level evidence only.
8. Continue managed browser isolation/plan-act-observe-verify and Telegram/X/TikTok integration audit.
9. Keep canonical index, ledger, static audit, branch reconciliation and UX audit synchronized with exact SHAs and evidence; no duplicate reports.
10. After source/automated gates pass, request explicit approval for remote APK packaging and separate approval for device validation. No merge/deploy/release without approval.


## CI ownership and APK boundary — 2026-12-22

- Primary CI: GitHub Actions. Confirmed full gate [51127432782](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127432782) passed on `ffb5c42ccc4cf376188ccf12c197c6e1cf0fefeb`.
- Draft PR #23 head `d788eeba56c307dd50be5371fbd859d7fb4369bc` changes only `.circleci/config.yml` to run `:app:compileDebugKotlin :app:testDebugUnitTest` without `assembleDebug` and removes APK artifact upload. This prevents future runs using this branch's config from intentionally packaging an APK; it does not disable CircleCI at account/project level.
- Latest observed run [51128732693](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51128732693): backend success, Android still running at last poll. CircleCI backend tests pass; CircleCI Android compile-only status pending recheck. Do not claim exact-head CI fully green until both finish.
- Docs PR #14 run [51127873554](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51127873554) failed Android compilation on stale main-based source; backend passed. Treat as branch ancestry drift, not a new failure in PR #23. Do not patch source on a docs-only branch.
- CircleCI existed as a preconfigured duplicate backend/Android gate. GitHub Actions is authoritative going forward; CircleCI remains legacy/secondary pending deliberate retirement. No project settings, main, production deployment, or release were changed.

### Next actions
1. Poll exact-head GitHub Actions and CircleCI Android compile-only results for `d788eeba...`; fix only a confirmed issue.
2. Keep one authoritative CI definition in GitHub Actions; plan retirement of redundant CircleCI only after confirming checks coverage and obtaining any necessary user approval for integration settings.
3. Reconcile docs branch source ancestry without importing code into PR #14.
4. Resolve deployed Worker/source drift and authorization model in Issue #24, including negative and owner-scope tests.
5. Continue URL/SSRF, secret lifecycle, cancellation/recovery, editor/runtime parity and UX P0 work.
6. Reconcile PRs #15–#21 by file-level evidence and keep canonical docs synchronized.
7. Ask separately before APK packaging/device validation; no merge, deploy or release without approval.


## Preflight diagnostics redaction checkpoint — 2026-12-22

- Code branch: `fix/p0-main-kotlin-compile-2026-12-22`; latest source commit at this checkpoint: `1bef7a6cbd4d717a5c1cf0a607da8a1e05ec8ba0`. PR #23 remains open/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- **Finding fixed in source:** `ScriptGraphValidator` previously interpolated user-controlled values into diagnostics: unreachable-step labels could include a URL, log text, notification title or package; broken connection warnings included imported step IDs; duplicate-ID errors echoed the ID. The preflight UI showed these messages, creating a possible secret/credential disclosure path for malicious or accidental imported content.
- **Changes:** `app/src/main/java/com/minis/aiautomationhub/script/ScriptGraph.kt` now uses generic diagnostic text for unreachable steps, broken connections and duplicate IDs. `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt` adds a regression test using a URL with user-info and token-like path/IDs, asserting diagnostics do not echo these values. `app/src/main/java/com/minis/aiautomationhub/ui/ScenarioDetailScreen.kt` displays a safe step number rather than the raw imported step ID.
- **Commits:** `a3039c0bbbc44c11c96c0cac77f81b81d4f6b0db` (redaction), `719cf219fb95e00d225655796698991a59145377` (regression test), `1bef7a6cbd4d717a5c1cf0a607da8a1e05ec8ba0` (safe UI step reference).
- **Verification:** latest Actions runs for intermediate commits are in progress/queued; exact-head CI for `1bef7a6...` has not appeared yet. Do not mark the fix CI-verified until a run for that exact SHA completes. No APK packaging, device test, merge, deployment or release.
- **Preflight scope remains limited:** currently validates graph structure and classifies actions/effects. It does not yet resolve missing runtime inputs/secrets or permissions, and it does not simulate execution. Those must remain explicitly out of scope until implemented and tested.

### Ordered remaining plan
1. Verify exact-head Actions for `1bef7a6...`; diagnose and fix any compile/test failure, then re-run on the new head.
2. Add tests for preflight refresh after editing, action classification, nested traversal, empty workflow and secret-safe diagnostics; verify the run button is disabled only on blocking errors.
3. Continue editor-flow verification: select nested graph node → property editor → edit/save → reopen; script switching/ID collisions; save failures; simple mode, touch targets, font scale/accessibility and truthful execution visualization.
4. Implement explain-and-fix validation with exact step navigation, cause, proposed diff and explicit confirmation before applying.
5. Complete URL/SSRF review: DNS rebinding, redirects, browser proxy, subresources and external-browser TOCTOU.
6. Complete secret/header lifecycle audit across editor, import/export, sync, runtime, checkpoints, history and provider adapters.
7. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and headless secret access.
8. Reconcile workflow Worker source/deployment provenance and authorization model; add negative and owner-scope tests; keep issue #24 open until resolved.
9. Complete safe import/export/backup and restore preview, notifications, and secret-use inventory/rotation.
10. Continue managed browser isolation and plan-act-observe-verify; audit Telegram Saved Messages search/deduplication and X/TikTok API/auth contracts.
11. Reconcile PRs #15–#21 file-by-file only; update canonical index/ledger/audits with exact evidence and avoid duplicate docs.
12. After automated gates pass, request explicit approval for remote APK packaging; request separate approval for device validation. No merge, deployment or release without approval.

### Estimate at this checkpoint
- Overall product readiness remains **37%**; the diagnostics-redaction change is a security correction, not a large increase in overall product scope.
- Remaining full-product effort remains **6–12 weeks / 160–280 engineering hours**; near-term P0 audit and branch reconciliation **2–5 working days**, subject to CI findings. Remote APK MVP estimated **1–2 weeks after explicit approval**.


### Follow-up: refreshable preflight after editor changes

- Source commit `544eeddad0990bbb5e60b1d4eca87cd6990cbe98` updates `ScenarioDetailScreen.kt`: script state is now re-read from `ScriptRepository` when the refresh version changes, and the preflight panel has an explicit **ОБНОВИТЬ** control. This avoids keeping the preflight permanently tied to the first in-memory script object after an edit.
- The refresh control also refreshes execution history, and a successful run refreshes the selected script and history together.
- Exact-head Actions run for this commit: [51136775673](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51136775673), queued at the time of recording. CircleCI Android compile is still pending; backend status is success. Do not mark this commit verified until its Android compile/unit-test job passes.


### CI failure diagnosed and corrected — 2026-12-22

- Actions run [51136605977](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51136605977) failed at `app:compileDebugUnitTestKotlin`: `ScriptGraphValidatorTest.kt` used `assertFalse` without importing it. This was a test-source compile error, not an app-main-source Kotlin error. The log was inspected and the exact missing import was added in commit `524cb7de58cd89db3089966d77cacbcdb18cd3eb`.
- Follow-up UI commit `abb9129d59d05b61671dc4243bd0bbed6e24ea77` includes two additional hardening changes: the preflight memoization key now includes `refreshVersion`, and the detail screen no longer prints the raw imported scenario ID.
- Latest known Actions run for `abb9129...`: [51137064896](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51137064896), queued when checked. CircleCI checks for this SHA were pending. The fix is **not yet CI-verified**.
- Do not rely on the successful intermediate run for `a3039c...` to validate later commits; only the exact current SHA can establish the latest test status.

### Remaining plan (ordered, refreshed)
1. Verify exact-head GitHub Actions and CircleCI for `abb9129...`; fix all failures immediately and repeat CI on the corrected SHA.
2. Add/verify preflight edge cases (nested traversal, empty workflows, secret-safe labels/diagnostics, refresh after edits); verify run gating only blocks on ERROR.
3. Verify the full editor path: nested node selection → property editor → save → reopen; switching scenarios, ID collisions, failed saves, simple mode, touch targets and accessibility.
4. Implement explain-and-fix validation with exact step navigation, reason, previewed minimal diff and explicit apply confirmation.
5. Finish URL/SSRF review: DNS rebinding, redirects, browser proxy, subresources, external-browser TOCTOU.
6. Audit secret/header lifecycle across editor, import/export, sync, runtime, checkpoints, history and AI-provider adapters.
7. Verify cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
8. Resolve backend Worker source/deployment provenance and authorization; add missing/wrong-token and cross-owner tests; track issue #24.
9. Complete safe import/export/backup/restore preview; then safe run notifications and secret-use inventory/rotation.
10. Continue managed AI browser session isolation and plan-act-observe-verify; verify Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
11. Reconcile PRs #15–#21 file-by-file, without wholesale merges; keep the requirements ledger/index/audits canonical and evidence-backed.
12. After automated gates pass, ask for explicit permission for remote APK packaging; ask separately before device validation. No merge, deployment or release without approval.

- Overall product readiness remains **37%**; full completion estimate remains **6–12 weeks / 160–280 engineering hours**. P0 verification and branch reconciliation: **2–5 working days**, dependent on CI and audit findings. Remote APK MVP: **1–2 weeks after explicit approval**.


### Expanded regression coverage and latest source checkpoint — 2026-12-22

- Latest source change: `c37ee3ef6265fa0ed50d1e6183669d0750580c53` extends the validator redaction test to create a deliberately unreachable log step with token-like content, then asserts the diagnostic message does not echo that content. This covers the previously unsafe graph-label interpolation case, not only malformed URLs and IDs.
- The missing JUnit `assertFalse` import reported by Actions was fixed at `524cb7de58cd89db3089966d77cacbcdb18cd3eb`. The latest queued/in-progress run known at the time of this entry is for `abb9129...`, so neither the import fix nor the expanded test is marked verified yet.
- Source branch remains `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/unmerged; `main` unchanged. No APK packaging or device testing.

### Remaining work and time estimate
1. Obtain CI for the actual current source SHA `c37ee3ef6265fa0ed50d1e6183669d0750580c53`; inspect failing logs, fix the cause, and rerun.
2. Verify preflight behavior and UI refresh after editor changes; add focused tests for nested actions, empty scripts, safe diagnostics and correct launch gating.
3. Complete editor end-to-end tests, explain-and-fix validation, SSRF/redirect/browser-proxy audit, and secret/header lifecycle review.
4. Complete worker cancellation/recovery/locking tests and backend source/deployment/auth/owner-isolation reconciliation.
5. Complete safe import/export/backup, restore preview, diagnostics notifications and secret-use inventory.
6. Finish managed AI browser session isolation and plan-act-observe-verify; validate Telegram Saved Messages workflow and X/TikTok auth/API contracts.
7. Reconcile PRs #15–#21 file-by-file; keep canonical index and requirement ledger evidence-backed.
8. Only after automated gates pass, request separate approval for remote APK packaging and device validation. No merge, deployment or release without explicit approval.

- Overall product readiness remains **37%**. Full completion estimate **6–12 weeks / 160–280 engineering hours**; immediate P0 and branch reconciliation **2–5 working days**; remote APK MVP **1–2 weeks after explicit approval**.


### Redirect credential regression test — 2026-12-22

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`; current known source HEAD `ae50c5b76b621a686935a3e9bfa144561105acad`; PR #23 remains open/unmerged; `main` unchanged.
- Added `crossOriginRedirectDoesNotForwardCredentialHeaders` to `app/src/test/java/com/minis/aiautomationhub/script/HttpEngineTest.kt`. This is an integration-style local HTTP test: the first server response redirects from `public.example` to `other.example`, then the test checks that `Authorization`, `X-Api-Key`, and `Cookie` headers and their secret-like values are absent from the second request, while the ordinary `Accept` header remains.
- A test-fixture framing issue was caught during source review: the response initially used literal backslash sequences instead of CRLF bytes. It was corrected in `ae50c5b...`; source was re-fetched and inspected after the correction.
- Latest known CI for earlier SHA `c37ee3e...` was still in progress (run [51137210209](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51137210209)); it does not include this new redirect test. A CI run for `ae50c5b...` had not appeared at the last query. Do not mark the new test verified until exact-head CI passes.
- This test does not contact a public host: DNS is injected to a loopback test server, and address checks are overridden only within the test fixture. No APK packaging or device testing.

### Refreshed ordered remaining plan
1. Confirm GitHub Actions and CircleCI for the exact current source SHA `ae50c5b...`; diagnose failures from logs and rerun after fixes.
2. Verify the new cross-origin credential stripping test alongside URL/SSRF and preflight redaction tests.
3. Complete editor end-to-end flow and preflight refresh/gating tests; implement explain-and-fix with preview and explicit user confirmation.
4. Complete SSRF/redirect/proxy review, including DNS rebinding, browser subresources and external-browser TOCTOU.
5. Audit secret/header lifecycle across editor, import/export, sync, runtime, checkpoints, history and provider adapters.
6. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
7. Reconcile backend Worker source/deployment provenance, authentication and owner isolation; continue issue #24.
8. Complete safe import/export/backup/restore preview, notifications and secret-use inventory/rotation.
9. Continue managed browser isolation and plan-act-observe-verify; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
10. Reconcile PRs #15–#21 file-by-file; maintain the canonical index and requirements ledger without duplicate report files.
11. Only after automated gates pass, request explicit approval for remote APK packaging; ask separately before device validation. No merge, deploy or release without approval.

- Overall product readiness remains **37%**. Full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0 audit/branch reconciliation **2–5 working days**; remote APK MVP **1–2 weeks after explicit approval**.


### Preflight launch-gating regression test — 2026-12-22

- Latest source HEAD is now `81b304188029f49c8dad2d2520ca268f0ba066d7` on `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/unmerged, `main` unchanged.
- Added a test in `app/src/test/java/com/minis/aiautomationhub/script/ScriptPreflightTest.kt` proving that a valid workflow with a non-blocking validation warning reports `warningCount == 1` and still has `canRun == true`. This explicitly protects the intended distinction between warnings and blocking errors.
- The cross-origin HTTP credential test is in `HttpEngineTest.kt` and the fixture CRLF correction is in `ae50c5b...`. Exact-head CI for the current source HEAD `81b3041...` has not yet been confirmed.
- Earlier run [51137210209](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51137210209) passed for `c37ee3e...` (before the redirect integration test and warning-gating test); current-head verification must be tracked separately.

### Remaining plan (current)
1. Verify GitHub Actions and CircleCI for exact HEAD `81b3041...`; inspect Android logs and immediately fix compile/test failures.
2. Confirm the redirect credential test passes and the preflight warning-vs-error test passes on the same current SHA.
3. Finish preflight coverage and editor end-to-end validation; implement explain-and-fix with exact-step navigation, diff preview and explicit confirmation.
4. Complete URL/SSRF, redirects, proxy, DNS rebinding, subresources and external-browser TOCTOU review.
5. Audit secret/header handling across editor, import/export, sync, runtime, checkpoints, history and provider adapters.
6. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
7. Resolve backend Worker source/deployment provenance, authentication and owner isolation; continue issue #24.
8. Complete safe import/export/backup/restore preview, safe notifications and secret-use inventory/rotation.
9. Continue managed AI browser isolation and plan-act-observe-verify; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
10. Reconcile PRs #15–#21 file-by-file; maintain canonical index and requirements ledger, avoid duplicate reports.
11. After automated gates pass, ask for explicit approval for remote APK packaging and separate approval for device validation. No merge, deployment or release without approval.

- Overall product readiness remains **37%**. Full completion estimate **6–12 weeks / 160–280 engineering hours**; P0 and branch reconciliation **2–5 working days**; remote APK MVP **1–2 weeks after explicit approval**.


### Redirect header compatibility and CI failure correction — 2026-12-22

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`; current source HEAD at this checkpoint: `ff77980ab3114a0e8d434655452d1186e5e0038c`. PR #23 remains open/draft; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head Actions run `51137822394` on parent SHA `81b304188029f49c8dad2d2520ca268f0ba066d7` completed: backend job passed; Android unit tests failed at `HttpEngineTest.kt:312` in `crossOriginRedirectDoesNotForwardCredentialHeaders`.
- Root cause from job logs: the integration test sent credential-bearing headers over cleartext HTTP, while `HttpEngine.execute` correctly rejects credential-bearing cleartext requests before network I/O. The test was corrected in commit `ff77980ab3114a0e8d434655452d1186e5e0038c`: it now tests a local cross-origin redirect with safe `Accept` and `Idempotency-Key` headers; the existing helper test remains responsible for asserting that credential-bearing headers are stripped. This correction is not yet CI-verified.
- A real compatibility defect was also found: `stripSensitiveHeadersOnCrossOriginRedirect` treated any header containing `key` as sensitive and removed `Idempotency-Key`. Commit `2c2291ac0b48deaa41e22e58d61a89da09fecef6` exempts the exact case-insensitive header name `idempotency-key`; helper and local integration regression assertions were added. Verification is pending exact-head CI.
- Latest verified source evidence before these changes remains the successful GitHub Actions run `51137210209` on SHA `c37ee3ef6265fa0ed50d1e6183669d0750580c53`; it predates the redirect integration test and cannot validate these changes. CircleCI statuses for the newest SHA had not appeared at the time of this checkpoint.
- No APK packaging, device testing, merge, deployment or release. Issue #24 remains open; backend authorization/owner isolation is not proven.

### Ordered remaining plan (refreshed)

1. Verify GitHub Actions and CircleCI on exact source HEAD `ff77980ab3114a0e8d434655452d1186e5e0038c`; if no run appears, investigate the trigger/check integration without merging or deploying. Fix any confirmed failures immediately.
2. Confirm the redirect header tests pass: credential-like headers stripped, `Idempotency-Key` preserved, safe headers preserved, and cleartext credential requests rejected before network I/O.
3. Finish preflight edge cases and editor-flow verification, including nested traversal, refresh after edits, warning-vs-error launch gating, save/reopen and safe diagnostics.
4. Implement explain-and-fix validation with exact-step navigation, reason, minimal diff preview and explicit confirmation before applying.
5. Complete URL/SSRF audit: DNS rebinding, redirects, managed browser proxy, subresources and external-browser DNS TOCTOU.
6. Audit secret/header lifecycle across editor, import/export, sync, runtime, checkpoints, execution history and provider adapters.
7. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
8. Resolve backend Worker source/deployment provenance, authentication and owner isolation; add missing/wrong-token and cross-owner tests; keep Issue #24 open until evidence is complete.
9. Complete safe import/export/backup/restore preview, safe run notifications and secret-use inventory/rotation.
10. Continue managed browser session isolation and plan-act-observe-verify; verify Telegram Saved Messages search/deduplication/auth and X/TikTok API/auth contracts.
11. Reconcile PRs #15–#21 file-by-file only; keep this ledger and the project index canonical, evidence-backed and free of duplicate reports.
12. Only after automated gates pass, request explicit approval for remote APK packaging and separate approval for device validation. No merge, deployment or release without explicit approval.

- Overall product readiness remains **37%**. Estimated full completion remains **6–12 weeks / 160–280 engineering hours**; immediate P0/branch reconciliation **2–5 working days**, dependent on CI and audit findings. Remote APK MVP estimate remains **1–2 weeks after explicit approval**.


### Backend authorization/provenance recheck — 2026-12-22

- Read-only source audit reconfirmed Issue #24 on the current source branch:
  - `backend/src/index.ts` at blob `e2d7b7554945e36a389413dc1e005ea691a92c27`: `handleRequest()` dispatches `/workflows`, `/workflows/:id`, `/workflows/:id/runs`, `/runs/:id`, and `/runs/:id/steps` directly to handlers without an application-level auth/owner check in the visible route path (approximately lines 590–700).
  - `backend/worker/src/index.ts` at blob `27abf4d46e2b4624275b81c98441e00dc9c57788` contains JWT verification and `authorizedUser()`; visible routing applies it to account/vault/sync/script endpoints. This is a different route contract from the workflow/run router, not evidence that the latter is protected.
  - `backend/wrangler.toml` has an empty D1 `database_id`; `backend/worker/wrangler.toml` uses a placeholder D1 ID. Both declare the same Worker name but differ in compatibility date, migration setup and route contract.
- Classification remains **UNVERIFIED / deployment blocked** until the deployed entrypoint, bindings, infrastructure access rules and owner-scoped authorization are proven together. Do not add a shared hard-coded key, assume CORS is auth, or deploy to test.
- Issue #24 remains open: https://github.com/turunovmk-svg/ai-automation-hub/issues/24. This is static source evidence only; it does not prove the public deployment is exposed or that Cloudflare Access is absent.

### Verification checkpoint — updated 2026-12-22

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, PR #23 remains open/draft; `main` remains unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Commit `8d13c40c4d6b369c5805df7960110e1dbcf5b65f` (iterative nested-step validation) passed GitHub Actions run `51139895721`: Android compile/unit tests and backend checks succeeded on exact SHA. CircleCI backend succeeded; CircleCI Android was pending at last poll.
- Commit `3fd219e708a851cff9daf8cb8b46d870bf46e16f` adds a deep-nesting stress test for `ScriptPreflight.inspect`, covering 2,500 nested Loop wrappers and ensuring the invalid nested HTTP step remains blocked. GitHub Actions run `51140485781` was still in progress at last poll; CircleCI backend succeeded and Android was pending. Do not claim the added test passed until exact-head CI completes.
- During editor audit, found a related gap: although validator/preflight nested traversal is iterative, `RoutesScreen.kt` still used recursive `findStepRecursively`, `replaceStepRecursively`, `removeStepRecursively`, and `collectStepIdsRecursively`. Deep imported workflows could therefore still overflow when opening, editing, deleting, or collecting IDs. Commit `5fa0c66b9ad722ac29ba151f73db732a7240f513` replaces those helpers with explicit-stack traversal/post-order rebuild, preserving Condition/UserConfirmation branch boundaries.
- Commit `c5954ba81a0c9d0a019b0a7eaf5244ed01c33f02` adds `app/src/test/java/com/minis/aiautomationhub/ui/RoutesScreenTreeHelpersTest.kt`: one 2,500-level regression test covers find, collect, replace, and remove, checking nested URL replacement and deletion while preserving all parent loops. Exact-head CI result is not yet confirmed.
- Existing preflight/editor tests cover empty workflows, nested invalid actions, warning-vs-error gating, sensitive URL/header/body validation and redaction of save-feedback labels. The editor's `persist()` checks version overflow and repository save success; failed saves retain an error state. Remaining editor audit: refresh-after-edit, save/reopen, script switching and ID collisions, accessibility/touch targets, and truthful execution visualization.
- The docs branch's separate CI runs `51138441258`, `51138674309`, and `51139422150` failed Android compilation on stale branch code at `StepEditDialog.kt:260` (`Unresolved reference: titleSmall`), while backend passed. Treat this as docs-branch drift, not evidence that current source has the same failure; do not merge stale source from docs branch into app branch.
- Next gate: verify GitHub Actions and CircleCI for exact source HEAD `c5954ba81a0c9d0a019b0a7eaf5244ed01c33f02`; fix confirmed failures immediately. No APK packaging, device testing, merge, deployment or release.

## Continuation update — iterative editor removal regression (2026-12-22)

This entry records a failure found in the remote CI run and the source fix made immediately afterward. It does not claim the fix is verified by CI.

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Failing test source SHA: `c5954ba81a0c9d0a019b0a7eaf5244ed01c33f02`.
- GitHub Actions run `51140681451`: backend job succeeded; Android `testDebugUnitTest` failed. The job log reports **291 tests completed, 1 failed**: `NestedStepUpdateTest > removes nested steps from every branch while preserving siblings` at `NestedStepUpdateTest.kt:115`.
- Root cause confirmed by source inspection: removal flattened `Condition` and `UserConfirmation` branches, then split the shorter child list using the original branch size. Removing one child could move a surviving sibling into the opposite branch. This is a real correctness defect, not an infrastructure-only CI failure.
- Immediate source fix committed as `dfad3045c91f514cd1a93e8fe2961ac42bb27f76`, changing only `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`. Removal now transforms each branch independently and reconstructs each parent with its original branch identity preserved.
- The existing regression test covers both Condition true/false siblings and UserConfirmation confirm/cancel siblings. The test is present, but the fix is **not yet verified**: exact-SHA GitHub Actions run `51141146361` (run #727) has now appeared for `dfad304...`; its backend job succeeded, while the Android compile/JVM-test step was still running at the last poll. CircleCI reports `backend_tests` success and `android_build` pending. Do not label the candidate green until Android tests finish and statuses are refreshed.
- Previous run `51140681451` was on the pre-fix SHA and must not be treated as evidence for `dfad304...`. No APK was packaged; no device test, merge, deployment or release was performed.
- Latest source candidate: `dfad3045c91f514cd1a93e8fe2961ac42bb27f76`. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged.
- Product readiness remains **37%**. This is an engineering estimate, not a test result. Remaining project estimate remains **6–12 weeks / 160–280 engineering hours**; the next P0 branch/CI reconciliation block is estimated at **2–5 working days**, subject to remote CI availability. APK MVP estimate remains **1–2 weeks after separate explicit approval**.
- Next action: get exact-SHA remote CI evidence for `dfad304...`; if the branch commit did not trigger CI, determine a safe authorized trigger without packaging an APK. Then rerun/review the regression result and continue the ordered plan in this ledger.


### Iterative editor removal fix verified — 2026-12-22

- Candidate source branch: `fix/p0-main-kotlin-compile-2026-12-22`; exact source SHA: `dfad3045c91f514cd1a93e8fe2961ac42bb27f76`. PR #23 remains open/draft/unmerged. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- GitHub Actions run [51141146361](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51141146361), run #727, is now **completed successfully** on the exact source SHA. Both jobs passed:
  - Android: Kotlin compile and JVM unit tests passed; the step explicitly did not package an APK.
  - Backend: TypeScript type-check/build/tests, account/sync Worker tests, SQL idempotency atomicity check, and local Wrangler HTTP smoke checks passed.
- CircleCI combined status for the exact SHA reports both `ci/circleci: backend_tests` and `ci/circleci: android_build` as **success**.
- The passing Android suite verifies the earlier failure `NestedStepUpdateTest > removes nested steps from every branch while preserving siblings` after the fix in `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`. The 2,500-level iterative traversal regression test in `app/src/test/java/com/minis/aiautomationhub/ui/RoutesScreenTreeHelpersTest.kt` is included in this exact-head run.
- Header/redirect source review at the same branch confirms test coverage in `app/src/test/java/com/minis/aiautomationhub/script/HttpEngineTest.kt`: `blocksCredentialBearingHttpBeforeDnsLookup`, `blocksSecretDerivedHttpRequestsAtTheTransportBoundary`, `stripsSensitiveHeadersWhenOriginChanges`, `redirectToLocalHostIsBlockedBeforeSecondDnsLookup`, `crossOriginRedirectUsesValidatedDnsForEachHop`, and `crossOriginRedirectPreservesNonCredentialHeadersAndIdempotencyKey`. These assertions are included in the successful Android unit-test run. The cross-origin local HTTP test intentionally uses only safe headers; credential-bearing cleartext HTTP is separately asserted to be rejected before DNS/network access.
- Status: this candidate's current automated CI gate is **green**. This does not prove production deployment/auth isolation, real-device behavior, APK packaging, browser session isolation, or end-to-end social integrations.
- No APK packaging, device test, merge, deployment or release was performed. Issue #24 remains open; backend deployment provenance and owner-scoped authorization remain unverified.

### Next ordered work after green P0 CI

1. Complete editor/preflight end-to-end audit: refresh after edits, warning/error launch gate, save/reopen, script switching and ID collisions, failed saves, accessibility/touch targets/font scaling, and truthful execution visualization.
2. Inspect and fix safe import/export UI behavior: pre-validate the entire import, avoid partial writes when one save fails, preserve/restore editor selection, and report failures without exposing imported content. Add tests at the repository/UI boundary.
3. Implement explain-and-fix with exact-step navigation, reason, minimal diff preview, and explicit user confirmation before applying.
4. Finish URL/SSRF review: DNS rebinding, redirects, managed browser proxy, subresources, and external-browser TOCTOU.
5. Audit secret/header lifecycle across editor, import/export, sync, runtime, checkpoints, execution history, provider adapters, logs, and crash paths.
6. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot, and background secret access.
7. Resolve backend Worker source/deployment provenance, authentication and owner isolation; add missing/wrong-token and cross-owner tests; keep Issue #24 open until evidence is complete.
8. Complete safe import/export/backup/restore preview, run notifications, and secret-use inventory/rotation.
9. Continue managed AI browser session isolation and plan-act-observe-verify; validate Telegram Saved Messages search/deduplication/auth and X/TikTok API/auth contracts.
10. Reconcile PRs #15–#21 file-by-file only; maintain the canonical project index and requirements ledger without duplicate reports.
11. After automated gates and audit are satisfactory, request separate explicit approval for remote APK packaging and separate approval for device validation. No merge, deployment or release without approval.

- Overall product readiness remains **37%** (project-level estimate, not CI coverage). Full completion estimate remains **6–12 weeks / 160–280 engineering hours**; near-term editor/security reconciliation **2–5 working days**, subject to newly discovered defects. Remote APK MVP remains **1–2 weeks after explicit approval**.


### Import batch persistence hardening — 2026-12-22

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`; latest source commit at this checkpoint: `8e899dfc8d5730fd5dc899a30ae49ca47e4b1a55`. Parent commits in this change: `2ca17ddb143dbcbf0c6fc382741070c7bb7e35a2` added `ScriptRepository.saveScriptsBatch`; `80649ae488bdd32059fc2c0997968df4d4a8d30b` refined its contract name/comments; `8e899dfc8d5730fd5dc899a30ae49ca47e4b1a55` updates editor import to use one batch call rather than a per-item save loop.
- Changed files: `app/src/main/java/com/minis/aiautomationhub/script/ScriptRepository.kt` and `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`.
- The batch method validates nonblank/allowed IDs, nonblank names, duplicate IDs, and overwrite conflicts before creating writes; tombstone cleanup and imported script writes are placed into one SharedPreferences Editor commit. The UI only reports the imported count after the batch call returns success; parse/validation failures use a generic message and do not echo untrusted imported metadata.
- `ScriptTransfer.parse` already rejects empty/oversized/deep JSON, unsupported format versions, invalid records, and duplicate IDs; its existing maximum is 500 scripts / 5 MB. The repository validation is a second boundary.
- Important limitation: Android SharedPreferences `commit()` is not a database transaction with rollback guarantees if disk persistence fails. The batch avoids the previous repeated per-script commits and their ordinary partial-import failure mode, but strict crash/disk-failure atomicity requires moving script storage to a transactional database (e.g. Room) or implementing a recoverable journal. Do not claim strict all-or-nothing persistence until that migration/recovery is implemented and tested.
- GitHub Actions run `51142499420` (run #732) on exact source SHA `8e899dfc8d5730fd5dc899a30ae49ca47e4b1a55` was queued, then Android and backend jobs were in progress at the latest poll. CircleCI Android/backend statuses were pending. Do not mark this change green until all relevant jobs finish successfully.
- Next: poll exact-head CI; fix any compile/test failures; add repository-level tests for duplicate IDs, invalid IDs, overwrite=false conflicts, tombstone clearing, and batch save behavior using the project's existing test infrastructure. Then audit editor state preservation after import and add regression tests. Strict disk/crash atomicity remains a known limitation requiring transactional persistence.
- Product readiness remains 37%; full completion estimate 6–12 weeks / 160–280 engineering hours; near-term P0/editor/import reconciliation 2–5 working days, subject to defects. APK packaging 1–2 weeks only after separate explicit approval. No merge, APK, device test, deployment or release performed.

### Batch import validation tests — 2026-12-22 (verification pending)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`; current source HEAD: `652f27b83d63d78bb38aea08e4e9c93482f1a061`; PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head predecessor `8e899dfc8d5730fd5dc899a30ae49ca47e4b1a55` passed GitHub Actions run [51142499420](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51142499420): Android Kotlin compilation/JVM unit tests and backend checks passed; this verifies the predecessor only, not the new test commits.
- Added pure validation helper `isValidScriptBatch` in `app/src/main/java/com/minis/aiautomationhub/script/ScriptRepository.kt` and wired `saveScriptsBatch` through it (commit `7f3c92eea00cd4b1eedb597456964e2390bca2f6`). Added `app/src/test/java/com/minis/aiautomationhub/script/ScriptBatchValidationTest.kt` (commit `652f27b83d63d78bb38aea08e4e9c93482f1a061`) to cover empty batches, duplicate IDs, invalid IDs, blank names, overwrite conflicts and valid batches.
- Current-head status at this checkpoint: CircleCI `backend_tests` = success; CircleCI `android_build` = pending. GitHub Actions has not yet reported a run for `652f27b...`; run `51142499420` is green only on its prior SHA `8e899df...`. Do not claim the new tests passed until an exact-head run completes.
- Persistence limitation remains: one `SharedPreferences.Editor.commit()` avoids sequential per-script commits but is not a transaction with guaranteed rollback after process crash or disk persistence failure. Strict all-or-nothing persistence remains open; migrate script records to Room transaction or implement and test a recovery journal.
- No APK packaging, device test, merge, deployment or release. Issue #24 remains open; backend deployed-entrypoint/authentication/owner isolation is still unverified.
- Product readiness remains **37%**. Full completion estimate remains **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import reconciliation **2–5 working days**; remote APK MVP **1–2 weeks after separate explicit approval**.

#### Ordered remaining plan

1. Poll exact-head CI for `652f27b...`; investigate why GitHub Actions did not create a run and use a safe source-only remote test path. Fix confirmed failures immediately.
2. Add storage-boundary tests for `saveScriptsBatch`, including `overwrite=false`, tombstone clearing, save failure and UI/editor state preservation. Current tests exercise pure preflight rules only.
3. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution visualization.
4. Replace the current SharedPreferences batch persistence with a Room transaction or recoverable journal; test process-crash/disk-failure recovery before claiming strict import atomicity.
5. Implement explain-and-fix: exact step, cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, auth and owner isolation; add missing/wrong-token and cross-owner tests; continue Issue #24.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Continue managed AI browser isolation and plan-act-observe-verify; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain the canonical index and ledger without duplicate documents.
13. After automated gates pass, request separate explicit approval for remote APK packaging and separate approval for device validation. Never merge, deploy or release without explicit approval.

### Import editor-state correction — current source checkpoint 2026-12-22

- Source HEAD is now `ea1f0138e2e1d3a46f8b3686cd3a7f93807c16ad` on `fix/p0-main-kotlin-compile-2026-12-22`. Commit `ea1f0138...` updates `RoutesScreen.kt`: after a successful import, the editor now reloads the selected script (or falls back to the first available script), refreshes local graph layout from persisted data, and clears stale step selection, property dialog and pending port state. This prevents a later save from overwriting an imported layout with old in-memory layout or acting on stale step selections.
- Automated evidence for the previous source `652f27b83d63d78bb38aea08e4e9c93482f1a061`: GitHub Actions run [51142957128](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51142957128) (run #734) backend job succeeded; Android Kotlin compile/JVM tests were still running at the last poll. CircleCI backend succeeded; Android remained pending.
- For latest source `ea1f0138...`, CircleCI currently reports both Android and backend as pending, and no exact-head GitHub Actions run was visible at the last poll. Do not claim the editor-state fix or batch-validation tests are green until exact-head CI completes.
- No APK packaging, device test, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged.
- Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import reconciliation **2–5 working days**; remote APK MVP **1–2 weeks after separate explicit approval**.

### Security audit follow-up — 2026-12-22

- Current source PR #23 head observed: `ea1f0138e2e1d3a46f8b3686cd3a7f93807c16ad`. GitHub Actions run [51143138354](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51143138354) (#736) has backend green; Android compile/unit-test step remains in progress. CircleCI backend is green; CircleCI Android remains pending. Do not treat the current head as fully verified until the Android gate completes.
- Confirmed static-source security concern: `backend/wrangler.toml` declares `main = "src/index.ts"`, and `backend/src/index.ts` routes `/workflows`, `/workflows/:id`, `/workflows/:id/runs`, `/runs/:id` and `/runs/:id/steps` without an application-level Bearer/JWT authentication or per-user ownership check in the inspected handlers. The separate `backend/worker/src/index.ts` implements JWT auth for a different route contract. This establishes a source/configuration mismatch and a potential exposure if the `backend/` entrypoint is deployed; it does not by itself prove which bundle is currently live. Issue #24 remains the deployment/provenance tracking issue. **Do not deploy `backend/` as-is.** No live configuration was changed.
- Do not patch this by blindly adding a shared-token gate: it would not establish per-user ownership and may break current smoke tests/client contracts. Next security work should establish the intended canonical backend entrypoint, reconcile route contracts and schema migrations, then implement/verify authenticated ownership checks and negative tests before any deployment.
- Recent implementation activity includes batch import validation tests and editor refresh/reset after import; those changes are not yet counted as verified until the exact-head Android CI gate passes. SharedPreferences batch writes still do not guarantee crash/disk-failure rollback; strict all-or-nothing persistence remains open.


## Latest checkpoint — 2026-12-22 (source HEAD `e2fe50a0b1fc9e1fb44615290676383734b9e2e0`)

- PR #23 remains open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device testing, merge, deployment or release.
- Exact prior candidate SHA `ea1f0138e2e1d3a46f8b3686cd3a7f93807c16ad`: GitHub Actions run #736 (`51143138354`) completed successfully for Android Kotlin compile/JVM tests and backend type-check/build/tests, account/sync Worker tests, SQL atomicity and HTTP smoke checks. CircleCI Android and backend statuses both subsequently showed success on that prior SHA.
- Current source HEAD `e2fe50a0b1fc9e1fb44615290676383734b9e2e0` includes a small refactor in `app/src/main/java/com/minis/aiautomationhub/script/ScriptRepository.kt`: centralized `shouldClearDeletionTombstone(scriptVersion, tombstoneVersion)` policy used by single-script and batch saves. `app/src/test/java/com/minis/aiautomationhub/script/ScriptBatchValidationTest.kt` now covers absent tombstone, equal/older restored version, and newer restored version. These are pure policy tests, not SharedPreferences storage-boundary or crash-recovery tests.
- Exact-head GitHub Actions run #739 (`51143997262`) is queued/in progress: backend was in progress and Android queued at last poll. CircleCI backend reported success; CircleCI Android was pending at last poll. Do not call this new change verified until exact-head GitHub Actions Android tests finish.
- Confirmed backend deployment blocker remains open in Issue #24: `backend/wrangler.toml` and `backend/worker/wrangler.toml` use the same Worker name but different source trees, API contracts and D1 configuration; root `backend/src/index.ts` has no visible owner-scoped auth check in inspected workflow/run handlers. This is a source/config mismatch and potential exposure if that entrypoint is deployed, not proof of live production state. No live configuration changed; deployment remains blocked.
- Batch writes still use SharedPreferences. A single `commit()` does not guarantee rollback after disk failure/process death. Strict atomic persistence remains **PARTIAL** until Room transaction or recoverable journal plus failure/recovery tests.
- Product readiness remains **37%**. Remaining full-product estimate **6–12 weeks / 160–280 engineering hours**; near-term P0 editor/import/backend contract work estimate **2–5 working days**, subject to CI and security findings.
- Next actions: (1) poll exact-head run #739 and fix confirmed failures; (2) add storage-boundary tests for overwrite=false, tombstone clearing and failed commit/editor state; (3) select/reconcile canonical backend entrypoint, API contract and migrations, then owner-scoped auth plus unauthenticated/cross-owner negative tests; (4) continue the ordered backlog above. Do not merge, package APK, test device or deploy without separate explicit user approval.


### Source checkpoint — 2026-12-22 19:09 UTC

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 remains open/draft/unmerged; current source HEAD `4304b8be29d4e323602564cf6bed38076ce33cfb`. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- GitHub Actions run #739 (`51143997262`) passed on exact predecessor SHA `e2fe50a0b1fc9e1fb44615290676383734b9e2e0`: Android Kotlin compile/JVM tests and backend type-check/build/tests, account/sync Worker tests, SQL idempotency check and HTTP smoke tests all passed. This does not verify the two newest commits. At the latest poll, no GitHub Actions run was listed for `4304b8b...`; CircleCI Android and backend were both pending.
- New commits: `e337c7762f99b525eb85823384f3ad03054564f3` clarifies in `ScriptRepository.kt` that a SharedPreferences editor operation is not a crash-safe database transaction and cannot promise rollback after disk failure; `4304b8be29d4e323602564cf6bed38076ce33cfb` adds unit tests for the 128-character script-ID boundary and whitespace-only IDs in `ScriptBatchValidationTest.kt`.
- Verification scope: existing tests exercise pure preflight validation/tombstone policy, not actual SharedPreferences persistence, editor-state restoration, disk failure or process-death recovery. The source comment now states this limitation explicitly. Strict durable atomicity remains open; move to Room transaction or recoverable journal and test failure/recovery.
- Backend blocker remains Issue #24: reconcile Worker entrypoint/deployment provenance and route contracts, then establish owner-scoped authorization and negative tests. No live configuration or deployment changed.
- No APK packaging, device test, merge, deployment or release. Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract block **2–5 working days**; remote APK MVP **1–2 weeks after separate explicit approval**.

#### Ordered remaining plan (current)

1. Obtain exact-head CI evidence for `4304b8be29d4e323602564cf6bed38076ce33cfb`; diagnose why GitHub Actions has not reported a run and inspect CircleCI pending jobs. Fix confirmed failures.
2. Add storage-boundary tests for batch import, `overwrite=false`, tombstone clearing, failed commit and editor-state preservation; do not treat pure validation tests as persistence evidence.
3. Complete editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution visualization.
4. Replace SharedPreferences batch persistence with Room transaction or recoverable journal; test process-crash/disk-failure recovery before claiming strict atomicity.
5. Implement explain-and-fix: exact step, cause, minimal diff preview and explicit user confirmation before apply.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, auth and owner isolation; add missing/wrong-token and cross-owner tests; continue Issue #24.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Continue managed AI browser isolation and plan-act-observe-verify; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; keep the canonical index and ledger synchronized without duplicate documents.
13. Only after automated gates pass, request separate explicit approval for remote APK packaging and separate approval for device validation. Never merge, deploy or release without approval.


### Follow-up import/export safety checkpoint — 2026-12-22 19:12 UTC

- Current source branch `fix/p0-main-kotlin-compile-2026-12-22`, PR #23 open/draft/unmerged; latest HEAD `a51c1560ac5404dae7bbaf5708ea58f459818ca4`. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Commit `15158210e730096e87027a09c5cfba7abdab4e25` fixes an actual UI failure path in `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`: bounded export can throw for oversized/invalid/duplicate content, and the export button previously let the exception escape. The handler now displays a generic safe failure message instead of crashing the screen. The same file's import comment no longer implies crash-safe atomic persistence.
- Commit `a51c1560ac5404dae7bbaf5708ea58f459818ca4` corrects the deletion-batch documentation in `ScriptRepository.kt`: a single SharedPreferences editor operation avoids per-item writes but does not provide durable transaction/rollback guarantees after disk failure or process death.
- GitHub Actions run #743 (`51145125710`) targets predecessor SHA `15158210...`: backend job passed all checks; Android Kotlin compile/JVM tests were still running at last poll. The current HEAD `a51c156...` does not yet have exact-head CI evidence. CircleCI Android is pending and backend is green on the preceding source checkpoint.
- No APK packaging, device test, merge, deployment or release. Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend contract work **2–5 working days**.
- Remaining priority: exact-head CI; storage-boundary tests for batch persistence, overwrite=false, tombstones, failed commit and editor state; Room transaction or recoverable journal plus crash/disk-failure tests; editor/preflight end-to-end; explain-and-fix; URL/SSRF and secrets audits; Worker cancellation/recovery; backend source provenance/owner isolation (Issue #24); safe backup/restore and integrations; reconcile PRs #15–#21; only after gates, request separate approval for remote APK packaging and device validation. Never merge/deploy/release without approval.


### Exact-head CI refresh — 2026-12-22

- Current source HEAD `a51c1560ac5404dae7bbaf5708ea58f459818ca4`; GitHub Actions run [51145288322](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51145288322) (#744) is now associated with this exact head. Backend job passed type-check/build/tests, account/sync Worker tests, SQL idempotency and HTTP smoke checks; Android job was still installing Android SDK tools at the latest poll, so the overall run is not yet green.
- CircleCI backend status is success on the current head; CircleCI Android remains pending. Continue polling exact-head Android before claiming verification.
- No further source changes after `a51c156...` at this checkpoint. No APK packaging, device test, merge, deployment or release.


### Storage-boundary test checkpoint — 2026-12-22 19:16 UTC

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, PR #23 open/draft/unmerged; current source HEAD `499f580007b38f8d4f5074edd156b2b7f42b78d2`. Main unchanged `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact predecessor `a51c1560ac5404dae7bbaf5708ea58f459818ca4` passed GitHub Actions run #744 (`51145288322`): Android Kotlin compile/JVM tests and backend checks all completed successfully. This does not verify the newer storage-test changes.
- New changes after that green SHA: `5916f66c88e55d047a4a368fc9332222bbe64995` adds Robolectric 4.13.2 for real Android SharedPreferences-backed JVM tests; `9f6f63698b69b1fd236e9b22802061d51a327242` defers BackendClient initialization until backend methods are used so storage-only repository operations/tests do not initialize auth/vault state; `499f580007b38f8d4f5074edd156b2b7f42b78d2` adds `ScriptRepositoryBatchPersistenceTest.kt` covering overwrite=false preservation, duplicate batch rejection with no partial writes, newer-version tombstone clearing, and equal-version tombstone retention.
- Latest source status: CircleCI backend success; CircleCI Android pending. No GitHub Actions run was returned for the new head yet. Do not claim tests pass on `499f580...` until exact-head CI completes. Failed disk-commit injection and editor UI state preservation remain untested; current tests cover actual SharedPreferences behavior under Robolectric but do not prove crash-safe transaction semantics.
- No APK packaging, device testing, merge, deployment or release. Product readiness remains **37%**; full estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract work **2–5 working days**.
- Next: poll CircleCI/Actions for exact head; fix compile/test failures immediately. Add failure-injection/editor-state tests once a reliable test seam is established; do not pretend SharedPreferences is crash-safe. Continue canonical backend provenance/owner-isolation issue #24 and the full ordered plan in the preceding checkpoint.


### Storage failure-injection follow-up — 2026-12-22 19:18 UTC

- Current source HEAD `4bdae2398c4541d037fd93716045769dcc0a5573`, branch `fix/p0-main-kotlin-compile-2026-12-22`, PR #23 open/draft/unmerged; `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Source change `01c01a30ee21f4ae5929df6bbcf2d27902612246` adds an internal SharedPreferences injection seam to `ScriptRepository`, allowing deterministic persistence-failure tests without changing production singleton behavior.
- Source change `4bdae2398c4541d037fd93716045769dcc0a5573` extends `ScriptRepositoryBatchPersistenceTest.kt` with a failing-editor wrapper. It verifies `saveScriptsBatch` returns false when `commit()` fails and that no staged batch write becomes visible through the test preference store. Earlier tests in this file cover overwrite=false preservation, duplicate-ID rejection, and tombstone version policy using Robolectric.
- These tests are new and **not yet verified by CI**. At the latest check GitHub Actions returned no run for the latest SHA; the previously green run #744 (`51145288322`) only proves predecessor SHA `a51c1560ac5404dae7bbaf5708ea58f459818ca4`. CircleCI had reported Android pending and backend success on the earlier `499f580...` checkpoint; latest SHA status was not yet populated. Poll exact-head status; fix any compile/test errors immediately.
- No APK packaging, device test, merge, deployment or release. Product readiness remains **37%**; full estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract block **2–5 working days**.
- Strict crash-safe atomicity remains open: the test wrapper verifies handling of a failed commit before writes are applied, not real OS process death, torn persistence, or crash recovery. A Room transaction or recoverable journal plus process-death/disk-failure tests is still required. Editor UI state preservation after storage failure remains open.


### Exact-head CI discovery — 2026-12-22 19:19 UTC

- Follow-up poll now finds GitHub Actions run #750 (`51146039577`) on exact source HEAD `4bdae2398c4541d037fd93716045769dcc0a5573`; it is in progress. CircleCI backend is success and CircleCI Android is pending on this SHA. This supersedes the prior note that no Actions run had been returned; do not mark the latest changes green until run #750 finishes.


### CI dependency correction — 2026-12-22 19:25 UTC

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, PR #23 remains open/draft/unmerged. Source HEAD is now `eb774967347fb24f2b12d991d93a10ac550c9a29`; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Investigated GitHub Actions run #750 (`51146039577`) on predecessor `4bdae2398c4541d037fd93716045769dcc0a5573`: Android source Kotlin compilation passed, but unit-test compilation failed because Gradle could not resolve `org.robolectric:robolectric:4.13.2`. Maven Central's published version list shows 4.13.0 and then 4.14/4.14.1; 4.13.2 is not a published release. Updated only `app/build.gradle.kts` to the published `4.14.1` dependency in commit `eb774967347fb24f2b12d991d93a10ac550c9a29`.
- Verification after correction: CircleCI backend is success; CircleCI Android is pending for the corrected commit. No exact-head green result yet; poll again and fix any further errors. The GitHub Actions #750 failure is now diagnosed and addressed, not counted as passing.
- The storage tests remain useful but still require CI execution. They cover batch overwrite rejection, duplicate IDs, tombstone version behavior, and simulated failed `commit()`; they do not establish process-crash recovery or strict disk atomicity. Editor UI state preservation after save failure remains open.
- No APK packaging, device testing, merge, deployment or release. Product readiness remains **37%**; full estimate remains **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract work remains **2–5 working days**.
- Next actions: verify corrected commit CI; then add an editor-state preservation test through a narrow testable state/persistence boundary; continue the ordered plan from the prior checkpoint, especially Room/journal migration and backend owner-isolation Issue #24.


### Graph layout restoration checkpoint — 2026-12-22 19:30 UTC

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, PR #23 remains open/draft/unmerged; latest source commit `e842c2f8eafbd02a8fe30d4c7aae40cf4b1df963`. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Added pure helper `app/src/main/java/com/minis/aiautomationhub/script/GraphNodeLayout.kt` (commit `6f5299186d419250ebb2d597fe75d43579e3c962`) to retain saved node positions for extant step IDs, omit stale saved IDs, and deterministically place missing positions across nested Condition, UserConfirmation, Loop and Foreach children.
- Added `app/src/test/java/com/minis/aiautomationhub/script/GraphNodeLayoutTest.kt` (commit `07f75f0b50b40911f95686b5ec98cd1eef3fbfd4`) covering saved positions, stale ID filtering, nested default layout, and saved nested overrides.
- Updated `GraphEditor.kt` to use `buildGraphNodeLayout(script.steps, script.layout)` and key Compose memoization on script ID, full step tree and persisted layout; removed obsolete import. Final editor cleanup commit `e842c2f8eafbd02a8fe30d4c7aae40cf4b1df963`.
- CI: backend success was confirmed on the immediately preceding editor commit `df81f20cf3533121eceb3ce91c5e0bddc9663a5b`; Android was pending. Latest commit currently has no status returned yet. Do not claim layout tests pass until exact-head Android CI completes. CircleCI job logs require login through the browser tool, so the prior Android failure's detailed log could not be fetched; this is recorded as a visibility limitation, not interpreted as a passing build.
- The prior known CI defect was invalid/unpublished Robolectric version `4.13.2`; corrected to `4.14.1` in `eb774967347fb24f2b12d991d93a10ac550c9a29`. The Android check on that commit was reported failure, but its CircleCI logs were not accessible via the available session. A fresh Android check is pending for newer source commits; diagnose immediately when status/logs become available.
- Product readiness remains **37%**; full estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract work **2–5 working days**. No APK packaging, device test, merge, deployment or release.
- Next: poll exact-head Android status; if green, continue editor save-failure UI-state test and end-to-end preflight. If failed, retrieve the failure evidence and correct it before stacking more changes. Continue backend owner-isolation Issue #24 and the full ordered plan in this ledger.


### Editor save-failure review — 2026-12-22 19:32 UTC

- Current source HEAD remains `e842c2f8eafbd02a8fe30d4c7aae40cf4b1df963` on `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/draft/unmerged; main unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head CircleCI: backend tests success; Android build pending at https://app.circleci.com/workflow/176d1227-10b7-4617-b79f-b9d6ba777f04/job/33215aab-c7b9-4283-a48e-44cdc4875662. Logs from the previous failed Android job require CircleCI sign-in, unavailable in this session; do not guess the failure cause. Poll current status before proceeding.
- Additional inspection of `RoutesScreen.kt` found a state consistency issue in graph drag handling: local `layout` is updated before `persist()` confirms success, while the current GraphEditor renders from `editing.layout`. A failed write can leave the local layout state containing an unpersisted move even though the displayed graph may revert. Next editor patch should only commit local layout state on successful persist (or explicitly model an unsaved draft), and add a focused test around the state/persistence boundary. Also investigate high-frequency synchronous writes from each drag event; do not introduce broad UI refactoring.
- Recursive layout helper/tests have been committed and are awaiting exact-head CI; no tests claimed green yet.
- Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract work **2–5 working days**. No APK packaging, device testing, merge, deployment or release.


### Android CI failure triage — 2026-12-22 21:35 local

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 remains open/draft/unmerged; main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- GitHub Actions run #757 (`51149141048`) on source SHA `e842c2f8eafbd02a8fe30d4c7aae40cf4b1df963` completed backend checks successfully but Android unit tests failed: 309 tests ran, 2 failed. Exact failures: `ScriptRepositoryBatchPersistenceTest > duplicate batch IDs are rejected without partial writes` at line 55 and `newer imported script clears its deletion tombstone` at line 73. Kotlin compilation itself completed.
- Root cause confirmed by source/test inspection: the test setup cleared a test-context SharedPreferences instance but then obtained `ScriptRepository.getInstance(context)`, whose process-wide singleton can retain a repository bound to a different preference instance across Robolectric tests. This invalidates the isolation assumption and explains residual scripts/tombstones in the failing assertions. Fix committed as `aa0ea50cc9a5e98bf085e5824725bc1131d7503d`: instantiate `ScriptRepository(context, preferences)` directly in the test setup so the repository and cleared store are identical. This is a test isolation correction; it does not change production singleton behavior.
- The corrected head has no workflow/status returned yet at the time of this checkpoint. Poll exact-head CI and confirm all tests pass before continuing. Do not claim it is green yet.
- Known RoutesScreen graph drag issue remains: it updates local layout before persistence success and saves synchronously on every drag delta. After corrected CI, fix via draft coordinates and one save at drag end; only update committed local state on successful persistence and retain retry/error feedback.
- Product readiness remains 37%; full estimate 6–12 weeks / 160–280 engineering hours; near-term P0/editor/import/backend contract work 2–5 working days. Issue #24 backend owner-isolation/config provenance remains a P0 deployment blocker. No APK packaging, device testing, merge, deployment or release.

#### Full ordered remaining plan

1. Verify exact-head CI for `aa0ea50cc9a5e98bf085e5824725bc1131d7503d`; fix any further real failures.
2. Fix graph drag persistence: avoid per-delta synchronous writes, persist once at drag end, commit local state only on successful save, and add focused tests for success/failure state preservation.
3. Finish storage-boundary tests for batch import, overwrite=false, tombstone clearing, failed commit and editor-state preservation; migrate from SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, switching scripts/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device validation approvals. Never merge/deploy/release without explicit approval.


### Graph drag persistence correction — 2026-12-22 latest checkpoint

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`; latest source commit `763b0e52ee026e303b92dbc13e67373a64cdf2de`. PR #23 remains open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Verified GitHub Actions run #760 (`51150171783`) on parent source commit `aa0ea50cc9a5e98bf085e5824725bc1131d7503d`: Android Kotlin compile/unit tests and backend checks both passed. This run confirms the fix for the two repository batch-persistence test isolation failures.
- Implemented graph drag handling in `GraphEditor.kt` and `RoutesScreen.kt`: node position is now drafted locally during pointer movement and persisted once at drag end, rather than performing synchronous repository writes for every drag delta. The route screen commits its local layout state only when `persist()` succeeds; persistence errors continue through the existing validation message. Pointer deltas are converted from physical pixels to dp using density and scale.
- Latest commits for this focused change: `72a86ce1722210268954553092ef9e1f4cfee2ad` (route persistence gating), `c2d9aa55d40e91d96a63427899382a640593c495` (initial graph editor update), `46ecbe816b5777cb9369a312989d41eea0536d1f` (pixel-to-dp conversion), and `763b0e52ee026e303b92dbc13e67373a64cdf2de` (finalized drag-end persistence). Source files were re-fetched after updates and checked for the expected drag-end handler, draft offset, and Boolean persistence callback.
- **CI status of latest graph-drag commits is not yet verified.** The available GitHub workflow/status lookup returned no runs/statuses for the latest commit, so do not infer that these changes compile. Trigger/obtain an exact-head Android + backend CI run and fix any real failure before starting another source task. Latest known passing exact-head run remains #760 on `aa0ea50...`, before graph-drag changes.
- Product readiness remains **37%** (overall product readiness, not commit completion). Estimate to full completion remains **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract block remains **2–5 working days**. No APK packaging, device testing, merge, deployment or release.

#### Full ordered remaining plan

1. Obtain and pass exact-head CI for `763b0e52ee026e303b92dbc13e67373a64cdf2de`; investigate why the workflow lookup currently returns no run/status and resolve any compile/test failures.
2. Add focused verification for graph drag behavior: one persistence per completed gesture, correct px-to-dp conversion, successful-save state commit, and failed-save state preservation/error feedback.
3. Finish storage-boundary tests for batch import, overwrite=false, tombstone clearing, failed commit and editor-state preservation; migrate from SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, switching scripts/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device validation approvals. Never merge/deploy/release without explicit approval.


### CI follow-up — 2026-12-22

- GitHub Actions exact-head run #765 (`51155163036`) is now visible for source commit `763b0e52ee026e303b92dbc13e67373a64cdf2de`: [run #765](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51155163036). Backend job completed successfully, including type-check, build, tests, Worker tests, SQL atomicity and HTTP smoke tests. Android job is still running; last observed step was Android Platform 34 / Build Tools 35.0.0 installation. Do not claim Android compile/unit tests pass until the job finishes.
- The previously empty run/status lookup was a timing/visibility delay, not evidence that workflows were disabled. Continue polling run #765 before proceeding to another implementation task.


### Graph drag compile failure and correction — 2026-12-22

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`; PR #23 open/draft/unmerged; `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact PR workflow run #765 (`51155163036`) failed Android Kotlin compilation; backend job passed. Retrieved the actual Android log. Confirmed compiler errors in `GraphEditor.kt`: unresolved `androidx.compose.ui.input.pointer.consume` and callback type mismatch (`Unit` supplied where Boolean expected). This was introduced by the graph-drag patch; failure is not an SDK/network failure.
- Corrected on source branch in commit `79cae2381cc404e82fcc1d5299013ec7e8e91d89`: removed unsupported `consume` import/call (the Compose drag detector owns pointer consumption in this API version) and changed `GraphEditor.onNodeMoved` callback contract to return Boolean, matching the parent persistence callback and node gesture handler. The source file was re-fetched after commit to verify the unsupported import is absent and the callback signature is Boolean.
- New exact-head CI has not yet appeared in workflow/status lookup for `79cae238...`; must poll PR run/status and confirm Android compile/tests pass before continuing. CircleCI status for the earlier commit also reported Android failure; use fresh exact-head CI as authoritative after the correction.
- Previous run #760 passed Android and backend on parent `aa0ea50cc9a5e98bf085e5824725bc1131d7503d`; it does not validate the graph-drag changes. Current product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract block **2–5 working days**. No APK packaging, device testing, merge, deployment or release.

#### Full ordered remaining plan

1. Verify new exact-head CI after commit `79cae2381cc404e82fcc1d5299013ec7e8e91d89`; correct any further compile/test errors and obtain a green Android + backend result.
2. Add focused graph drag tests/verification: one save per completed gesture, pixel-to-dp conversion, committed state after successful save, and draft/state/error preservation after failed save. Review behavior when a drag is cancelled and when scale/pan changes during drag.
3. Finish storage-boundary tests for batch import, overwrite=false, tombstone clearing, failed commit and editor-state preservation; migrate from SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, switching scripts/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device validation approvals. Never merge/deploy/release without explicit approval.


### Follow-up CI started after graph-drag compile fix — 2026-12-22 22:10 local

- New exact-head GitHub Actions run #768 (`51157132033`) is now running for source commit `79cae2381cc404e82fcc1d5299013ec7e8e91d89`: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51157132033
- Backend type-check, build, tests, account/sync Worker tests, SQL atomicity, and all three HTTP smoke tests have passed in this run. Backend cleanup was still finishing in the latest poll.
- Android has not reached Kotlin compilation yet in the latest poll; SDK license acceptance is in progress. No conclusion is available yet. Continue polling run #768; do not proceed to graph-drag tests or another source task until Android compile/unit tests finish.
- Product readiness remains 37%; full estimate remains 6–12 weeks / 160–280 engineering hours; near-term P0/editor/import/backend-contract work remains 2–5 working days. No APK packaging, device testing, merge, deployment or release.


### Graph drag policy test checkpoint — 2026-12-22

- Exact-head GitHub Actions run #768 (`51157132033`) completed successfully for source commit `79cae2381cc404e82fcc1d5299013ec7e8e91d89`: Android Kotlin compilation/unit tests and backend type-check/build/tests/Worker tests/SQL atomicity/HTTP smoke tests all passed.
- Follow-up source commit `5c3fad05dc4a7be1b7d9f8b15180f6ad2b6169fe` adds `GraphDragPolicy.kt` and `GraphDragPolicyTest.kt`, centralizes px-to-dp position calculation and successful-save-only layout commit behavior, and wires helpers into `GraphEditor.kt` / `RoutesScreen.kt`. Tests cover scaled coordinate conversion, successful state commit, failed-save state preservation, and invalid zero scale/density. Actual UI gesture integration still requires CI verification; there is no UI gesture-level test yet.
- Exact-head run `51157821622` is queued/in progress for `5c3fad05dc4a7be1b7d9f8b15180f6ad2b6169fe`: Android has started, backend is queued. Do not claim the new helper tests pass until this exact-head run completes.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. No APK packaging, device testing, merge, deployment or release.
- Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract work remains **2–5 working days**.

#### Full ordered remaining plan

1. Finish exact-head CI for `5c3fad05dc4a7be1b7d9f8b15180f6ad2b6169fe`; fix any compile/test failures before further source work.
2. Add/verify graph drag integration behavior: one persistence per completed gesture, px-to-dp conversion, success commit, failed-save visual rollback/error feedback, cancellation, and pan/scale changes.
3. Finish storage-boundary tests for batch import, overwrite=false, tombstones, failed commit and editor-state preservation; migrate SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, switching scripts/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device validation approvals. Never merge/deploy/release without explicit approval.


### Graph drag test arithmetic correction — 2026-12-22

- During review, caught and fixed an incorrect expected coordinate in the new unit test before relying on CI: a 30 px delta at scale 1.5 and density 2 equals 10 dp, so `(100, 50)` becomes `(110, 60)`. Corrected in source commit `eb2d3ff6f02ee4869f42dfd10bdcc8898bb17179`.
- Exact-head run `51157954748` is running for corrected source commit `eb2d3ff6f02ee4869f42dfd10bdcc8898bb17179`; Android and backend jobs were active at the latest poll. Earlier run `51157821622` is still running against its parent and must not be treated as validation for the corrected test.
- Readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract work **2–5 working days**. No APK packaging, device testing, merge, deployment or release.

### CI reference correction and storage failure-test expansion — 2026-12-22

- Important correction: run `51157954748` was triggered for the **documentation branch / PR #14**, not the source branch / PR #23. Its Android failure logs describe the `main + docs PR` merge context and must not be attributed to the graph-drag source commit. The source-branch run for `eb2d3ff6f02ee4869f42dfd10bdcc8898bb17179` is `51157995202`, and both Android and backend jobs passed: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51157995202
- Expanded `ScriptRepositoryBatchPersistenceTest.kt` in source commit `c15b4949c0372a4a6f0c4b6e3ddf863783eaab12`: simulated failed batch commit now verifies an existing script is not overwritten, a new script is not added, and a tombstone is not cleared. This directly strengthens editor-state/persistence failure coverage.
- The latest source commit is `c15b4949c0372a4a6f0c4b6e3ddf863783eaab12`. The CI run for this exact commit was not yet visible at the latest poll; do not claim the expanded test passes until a matching run finishes.
- The docs PR #14 CI failures remain separate from source PR #23; no merge is authorized. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. Product readiness remains **37%**, with **6–12 weeks / 160–280 engineering hours** to full completion and **2–5 working days** for the near-term P0/editor/import/backend-contract block. No APK packaging, device test, merge, deployment or release.

### Mixed-import regression test and graph coordinate rendering fix — 2026-12-22

- Source commit `d1e171ca6e060dfbe374cc8f63ffa150686a73dc` adds `overwrite false rejects mixed batch before writing any new script` in `app/src/test/java/com/minis/aiautomationhub/script/ScriptRepositoryBatchPersistenceTest.kt`. Exact-head CI run `51159618615` passed both backend and Android jobs, including Kotlin compilation and unit tests. No APK was packaged.
- New implementation change on source branch: `20daecf65def8579da81dae8979b452d6787e893`, `app/src/main/java/com/minis/aiautomationhub/ui/GraphEditor.kt`. Corrects graph geometry to use dp-to-pixel density consistently for connection endpoints and node positions, applies pan in screen pixels rather than scaling it with zoom, and scales node height/port offsets with the graph. This addresses visible edge/node drift when density or zoom changes; exact-head CI for this new commit is not yet visible and must be confirmed before calling it verified.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/unmerged. No APK packaging, device testing, merge, deployment or release.
- Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract block remains **2–5 working days**.

#### Full ordered remaining plan

1. Confirm exact-head CI for `20daecf65def8579da81dae8979b452d6787e893`; fix any failures immediately.
2. Finish graph drag integration behavior: one persistence per completed gesture, px-to-dp conversion, success commit, failed-save rollback/error feedback, cancellation, and pan/scale changes.
3. Finish storage-boundary tests for batch import, overwrite=false, tombstones, failed commit and editor-state preservation; migrate SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, switching scripts/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device validation approvals. Never merge/deploy/release without explicit approval.


### Graph port and connection anchor alignment — 2026-12-22

- Source commit `00aa001bf154061e1e67126b5f7479eb06fcbf0c` on `fix/p0-main-kotlin-compile-2026-12-22` keeps node width and output-port anchor geometry shared between the graph renderer and its connection canvas. Connection starts now use the actual output-port index and scaled centerline; destination ends target the left edge and vertical center of the destination node. Added pure unit coverage for clamped node width, scaled port centerlines, invalid port indices, and existing drag conversion/save behavior.
- This is a code change, not yet a verified pass: CircleCI Android and backend status contexts for this exact SHA were pending at the latest check. Verify both before claiming the fix passes.
- Prior exact-head run `51160610067` for `20daecf65def8579da81dae8979b452d6787e893` finished successfully for both backend and Android. The new commit is a follow-up addressing port-to-edge alignment that the previous change did not fully cover.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. No APK packaging, device testing, merge, deployment or release.
- Product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**; near-term P0/editor/import/backend-contract block **2–5 working days**.


### Graph port centerline test correction — 2026-12-22

- Exact-head GitHub Actions PR run `51161577783` for source `00aa001bf154061e1e67126b5f7479eb06fcbf0c` failed in Android unit tests only; backend job passed all checks including Worker tests and HTTP smoke tests.
- Failure: `GraphDragPolicyTest > node width and output port anchors use the same scaled geometry`, assertion at line 51. The test expected port index 1 at 24 dp and 36 dp, but the implementation and UI geometry define port centerline as `(16 + index * 24) * scale`, so index 1 must be 40 dp at scale 1 and 60 dp at scale 1.5. This was a test expectation bug, not evidence of a production-code failure.
- Corrected test to assert port index 0 = 16 dp, index 1 = 40 dp at scale 1, and index 1 = 60 dp at scale 1.5. Source branch commit: `b7d085b3cf496a4eab893c3127a6cd93f2785a48` (`test: correct scaled graph port center expectations`). Exact-head CI for this correction is pending; do not claim green until confirmed.
- Product readiness remains **37%**. Near-term P0/editor/import/backend-contract estimate remains **2–5 working days**; full product estimate **6–12 weeks / 160–280 engineering hours**. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains unmerged. No APK packaging, device testing, merge, deployment or release.


### Graph port hit-target geometry hardening — 2026-12-22

- While following up the port alignment work, found the hit target used `Modifier.padding(top = portY * scale - 24.dp)` to center a 48dp touch target on the output port. That expression is negative for the first port at common scales, but padding is required to be non-negative in Compose. Replaced positional padding with `Modifier.offset`, which intentionally supports negative placement offsets, preserving the visual target center without invalid padding.
- Centralized the top offset in `graphPortTopOffsetDp(index, scale)` and added unit expectations for `-8dp` at scale 1 and `-17.6dp` at scale 0.4. Source commits on `fix/p0-main-kotlin-compile-2026-12-22`: `486fe643d40bce51399b54208b176f26b6d370d9`, `5964a987c4e95a06508bd29de2e2384662758180`, `08afb006d042e757a2cb75d992251e750f4cac11`, `71246eccf68d3f8fb2b82c57b880877d80c0ee9e` (latest). Exact-head CI for `71246ecc...` has not yet appeared in status/workflow queries; validation is pending.
- The preceding source SHA `b7d085b3cf496a4eab893c3127a6cd93f2785a48` had backend CI success while Android remained in progress at last poll. The test correction in that commit addressed incorrect expected values; this new follow-up addresses a separate Compose layout risk found during code review.
- Product readiness remains **37%**. Near-term P0/editor/import/backend-contract estimate remains **2–5 working days**; full product estimate **6–12 weeks / 160–280 engineering hours**. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains unmerged. No APK packaging, device testing, merge, deployment or release.


### CI confirmation after port-test correction — 2026-12-22

- GitHub Actions run `51162046634` for source `b7d085b3cf496a4eab893c3127a6cd93f2785a48` has now completed successfully for both backend and Android. This confirms the corrected port-center expectations pass the suite; it does not validate the subsequent negative-padding hardening commits.
- Latest source SHA is `71246eccf68d3f8fb2b82c57b880877d80c0ee9e`. Its backend check is successful; its Android workflow run `51162420800` is queued and the CircleCI `android_build` status is pending. Wait for exact-head result before claiming the current source is green.
- The latest code replaces negative port hit-target padding with `Modifier.offset` and tests the derived negative offsets; rationale and commit sequence are recorded in the preceding entry. Overall product readiness remains **37%**, full estimate **6–12 weeks / 160–280 engineering hours**, near-term P0/editor/import/backend-contract **2–5 working days**. `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 open/unmerged. No APK packaging, device testing, merge, deployment or release.


## Source checkpoint — 2026-12-22 (graph geometry and nested graph coverage)

- Source PR #23 branch: `fix/p0-main-kotlin-compile-2026-12-22`; latest source SHA at this note: `94a7e4a02c41d9bd70d443c091141d1dc836335c`. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open/unmerged.
- `855ba57605e70e3220c819fd8be8ea520902f667`: `GraphEditor.kt` node placement now uses coordinate-preserving `Modifier.offset` rather than clamped `padding`, preventing node/edge coordinate drift for panned or negative graph positions.
- `0b86377919e487cb4c9ee0d2c2395fbc946689d7`: `ScriptGraph.kt` graph construction now iteratively traverses nested Condition, UserConfirmation, Loop and Foreach containers, exposes confirm/cancel ports, deduplicates edges and avoids recursive stack growth on deeply nested imported workflows.
- `94a7e4a02c41d9bd70d443c091141d1dc836335c`: added regression coverage in `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt` for nested condition/loop/confirmation graph nodes and edges.
- Exact-head GitHub Actions run `51163330429` was **in progress** when checked; both Android and backend jobs were running. CircleCI backend was success and CircleCI Android was pending. Do not mark these changes verified until exact-head Android and backend gates complete successfully.
- No APK packaging, device test, merge, deployment or release was performed. Product readiness remains 37%; these are targeted P0/editor improvements, not whole-product completion.


## Source checkpoint — 2026-12-22 (deep graph layout safety)

- Latest source branch `fix/p0-main-kotlin-compile-2026-12-22` head: `2a02e5203f18202b8e4f8d49ec0e2719b52aa99a`; PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- `bbcf77d2e3e9a961c21aa116d7c9d99f0bf4ee11`: `GraphNodeLayout.kt` changed from recursive placement to an explicit pending-placement stack. Defaults and saved-layout precedence are retained, stale IDs omitted, and traversal order stays deterministic.
- `2a02e5203f18202b8e4f8d49ec0e2719b52aa99a`: `GraphNodeLayoutTest.kt` adds a 2,500-level nested-loop regression test (2,501 expected layout entries), ensuring opening the graph layout does not rely on recursive JVM stack growth.
- Exact-head CI for `2a02e520...` has not appeared in the queried workflow-run/status endpoints yet. The older run `51163330429` is still reported as running Android while backend passed, but it was launched for the earlier graph checkpoint and is not evidence for these later commits. Treat the latest graph changes as **unverified pending exact-head CI**.
- The iterative graph builder and nested-branch test remain in the same source branch. No APK packaging, device testing, merge, deployment or release.


## Source checkpoint — 2026-12-22 (layout anchoring and deep-tree hardening)

- Source branch `fix/p0-main-kotlin-compile-2026-12-22` current head: `7339ae4d4aca377c099075420c16e2c2c40f9db3`; PR #23 remains open/draft/unmerged. `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- `bbcf77d2e3e9a961c21aa116d7c9d99f0bf4ee11`: graph layout traversal changed to iterative pending placements to avoid stack overflow on deep trees.
- `2a02e5203f18202b8e4f8d49ec0e2719b52aa99a`: added 2,500-level nested-layout regression test.
- `f08bfc3755b5fc1842c42659ac1a96c3058d7241`: generated nested positions now anchor to the parent's effective persisted position, not its old default coordinate. This fixes nested children remaining behind when a parent is moved but those children have no saved coordinates.
- `7339ae4d4aca377c099075420c16e2c2c40f9db3`: added regression test that checks child and grandchild default positions follow a moved parent.
- Exact-head workflow/status queries for `7339ae4...` returned no check records yet. Prior run `51163330429` still showed its earlier Android job in progress and backend success, but it is not proof for this new head. Latest graph/layout changes remain unverified until CI is triggered and passes.
- No APK packaging, device test, merge, deployment or release. Product readiness remains 37%.


### Graph drag persistence failure feedback — 2026-12-22

- Source PR #23 branch `fix/p0-main-kotlin-compile-2026-12-22` advanced from `7339ae4d4aca377c09907542016e2c2c40f9db3` to `4a82d08fe54a98c0781699c14cf3573027f1aa90`.
- `app/src/main/java/com/minis/aiautomationhub/ui/GraphEditor.kt`: the drag-end handler now checks the Boolean returned by the persistence callback. A failed save (or a synchronous exception) leaves the last committed layout in place and shows an explicit Russian error message in the graph editor instead of silently snapping the node back. A successful save clears the message. Persistence remains once per completed gesture; cancellation still drops the transient drag offset without writing.
- Caller audit in `RoutesScreen.kt` confirms one `persist(it.copy(layout = updatedLayout))` call at gesture completion, followed by `commitGraphNodePositionIfSaved`; failed persistence does not commit the candidate coordinates. The UI now surfaces that failure.
- Exact-head GitHub Actions workflow-run queries returned no runs for `4a82d08...`; combined commit status currently reports CircleCI `android_build=pending` and `backend_tests=pending`. This is **not** a verified pass. Recheck the exact SHA before calling it green; do not substitute an older run.
- No APK packaging, device testing, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. Whole-product readiness remains **37%**; full completion estimate **6–12 weeks / 160–280 engineering hours**, near-term P0/editor/import/backend-contract block **2–5 working days**.

#### Full ordered remaining plan

1. Confirm exact-head CI for `4a82d08fe54a98c0781699c14cf3573027f1aa90`; investigate missing GitHub Actions runs and fix any failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, and pan/scale behavior with exact-head CI.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to a Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Branch continuation edges in visual graph — 2026-12-23

- Source branch `fix/p0-main-kotlin-compile-2026-12-22` now contains the branch-continuation implementation and regression coverage; latest SHA `e6a59e296bfaac98975be68be62156d1a6432021`.
- `app/src/main/java/com/minis/aiautomationhub/script/ScriptGraph.kt`: when a top-level or nested `Condition` / `UserConfirmation` is followed by a sibling step, connect the completion of each non-empty branch to that next sibling. Empty branches connect directly to the continuation. This reflects the structured runner's behavior and removes visual dead ends after branching.
- The continuation walker is iterative (explicit `ArrayDeque`), not recursive, preserving resilience against deeply nested imported workflows.
- `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt`: added a normal condition/confirmation continuation test and a 1,500-level nested-condition regression test asserting branch leaves reconnect to the next sibling without recursive stack growth.
- Verification: GitHub Actions run `51164305602` for prior SHA `4a82d08fe54a98c0781699c14cf3573027f1aa90` completed successfully: Android Kotlin compilation + JVM unit tests and backend tests/smoke tests passed. This does **not** validate the new branch-continuation commits. As of this ledger update, no Actions run/status is yet returned for exact SHA `e6a59e...`; recheck and fix any failure before claiming green.
- CircleCI Android status had remained pending on the prior SHA even after GitHub Actions success; GitHub Actions is the available conclusive result for that prior SHA. No APK packaging, device testing, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 stays open/draft/unmerged. Overall product readiness remains **37%**; full estimate **6–12 weeks / 160–280 engineering hours**, near-term P0/editor/import/backend-contract **2–5 working days**.

#### Full ordered remaining plan

1. Confirm exact-head CI for `e6a59e296bfaac98975be68be62156d1a6432021`; inspect graph continuation test outcome and fix any compile/test failure immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior and branch/loop edge semantics.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Distinct loop body/exit ports and nested loop continuation — 2026-12-23

- Source branch `fix/p0-main-kotlin-compile-2026-12-22` advanced through graph edge corrections; latest source SHA `e97f9166b3732db0293c878e00964ac50ae525ee`.
- `app/src/main/java/com/minis/aiautomationhub/script/ScriptGraph.kt`: Loop and Foreach nodes now expose distinct `body` and `done` ports instead of overloading `out`. Root sequence edges leave loops through `done`; body entry uses `body`; terminal body paths reconnect to the loop node for visual iteration. If a loop is the last step of a condition/confirmation branch, continuation leaves via the loop's `done` port, not nonexistent `out`.
- `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt`: tests cover loop body/exit paths, no ambiguous `out` edges, and nested loop continuation following a condition. Existing tests cover Condition/UserConfirmation continuations and 1,500-level nested conditions.
- Verification state: previous GitHub Actions run `51164305602` passed Android compile/JVM tests and backend tests for SHA `4a82d08...`. Run `51165051089` for SHA `e6a59e...` has backend job success but Android job remains `in_progress` on latest observed query. Newer commits (`0d697552...`, `0d4f0c4...`, `e97f916...`) have no exact-head run/status visible yet. Thus the latest graph/loop changes are **not yet CI-verified**; do not claim green. CircleCI Android status was pending on the earlier SHA.
- No APK packaging, device testing, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 stays open/draft/unmerged. Overall product readiness remains **37%**; full estimate **6–12 weeks / 160–280 engineering hours**, near-term P0/editor/import/backend-contract **2–5 working days**.

#### Full ordered remaining plan

1. Resolve CI latency/stall: obtain exact-head CI for `e97f9166b3732db0293c878e00964ac50ae525ee`, inspect the long-running Android job and ensure later source commits actually trigger runs; fix failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Foreach body/exit graph regression coverage — 2026-12-23

- Source branch `fix/p0-main-kotlin-compile-2026-12-22`, latest test commit `d664ad97398efa00804039c9ce9ddbc0537340db`.
- Extended the existing graph-loop regression test in `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt` to verify Foreach exposes `body` and `done`, connects body entry and body completion return, connects `done` to the following sibling, and never uses ambiguous `out` for loop continuation.
- CI observation: GitHub Actions run `51165431839` for earlier source SHA `e97f916...` had backend success while Android compile/JVM test step remained in progress. Fetching that job's logs returned a 404 BlobNotFound, so the underlying log artifact is unavailable via that endpoint. A workflow lookup for the newest test commit returned no run at observation time. Do not claim current graph tests passed; recheck run association and status for the current PR head before relying on CI.
- Existing prior green evidence remains only for SHA `4a82d08...` / run `51164305602`, not for the subsequent loop graph changes. No APK packaging, device testing, merge, deployment or release. `main` unchanged; PR #23 open/draft/unmerged. Product readiness remains 37%; full estimate 6–12 weeks / 160–280 engineering hours; near-term P0/editor/import/backend-contract 2–5 working days.

#### Full ordered remaining plan

1. Resolve CI visibility/latency: identify the actual latest PR head, inspect workflow/job status, explain Android step duration and obtain exact-head compile/JVM test evidence. Fix all failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### CI failure diagnosed and regression expectations corrected — 2026-12-23

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`; corrective commit `f1c83788ba7add46a9d5328d496a6eb991f1ee2e`. PR #23 remains open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head GitHub Actions run `51165696684` for preceding SHA `d664ad97398efa00804039c9ce9ddbc0537340db` finished with Android failure and backend success. Android compile succeeded; `testDebugUnitTest` ran 323 tests with 2 assertion failures. Job log: `https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51165696684`.
- Root causes in `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt` were stale expectations after intentional graph semantics changes: (1) nested Loop body edge was still expected on `out` instead of `body`; (2) a following sibling after a Condition was expected to be unreachable, although branch-completion edges now correctly reconnect it. Corrected both assertions in `f1c83788ba7add46a9d5328d496a6eb991f1ee2e`. This is a test-expectation correction based on current intended behavior, not a claim that tests now pass.
- Exact-head CI for `f1c83788...` must be checked before marking the graph changes verified. Backend was green on `d664ad...`; no APK packaging, device test, merge, deployment or release.
- Whole-product readiness remains **37%**. Estimated remaining work: near-term P0/editor/import/backend-contract block **2–5 working days**; full product **6–12 weeks / 160–280 engineering hours**.

#### Full ordered remaining plan

1. Confirm exact-head CI for `f1c83788ba7add46a9d5328d496a6eb991f1ee2e`; inspect test output and fix any further failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to a Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Structured loop cycle-validation defect found and fixed in source — 2026-12-23

- Source branch `fix/p0-main-kotlin-compile-2026-12-22` advanced to `2c0305af480f2a266a154fb5b71f03aff8eee25d`; PR #23 remains draft/open/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- The exact-head CI run `51165696684` for `d664ad97398efa00804039c9ce9ddbc0537340db` failed two unit-test assertions (323 tests executed): an outdated Loop `out`-port expectation and an outdated unreachable-sibling expectation after branch completion was implemented. Corrected in `f1c83788ba7add46a9d5328d496a6eb991f1ee2e`.
- While extending coverage, a separate runtime blocker was found: the graph builder intentionally draws body-completion edges back to Loop/Foreach nodes, but the generic cycle detector treated those valid structured iteration edges as invalid cycles. `ScriptRunner.run()` validates before execution, so this could reject legitimate loop workflows. Fixed in `app/src/main/java/com/minis/aiautomationhub/script/ScriptGraph.kt` at `2c0305af480f2a266a154fb5b71f03aff8eee25d`: collect structured Loop/Foreach return edges iteratively and exclude only those expected edges from invalid-cycle detection. Added `valid loop and foreach bodies are not rejected as graph cycles` to `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt` (commit `e079263014482a3cf7482149af259d7c3647ce2f`). The current fix is **not yet CI-verified**; no green result is claimed.
- Android compile itself passed in run `51165696684`; unit tests failed as above; backend passed. No APK packaging, device testing, merge, deployment or release.
- Whole-product readiness remains **37%**; near-term P0/editor/import/backend-contract block **2–5 working days**; full product **6–12 weeks / 160–280 engineering hours**.

#### Full ordered remaining plan

1. Confirm exact-head CI for `2c0305af480f2a266a154fb5b71f03aff8eee25d`; inspect unit-test output for both corrected assertions and the new valid-loop/foreach regression. Fix any failure immediately; don't substitute an older green SHA.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to a Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Graph drag stale-coordinate closure corrected — 2026-12-23

- Source branch latest SHA: `7f6a065b2e198b7d2a8dc830eba1f1f2e18eaf18`. PR #23 open/draft/unmerged; `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- In `app/src/main/java/com/minis/aiautomationhub/ui/GraphEditor.kt`, the drag detector's `pointerInput(node.stepId)` previously retained its initial closure while the node's committed `pos` or canvas `scale` changed. After a successful first drag or zoom, a later drag could convert deltas against stale coordinates/scale. Changed the detector key to `pointerInput(node.stepId, pos, scale)` and documented why. Transient `dragOffset` updates do not change these keys, so the detector is not restarted on every pointer delta; a committed position/zoom refreshes the closure.
- Helper-level drag tests already exist in `app/src/test/java/com/minis/aiautomationhub/script/GraphDragPolicyTest.kt` for px→dp conversion, success commit, failed-save preservation, node/port geometry and invalid scale/density. This UI integration change still requires exact-head CI and remains unverified until that run passes.
- CI run `51166469196` is now associated with exact current head `7f6a065b2e198b7d2a8dc830eba1f1f2e18eaf18`; latest observation showed Android in progress at Java setup and backend in progress at dependency installation. Earlier run `51166319571` covers the prior source head `2c0305af...`, not the drag-closure fix. Exact-head result remains pending. No APK packaging, device test, merge, deployment or release.
- Whole-product readiness remains **37%**; near-term P0/editor/import/backend-contract **2–5 working days**; full product **6–12 weeks / 160–280 engineering hours**.

#### Full ordered remaining plan

1. Get exact-head CI for `7f6a065b2e198b7d2a8dc830eba1f1f2e18eaf18`; confirm loop/foreach cycle-filter regression, corrected graph expectations, and Kotlin/JVM test pass. Fix failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, refreshed drag closures, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests: mixed `overwrite=false`, tombstones, failed commit/editor-state preservation; migrate SharedPreferences to a Room transaction or recoverable journal and test crash/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Exact-head CI green; graph/storage audit continued — 2026-12-23

- PR #23 source head confirmed by GitHub: `7f6a065b2e198b7d2a8dc830eba1f1f2e18eaf18`. PR remains open/draft/unmerged; base `main` is unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head GitHub Actions run `51166469196` completed successfully. Android job `158024941699`: Java 17/Android SDK setup and **Kotlin compile + JVM unit tests passed**; no APK packaging step was run. Backend job `158024942201`: TypeScript type-check, backend build/tests, account/sync Worker tests, SQL idempotency atomicity check, Wrangler health/workflow HTTP smoke tests all passed.
- GitHub combined status still shows CircleCI Android pending while CircleCI backend is green. CircleCI remains a secondary/legacy gate; do not claim all checks green until its Android status is resolved. GitHub Actions is the primary exact-head verification.
- Reviewed current drag implementation: pointer detector now refreshes on committed `pos` and `scale`; one save is attempted at drag end, cancellation resets transient offset, failed persistence shows a Russian error and keeps last committed layout. Existing pure JVM tests cover px/dp conversion, commit-on-success, rollback-on-failure and port/node geometry. Remaining integration risk: verify UI-level drag after save and pan/zoom in a device/emulator test; this is not yet proven by pure JVM tests.
- Reviewed batch import tests: existing coverage includes mixed `overwrite=false` rejection without partial writes, duplicate IDs, tombstone version handling and failed editor commit. `ScriptRepository` still uses SharedPreferences; comments correctly state that a single editor commit is not a Room-grade crash-safe transaction. Room/recoverable-journal migration and crash/disk-failure recovery remain open.
- Whole-product readiness remains **37%**. Near-term P0/editor/import/backend-contract estimate **2–5 working days**; full product estimate **6–12 weeks / 160–280 engineering hours**. No APK packaging, device test, merge, deployment or release.

#### Full ordered remaining plan

1. Resolve the remaining CircleCI Android pending status or establish whether it is stale; keep GitHub Actions exact-head run `51166469196` as the confirmed green source gate. Fix any newly surfaced failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, refreshed drag closures, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests and durability: preserve mixed `overwrite=false`, tombstone and failed-commit behavior; migrate SharedPreferences to a Room transaction or recoverable journal and test process-death/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Loop-cycle negative regression added after green CI — 2026-12-23

- Last fully green GitHub Actions exact-head source SHA was `7f6a065b2e198b7d2a8dc830eba1f1f2e18eaf18`, run `51166469196`: Android Kotlin compile/JVM tests and backend checks passed. CircleCI Android remained pending, CircleCI backend green.
- Added an additional negative regression test in `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphValidatorTest.kt`: `user-created cycle around a structured loop is still rejected`. It verifies that filtering the expected body-return edge does not disable rejection of a user-created cycle from the post-loop continuation back to the loop. Commit `5898c77b44246cc3512a17cd5dd838c93501d147`.
- PR #23 now points at `5898c77b44246cc3512a17cd5dd838c93501d147`, still draft/open/unmerged. No GitHub Actions run was returned for this new SHA at the time of this checkpoint, so the new regression test is **pending CI verification**.
- Whole-product readiness remains **37%**. Near-term P0/editor/import/backend-contract **2–5 working days**; full product **6–12 weeks / 160–280 engineering hours**. No APK packaging, device testing, merge, deployment or release.

#### Full ordered remaining plan

1. Obtain exact-head CI for `5898c77b44246cc3512a17cd5dd838c93501d147`; verify both positive structured-loop tests and the negative user-created-cycle test. Resolve CircleCI Android pending/stale status; fix failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, refreshed drag closures, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests and durability: preserve mixed `overwrite=false`, tombstone and failed-commit behavior; migrate SharedPreferences to a Room transaction or recoverable journal and test process-death/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Exact-head CI green and next implementation block — 2026-12-23

- Rechecked source HEAD `5898c77b44246cc3512a17cd5dd838c93501d147` via GitHub Actions run `51167169815`: Android job `158027363365` completed successfully, including Kotlin compilation and JVM unit tests with no APK packaging; backend job `158027362873` also succeeded, including TypeScript type-check/build/tests, account/sync Worker tests, SQL idempotency atomicity, and Wrangler HTTP smoke tests.
- Rechecked combined status for the same SHA: both CircleCI `android_build` and `backend_tests` now report success. The earlier Android pending status is resolved.
- Reviewed current `GraphEditor.kt`, `RoutesScreen.kt`, `GraphDragPolicyTest.kt`, `ScriptRepository.kt`, and `ScriptRepositoryBatchPersistenceTest.kt`. The graph editor persists at drag end and exposes failed-save feedback; pure JVM tests cover coordinate conversion and commit/rollback policy, but UI-level gesture integration (drag versus parent transform gestures, pan/zoom, and save/reopen) remains unverified. Repository storage still uses SharedPreferences; existing batch tests do not provide process-death/crash-safe transaction guarantees.
- No source code change was made during this audit. No APK packaging, device test, merge, deployment, or release. PR #23 remains open/draft/unmerged; `main` unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Whole-product readiness remains **37%**. Estimate: near-term P0/editor/import/backend-contract **2–5 working days**; full product **6–12 weeks / 160–280 engineering hours**.

#### Full ordered remaining plan

1. Exact-head CI for `5898c77b44246cc3512a17cd5dd838c93501d147` is green on GitHub Actions; CircleCI Android and backend statuses are now both success. Preserve these results and fix any newly surfaced failures immediately.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, pan/scale behavior, refreshed drag closures, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests and durability: preserve mixed `overwrite=false`, tombstone and failed-commit behavior; migrate SharedPreferences to a Room transaction or recoverable journal and test process-death/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


### Graph gesture arbitration fix submitted; exact-head CI pending — 2026-12-23

- Source branch `fix/p0-main-kotlin-compile-2026-12-22` advanced to `bbcdeaff58f004cea438e1de3766c12e30f23276`; PR #23 remains draft/open/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Audit found a gesture-arbitration risk in `GraphEditor.kt`: the parent canvas used `detectTransformGestures`, which can handle single-pointer pan at the same time the child node uses `detectDragGestures`. Replaced the parent handler with a two-or-more-pointer transform loop. It computes centroid movement and span ratio for pan/zoom and consumes events only while at least two pointers are pressed, leaving single-pointer events available for node tap/drag. Canvas navigation is now intentionally two-finger pan/zoom; one-finger blank-canvas pan is not supported by this change.
- This is a targeted fix for a plausible UI interaction conflict, not a claim of proven device behavior. GitHub Actions has not yet returned a run for exact SHA `bbcdeaff58f004cea438e1de3766c12e30f23276`; compile and unit tests are **pending exact-head CI**. Do not package an APK or use the user's phone for testing.
- The latest prior exact-head gate `5898c77b44246cc3512a17cd5dd838c93501d147`, run `51167169815`, passed both Android Kotlin/JVM tests and backend checks. CircleCI combined status for that prior SHA is now success for both Android and backend.
- Whole-product readiness remains **37%**. Near-term P0/editor/import/backend-contract **2–5 working days**; full product **6–12 weeks / 160–280 engineering hours**. No merge, deployment, release, APK packaging, or device test.

#### Full ordered remaining plan

1. Obtain exact-head GitHub Actions result for `bbcdeaff58f004cea438e1de3766c12e30f23276`; inspect compile/unit-test result and fix any failure. Previous SHA `5898c77...` is green but does not verify this UI change.
2. Finish graph drag integration: verify one persistence per completed gesture, px/dp conversion, success commit, failed-save rollback/error feedback, cancellation, two-finger pan/zoom, refreshed drag closures, branch continuations and Loop/Foreach body/exit/return edges.
3. Finish storage/import tests and durability: preserve mixed `overwrite=false`, tombstone and failed-commit behavior; migrate SharedPreferences to a Room transaction or recoverable journal and test process-death/disk-failure recovery.
4. Finish editor/preflight end-to-end: nested traversal, refresh after edits, warning/error launch gate, save/reopen, script switching/ID collisions, save failures, accessibility/touch targets/font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
6. Finish URL/SSRF audit: DNS rebinding, redirects, external browser TOCTOU, managed proxy boundary and subresources.
7. Audit secret/header lifecycle across editor/import-export/sync/runtime/checkpoints/history/provider adapters/logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker source/deployment provenance, API contract and migrations; establish owner-scoped authorization and add unauthenticated/wrong-token/cross-owner negative tests (Issue #24). Keep deployment blocked until proven.
10. Complete safe import/export/backup/restore preview, run notifications and secret-use inventory/rotation.
11. Implement managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file-by-file; maintain canonical index and ledger with exact SHA/test evidence and no duplicate docs.
13. After automated gates pass, ask separately for remote APK packaging and device-validation approvals. Never merge/deploy/release without explicit approval.


## Source checkpoint — 2026-12-22 (graph gesture arbitration)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Exact source SHA: `bbcdeaff58f004cea438e1de3766c12e30f23276`; commit: [fix: separate node drag from two-finger canvas transforms](https://github.com/turunovmk-svg/ai-automation-hub/commit/bbcdeaff58f004cea438e1de3766c12e30f23276).
- Exact-head GitHub Actions run [51167960316](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51167960316) is **green**: Android Kotlin compile and JVM unit tests succeeded (`BUILD SUCCESSFUL in 1m 29s`; no APK packaging); backend TypeScript check/build/tests, Worker tests, SQL atomicity and HTTP smoke checks succeeded.
- Combined status was refreshed after the initial check: CircleCI `backend_tests=success` and CircleCI `android_build=success`. Both GitHub Actions and CircleCI are green for this exact source SHA. No APK packaging.
- GraphEditor now uses one pointer for node interactions and two or more pointers for canvas pan/zoom. This fixes the identified competition between parent transform handling and node drag handling. Static source review confirms persistence is attempted once on drag end, and failed persistence keeps the last committed layout and displays an error.
- Remaining graph risk: no UI-level gesture integration test yet verifies actual event dispatch, cancellation, two-finger pan/zoom, save/reopen, or branch/Loop/Foreach edge rendering. One-finger blank-canvas pan is currently disabled to protect node dragging; revisit only with a tested arbitration strategy.
- Repository remains unchanged on `main` at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. PR #23 remains draft/open/unmerged. No APK packaging, device testing, deployment, merge or release.


## Design/UI audit checkpoint — 2026-12-22

Source reviewed: `fix/p0-main-kotlin-compile-2026-12-22` at exact SHA `bbcdeaff58f004cea438e1de3766c12e30f23276`. This is a static source audit only; no screenshot, emulator, APK, or physical-device UI validation was performed.

- `app/src/main/java/com/minis/aiautomationhub/ui/DesignSystem.kt`: semantic `HubColors`, light/dark palettes, typography tokens, spacing, component sizes, sharp editorial shapes and motion durations exist. Palette includes graphite `#0A0B0C`, paper `#F3F0E8`, lime `#C6F24E`. The file explicitly says Archivo and IBM Plex Mono font files are not bundled; system font and monospace fallback remain.
- `HomeScreen.kt`: novice-mode copy, AI task-entry button, template entry, active/next scenario and execution-history-derived metrics exist. Data refresh is lifecycle-based; this is code evidence, not usability validation.
- `AppNavigator.kt` and `BottomNavigationBar.kt`: phone/tablet layouts, animated route transitions and 5 primary navigation destinations plus Settings/"Ещё" exist. Settings routes to account, secrets, schedules, confirmations and diagnostics. Check actual discoverability, route completeness and back behavior in a future UI test.
- `RoutesScreen.kt` / `GraphEditor.kt`: visual graph and persisted node positions exist. The exact-head change separates single-pointer node interactions from multi-pointer canvas pan/zoom; one-finger blank-canvas pan is currently not supported. UI-level gesture tests are still missing.
- Screen sources reviewed: `TemplatesScreen.kt`, `HistoryScreen.kt`, `IntegrationsScreen.kt`, `SettingsScreen.kt`, `AccountScreen.kt`, `OnboardingScreen.kt`, `ScenarioDetailScreen.kt`. Several composables expose empty default callbacks; actual route wiring is present for key paths in `AppNavigator.kt`, but isolated preview/test callers could silently render no-op actions. Audit callback contracts and replace unsafe defaults where compatible.
- UI risks still open: font assets are missing; minimum touch target token exists but actual controls have not been systematically measured; dynamic font scaling, contrast, screen reader labels, localization, overflow on small screens, consistent component usage and screen-by-screen visual hierarchy are not verified. The Settings screen states Russian is the only available language, so full localization is not implemented.
- Integration UI claims must remain cautious: an Integrations screen exists, but provider setup, auth, and live API behavior are separate end-to-end requirements and not established by visual implementation.
- CI evidence refreshed for the exact source SHA: GitHub Actions run [51167960316](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51167960316) passed Android Kotlin compile/JVM tests and backend checks. Combined status now reports CircleCI `android_build=success` and `backend_tests=success`. No APK packaging or device UI test.
- Current design status: **foundation implemented; polish and accessibility unverified; product UI not complete**. Next design pass should be incremental: (1) add bundled fonts only after license/assets are verified, (2) audit touch targets/contrast/scaling and component consistency, (3) add navigation and graph interaction UI tests, (4) review novice/pro mode and execution-state presentation, (5) only then seek authorized APK/device visual validation. Do not start a full UI rewrite.



## Source checkpoint — 2026-12-22 (safe import/export UI wiring)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Latest source commit authored in this work block: `a1f467a9636624372ad7fec5343dd430c04ecd10` ([commit](https://github.com/turunovmk-svg/ai-automation-hub/commit/a1f467a9636624372ad7fec5343dd430c04ecd10)). This is a source-only commit. **Exact-head CI is not yet visible/confirmed** for this SHA; do not assume compile/test success. Previous confirmed SHA `d1e171ca6e060dfbe374cc8f63ffa150686a73dc` passed GitHub Actions run [51159618615](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51159618615) (Android Kotlin compile/JVM tests and backend checks); CircleCI Android/backend statuses were both success for that earlier SHA.
- `app/src/main/java/com/minis/aiautomationhub/ui/SettingsScreen.kt` now connects the existing bounded `ScriptTransfer` implementation to Android document pickers:
  - Export writes the selected JSON document through `CreateDocument`; export serialization is already bounded by `ScriptTransfer.MAX_IMPORT_CHARS` and `MAX_SCRIPTS_PER_DOCUMENT`.
  - Import reads at most `MAX_IMPORT_CHARS` before parsing, and parsing runs off the UI thread.
  - A preview lists a bounded number of truncated script names and requires user confirmation before persistence.
  - Existing IDs cause the entire import to be blocked; import calls `saveScriptsBatch(..., overwrite=false)` and does not intentionally overwrite existing scripts.
  - Script persistence runs on `Dispatchers.IO`; UI reports generic failures without echoing untrusted JSON or exception payloads.
- Commits composing this change on the source branch: `ec0a2015b06d5f7d9453db709bc2e33888022f37` (initial UI wiring), `e13e939472961ac850dc56fda63312951908960e` (error visibility and bounded preview), `cedf45c9cca4ad6f216a4d3073ee98eadd6c24e7` (preview line breaks), `a1f467a9636624372ad7fec5343dd430c04ecd10` (off-main-thread persistence).
- Verification gaps: exact-head GitHub Actions and CircleCI for the new code have not appeared in the status lookup yet. No UI-level test validates document picker lifecycle, file read/write, preview/conflict handling, cancellation, or settings navigation. No APK packaging/device validation.
- Known follow-up: confirm CI on exact source SHA and fix any compile/test failure immediately; add focused tests for import/export UI orchestration where test infrastructure permits. The underlying `ScriptRepository` still uses `SharedPreferences`; a single editor `commit()` is not a crash-safe database transaction. Do not claim durable atomicity until Room/recoverable journal and process/disk-failure tests are implemented.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains unmerged. No APK packaging, device test, deployment or release.


## Checkpoint 2026-12-22 — exact-head CI and strict import semantics

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Source checkpoint before this change: `a1f467a9636624372ad7fec5343dd430c04ecd10`. GitHub Actions run [51169568624](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51169568624) passed Android Kotlin compilation + JVM unit tests and backend type-check/build/tests, Worker tests, SQL idempotency check and HTTP smoke tests. CircleCI Android and backend were both success for that SHA.
- Follow-up safety change: `f5ed607367572d06cd7c4e14ebef55c7049e7f2b` changes `app/src/main/java/com/minis/aiautomationhub/script/ScriptTransfer.kt` to reject the whole import if any entry is malformed, rather than silently dropping broken records and reporting a successful partial import. Tests updated in `app/src/test/java/com/minis/aiautomationhub/script/ScriptTransferTest.kt`; malformed object and non-object entries must now fail the entire document.
- Current source branch head: `aad72ce6c789bc50f8fe3d66447b31c0f5296e71`. Exact-head GitHub Actions run [51170549709](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51170549709) was queued when this checkpoint was written; CircleCI backend passed and Android was pending. Do not claim the follow-up change is green until exact-head GitHub Actions and CircleCI Android finish.
- No APK packaging, device testing, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open.
- Rationale: all-or-nothing import prevents silent data loss and matches the UI promise that import is validated before user-confirmed persistence. SharedPreferences remains non-transactional across process death/disk failures; migration to Room/recoverable journal remains open.
- Whole-product readiness remains 37% until broader end-to-end criteria are met. Continue with exact-head CI, then graph gesture integration and durable storage work.


## Checkpoint 2026-12-22 — import fail-closed UX follow-up

- Source branch head: `9f0ba4278a7f9e970240fa14725160203a5c43f8`.
- Source commit `f5ed607367572d06cd7c4e14ebef55c7049e7f2b` and test commit `aad72ce6c789bc50f8fe3d66447b31c0f5296e71` make `ScriptTransfer.parse` reject the entire document when any entry is malformed, replacing silent partial import. Tests in `ScriptTransferTest.kt` now assert all-or-nothing handling.
- Follow-up commit `9f0ba4278a7f9e970240fa14725160203a5c43f8` updates `SettingsScreen.kt`: import preview now also blocks blank script names before the user can confirm, instead of allowing the repository to reject the batch later with a generic save error.
- Exact-head GitHub Actions run for `aad72ce6...` was still compiling Android at last poll; backend passed. CircleCI backend passed and Android remained pending. The newer `9f0ba427...` commit had not yet appeared in the Actions run list at checkpoint time. CI for `9f0ba427...` is therefore UNVERIFIED and must be polled before further claims.
- Preceding SHA `a1f467a9636624372ad7fec5343dd430c04ecd10` has confirmed green GitHub Actions and CircleCI checks, but does not include these later import-safety/UI changes.
- No APK packaging, physical-device testing, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 stays draft/open.
- Whole-product readiness remains 37%; SharedPreferences crash-safe transaction work, UI integration tests, graph gesture end-to-end coverage, and remaining plan are not complete.


## Checkpoint 2026-12-22 — graph continuation regression coverage

- Source branch latest commit: `fea0f6ca8bf24dff59c085c174d17c100f6600fe`.
- Import safety commits in this sequence: `f5ed607367572d06cd7c4e14ebef55c7049e7f2b` rejects the whole document if any script entry is malformed; `aad72ce6c789bc50f8fe3d66447b31c0f5296e71` updates tests for all-or-nothing behavior; `9f0ba4278a7f9e970240fa14725160203a5c43f8` blocks blank script names in the import preview.
- Graph regression tests added in `app/src/test/java/com/minis/aiautomationhub/script/ScriptGraphEngineConsistencyTest.kt` at `fea0f6ca...`: both Condition branch leaves must connect to the next sibling; Loop and Foreach body leaves must return to their parent, and the parent `done` port must connect to the next sibling.
- These changes target known data-loss/UX ambiguity and missing graph-continuation coverage without rewriting the existing editor architecture.
- Exact-head GitHub Actions for `9f0ba427...` was still in progress at last poll (backend and Android jobs running); CircleCI backend was success, Android pending. CI for newer `fea0f6ca...` had not appeared in the Actions run list at checkpoint time. The only fully confirmed green source SHA remains `a1f467a9636624372ad7fec5343dd430c04ecd10`; all newer changes are pending exact-head validation.
- No APK packaging, physical device test, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 stays open/draft.
- Whole-product readiness remains 37%. SharedPreferences is still not crash-safe transactional storage; full gesture-level UI tests and the remaining plan are open.


## Checkpoint 2026-12-22 — graph regression tests queued for exact-head CI

- Current source branch head: `fea0f6ca8bf24dff59c085c174d17c100f6600fe`.
- Added two tests in `ScriptGraphEngineConsistencyTest.kt`: Condition TRUE/FALSE branch leaves both connect to the next sibling; Loop/Foreach body leaves return to their parent and the parent `done` edge reaches the next sibling.
- Exact-head GitHub Actions run [51170963336](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51170963336) is in progress. Backend type-check/build/tests and Worker/SQL checks have passed; HTTP smoke checks are running. Android job is installing the SDK; Kotlin compile/unit tests have not started yet. CircleCI backend is green and Android remains pending.
- Earlier source SHA `a1f467a9636624372ad7fec5343dd430c04ecd10` is the last fully confirmed green source SHA. No claim of green status is made for `fea0f6ca...` until exact-head Android CI and CircleCI finish.
- Latest implementation also includes all-or-nothing malformed-import rejection and import-preview blocking for blank script names.
- No APK packaging, physical device testing, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open.
- Readiness remains 37%; next engineering block after CI is durable storage/import recovery, then UI-level graph gesture tests. The full 13-step plan remains unchanged.

## Continuation checkpoint — remote deletion batch regression coverage (2026-12-23)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Source HEAD: `fdbaa1d4f50e0a2be6b37a05f7624077824939e4` (commit: [test: cover atomic remote deletion batch semantics](https://github.com/turunovmk-svg/ai-automation-hub/commit/fdbaa1d4f50e0a2be6b37a05f7624077824939e4)).
- Changed only the existing test file `app/src/test/java/com/minis/aiautomationhub/script/ScriptRepositoryBatchPersistenceTest.kt`; no duplicate test/report files were created.
- Added four regression cases for `ScriptRepository.applyRemoteDeletionsAtomically`: invalid ID rejects the batch before mutation; a conflict with a newer local version rejects the whole batch without deleting earlier entries; a stale remote deletion preserves a newer local tombstone; and a successful remote batch removes scripts and matching tombstones together.
- Prior source SHA `fea0f6ca8bf24dff59c085c174d17c100f6600fe` passed GitHub Actions run [51170963336](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51170963336): Android Kotlin compile/JVM unit tests and backend type-check/build/tests/Worker/SQL/HTTP checks all succeeded. This prior green run does **not** validate the new tests.
- After commit `fdbaa1d4...`, GitHub Actions run lookup returned no exact-head run and the combined-status endpoint returned no statuses. Treat the new test commit as **CI unverified**, not green. This may mean the API-created commit did not trigger a workflow; do not claim tests ran.
- Static review of the four assertions against the current implementation indicates the expected behavior matches the batch preflight and single-editor write path. This is not a substitute for execution.
- PR #23 remains open/draft/unmerged. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No merge, APK packaging, device test, deployment or release.
- Storage still uses SharedPreferences; the tests strengthen behavior coverage but do not provide process-death/disk-failure proof or complete a Room/recoverable-journal migration. Backend authorization/owner-scoping blocker [Issue #24](https://github.com/turunovmk-svg/ai-automation-hub/issues/24) remains open.

### План следующих действий

1. Restore exact-head CI evidence for `fdbaa1d4...`; if workflow dispatch cannot be triggered through the connected GitHub integration, report that limitation rather than claim success.
2. Finish graph gesture integration tests: one persistence per completed gesture, cancellation, two-finger pan/zoom, save/reopen, and nested branch/Loop/Foreach edges.
3. Complete storage durability design and tests: mixed overwrite=false, tombstones, failed commits, process-death recovery and disk failures; decide Room transaction vs recoverable journal before implementation.
4. Finish editor/preflight end-to-end and accessibility checks: nested traversal, refresh after edits, warning/error launch gate, script switching, collisions, save failures, touch targets, font scaling and truthful execution display.
5. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation.
6. Continue URL/SSRF audit for DNS rebinding, redirect parity, WebView subresources, managed proxy boundaries and external-browser TOCTOU.
7. Audit sensitive-header/secret lifecycle across editor, import/export, sync, runtime, checkpoints, history, providers and logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker provenance and route contract; implement owner-scoped authorization and negative tests for missing/wrong credentials and cross-owner access. Keep deployment blocked.
10. Complete safe backup/restore preview, run notifications and secret-use inventory/rotation.
11. Continue managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file by file; maintain `PROJECT_INDEX.md` and this ledger as canonical navigation/status, with exact SHA and test evidence.
13. After automated gates pass, request separate approval for remote APK packaging and separate device validation. Never merge/deploy/release without explicit approval.

## Continuation checkpoint — graph coordinate hardening + deletion regression coverage (2026-12-22)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Current source HEAD: `14a9e7ff01eb2650081834d7aac49e1b03f00919`.
- Recent source commits, in order:
  - `fdbaa1d4f50e0a2be6b37a05f7624077824939e4`: four remote-deletion batch regression tests.
  - `d0110cbd1510be9cafeee0b93896c4deae1b4661`: two more cases for invalid remote-deletion versions and failed SharedPreferences commit.
  - `19db464db138d0824c84126c8a04b11ef316b615`: reject non-finite drag inputs and invalid coordinate scales; add regression tests.
  - `80cf8dc5f7071b91be32f2cae35806938fa2653e`: ignore non-finite saved graph positions and fall back to generated coordinates; add nested-layout regression test.
  - `14a9e7ff01eb2650081834d7aac49e1b03f00919`: test NaN scale and infinite drag delta rejection.
- This work hardens graph layout against persisted NaN/Infinity corrupting Compose offsets or propagating to nested nodes. It also expands all-or-nothing remote deletion coverage for invalid IDs/versions, local version conflicts, newer tombstones, successful batches, and failed commits.
- CI evidence:
  - GitHub Actions run [51171863692](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51171863692) passed both Android compile/JVM tests and backend tests on `fdbaa1d4...`; it does not cover the later graph-coordinate code/tests.
  - CircleCI backend tests passed on current source head `14a9e7ff...`.
  - CircleCI Android status on current head is still pending. Earlier CircleCI Android failed on `fdbaa1d4...` while backend passed; failure details were not accessible through the current GitHub integration. Do not label current Android changes green until exact-head test results are available.
  - The latest graph changes were made with Git tree/commit APIs and then advanced to `14a9e7ff...` through the Contents API; no GitHub Actions run is currently listed for the latest SHA. Exact-head CI remains unverified.
- No APK packaging, device test, merge, deployment or release. `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged.
- SharedPreferences remains the script store; no Room/recoverable-journal migration yet. Backend per-owner authorization issue #24 remains unresolved.
- Overall product readiness remains 37% until these changes pass exact-head CI and broader end-to-end gates; do not count test additions alone as a product milestone.

### План следующих действий

1. Resolve the CircleCI Android status for `14a9e7ff...` and diagnose the prior Android failure on `fdbaa1d4...`; obtain exact-head GitHub Actions evidence where possible.
2. If any new graph or deletion regression test fails, correct the implementation/test mismatch and rerun the gate before moving forward.
3. Complete graph drag integration tests: one persistence per completed gesture, cancellation, two-finger pan/zoom, refreshed closures, save/reopen, nested branch/Loop/Foreach connections.
4. Complete storage durability design/tests: overwrite=false, tombstones, failed commits, process-death recovery and disk failures; decide Room transaction vs recoverable journal before implementation.
5. Finish editor/preflight end-to-end and accessibility: nested traversal, refresh after edits, warning/error launch gate, script switching, collisions, save failures, touch targets, font scaling and truthful execution display.
6. Implement explain-and-fix with exact step/cause, minimal diff preview and explicit confirmation before applying.
7. Continue URL/SSRF audit: DNS rebinding, redirects, WebView subresources, managed proxy boundary and external-browser TOCTOU.
8. Audit secret/header lifecycle across editor, import/export, sync, runtime, checkpoints, history, providers and logs.
9. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
10. Resolve backend Worker provenance/API contract and implement owner-scoped authorization with missing/wrong-token and cross-owner negative tests. Keep deployment blocked.
11. Complete safe backup/restore preview, run notifications and secret-use inventory/rotation.
12. Continue managed AI browser isolation/session lifecycle and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
13. Reconcile PRs #15–#21 file by file; keep `PROJECT_INDEX.md` and this ledger as canonical navigation/status with exact SHA/test evidence.
14. After automated gates pass, request separate approval for remote APK packaging and device validation. Never merge/deploy/release without explicit approval.


## Continuation checkpoint — script identity validation and exact-head CI gap (2026-12-22)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Current source HEAD: `1d467e6da6c3300ec7593a84ca857c7a835f0c23`.
- Implementation commit: `5ce56599b791f53f983eb8c9b58c082c8aa3d7b5` — centralizes the existing ID rule in `isValidScriptId` and applies it consistently to single-script save/lookup, local deletion, single remote deletion, batch remote deletion, and tombstone advance/clear. The rule is aligned with the pre-existing batch validation regex; no ID format was invented.
- Compatibility follow-up commit `1d467e6da6c3300ec7593a84ca857c7a835f0c23` retains the repository's pre-existing tombstone minimum-version normalization semantics while keeping the ID validation fix. This follow-up is also not yet CI-verified.
- Tests added to `app/src/test/java/com/minis/aiautomationhub/script/ScriptRepositoryBatchPersistenceTest.kt`: invalid IDs rejected by save/lookup; single remote deletion rejects invalid identity and version without mutation; local deletion rejects malformed IDs without changing valid scripts.
- Read-back verified both changed source files and their blob SHAs: `ScriptRepository.kt` blob `a5720de0b0dba31f415f089e858d9d1d039dfa30`; test blob `c44117f7f798046358c1bcd60cf81bbccec2df82`.
- Exact-head CI is **UNVERIFIED**. GitHub Actions run [51172634385](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51172634385) completed successfully on previous SHA `14a9e7ff01eb2650081834d7aac49e1b03f00919`, not on `baa5a6da...`. The connected GitHub API exposes read operations and rerun-existing-jobs, but no workflow-dispatch write action; API-created commits have not generated a new Actions run. Do not label the new tests green. Workflow `.github/workflows/build-apk.yml` does declare `workflow_dispatch`; use an authorized UI/manual dispatch only if needed and available without incurring an unapproved paid cost.
- The change is a validation consistency fix, not a storage durability milestone. `ScriptRepository` still uses SharedPreferences; process-death/disk-failure durability remains open. Do not increase overall product readiness based on authored tests before exact-head validation.
- `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. No APK packaging, device testing, deployment, merge or release.

### План следующих действий

1. Obtain exact-head CI for `baa5a6da...` using the declared `workflow_dispatch` path if authorized/available; otherwise keep the CI gap explicit and avoid further unverified code stacking.
2. Inspect and test graph gesture integration: one persistence per completed drag, cancel rollback, scale/density conversion, two-pointer pan/zoom, refreshed closures, saved/reopened positions, and nested branch/Loop/Foreach edges.
3. Choose and implement a bounded storage durability approach (Room transaction or recoverable journal) with tests for overwrite=false, tombstones, failed commits, process death and disk failures; do not call SharedPreferences writes crash-safe without evidence.
4. Complete editor/preflight integration and accessibility checks: nested traversal, edit refresh, warning/error launch gate, script switching, import collisions, save failures, touch targets, font scaling and truthful execution-state display.
5. Implement explain-and-fix with exact failing step/cause, minimal diff preview and explicit apply confirmation.
6. Continue URL/SSRF review: DNS rebinding, redirect parity, WebView subresources, managed-proxy boundary and external-browser TOCTOU.
7. Audit sensitive-header/secret lifecycle across editor, import/export, sync, runtime, checkpoints, history, providers and logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker provenance/API contracts; verify owner-scoped authorization and negative tests for missing/wrong credentials and cross-owner access. Keep deployment blocked.
10. Complete safe backup/restore preview, run notifications, secret-use inventory and rotation.
11. Continue managed AI browser profile isolation and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file by file; preserve the single canonical index and ledger with exact source SHA/test evidence.
13. After automated gates pass, request separate approval for remote APK packaging and device validation. Never merge/deploy/release without explicit approval.


## CI policy clarification — 2026-12-22

- **Authoritative CI for this project: GitHub Actions only.** Use the existing workflow `.github/workflows/build-apk.yml` to run backend checks and Android compile/JVM tests. This workflow intentionally does not package an APK.
- **CircleCI is legacy/duplicated configuration**, not a required verification source. Do not query CircleCI status, use CircleCI as a gate, or spend time/credits diagnosing its duplicate job unless a concrete GitHub Actions limitation makes it necessary.
- The repository still contains `.circleci/config.yml`. This file alone does not prove CircleCI is currently running or that its project integration is disabled. Do not claim it has been disabled from this repository-only change. If its duplicate checks keep appearing, disable the project/pipeline in CircleCI settings or remove the integration separately; do not make CircleCI a second source of truth.
- Current source HEAD at policy update: `1d467e6da6c3300ec7593a84ca857c7a835f0c23`. GitHub Actions run `51173704113`: backend job succeeded; Android job was still in progress when recorded. The subsequent source commit for script-ID validation still needs its own run result before the code is called verified.
- No APK packaging, device tests, merge, deployment or release authorized.


## Continuation checkpoint — exact-head GitHub Actions green + progress-calibration (2026-12-22)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Exact source HEAD: `1d467e6da6c3300ec7593a84ca857c7a835f0c23`.
- GitHub Actions run [51173704113](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51173704113) is now **green on the exact HEAD**: backend type-check/build/tests, Worker tests, SQL atomicity and HTTP smoke checks passed; Android Kotlin compile and JVM unit tests passed. Workflow intentionally does not package an APK.
- This verifies the recent script-ID validation/tombstone compatibility change plus the accumulated changes on this branch as covered by this workflow. It does not prove UI end-to-end behavior, device runtime behavior, crash-safe persistence, APK packaging, or production deployment.
- Overall product readiness remains **37%**. This is intentionally unchanged: the latest verified work is a correctness/test milestone, not a complete user-visible feature. Previous reports were too focused on incremental code changes and not explicit enough about the gap between verified code and complete product capabilities.
- Progress-report rule going forward: track completed user-visible capability milestones separately from engineering/verification activity. Do not increase overall readiness merely because tests were added or CI passed. For each milestone, record scope, acceptance criteria, exact commit/run, remaining blockers, and a clear pass/partial/fail status. Recalibrate the percentage only after reviewing the full requirements ledger against this rule; do not invent precision.
- Process correction: prioritize end-to-end vertical slices with visible outcomes over serial isolated test additions. First finish graph gesture behavior as one bounded milestone, then durable storage design/implementation, then editor/preflight integration. Do not start parallel speculative features while a current gate is unresolved.
- No APK packaging, device test, merge, deployment or release. Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. GitHub Actions only is authoritative CI; do not use CircleCI.
- Remaining full-product estimate remains **6–12 weeks / 160–280 engineering hours**; nearest editor/import/backend-contract milestone estimate **2–5 working days**, conditional on no major blocker. Estimates are planning ranges, not guarantees.

### План следующих действий

1. Begin graph gesture milestone by inspecting the current graph composable, drag policy, persistence callbacks, and existing tests on exact HEAD. Add only tests matching actual behavior and avoid guessed APIs.
2. Complete and verify drag lifecycle: one persistence per completed drag, cancel rollback, px/dp conversion, multi-pointer pan/zoom, refreshed callbacks, save/reopen, nested branch/Loop/Foreach edges.
3. Design storage durability before coding: compare Room transaction vs recoverable journal against current SharedPreferences schema and sync/tombstone semantics; choose one bounded migration and test failed writes/restart recovery.
4. Complete editor/preflight vertical slice: edit→refresh→validate→launch gate→truthful execution state, including import collisions and save failures.
5. Implement explain-and-fix with exact failing step/cause, minimal diff preview and explicit confirmation.
6. Continue URL/SSRF audit: DNS rebinding, redirects, WebView subresources, proxy boundary and external-browser TOCTOU.
7. Audit sensitive-header/secret lifecycle across editor, import/export, sync, runtime, checkpoints, history, providers and logs.
8. Test cancellation, Worker stop, process death/recovery, lock expiry, duplicate runs, reboot and background secret access.
9. Resolve backend Worker provenance/API contract; verify owner-scoped auth with missing/wrong credential and cross-owner negative tests. Keep deployment blocked.
10. Finish safe backup/restore preview, run notifications and secret-use inventory/rotation.
11. Continue managed AI browser profile isolation and plan-act-observe-verify-recover; validate Telegram Saved Messages search/dedupe/auth and X/TikTok API/auth contracts.
12. Reconcile PRs #15–#21 file by file; keep this ledger and `PROJECT_INDEX.md` as the only canonical status/navigation sources.
13. After automated gates pass, ask separately for approval for remote APK packaging and separate device validation. Never merge/deploy/release without explicit approval.


## Graph milestone continuation — repository reload regression test (2026-12-22)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Source HEAD advanced to `f4d10fb2f2809cb9a31148a8a42e3d1b20781e34`.
- Changed only `app/src/test/java/com/minis/aiautomationhub/script/ScriptRepositoryBatchPersistenceTest.kt` (blob `e5e23b87ad250a0cd077f1e00c12c4cc1e9563ee`).
- Added regression test `dragged graph positions survive repository reload`: verifies px→dp/scale conversion using the production policy, persists the moved node layout via ScriptRepository, reconstructs the repository against the same SharedPreferences, and asserts the moved position survives while an unrelated node remains unchanged.
- Read-back confirmed the test is present. GitHub Actions has **not** created a run for this exact commit through the connected integration (both push and pull_request run lookups returned empty). Therefore this test is **UNVERIFIED** until an authorized GitHub Actions run includes this exact SHA. Do not stack more source changes before resolving this gate.
- This is meaningful persistence regression coverage but not proof of a Compose gesture end-to-end test. Actual pointer-level gesture integration, cancel rollback, two-pointer transform behavior and UI save/reopen remain open.
- Overall product readiness stays **37%**: this is an added test, not a completed user-visible milestone. Full estimate remains **6–12 weeks / 160–280 engineering hours**; nearest bounded editor/import/backend-contract milestone remains **2–5 working days**, subject to blockers.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. No APK packaging, device testing, merge, deployment or release. GitHub Actions only; no CircleCI.

### План следующих действий

1. Obtain an exact-head GitHub Actions run for `f4d10fb2f2809cb9a31148a8a42e3d1b20781e34`; if the connected API cannot dispatch a run, state the limitation and use only an authorized, cost-aware route.
2. If the test fails, fix the implementation/test mismatch before further work; if it passes, record the run ID and exact covered SHA.
3. Finish the graph milestone: test actual drag completion saves once, cancel rolls back, scale/density conversion is consistent, two-pointer pan/zoom does not corrupt node drag, callbacks refresh after edits, and nested branch/Loop/Foreach layouts remain correct.
4. Design durable storage (Room transaction vs recoverable journal) before implementing a migration; cover failed writes and restart recovery.
5. Finish editor/preflight end-to-end and accessibility checks, then explain-and-fix with a minimal diff and explicit confirmation.
6. Continue URL/SSRF, secret/header lifecycle, worker cancellation/recovery, backend ownership/auth, backups/notifications, managed AI browser, Telegram and X/TikTok contracts.
7. Reconcile PRs #15–#21 and keep this ledger plus `PROJECT_INDEX.md` as the sole canonical project map/status.
8. After automated gates pass, request separate approval for remote APK packaging and device validation. Never merge/deploy/release without explicit approval.


### Android test compile failure and targeted correction — 2026-12-22

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Failed source commit: `f4d10fb2f2809cb9a31148a8a42e3d1b20781e34`; GitHub Actions run `51174483699`.
- Evidence: backend job passed; Android job failed at `ScriptRepositoryBatchPersistenceTest.kt:310` with Kotlin error “Smart cast to 'Map<String, NodePosition>' is impossible” for `initial.layout`. Android main-source Kotlin compilation completed; unit-test Kotlin compilation did not.
- Fix commit: `f81668a8709c9ca4847ab1e41bccc47ed7660e37`. The test now captures `requireNotNull(initial.layout)` once as `initialLayout` and uses it for the start position and updated map. Change verified by fetching the committed file and reviewing the commit diff.
- CI status for fix commit: **IN PROGRESS**. GitHub Actions run `51175224832` (run #859, event `pull_request`) is now running both `backend` and `android` jobs for head `f81668a8709c9ca4847ab1e41bccc47ed7660e37`. Last observed: both jobs in progress; Android compile/unit-test step in progress. Do not claim the fix passes until the run completes successfully.
- No other source changes are being stacked before this verification. Main remains unchanged; PR #23 remains open/draft/unmerged. GitHub Actions only; no CircleCI, APK packaging, device tests, merge, deployment or release.
- Product readiness remains **37%**. Full-product estimate remains **6–12 weeks / 160–280 engineering hours**; nearest bounded milestone **2–5 working days**, contingent on CI and scope.

### План следующих действий

1. Obtain and inspect GitHub Actions results for `f81668a8709c9ca4847ab1e41bccc47ed7660e37`. If no run appears, document the connector/trigger limitation and do not mark the test verified.
2. If CI passes, continue the graph gesture milestone with actual Compose interaction coverage: save once per completed drag, rollback on cancellation, px/dp and scale correctness, two-pointer pan/zoom, refreshed callbacks, and nested Branch/Loop/Foreach layouts.
3. If CI fails, inspect the exact failing log and fix the smallest root cause before adding any more source changes.
4. Continue storage durability, editor/preflight and accessibility, explain-and-fix, URL/SSRF, secret/header lifecycle, worker cancellation/recovery, backend ownership/auth, backup/notifications, managed AI browser, Telegram and X/TikTok.
5. Reconcile PRs #15–#21; keep `PROJECT_INDEX.md` and this ledger as the canonical navigation/status source.
6. After automated gates pass, request separate approval for remote APK packaging and device validation. No merge/deployment/release without explicit approval.


### User-visible graph viewport controls + prior CI resolution — 2026-12-22

- The previous fix commit `f81668a8709c9ca4847ab1e41bccc47ed7660e37` passed GitHub Actions run `51175224832` (run #859): both `backend` and `android` jobs completed successfully. This verifies the nullable-layout test fix at that exact SHA only.
- To move beyond test-only work, added user-visible graph viewport controls in `app/src/main/java/com/minis/aiautomationhub/ui/GraphEditor.kt`, commit `f728193ea7cea061f8d24b90fad9d851a533ac41`:
  - zoom out / zoom in controls, bounded to the existing 0.4x–2.5x range;
  - visible zoom percentage;
  - one-tap reset of zoom and pan;
  - 48dp touch targets and accessibility descriptions in Russian.
- The commit diff and file readback were inspected. Exact-head GitHub Actions for `f728193ea7cea061f8d24b90fad9d851a533ac41` has **not yet appeared** in the connected run lookup; the UI feature is therefore committed but **not CI-verified**. Do not represent it as passing.
- Overall product readiness is updated conservatively to **38%** to reflect a small, user-visible editor improvement; this is not completion of the full graph milestone. Full product estimate remains **6–12 weeks / 160–280 engineering hours**; next bounded milestone remains **2–5 working days**, subject to the current CI run and further graph behavior work.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. GitHub Actions is the only authoritative CI. No APK packaging, device testing, merge, deployment or release.

### План следующих действий

1. Obtain GitHub Actions results for `f728193ea7cea061f8d24b90fad9d851a533ac41`. If no run appears, identify the available authorized trigger route; do not use CircleCI or claim success.
2. Continue the graph viewport/editor vertical slice: test on-canvas zoom/reset interaction, drag completion persistence and cancellation, scale/density conversion, two-pointer pan/zoom, and ensure controls don't block node interactions.
3. Finish nested Branch/Loop/Foreach layout behavior and editor save/reopen user flow.
4. Choose and implement durable storage (Room transaction or recoverable journal), then cover failed writes and process restart.
5. Finish editor/preflight E2E and accessibility; add explain-and-fix with minimal diff and explicit confirmation.
6. Continue URL/SSRF, secret/header lifecycle, Worker cancellation/recovery, backend ownership/auth, backup/restore and notifications, managed AI browser, Telegram and X/TikTok.
7. Reconcile PRs #15–#21 and keep `PROJECT_INDEX.md` plus this ledger canonical.
8. After automated gates pass, request separate approval for remote APK packaging/device validation. No merge/deployment/release without explicit approval.


### Graph editor usability vertical slice — viewport zoom, reset and centering

- User feedback on 2026-12-22: prioritize implementation of user-visible functionality over checking each micro-change. Workflow adjusted to batch verification after meaningful feature slices.
- Confirmed passing baseline: GitHub Actions run `51175224832` (#859), both `backend` and `android` jobs succeeded on `f81668a8709c9ca4847ab1e41bccc47ed7660e37`.
- Graph editor feature commits:
  - `f728193ea7cea061f8d24b90fad9d851a533ac41`: zoom in/out, zoom percentage, reset pan/zoom, 48dp hit targets, Russian accessibility descriptions.
  - `dc3570ae1a4961570ee6192ab1c19c6343007ff7`: adds one-tap **center graph** action. It computes the node bounds from the current layout and adjusts viewport pan to center them, without changing zoom.
- Latest source file read back from GitHub: `GraphEditor.kt` blob `1f181464e51830f82f2022c37445dd714a0f19ae`. The root viewport now uses `BoxWithConstraints` to calculate centering from available width/height.
- Run #862 (`51176179754`) for commit `f728193...` last observed with backend successful and Android job still in progress; no failure reported, but not completed. No exact-head run found yet for `dc3570a...`. These new viewport changes remain **unverified by CI**.
- Current product readiness: **38%** (small but concrete editor usability improvements; graph milestone not yet complete). Full completion estimate remains **6–12 weeks / 160–280 engineering hours**; next major milestone **2–5 working days**.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. GitHub Actions only. No APK packaging, device test, merge, deployment or release.

### План следующих действий

1. Bundle verification of the viewport feature slice: obtain status of run `51176179754` and locate/obtain an authorized GitHub Actions run for latest commit `dc3570ae1a4961570ee6192ab1c19c6343007ff7`. Do not claim pass without exact-head evidence.
2. Continue the graph editor vertical slice: confirm center/zoom/reset don't intercept node taps or drag; finish save-once-per-drag, cancel rollback, px/dp conversion, pan/zoom and nested Branch/Loop/Foreach; ensure saved positions survive reopen.
3. Choose and implement durable persistence (Room transaction or recoverable journal) rather than claiming SharedPreferences is crash-safe.
4. Complete editor/preflight flow and accessibility, then explain-and-fix with minimal diff and explicit confirmation.
5. Complete URL/SSRF defenses; secret/header lifecycle; Worker cancellation, process death/recovery and locks; backend Worker provenance/auth/ownership; backup/restore and notifications.
6. Implement managed AI browser profile isolation and plan-act-observe-verify-recover; Telegram Saved Messages search/dedupe; X/TikTok auth/API contracts.
7. Reconcile PRs #15–#21; keep this ledger and `PROJECT_INDEX.md` canonical.
8. After automated gates pass, ask separately for approval for remote APK packaging/device validation. Never merge/deploy/release without explicit approval.


## Latest graph editor checkpoint — Kotlin scope failure diagnosed and fixed (2026-12-22)

- Source branch: `fix/p0-main-kotlin-compile-2026-12-22`.
- Previous source commit: `dc3570ae1a4961570ee6192ab1c19c6343007ff7`. GitHub Actions run [51176416287](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51176416287) (#864) completed: backend passed; Android compile failed in `GraphEditor.kt` at lines 251–252 because `maxWidth` and `maxHeight` from `BoxWithConstraintsScope` were referenced inside the clickable lambda's implicit receiver scope.
- Root cause confirmed from the exact Android job log (job `158059266923`): `'val maxWidth: Dp' can't be called in this context by implicit receiver`; same for `maxHeight`. This was a Kotlin scope/receiver issue in the new center-graph action, not an SDK or test fixture failure.
- Fix committed to the source branch as `761b16ec9f637a6647ea6a20a2dbde2edb32f7e0`: capture `maxWidth.value` and `maxHeight.value` inside the `BoxWithConstraints` content scope before entering the click callback, then use the captured viewport dimensions in the centering calculation.
- PR #23 head is confirmed updated to `761b16ec9f637a6647ea6a20a2dbde2edb32f7e0`; the new exact-head GitHub Actions run had not appeared at the time of this update. Fix is **committed, not yet CI-verified**. Do not claim success until the new run completes.
- The prior exact run also confirmed backend checks pass, but the Android compile failed before JVM tests could execute. No APK packaging or device testing occurred.
- User reiterated that product development must prioritize usable features; verification should be batched after coherent functionality slices rather than repeated after every micro-change. Keep this process, but do not stack changes while a relevant exact-head verification is actively running.
- Product readiness remains **38%**; the viewport usability slice is not yet complete. Remaining estimate: **6–12 weeks / 160–280 engineering hours** for the full product; next bounded graph/editor milestone **2–5 working days**, subject to the compile fix and interaction/persistence work.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains draft/open/unmerged. No APK packaging, device test, merge, deployment or release.

### План следующих действий

1. Check for the exact-head GitHub Actions run for `761b16ec9f637a6647ea6a20a2dbde2edb32f7e0`; inspect logs if Android still fails and fix the root cause immediately.
2. Complete the graph editor functionality slice: verify two-pointer pan/zoom, zoom/reset/center controls, node selection/drag interaction, save-once-at-drag-end, cancellation rollback, px/dp/scale conversion, and save/reopen behavior for nested Branch/Loop/Foreach nodes.
3. Keep the next implementation focused on actual editor/runtime usability and durable persistence (Room transaction or recoverable journal); don't add test-only commits as a substitute for user-visible functionality.
4. Complete editor/preflight validation, accessible touch targets/font scaling, and safe explain-and-fix with minimal diff plus explicit apply confirmation.
5. Continue URL/SSRF and WebView subresource review; complete secret/header lifecycle across editor/import-export/sync/runtime/history/logging.
6. Verify Worker cancellation, process death/recovery, lock expiry, duplicate runs and post-reboot secret access.
7. Resolve backend Worker provenance and owner-scoped authorization before any deployment; reconcile the two Worker project paths and track Issue #24.
8. Implement managed AI browser profile/session isolation and plan-act-observe-verify-recover; complete Telegram search/save-to-Saved-Messages/dedupe and X/TikTok auth/API contracts.
9. Reconcile PRs #15–#21 by individual file-level evidence, never wholesale merge divergent snapshots; keep this ledger and `PROJECT_INDEX.md` canonical.
10. Only after source and automated gates pass, request separate approval for remote APK packaging and device validation. Never merge, deploy or release without explicit approval.


## Graph editor viewport interaction slice — single-finger pan and fit-to-screen (2026-12-22)

- The previous compile issue is resolved: exact-head GitHub Actions run #866 (`51176986198`) passed both `backend` and `android` on source commit `761b16ec9f637a6647ea6a20a2dbde2edb32f7e0`. Android Kotlin compilation and JVM tests completed successfully.
- After that verification completed, a coherent user-visible editor slice was implemented on source branch `fix/p0-main-kotlin-compile-2026-12-22`:
  - `c42c405d4d8f39928437aa39ae0303c883ec6d8e`: one-finger drag pans the canvas when the gesture starts on empty space and passes touch slop; node body and output-port hit areas remain reserved for node selection/dragging. Existing two-finger pan/zoom remains available. Latest source blob `752a1d705a62ae6546f912a6ac8653408174c50e`.
  - `a521729aa50c39ee5fb0c7c2ce7189cfa704bb9f`: adds a dedicated fit-to-screen action. It computes a bounded scale and centers the graph node bounds while reserving room for viewport controls. Latest `GraphEditor.kt` blob `a5b26a45d0dcb43402280712d9aca99c01ff7d54`.
- The gesture handler uses `rememberUpdatedState` for the current layout/scale/pan so state updates do not restart an in-flight gesture. The fit action is distinct from center (center preserves zoom; fit-to-screen adjusts zoom).
- Exact-head GitHub Actions run #870 (`51177575872`) has been queued for `a521729...`; the new functionality is **committed but not yet CI-verified**. Do not claim the slice passes until this run finishes. No APK packaging or device testing has occurred.
- User explicitly requested larger coherent development tasks instead of stopping at every micro-change. Process: implement the whole viewport interaction slice first, then batch verification. Do not stack further source changes while run #870 is active.
- Overall product readiness remains **38%** until the complete editor slice is verified and persistence/reopen behavior is confirmed. Full-product estimate remains **6–12 weeks / 160–280 engineering hours**; nearest bounded graph/editor milestone **2–5 working days**.
- Main remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 remains open/draft/unmerged. GitHub Actions only; no APK packaging, device test, merge, deployment or release.

### План следующих действий

1. Obtain final status of run #870 (`51177575872`) for the exact current source head; inspect and fix any compile/runtime-test regression immediately.
2. Complete and verify graph editor behavior as one feature milestone: single-finger pan on empty canvas, two-finger pan/zoom, zoom buttons, center and fit-to-screen, reset, node taps/ports/drag, rollback on failed save/cancel, and nested Branch/Loop/Foreach layout persistence across reopening.
3. Implement crash-resilient persistence using a Room transaction or recoverable journal. Keep the current SharedPreferences limitations explicit until migration is implemented.
4. Complete editor/preflight validation, accessibility/font scaling, and explain-and-fix with minimal diff and explicit apply confirmation.
5. Continue URL/SSRF/WebView subresource defense; secret/header lifecycle; Worker cancellation, process-death recovery and lock expiry.
6. Resolve backend Worker provenance/auth/owner isolation and Issue #24 before deployment; implement managed AI browser profile isolation and plan-act-observe-verify-recover.
7. Complete Telegram search/save-to-Saved-Messages/dedupe and X/TikTok auth/API contracts.
8. Reconcile PRs #15–#21 file-by-file and maintain this ledger plus `PROJECT_INDEX.md` as the only canonical project index/status records.
9. Only after automated gates pass, request separate approval for remote APK packaging/device validation. Never merge, deploy or release without explicit approval.


## Diagnostic checkpoint — 2026-12-23 18:20 EET

### Source of truth and CI evidence
- Branch: `fix/p0-main-kotlin-compile-2026-12-22`
- Exact source HEAD: `0d68a3953a939f802d814bb52980a289e6a721a3`
- PR #23: open/draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.
- Exact-head GitHub Actions [run #997](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51369255499): **Android source compile + JVM tests PASS; backend checks/tests PASS**. No APK packaging.
- Run #988 on prior SHA failed the nested-condition resume regression test (388 tests, 1 failure). The subsequent branch update changed the Foreach-resume expectation to the correct fail-closed contract; run #997 on the newer exact SHA passed.
- Do not erase historical failures from the ledger; distinguish latest status from older failed attempts.

### Confirmed gaps / diagnostic findings
- Root `README.md` was missing although project instructions and the index described it as the first canonical entry point. It has now been restored.
- Current `PROJECT_INDEX.md` was stale: it named SHA `9d7e10b...` and said exact-head CI was not confirmed, despite newer source SHA `0d68a395...` and passing run #997. The index has now been synchronized.
- Runtime checkpointing still has an unavoidable exactly-once limitation across an abrupt process death after a remote side effect succeeds but before durable checkpoint commit. The engine must not promise exactly-once external delivery without destination-side idempotency.
- Foreach/Loop checkpoints do not persist the active iteration; resume within an incomplete loop must continue to fail closed until iteration-scoped state is implemented.
- Manually connected structured graph nodes (`Condition`, `Loop`, `Foreach`, `UserConfirmation`) are intentionally rejected by the flat graph interpreter; this remains a product gap, not a verified feature.
- Cloudflare production activation is blocked pending real shared D1 ID, matching Worker auth secret configuration outside chat, and verified cross-owner access tests.
- Repository root still contains legacy CI configuration directories/files (`.circleci/`, `.gitlab-ci.yml`) although GitHub Actions is the preferred gate. Do not delete them blindly; inventory active triggers and references before cleanup.
- A `llama-diagnostic/` root directory remains. Gradle settings must be treated as the authority for whether it is a separate build module; preserve the requirement that diagnostics stay in the main app.

### Readiness and estimate
- Overall completion remains **45%** (scope-based estimate; this diagnostic batch does not justify increasing it).
- Remaining work: **55%**.
- Planning estimate to a usable full product: **140–250 engineering hours, roughly 6–11 weeks**, subject to backend configuration, graph/runtime parity, device-only findings and integration API constraints.
- APK/device/release readiness remains **0%** until the agreed readiness gate and separate approval.


## Diagnostic remediation batch — 2026-12-23

### Confirmed source-safety fixes in this batch (verification pending)
- `backend/src/index.ts`: production requests to legacy `/workflows/test` and `/workflows/test/*` now fail closed with `WORKFLOW_TRIGGER_NOT_IMPLEMENTED` instead of returning fake success backed by module-local Maps. The route still works as a local simulation outside production. Regression tests cover POST trigger and GET status routes with production auth configuration present.
- `app/src/main/java/com/minis/aiautomationhub/ui/SecretsScreen.kt`: saving a secret catches Keystore/crypto/persistence exceptions and shows a safe UI error. It no longer lets a failed save crash the Compose click handler or falsely report success; input remains available for retry.
- Disabled the legacy `.circleci/config.yml` and `.gitlab-ci.yml` pipelines without deleting their files. CircleCI duplicated GitHub Actions; GitLab included APK packaging and a tag-triggered release job. GitHub Actions remains the sole intended gate.
- `AGENTS.md` now explicitly permits the agreed GitHub Actions source-only check (`:app:compileDebugKotlin :app:testDebugUnitTest` plus backend checks) while continuing to forbid APK packaging, device builds/tests, merge, deployment and release without separate approval. This resolves contradictory instructions that previously said no Android builds at all.
- The current diagnostic batch is **not verified** until the exact resulting branch SHA completes GitHub Actions. The last verified source-code baseline remains `0d68a3953a939f802d814bb52980a289e6a721a3`, run #997, both jobs passed.

### Remaining high-priority findings
1. The generic workflow API's `POST /workflows/:id/runs` currently executes synchronously in the request handler; Cloudflare Workflows binding is declared but the durable Workflow orchestration path is not proven. Add durable create/dispatch, retry/lease recovery and idempotency tests before claiming long-running production execution.
2. The legacy `/workflows/test` route's Maps are process-local and not durable; production use is now blocked until the real implementation exists.
3. Foreach/Loop checkpoints still lack iteration position and therefore must fail closed on resume; iteration-scoped durable state is required before resumable loops are supported.
4. A process crash after a remote side effect but before the checkpoint commit can still cause a replay. Exactly-once requires destination idempotency or a durable intent/outbox protocol.
5. `llama-diagnostic/` is excluded from the sole Gradle module but contains a separate application ID/build configuration. Keep it out of CI; audit and migrate any useful native diagnostic functionality into `:app` before considering removal.
6. Production Cloudflare activation remains blocked pending the actual shared D1 database ID, matching Worker `AUTH_SECRET` configuration outside chat, and verified authenticated cross-owner integration tests.

### Status/estimate (unchanged by documentation alone)
- Overall completion: **45%**; remaining **55%**.
- Estimated remaining work: **140–250 engineering hours / 6–11 weeks**.
- APK/device/release readiness: **0%** until source gates, security/configuration review, and separate approval for packaging/device validation.

### Current continuation — 2026-12-23, graph-resume safety

- Source branch remains `fix/p0-main-kotlin-compile-2026-12-22`; `main` must remain `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; PR #23 stays draft/open/unmerged.
- UI typography batch at `a32b8d377a93e08205859d69d1ffc71fc8d78bf2`: compact text and graph labels were made more legible, with `DesignSystemTypographyTest`. Exact-head CI run #1033 is queued; verify before treating it as passing.
- Found a substantive execution-safety gap: manual conditional graph checkpoints do not persist the evaluated condition result or selected branch. A resume could re-enter the graph and repeat external side effects or choose a different branch. Until path-aware checkpoints exist, conditional-graph resume now fails closed with `UNSAFE_CONDITIONAL_GRAPH_RESUME`; a regression test asserts no side effect is replayed. This deliberately favors safety over claiming unsupported resume behavior.
- Backend authorization/source drift remains a P0 deployment blocker under issue #24. No production configuration or deployment changed.
- No merge, release, APK packaging, or POCO M5 test.

#### Next ordered work
1. Verify exact-head GitHub Actions for the coherent graph-resume safety batch; fix failures before proceeding.
2. Implement path-aware conditional checkpoints (persist evaluated branch/continuation node, validate against workflow fingerprint, test cancellation and resume on both TRUE/FALSE paths, prove completed external actions are not replayed).
3. Add a bounded, iterative graph validator/traversal for deep workflows to avoid recursive stack overflow; preserve preflight-before-side-effects.
4. Reconcile backend auth source/deployment contract and implement authenticated owner-scoped access with negative cross-owner tests; no deployment until proven.
5. Finish typography/font assets and screen-level design consistency, then continue app/browser workflow functionality.

### 2026-12-23/24 — conditional graph checkpoint continuation

- Implemented path-aware continuation for the currently supported flat manual conditional graph: checkpoint program counter is now the chosen successor index, persisted only after the current node has completed and the TRUE/FALSE successor has been resolved. End-of-graph uses `stepIndex == steps.size`, allowing a safe resume with no remaining node.
- ScriptEngine and ScriptRunner accept the end sentinel but continue validating workflow fingerprint, known completed IDs, variables, and secret-derived variable metadata.
- Legacy conditional-graph checkpoints whose indexed node is already marked completed have ambiguous continuation semantics and fail closed with `UNSAFE_CONDITIONAL_GRAPH_RESUME`; no unsafe auto-replay.
- Added regression tests for resume at the selected TRUE successor without replaying a prior notification, and for legacy checkpoint rejection. This improves supported graph resume but does not claim exactly-once execution across a process crash between an external side effect and durable checkpoint commit.
- Manual conditional graph preflight rejects unreachable/orphan nodes before side effects. Resume tests cover both TRUE and FALSE successors. An empty condition branch no longer produces an ambiguous terminal sentinel; a crash before checkpoint cleanup fails closed. Exact-head CI is required before treating this as verified. `main` remains unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. PR #23 remains open/draft/unmerged; no deployment/release/APK/device testing.

### Short-deadline delivery focus — 2026-12-23

- User's stated deadline is 1–2 days. Prioritize shippable, testable source slices and avoid unnecessary build/commit churn. No false claim that the whole product can be completed in that window; focus on the highest-risk functional gaps.
- Conditional manual graph continuation now stores the selected successor index in the checkpoint; terminal continuation uses `stepIndex == steps.size`. Legacy ambiguous graph checkpoints fail closed. Regression tests cover selected TRUE path, no replay of prior side effect, and legacy rejection; terminal sentinel regression added in the next UI/engine batch.
- The graph canvas is being refined toward the graphite technical-sheet style with a subtle pan/zoom-aligned drafting grid. System fonts are still fallback SansSerif/Monospace; Archivo and IBM Plex Mono font files are not yet bundled.
- Backend source currently contains HS256 bearer-token validation against the configured `AUTH_SECRET`, verifies the subject against the D1 `users` table, requires persistent D1 for workflow API access, and passes `ownerId` to storage routes. Existing owner-isolation/auth tests cover missing, malformed, expired, wrong-key, unknown-user tokens and in-memory storage isolation. Issue #24 remains open until the deployed Worker source/config is reconciled and production security is independently verified; no deployment.
- Do not mark completion based on documentation or source presence alone. Exact-head Android compile/unit-test and backend CI are the gate for each cohesive batch.

### In-app Llama Diagnostic integration — 2026-12-23

- Native diagnostic Kotlin/JNI/C++ sources are integrated under the sole Android `:app` module; root Gradle settings continue to include only `:app`.
- Diagnostics screen opens a non-exported Llama Diagnostic activity in the same application. When the optional native library is absent, initialization reports an explicit unavailable state instead of crashing the host app.
- Native build is opt-in via `LLAMA_CPP_DIR` or `-Pllama.cpp.dir=/path/to/llama.cpp`; the native variant is limited to `arm64-v8a`. Default CI remains Kotlin compile/unit tests without APK packaging or fetching llama.cpp.
- Source integration is not proof of native inference readiness; an NDK/llama.cpp native build remains a release gate.


### Bundled typefaces — 2026-12-23

- Added Archivo variable font for the main interface and IBM Plex Mono Regular/Medium/Bold for technical labels, logs and metrics.
- Compose design-system text now defaults to Archivo; mono styles use the bundled IBM Plex Mono family. This removes device-dependent system-font fallback for the main visual hierarchy.
- Preserved upstream SIL Open Font License 1.1 notices under `docs/licenses/`. Font sources: Google Fonts repository; Archivo Project Authors and IBM Corp. / IBM Plex contributors.

### Llama Diagnostic state machine — 2026-12-23

- Added explicit loaded-model/context-ready/generating states and preconditions before inference; unload clears model/context state.
- Diagnostic log growth is bounded; cancellation remains available while a model is copied or tokens are generated.
- The operator screen exposes model/context/generation status and distinguishes primary actions from secondary controls. Native inference still depends on an optional compatible llama.cpp/NDK build.

### Model import safety hardening — 2026-12-23

- GGUF imports are restricted to app-private storage with canonical-path checks, size verification, valid GGUF magic, bounded storage estimates and a reserve-space guard during copy.
- Missing native runtime blocks expensive model copies; model loading stays on the existing serialized worker. The UI shows explicit model/context/generation state and enables cancellation only during cancellable operations.

### Filename regression follow-up — 2026-12-23

- Corrected the GGUF filename sanitizer to trim path-like dots without stripping the underscore used to replace unsafe characters.
- Expanded regression coverage for uppercase GGUF extensions and the 120-character bound with and without the GGUF suffix.

### Repository-backed screen refresh — 2026-12-23

- History refreshes scenario and execution records when the app returns to the foreground instead of keeping a stale snapshot.
- Schedules refreshes scenarios and re-evaluates legacy browser-dependent schedule cancellation after resume.
- Account refreshes authentication/session and scenario state after login/sync transitions.
- Browser refreshes the available automation list after scenarios are edited elsewhere.
- Removed an unused dashboard sparkline helper that grouped records by duration modulo 13 despite claiming to represent hourly activity; no misleading synthetic chart remains.

### Home dashboard activity feed — 2026-12-23

- Added a reusable, compact recent-executions feed to the home dashboard, driven by persisted execution records and real status/duration data.
- The feed links to the full journal and has an honest empty state before the first run.
- Removed the unused duration-modulo sparkline helper; no chart implies hourly activity that the underlying data cannot support.


### Regression correction — 2026-12-23

- Fixed whitespace-only and underscore-only GGUF names: they now resolve to the safe fallback `model.gguf` instead of producing meaningless filenames.
- Added explicit regression assertions for whitespace and traversal-shaped inputs. The prior exact-head run compiled Android successfully but exposed this single unit-test failure (429 passed, 1 failed); rerun the full required test gate on the corrected head.

### Home execution lifecycle and journal usability — 2026-12-23

- Home now tolerates the asynchronous registration boundary between the UI coroutine and ScriptRunner IO dispatcher: it waits for a running registration or a new persisted execution result before refreshing and clearing the live run state.
- The dashboard no longer offers scenarios that are already running or waiting for user confirmation as a fresh run; it presents a truthful unavailable state when all scenarios are busy.
- Journal filters persisted execution records into all, successful, and attention-needed groups. Empty filter results are distinguished from an actually empty journal.
- Regression tests cover scenario selection and journal filtering. Exact-head Android/backend CI is required before considering this batch verified.

### JWT lifetime and temporal-claim hardening — 2026-12-23

- Both workflow API and account Worker verifiers now reject tokens with an expiration beyond the supported 30-day session lifetime, future `nbf`/ `iat` claims beyond a 60-second clock-skew allowance, malformed temporal claims, or an issue time that permits an excessive lifetime.
- The account Worker exposes its verifier to direct unit tests; regression coverage checks accepted ordinary tokens and rejected future/overlong tokens.
- No deployment or secret changes were made. Exact-head GitHub Actions is required to validate the patch.


### Secret preflight integrity — 2026-12-23

- Runtime and scenario-detail preflight now exclude names reported by `AppSecrets.corruptedNames()`, not just secrets absent from the name index. A damaged Keystore entry therefore blocks the scenario before its first side effect instead of failing midway through execution.
- The UI and execution boundary use the same availability rule. If the runtime cannot inspect secret state, execution fails closed; the UI falls back to an empty available-name set so referenced credentials remain blocked.
- Added a regression test for corrupted-secret exclusion and safe name-only reporting. This batch is not verified until exact-head GitHub Actions completes.

## Verification checkpoint — 2026-12-24

- GitHub Actions run [#1097](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51444276453) completed successfully on exact source HEAD `55fcae4e617974d18ab462d7840fa50b8095305b`: Android Kotlin compilation/JVM unit tests and backend type-check/build/tests plus Wrangler local smoke tests. APK packaging was skipped. This verifies the existing GitHub branch, not the separate Antigravity-local commit.
- Antigravity reported a separate local backend commit `92cb3384bff4adc4a365bf8fde730bacb74beddf` on `fix/backend-d1-hardening-2026-12-23`, with six changed files and seven D1 SQLite integration/regression tests. A lookup by that SHA through GitHub returned no commit, so it is not published in this repository and its code/test claims are not independently verifiable from GitHub. No patch artifact has been supplied in the conversation. Do not represent this batch as integrated or CI-verified.
- Antigravity reported HTTP 403 from its remote session's git push proxy. No attempt to bypass that restriction was made. No production Cloudflare Worker/D1 validation was performed.
- Safety boundaries remain unchanged: PR #23 stays open/draft/unmerged; `main` stays at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; no release, deployment, APK packaging or POCO M5 device test.

### План следующих действий

1. Obtain the actual Antigravity commit as a patch or accessible branch before reviewing or integrating it; compare its parent to `55fcae4e617974d18ab462d7840fa50b8095305b` and run tests on the exact integrated SHA.
2. Continue Android preflight clarity for conditional branches and loops, with regression tests so a flattened preview cannot imply that every branch executes linearly.
3. Continue graph/runtime parity and checkpoint/resume safety, failing closed when resume could replay external side effects.
4. Keep production Worker/D1 activation gated on authenticated owner-isolation, durable dispatch/status, idempotency and retry verification.

### ScriptEngine concurrent-call isolation — 2026-12-24

- Serialized `ScriptEngine.execute` calls on a shared engine instance with a coroutine `Mutex`. The engine owns mutable variables, log/result buffers, counters, secret-derived-variable tracking, and checkpoint state; concurrent use previously risked interleaving and clearing another run's state.
- Added a JVM regression test that overlaps two calls on one engine and asserts that each result contains only its own run's logs.
- Code commits: `64b8be2ab7a62d82920b559d2b41e90a299a9eb3` and `5f252be44ceb8f5e96d9e0d660b129fc407c9b32`.
- Exact-head GitHub Actions run [#51453234226](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/51453234226) had backend checks passed while Android compilation/unit tests were still running at the latest inspection. Do not call this batch verified until the Android job finishes successfully.
- No APK packaging, device testing, deployment, release or merge. PR #23 remains open/draft; `main` is unchanged.


## Package 3 and Package 4 checkpoint — 2026-12-31

- Persistent lifecycle safety: **PARTIAL / source-verified** on `0f5f8d84f3cce65d333d6be6f4f115a63449df8a`; run [#52833421166](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52833421166) passed Android and backend jobs. Tests cover terminal stop and exact approval binding across reconciliation. They do not verify a connected persistent runner, durable action checkpoints, background continuation, cancellation, or recovery UI.
- Integrations credential entry: **corrected in source, CI pending**. The two actions that both routed to Secrets now both state that they open the secrets vault, and the callback is named `onOpenSecrets`. This corrects misleading copy only; it does not prove Telegram/X/TikTok/provider end-to-end flows.
- Package 4 capability status remains: AI text-to-editable-workflow end-to-end **UNVERIFIED**; browser plan-act-observe-verify and prompt-injection containment **PARTIAL/UNVERIFIED end-to-end**; MCP/provider contract tests **PARTIAL**; bundled llama.cpp inference **UNVERIFIED**; cloud dispatch/sync/idempotency against deployed authenticated Worker/D1 **UNVERIFIED and production activation blocked**.
- New source batch awaiting exact-head CI after commits `81ba7aaa1bea30cc432763ef35619670457a90bd` and `d2e15927674a519c348934930292fd5381eb03dd`. Do not upgrade statuses until checks and capability-specific tests pass.
- PR #23 remains open/Draft/unmerged; protected `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, deployment, or release.


## Package 4 AI JSON parser hardening — 2026-12-31

- Defect: `WorkflowValidator.extractJsonObject` previously counted `{`/`}` inside quoted string values, so valid model responses containing braces could be truncated and rejected or parsed incorrectly.
- Fix: extraction now tracks whether it is inside a JSON string and handles backslash escapes before interpreting structural braces. Added `WorkflowJsonExtractionTest` coverage for brace characters in values, escaped quotes, and missing/unclosed objects.
- Status: **implementation committed; exact-head CI pending**. This does not establish end-to-end AI workflow generation; provider network behavior, schema compatibility, user approval, editable-plan persistence, and execution handoff remain separate gates.
- Package 3 Persistent Mode remains **PARTIAL**: connected background runner, durable action-level checkpoints, cancellation, approval round-trip, replay/idempotency after process death, and control/recovery UI are not yet verified as a complete user flow.
- Package 4 remains **IN PROGRESS**: browser plan-act-observe-verify, prompt-injection containment, MCP/provider contracts, real bundled llama.cpp inference, and authenticated owner-scoped backend dispatch/sync are not complete end-to-end. Production activation remains blocked pending independent Worker/D1/auth configuration verification.
- PR #23 remains open/Draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, deployment, or release.


## Exact-head verification and accessibility follow-up — 2026-12-31

- Exact-head CI run [#52918645761](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52918645761) passed on `ef09443ae9193737d5041e0256ed9d35011a823e`: Android compile/unit tests and backend checks/tests/Worker smoke tests. No APK packaging or device test occurred.
- Package 5 follow-up: Management route rows and History record rows now declare `Role.Button` for assistive technology. This is source-level semantics only; screen-reader/device validation and remaining controls are still unverified.
- Package 3 remains **PARTIAL**: no connected bounded persistent runner, verified action-level checkpoints, full stop/pause/resume control round-trip or replay-safe process-death recovery.
- Package 4 remains **IN PROGRESS**: parser regression is covered, but browser plan-act-observe-verify, prompt-injection containment, provider/MCP contracts, bundled local llama.cpp inference and authenticated owner-scoped cloud dispatch/sync are not end-to-end verified.
- Package 5 remains **IN PROGRESS**: accessibility semantics, narrow-screen behavior, consistent loading/error/empty states, and navigation regression review remain.
- Planning estimate unchanged at approximately 49% complete / 51% remaining; this is not a runtime metric. PR #23 stays open/Draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, deployment or release.


## Implementation continuation — 2026-12-31 (accessibility + browser confirmation labels)

- Verified predecessor SHA `e5946f56fc1708f5b404fdd758a66e8d7d5d70a6` passed [CI #52919182807](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52919182807), including Android compile/unit tests and backend tests/Worker smoke tests. New source changes require a separate exact-head CI run.
- Fixed a real editor defect: `RoutesScreen.StepListRow` accepted but did not invoke its `onClick` callback; the step label area now selects/opens the step. Up/down controls expose button semantics and descriptive action labels.
- Browser approval dialog now replaces control characters in untrusted origin/selector labels before embedding them into a multi-line prompt; regression test covers CR/LF injection. This is one defense-in-depth fix, not completion of browser E2E or prompt-injection containment.
- Remaining work: connect Persistent Mode to a bounded runner with durable checkpoints, cancellation and exact approval round-trip; complete browser plan-act-observe-verify tests; verify owner-scoped backend dispatch/idempotency; complete responsive/accessibility/error-state review; establish whether bundled llama.cpp is built and exercised. No production activation, merge, release, APK packaging or device test.
- PR #23 open/Draft/unmerged; `main` SHA unchanged at `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`.


## Accessibility and narrow-width follow-up — 2026-12-31

- Source audit found unlabeled clickable Compose controls in Routes editor. Added explicit button roles and action labels for scenario selection, validation issue navigation, connection deletion, editor mode selection and adding steps. Step labels now use ellipsis at narrow widths.
- This is not a complete accessibility audit: no TalkBack/physical-device verification has been performed, and responsive/error/loading/empty-state work remains. CI [#52919885132](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52919885132) validates predecessor `bc061f7a8500bbe44ad6c6d1723cc997fd9fcee6`; new source must pass a new exact-head run.
- Persistent Mode remains incomplete as an end-to-end runtime; browser plan-act-observe-verify and production backend activation are not claimed complete. No APK packaging, deployment, merge or release.


## Persistent Mode checkpoint — 2026-12-31

- Connected runtime slice at `3e504b9812a2e717af7a2a24d70bdb8fefd5cb26` passed exact-head GitHub Actions [#52929142588](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52929142588): Android compile/unit tests and backend checks passed; APK packaging and device testing were not run.
- Runtime currently persists bounded task lifecycle/progress, uses ScriptRunner checkpoints, gates resume on a verified checkpoint, binds approval to the exact pending confirmation ID, and fails closed when progress metadata cannot be saved. Pause only reports PAUSED when cancellation reaches a verified checkpoint; otherwise the state becomes RECOVERY_REQUIRED.
- Added further regression cases for progress committed during PAUSE_REQUESTED, deadline rejection, and backwards timestamps. These additions require new exact-head CI before being marked verified.
- **Still not complete end-to-end:** unique run IDs and source-script mapping are implemented in the candidate branch, but same-script concurrent runs remain intentionally blocked while a checkpoint/approval is unresolved. Runtime-level pause/stop/approval/process-death integration tests remain open; background continuation beyond process lifetime is not implemented as a foreground service/WorkManager contract; full screen-by-screen state review and device/TalkBack/font-scale validation remain open.
- Package 2 is not accepted as fully complete until these gaps are either implemented and tested or explicitly excluded from the supported behavior. Package 3 UX/accessibility audit can proceed in parallel after this test slice.
- PR #23 remains open/Draft/unmerged; `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device test, deployment or release.


## Package 2 runtime-control correction and Package 3 kickoff — 2026-12-31

- Source fix `d421ed27cbb9baf72eb382932c34e0f323ad7f05` changes `PersistentTaskRuntime` to a process singleton and routes start/pause/stop/approval actions through that same instance. This addresses the source-level defect where History constructed a fresh `ScriptRunner` that could not control the runner started from Routes.
- Exact-head CI for `d421ed27cbb9baf72eb382932c34e0f323ad7f05` is [run #52929900036](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52929900036); it was pending at the time of this ledger update. Do not treat the fix as verified until that run completes successfully.
- Additional progress policy tests were added in commit `6d0f5966c8f3fccfb199b705e8307be47b18a1ff` for progress during `PAUSE_REQUESTED`, deadline rejection, and backward timestamps. Exact-head run [#52929844233](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52929844233) was in progress at the last inspection; it predates the singleton fix.
- Package 2 remains **PARTIAL**, not accepted as complete: durable per-run identity for rerunning the same scenario, cancellation at real runner boundaries, process-death replay safety, continuous background execution contract, and live status refresh need further work/evidence. Singleton wiring fixes in-process controls only; it does not provide a foreground service or guarantee survival after process death.
- Package 3 has started with source-level screen inventory and acceptance gaps in `docs/UX_ACCESSIBILITY_AUDIT.md`. Several screens still need review; TalkBack, font-scale, narrow-device and physical-device checks are unverified.
- PR #23 remains open/Draft/unmerged; protected `main` remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging, device testing, deployment or release.


## Follow-up package 2 and 3 changes — 2026-12-31

- Commit `0beaf3098f84a4323575bcc82fdea3ad939ca7c2` adds a one-second refresh loop while the History screen is visible and a persistent task is RUNNING/PAUSE_REQUESTED. This closes the prior UI gap where completion could remain stale until navigation or a lifecycle resume.
- Added a coordinator regression test that a second create for the same task ID cannot overwrite a completed task/history. This preserves the current safe single-record-per-script behavior; a proper unique per-run identity remains open and must be designed with ScriptRunner checkpoint IDs before enabling repeat Persistent Mode runs.
- These changes are awaiting exact-head CI; do not treat as verified until the current run passes.
- Package 3 audit remains source-level and incomplete across all screens. Physical-device/TalkBack checks remain unperformed and cannot be claimed as passed.


## Persistent Mode and UX audit update — 2026-12-31

- Candidate branch 5f5ebc5012cb2b96333a82cb4ff241a3df3589ed includes unique per-run task IDs mapped to source script IDs, run-to-script validation during resume/approval/rejection, source-scenario lookup in History, and a user-facing limitation that Android process death may require manual recovery.
- Expired WAITING_APPROVAL records now transition to FAILED during restart reconciliation; unexpired approvals remain available. A regression test covers both branches.
- Ambiguous exceptions during approval continuation now transition to RECOVERY_REQUIRED rather than presenting a clean terminal failure that could invite unsafe replay.
- Exact-head workflow must pass after these changes. Last successful predecessor CI: https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52932583192 at 9acd667fe5b27e16a425866dafeb9ac33676183d; it predates the expired-approval regression and final UI/docs batch.
- No APK packaging, device installation, deployment, release, or merge.


## Canonical roadmap handoff — 2026-12-31

- Source of truth for all long-term product ideas and package acceptance criteria: [docs/MASTER_PRODUCT_ROADMAP.md](MASTER_PRODUCT_ROADMAP.md).
- Do not interpret this roadmap as proof that a feature exists. Every capability remains VERIFIED / PARTIAL / MISSING / UNVERIFIED until exact source, tests, and verification evidence support the status.
- First implementation batch: iteration-aware checkpoint/resume for Loop/Foreach and nested control flow. The current engine intentionally fails closed for incomplete loop checkpoints because the persisted state does not yet capture the active iteration/cursor. Preserve that guard until schema, engine, runner validation, and regression tests are updated together.
- Safety constraints: PR #23 remains open/Draft/unmerged; base/main SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`; no APK packaging, device testing, merge, deployment, release, or production configuration changes without explicit approval.


## Package 1 — checkpoint progress integrity hardening (in progress)

- Change: `isCompletedProgressConsistent` now validates the checkpoint completion set against workflow control structure before resume. Linear workflows cannot claim later top-level steps complete across a gap; nested completion requires its control parent to be completed; mutually exclusive branch completion cannot be combined; repeated Loop/Foreach body steps cannot be treated as durable completion markers.
- Tests added in `ScriptResumeRegressionTest`: malformed later-step completion is rejected before host side effects, nested parent/child consistency, repeated-body completion rejection, and sequential-prefix validation.
- Status: **UNVERIFIED pending exact-head CI**. This does not yet implement iteration-aware loop continuation. Existing loop resume guard remains fail-closed.
- Safety boundary unchanged: PR #23 open/Draft/unmerged, `main` unchanged, no APK packaging/device tests/merge/deploy/release.


## Active batch — 2026-12-31 (loop bounds and safe recovery)

- Code changes: \`app/src/main/java/com/minis/aiautomationhub/script/ScriptDefinition.kt\`; tests: \`app/src/test/java/com/minis/aiautomationhub/script/ScriptEngineTest.kt\`.
- \`Foreach\` rejects collections longer than \`MAX_COLLECTION_CHARS\` before running the body; it no longer silently truncates input and reports a successful partial result.
- \`Loop\` rejects counts outside \`0..MAX_LOOP_ITERATIONS\` before running the body; oversized requests are not silently clamped to a successful prefix.
- Checkpoint tests cover \`Loop\` and \`Foreach\` resume without a persisted iteration cursor: resume fails closed with \`UNSAFE_CONTROL_FLOW_RESUME\` and no side effects.
- Persistent Mode retry test no longer assumes stable list ordering; it asserts that both \`FAILED\` and \`COMPLETED\` records exist after one failed start and one explicit successful retry.
- Verification: exact-head GitHub Actions run [#52992587691](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/52992587691) passed Android compile/JVM tests and backend checks/tests on source/test HEAD \`b990c1880c62be140c2a91fbce57ff603273c21a\`.
- Status: bounded-input behavior and fail-closed regression tests are VERIFIED at that SHA. Full iteration-aware checkpoint cursor is still MISSING/PARTIAL; do not treat safe refusal as implementation of resumable loops.
- Constraints unchanged: PR #23 remains open/Draft/unmerged; \`main\` remains \`991d9fb1de1bfb79c3580bd33a62e14d49ab06fd\`. No APK packaging/upload, device test, deployment, release, or merge.


## Block 1 product audit — 2027-01-01

- Audit document: [`docs/PRODUCT_AUDIT_BLOCK1_2027-01-01.md`](PRODUCT_AUDIT_BLOCK1_2027-01-01.md). Audited branch head before the audit commit: `0e2efbc78fbda3c75e20d6ab0b7b69e66d311741`; exact-head source CI #1971 passed Android compile/JVM tests and backend checks. Audit documentation head `957e198b306aadc0ccf0a17abe6943f485358378` requires its own exact-head CI before the new documentation state is verified.
- Tree inventory: 361 tracked files; 133 production Kotlin source files; 103 JVM test source files; 68 backend files; one Android module (`:app`). Counts are inventory data, not completeness metrics.
- Confirmed production blocker from `backend/CLOUDFLARE_READINESS.md`: observed workflow Worker secret inventory lacked `AUTH_SECRET`; the repository account issuer Worker was not deployed in the inspected account; live `d1_migrations` did not record `009_workflow_ownership.sql`; live `workflows`, `workflow_runs`, and `idempotency_keys` lacked `owner_id`. Production activation remains blocked; no live configuration was changed.
- Current UI source: MCP catalog refresh and connect-server routing are implemented; end-to-end invocation remains unverified. Integrations add/setup routes directly to Secrets, a confirmed UX ownership defect. Empty default callback parameters in sampled Home/History/Settings/Secrets screens require call-site audit before they can be classified as defects.
- Product statuses remain evidence-based: workflow engine/Persistent Agent/AI orchestration/browser product acceptance/backend deployed parity/integrations/local inference/scheduling/security UX and release readiness are PARTIAL or UNVERIFIED as detailed in the audit. Loop/Foreach iteration-aware resume remains incomplete and fail-closed; do not relax that guard without cursor/schema and no-replay tests.
- Block 1 is IN PROGRESS until all ledger rows and every route/screen/action/dialog are reconciled against current source and linked evidence. No overall readiness percentage is inferred from inventory size or a green CI run.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, device test, deployment, release or merge.


## Block 2 / Block 3 checkpoint — 2027-01-01

- Block 2 test commit `bc38d71d282073b7f2ca7f0a20dc110befd1e956` adds a repeated-loop checkpoint invariant test. Exact-head GitHub Actions run [#1975](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53139043288) passed Android compile/JVM tests and backend CI. This verifies the current fail-closed checkpoint invariant, not iteration-aware Loop/Foreach resume; the latter remains a gap to implement and prove without replay.
- Block 3 initial integration navigation commit `24fd71d2cd89dc71359fcde32fd608aacb3200e8` adds a direct Integrations → MCP Tools route. Exact-head CI [#1976](https://github.com/turunovmk-svg/ai-automation-hub/actions/runs/53139462844) is pending; do not mark the new UI change verified until it completes. MCP end-to-end tool invocation remains unverified.
- Corrected prior audit phrasing: the explicit “Open secrets storage” button routes to Secrets as labeled; that route alone is not a confirmed defect.
- PR #23 remains open/Draft/unmerged; base `main` SHA remains `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. No APK packaging/upload, device tests, deployment, release or merge.
