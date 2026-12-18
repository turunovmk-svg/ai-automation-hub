# Factual UI/design audit — 2026-12-16

> **Historical UI source audit (2026-12-16).** It describes another branch and does not establish current UI or device behavior. See `PROJECT_DOCS_INDEX.md` for current evidence boundaries.


## Scope and evidence
- Repository: `turunovmk-svg/ai-automation-hub`
- Branch inspected: `work/continuous-ai-automation-hub`
- This is a source inspection of Compose UI, not a screenshot/device visual test. No build, APK install, emulator, or GitHub Actions run was performed.
- Do not assume the currently installed APK matches this branch. The previous POCO M5 visual audit was of an installed build and is separate evidence.

## What the current source actually implements

### Visual system
- Jetpack Compose + Material 3, with a custom wrapper `HubTheme`, `HubColors`, `HubTypography`, `HubSpacing`, `HubShape`, and reusable components in `CommonComponents.kt`.
- The design direction is an “operational sheet” / technical console: editorial masthead, sheet/folio labels, small monospaced metadata, thin dividers, compact status labels, and route/step rows.
- The remembered target palette is graphite/dark background, light text, and lime accent. The code resolves a light/dark/system color scheme, and exposes typography through custom locals.
- Reusable UI exists for status bar, masthead, marginalia, run blocks, index rows, route step visuals, and navigation layouts.
- `AppNavigator.kt` chooses a phone layout or a tablet layout using Material window size class. Screen transitions use Compose animation APIs.
- Onboarding offers “simple” and “professional” modes. HomeScreen offers natural-language task entry and templates in simple mode. RoutesScreen selects list editor for simple mode and graph editor for professional mode.

### What is real versus merely presented
- Home screen reads saved scripts and execution history from `ScriptRepository`; its success/failure metrics are calculated from history rather than hardcoded sample counters.
- Live run progress is polled from `ScriptRunner`, and the UI includes run/open actions and status metadata.
- Onboarding creates a local demo scenario in code and routes to history after the run attempt. The UI text says the demo does not need external APIs.
- Integrations screen reads saved configuration and uses explicit states such as not configured/not verified/checking; an “endpoint reachable” result must not be presented as proof that an AI model call or social publish operation works.

## Confirmed source-level risks / polish gaps

1. **Experience mode can become stale.** `HomeScreen.kt` and `RoutesScreen.kt` read `experience_mode` using `remember { ... }`. A change made in Settings while the same composable remains alive may not refresh the local mode until it is recreated. Verify the navigation lifecycle and consider a shared observable state.
2. **Design system is custom but not yet proven consistent.** Many screen components still directly construct Material3 controls and use local `dp`/text styles. A source-only read cannot confirm visual consistency, contrast, text wrapping, tap targets, or scrolling on a 1080×2408 phone.
3. **Technical visual language risks confusing beginners.** Labels like “ЛИСТ 014”, “HUB/07”, all-caps metadata, and monospaced labels reinforce the intended console aesthetic, but must remain secondary to clear Russian action names and explanations.
4. **Graph editor is a real source path, not proof of a polished graph UX.** `RoutesScreen.kt` has Graph/List modes, node positions, port selection, connection creation/removal and recursive step replacement. Need test actual usability: pan/zoom, small-screen fit, selection feedback, accessible touch targets, branch visibility, undo/error recovery, and save/reopen consistency.
5. **Accessibility and responsive polish are unverified.** Need inspect content descriptions, font scaling, touch target sizes, contrast, long Russian strings, landscape/small-window behavior and TalkBack navigation.
6. **Installed-app history is a separate warning.** Earlier visual audit of the installed build found abbreviated labels, weak first-step guidance, an empty-editor JSON error, and X screen text that incorrectly mentioned Mastodon. These are not automatically fixed just because the current source has changed; each needs tracing to current source and later runtime confirmation.
7. **No proof of final visual quality yet.** No current screenshots, build, emulator/device run, screenshot comparison, or accessibility test is available in this audit.

## Recommended next work (source-first, no build required)
- Trace theme/color/typography/spacing definitions and all main screen call sites; standardize tokens rather than redesigning from scratch.
- Fix experience-mode state synchronization and verify Settings -> Home -> Routes transitions in source.
- Audit each primary path in both modes: first launch, create from template, natural-language AI entry, edit list/graph, save, run, progress, cancel/confirmation, history, integration setup, settings.
- Replace technical-only labels with plain Russian primary actions; keep the operational-sheet visual style as secondary metadata.
- Add/verify empty states, loading/error/success states, disabled states, confirmation copy and recovery paths.
- Inspect accessibility semantics, minimum touch targets, font scaling, and phone/tablet layout constraints.
- Prepare a visual acceptance checklist and screenshot matrix for later runtime verification once remote build quota is available.

