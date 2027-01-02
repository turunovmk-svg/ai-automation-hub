# AI Automation Hub — product goals

## North star
Deliver one dependable Android application that lets a beginner create, understand, run, inspect, and repair automations from a phone, while also supporting expert workflows. AI is an optional accelerator, not a requirement for deterministic workflows.

## Core goals
1. **One app:** AI Automation Hub is the user-facing app; Llama Diagnostic remains a technical module only if still needed.
2. **Phone-first authoring:** visual node/block workflow editor, natural-language draft generation, templates, validation, logs, history, and clear error explanations.
3. **Deterministic execution:** workflows can run without an AI call; support variables, conditions, loops, HTTP, app actions, schedules, cancellation, checkpoints, and safe recovery where implemented.
4. **Browser agent:** the user logs in manually; the agent operates only within the authorized session. Target loop: plan → observe → propose action → obtain required consent → execute → verify → recover or stop.
5. **Provider choice:** configurable external AI provider and, if supported by the consolidated code, local-model adapter. Never claim local inference works until tested on the target device.
6. **Integrations:** secure secrets and account flows; Telegram search/save workflows and social integrations such as X/Twitter and TikTok only when API and platform requirements allow.
7. **Security by default:** SSRF/DNS rebinding defenses, URL credential rejection, secret redaction, sensitive-header validation, origin-bound consent, safe browser actions, and prompt-injection resistance.
8. **Reliability:** history, scheduled/background execution, duplicate prevention, cancellation, checkpoint/recovery, schema migrations, and useful diagnostics.
9. **Portability and cost:** prefer free tools and free CI where practical; no paid dependency should be introduced without surfacing it first.
10. **Polished UX:** professional UI for both expert and beginner users; avoid raw/default-looking screens.

## Release boundary
A feature is not release-ready merely because code exists. Release readiness requires a consistent source snapshot, successful authorized CI build/tests, security/static checks, end-to-end flows, install/update checks, and device verification. Known limitations must be documented.

## Non-goals / constraints
- Do not publish or merge without explicit user approval.
- Do not use the user's POCO M5 as a build machine; it has previously overheated/glitched during local builds.
- Avoid relying on the user's low-resource Windows 10 netbook for Android builds.
- Do not assume exhausted CI quotas have recovered; verify the chosen CI provider before triggering a build.
