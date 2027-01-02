# Package 5 — UI polish, accessibility and release-readiness gate

Updated: 2026-12-30. This is an acceptance checklist, not a claim that release readiness has passed.

## Visual contract

- Preserve the “Оперативный лист” identity: graphite #0A0B0C, lime #C6F24E, paper #F3F0E8, Archivo + IBM Plex Mono.
- No gradients, generic rounded-card grids, or beginner/pro mode selector.
- Mobile phone layout is the source of truth; tablet is an adaptation.
- Every loading, empty, error, offline, permission-denied, waiting-approval, paused, recovery and terminal state has an honest state label and a next action.
- No button is decorative: it performs the named operation, or is disabled with a reason.

## Accessibility and layout

- [ ] 320dp width and large system font do not clip controls or hide critical actions.
- [ ] TalkBack labels exist for icon-only controls; state changes are announced.
- [ ] Text contrast meets WCAG AA in dark/light themes; lime is not used for long body text.
- [ ] Touch targets are at least 48dp; keyboard and focus order are usable.
- [ ] Dialogs and bottom navigation do not obscure content or approvals.
- [ ] Reduce-motion/system animation settings are respected.

## Functional honesty

- [ ] MCP settings survive restart; failed storage reads/writes are visible and fail closed.
- [ ] AI Agent uses real tool calls and explicit per-action approval; denial does not execute the tool.
- [ ] Persistent Mode is not represented as complete until runner/checkpoint/recovery/UI are connected.
- [ ] Local model is not advertised as offline-capable until native inference works on a real device.
- [ ] OAuth, cloud sync, browser, Android accessibility and scheduled jobs are tested against their real prerequisites.
- [ ] Secrets are absent from logs, exports, prompts and UI summaries.
- [ ] No “success” status is shown for a request that timed out, was cancelled, or could not be durably saved.

## Required evidence before declaring Package 5 complete

1. Exact-head GitHub Actions: Android compile, unit tests, backend tests, HTTP smoke checks and APK packaging/artifact.
2. Test summary includes test count, skipped tests and all failures; fix failures rather than waiving them.
3. Screenshot/visual review of Home, AI task, connections/MCP, workflow plan, preflight, confirmation, history, settings and recovery states.
4. Accessibility audit at narrow width and large font.
5. Device-level smoke test only when explicitly authorized; CI/APK packaging is not a substitute for a physical-device test.
6. PR #23 remains open/Draft/unmerged and base main SHA remains 991d9fb1de1bfb79c3580bd33a62e14d49ab06fd.

## Current gaps carried into Package 5

- Shared design-system adoption is not yet verified across every route.
- Connections UI now retries failed MCP checks, restores saved configurations, and redacts sensitive endpoint/error data; exact-head CI remains the acceptance gate.
- Permissions screen now requests Android 13+ notification permission and opens system Accessibility settings; this is not a substitute for verifying AccessibilityService enablement on a device.
- Several callbacks in navigation still need audit for empty/no-op handlers.
- Full device, TalkBack, large-font and process-death validation has not been performed.
