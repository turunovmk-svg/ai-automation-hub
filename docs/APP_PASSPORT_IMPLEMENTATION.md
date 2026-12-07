# App passport implementation tracker

This checklist is tied to the product passport concept (dashboard, agents, browser, local AI, multitasking, privacy, integrations, settings and Android support). Statuses describe repository evidence only; unverified features must not be presented as working.

## Status key
- **Implemented (source evidence)** — implementation is present; still requires the final build/device acceptance test.
- **Partial** — only part of the passport behavior is present.
- **Missing** — no matching implementation was found in the current app source tree.
- **Needs verification** — source exists but runtime behavior or full contract has not been proven.

## Passport feature matrix

| Passport requirement | Current evidence | Status | Remaining work |
|---|---|---|---|
| Main dashboard and quick access | `HomeScreen.kt`, workflow counts/history/schedule summary, shortcuts to browser, agents, local AI, workspace and integrations | Partial | Verify empty/error states and refresh behavior on device. |
| AI Agents: All / Active / My, Web Agent, Analyst, Assistant, Developer, New Agent | Persistent local prompt profiles and custom profiles in `AgentsScreen.kt`; profiles hand off to AI workflow generation, can be enabled/disabled and custom profiles can be deleted | Partial | Add autonomous execution/lifecycle only if supported safely; profiles currently seed workflow generation rather than run autonomously. |
| Authenticated browser, tabs and persistent sessions | Foreground WebView browser with up to three tabs, saved/restored tab URLs and active tab, retained WebView reuse during tab switching, separate persistent WebView profiles when `MULTI_PROFILE` is supported, explicit shared-profile fallback, and per-profile cookie/storage clearing | Partial | Run `BrowserSessionStoreTest`; verify profile API support, login persistence and data clearing on Poco M5; test fallback on older WebView providers. Browser instance reuse and session persistence still need runtime verification. |
| Local llama.cpp offline chat | GGUF selection/diagnostics plus native local chat with bounded persistent multi-turn history, current-message-preserving context assembly, idempotent context preparation and sampler reset between turns, explicit model/context readiness state, prerequisite-gated inference controls, and cancellation controls matched to model-copy versus generation operations | Partial | Run `LocalChatPromptTest`; confirm native compilation and repeated-turn inference, then test cancellation, memory pressure and model state transitions on device. |
| Split-screen browser + AI | Adaptive workspace embeds browser and local AI together; side-by-side on wide screens and stacked on phones | Partial | Validate usability/memory on the target phone; tune compact layout and ensure model/browser lifecycles behave correctly. |
| Voice input | Voice recognition button in the text-to-workflow dialog; UI discloses that system speech recognition may use network services | Implemented in source; build pending | Test speech-recognition availability, cancellation, language fallback and permissions on device. |
| Files/documents | Model file picker, Android document-picker JSON import/export, text/Markdown/JSON prompt attachments capped at 100,000 characters, and scenario import bounded to 5 Mi characters/500 scenarios with unique IDs for collisions | Partial | Run import/export tests and exercise malformed files and provider failures; add richer document extraction only if safe. |
| GitHub integration | GitHub PAT storage/validation, read-only repository/PR templates and confirmed issue creation | Partial | Test against real GitHub APIs, token scopes, issue permissions, rate limits and failures. |
| X integration | OAuth 2.0 PKCE/token refresh, refresh-aware token resolution during scenario execution, and a confirmed, JSON-safe post template | Partial | Test against real X APIs, `tweet.write` scope, expiry, rate limits and post failure handling. |
| TikTok integration | Manual access-token verification and a read-only profile workflow | Partial | Test the profile API against a real approved token; video publishing remains unimplemented because it requires a separate media-upload flow and scopes. |
| Scheduled automation | Scheduler repository and WorkManager scheduling code; disabled schedules remain visible after creation, and startup restoration uses `KEEP` so reopening the scenarios screen does not reset existing work timing | Implemented in source; runtime pending | Verify reboot, rescheduling, duplicate prevention, battery restrictions and run history on device. |
| Privacy and secret protection | Android Keystore secret store, explicit remote-AI consent reset when prompt/file/provider/secret-reference settings change, HTTPS-only foreground browser, confirmed browser-data clearing, speech-recognition disclosure, user-initiated notification permission, and accurate disclosure that WebView profile isolation depends on provider support | Partial | Audit all integration paths, redact logs, test multi-profile fallback and verify permission denial/error paths. |
| Settings: model, language, theme, About/version | Local model screen, Russian UI, system/light/dark mode and installed version display (commits `82e29f18`, `fa4391ee`) | Partial | Add language preference only with real resource localization; complete model/runtime settings and About details. |
| Android 7+ compatibility | App and llama module minSdk set to API 24; WebView Safe Browsing access guarded by API level | Needs build/runtime verification | Verify dependencies/native llama.cpp on API 24/25; native ABI is currently arm64-v8a only, so 32-bit Android devices are not supported. |
| Offline mode | Local engine and deterministic workflow engine | Partial | Ensure core actions work offline and clearly label steps requiring network. |
| Battery efficiency | WorkManager and background execution guards | Partial | Profile model memory/thermal load and background scheduling on the target phone. |
| Core deterministic workflows | Typed steps, validation, graph editor, templates, history, transfer with bounded import/export (5 Mi characters, 500 scenarios), collision-safe IDs and parser-wide nested-step/depth limits and a 10,000-step worst-case loop-expansion budget, checkpoints, and visible failure history for policy-rejected background attempts | Implemented in source; test run pending | Run JVM and instrumented tests; expand acceptance coverage for retries, import/export and recovery. |
| Remote browser jobs runner | Worker-side authenticated session API plus Playwright runner with URL/DNS checks, bounded request bodies, 1–32 session cap, concurrent session reservation and 10-second page-evaluation timeout | Partial | Run the automated runner tests in CI; verify deployment firewall/HTTPS, DNS rebinding resistance and end-to-end session lifecycle. Free public hosting is not configured. |

## Acceptance gate before release
1. Re-read this matrix against the latest branch; mark a requirement complete only with source and test evidence.
2. Compile app and tests on the free GitLab CI runner after the product changes are ready; GitHub Actions is not used.
3. Run unit tests, Android test compilation, lint, debug APK assembly and inspect APK contents.
4. Install only after explicit user authorization; the user will perform device acceptance testing.
5. Record unresolved platform limitations rather than disguising them as completed features.