## Status
- Source reviewed: partial, focused on `HubTheme.kt`, `CommonComponents.kt`, `HomeScreen.kt`, `OnboardingScreen.kt`, `RoutesScreen.kt`, `SettingsScreen.kt`, `IntegrationsScreen.kt`, and `AppNavigator.kt`.
- Build/tests/runtime visual verification: not performed.
- No merge, PR, release, APK install, or changes to `main`.


## Follow-up changes — two editor variants and graph geometry

After the initial audit, two source changes were committed to this same work branch:

1. `RoutesScreen.kt` now exposes **both “СПИСОК” and “ВИЗУАЛЬНАЯ СХЕМА”** regardless of simple/professional experience mode. The simple experience starts in list mode, the professional experience starts in graph mode, but users can switch either way. The graph view has plain-language guidance for dragging nodes, selecting a source port, selecting a target node, and moving/zooming the canvas.
2. `GraphEditor.kt` now overlays saved `ScriptDefinition.layout` positions on generated defaults, instead of ignoring persisted positions. Connection paths are drawn as curved wires in dp-to-pixel-converted canvas coordinates, aligned with node positions/pan/scale; node dragging converts pointer pixels back to dp before persisting positions.

These are source-level fixes only. No compile or runtime verification was run. The graph remains subject to follow-up tests for branch-specific ports, dragging, zoom/pan, saving/reopening, connection geometry on the target phone, and touch/accessibility behavior. Do not label this editor visually complete until those checks pass.


## Follow-up — futuristic graph visual direction (source-only)

The user rejected the earlier generic block-diagram look and approved a more modern, high-impact futuristic direction. The current source now includes:
- A restrained technical dot grid on the graph canvas.
- Two-pass neon-tinted connection strokes and endpoint highlights, deliberately avoiding blur shaders or a continuous animation loop to limit rendering cost on POCO M5.
- Rounded elevated node cards with a subtle dark gradient, selection elevation, and a category/branch accent rail.
- A responsive mode switcher placed below the screen masthead; both modes share the available width on narrow phones instead of competing with the title in the same row.

Latest source commits:
- Graph canvas polish: `6cba3ac2ba42e4f8b331b6c597e62bca138cc12b`
- Responsive mode selector: `e6fc5acdf3d5f17e24b6a6d4743249974890a02a`

This is not a claim that the UI matches the concept image or that the app compiles. The implementation has only been edited through source changes; build/tests/device rendering remain intentionally unrun because the user requested no GitHub Actions before 2027-01-01 and no local POCO build. Next source pass should trace graph model/execution semantics, branch-port affordances, and whether the selected node panel is truly available and usable on a phone.

- Node types now have distinct accent colors for conditions, browser/URL, HTTP/API, timing/loops, social publishing, and Android/device actions; TRUE/FALSE branch accents remain green/red.
- Important functional finding from the source trace: `ScriptGraphBuilder` renders manual `ScriptDefinition.connections`, but `ScriptEngine.executeSteps` is driven by the nested `steps` sequence and branch bodies. Therefore a manually drawn arbitrary connection is not yet proven to alter execution order. The UI must not imply that every drawn wire changes runtime behavior. Before calling the visual editor a complete automation builder, align graph editing with the executable model (or constrain connections to supported sequence/branch semantics) and add tests. This is a functional gap, not just a visual polish issue.

- Follow-up source audit: fixed graph zoom/pan so node positions and Bézier wires use the same scaled dp/pixel coordinate transform; switched node placement to offset so panning can move nodes without clamping them away from their wires. Source inspection caught and fixed a missing local density declaration before any build was run.
- Functional correction: graph port gestures reorder the executable top-level sequence only; unsupported Condition TRUE/FALSE connections and nested branch-child connections are rejected with guidance. Legacy arbitrary connections are no longer drawn or exposed as a delete-list, because the current engine executes the ordered ScriptStep tree and nested branches, not arbitrary connection metadata. Regression tests now assert reordered order reaches ScriptEngine execution.
- Integration truthfulness correction: the AI endpoint root probe sends no API key, so it now reports NOT_VERIFIED (reachable only) rather than CONNECTED and the UI exposes that the key/model were not tested. Added pure status mapping tests. Authenticated model/provider verification remains unfinished.
- All of these remain source-only changes. No Gradle tests, lint, build, Actions run, or device runtime verification have occurred.
