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
| Main dashboard and quick access | `HomeScreen.kt`, workflow counts/history/schedule summary | Partial | Audit all cards/actions and empty/error states; add agents and browser entry points. |
| AI Agents: All / Active / My, Web Agent, Analyst, Assistant, Developer, New Agent | Persistent local prompt profiles and custom profiles in `AgentsScreen.kt`, wired to AI workflow generation (commits `66731751`, `9a2939d0`) | Partial | Add real agent execution/lifecycle and tests; profiles currently seed workflow generation rather than run autonomously. |
| Authenticated browser, tabs and persistent sessions | Foreground WebView browser with up to five tabs, per-tab navigation history, URL validation and cookie flush; automation host remains available (commits `cdb53c10`, `5f6e7e77`, `f8d98e8a`) | Partial | Verify authenticated session continuity and tab behavior on device; implement isolated browser profiles and recovery. |
| Local llama.cpp offline chat | GGUF selection/diagnostics plus native local chat with bounded persistent multi-turn history and clear control (commits `02f5d584`, `45e8c3c4`, `b09f6b65`) | Partial | Test cancellation, memory pressure and model state transitions on device. |
| Split-screen browser + AI | Adaptive workspace embeds browser and local AI together; side-by-side on wide screens and stacked on phones (commits `b0e843dd`, `a6f151e0`) | Partial | Validate usability/memory on the target phone; tune compact layout and ensure model/browser lifecycles behave correctly. |
| Voice input | Voice recognition button added to text-to-workflow dialog in commit `e65c35c7` | Implemented in source; build pending | Test speech-recognition availability, cancellation, language fallback and permissions on device. |
| Files/documents | Model file picker, Android document-picker JSON import/export, and text/Markdown/JSON attachment to AI prompts with a 100,000-character limit (commits `f44b8df9`, `c22a572c`) | Partial | Test malformed files, oversized files and provider failures; add richer document extraction only if safe. |
| GitHub integration | GitHub PAT can be stored through the integration secret store and validated with `GET /user` (commit `13541f16`); token is available to HTTP steps as a secret | Partial | Add repository/issue/PR workflows, scopes guidance and explicit confirmation for write operations. |
| Scheduled automation | Scheduler repository and WorkManager scheduling code | Implemented in source; runtime pending | Verify reboot, rescheduling, duplicate prevention, battery restrictions and run history on device. |
| Privacy and secret protection | Android Keystore secret stores, explicit remote-AI consent, user-initiated notification permission request, URL guard, speech-recognition disclosure, and confirmed browser-data clearing | Partial | Audit all integration paths, redact logs, isolate browser sessions and verify permission denial/error paths. |
| Settings: model, language, theme, About/version | Local model screen, Russian UI, system/light/dark mode and installed version display (commits `82e29f18`, `fa4391ee`) | Partial | Add language preference only with real resource localization; complete model/runtime settings and About details. |
| Android 7+ compatibility | App and llama module minSdk lowered to API 24; WebView Safe Browsing access guarded by API level (commit `df3a9bc2`) | Needs build/runtime verification | Verify dependencies/native llama.cpp on API 24/25; native ABI is currently arm64-v8a only, so 32-bit Android devices are not supported. |
| Offline mode | Local engine and deterministic workflow engine | Partial | Ensure core actions work offline and clearly label steps requiring network. |
| Battery efficiency | WorkManager and background execution guards | Partial | Profile model memory/thermal load and background scheduling on the target phone. |
| Core deterministic workflows | Typed steps, validation, graph editor, templates, history, transfer, checkpoints, and visible failure history for policy-rejected background attempts (commit `26e95e3e`, instrumented tests `59ba2853`) | Implemented in source; test run pending | Run JVM and instrumented tests; expand acceptance coverage for retries, import/export and recovery. |
| Telegram/X/TikTok and other social integrations | Integration screen contains several credential checks; X OAuth client exists | Partial | Verify each API contract, refresh flows, publishing scopes, rate limits and end-to-end execution. |
| Remote browser jobs runner | `backend/` and `browser-runner/` source exists | Partial | Verify free deployment path, auth between Worker/runner, queue consumer, SSRF boundaries and end-to-end job lifecycle. |

## Acceptance gate before release
1. Re-read this matrix against the latest branch; mark a requirement complete only with source and test evidence.
2. Compile app and tests on the free GitLab CI runner after the product changes are ready; GitHub Actions is not used.
3. Run unit tests, Android test compilation, lint, debug APK assembly and inspect APK contents.
4. Install only after explicit user authorization; the user will perform device acceptance testing.
5. Record unresolved platform limitations rather than disguising them as completed features.
