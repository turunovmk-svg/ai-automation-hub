# Heracles → AI Automation Hub: functional adaptation ledger

Updated: 2026-12-30

## Product decision

The destination is **one AI Automation Hub Android application**, not a second Heracles app and not a standalone diagnostic APK. Android is an execution environment; MCP/API integrations are external tools; the automation engine owns bounded execution, approval and audit.

Source reference: turunovmk-svg/heracles-ru-translation (PR #1 Russian localization and PR #2 MCP/environment improvements). This ledger tracks behavior to adapt, not a wholesale source merge.

## Implemented in AI Automation Hub

| Heracles behavior | Hub implementation | Evidence / limit |
|---|---|---|
| Russian-first agent and task-oriented home | Home, AI generation and the “Оперативный лист” design system | Existing Android UI is the destination; do not embed Flutter UI. |
| MCP configuration, connection probe and tool discovery | mcp/ client, Streamable HTTP transport, catalog and validation | Android supports HTTP only; stdio is explicitly unsupported. |
| MCP Bearer authentication and custom request headers | McpServerConfig and HTTP transport | Header values and Bearer credentials must live in encrypted device storage. |
| MCP configuration survives app restarts | McpServerConfigRepository | Schema-versioned encrypted document, bounded size/count, read-after-write verification and fail-closed errors. |
| Safe MCP header editor | McpConfigInputPolicy + Connections screen | One “Name: value” per line; reserved headers, duplicates, CR/LF and oversized input are rejected. |
| URL/error redaction | McpValidator.redactUrl | UI removes userinfo, query and fragment; never show the original URL in an error card. |
| AI chooses an MCP tool, tool executes for real, result returns to AI | McpAiOrchestrator + AI Agent action | Every tool execution requires explicit per-call confirmation; approval dialog shows tool and argument names, not values. |
| MCP errors and no-tool chat fallback | McpAiOrchestrator | Failures are surfaced as failures, not synthetic successful calls. |
| Automation graph, conditions, loops, preflight, approval and history | Existing Hub workflow engine and ScriptRunner | Continue using one execution engine rather than creating a parallel Heracles engine. |
| API keys and credentials protected by Android Keystore | AppSecrets, CredentialStore, SecurePreferences | Do not place tokens in prompts, URLs, logs or plain preferences. |

## Remaining Heracles capabilities that must not be silently marked complete

1. **Multi-agent/group chat and subagents:** a basic team-review runtime is being added over the existing AI Runtime: three isolated roles (researcher, planner, critic), bounded outputs, parallelism/time budgets and a coordinator synthesis. The current UI uses the configured provider for each role. Persisted subagent state, user-configurable per-role models, steering queues and a continuous group-chat UI remain incomplete; do not claim full Heracles parity yet.
2. **Persistent autonomous tasks:** the Hub now has lifecycle policy, encrypted metadata repository and a coordinator. It is not complete until the coordinator is wired to an actual bounded runner, durable checkpoint, process-death recovery and operator UI for pause/resume/stop/approval.
3. **Local model inference:** do not describe it as implemented. Hub currently uses an OpenAI-compatible HTTP provider; an actual native inference runtime, model acquisition/verification, device-memory limits, cancellation and model-license inventory are still required before claiming offline LLM support.
4. **Browser and Android capabilities:** Hub has browser/accessibility executors, but full plan→act→observe→verify, foreground/background truthfulness, injection defenses, and accessibility/device acceptance need a dedicated audit and tests.
5. **Group chat, voice, workspace file agent and device settings:** map each Heracles feature to a Hub capability and either implement it, explicitly defer it, or mark it unsupported. Never show a fake “connected/running” state.
6. **Cloud sync:** Hub has account/backend sync and ownership controls; exact deployed auth/configuration and end-to-end sync still require verification. Local-only operation must remain available.

## License boundary

Heracles declares GPL-3.0; AI Automation Hub declares MIT. Do not paste or mechanically port GPL source into the MIT repository without an explicit licensing decision and GPL compliance review. The adaptation should implement equivalent product behavior against Hub-native interfaces. If a later change deliberately imports covered code, record attribution, license and corresponding-source obligations before distributing a build.

## Acceptance gate for the adaptation

- [ ] MCP configuration persists encrypted across restart and can be removed without orphaning secrets.
- [ ] Agent tool discovery → confirmation → real MCP call → result-to-model round trip is covered by E2E tests.
- [ ] No argument values, API keys, URL query parameters or auth headers leak into UI/logs.
- [ ] Persistent Mode passes its runtime contract, not just policy tests.
- [ ] Subagents/group chat have an explicit runtime, resource limits and tests.
- [ ] Local LLM is marked unavailable until real inference is packaged and device-tested.
- [ ] Browser and Android execution report foreground/device requirements honestly.
- [ ] Every remaining Heracles feature has a status and evidence in the product ledger.
