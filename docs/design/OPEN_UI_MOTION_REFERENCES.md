# Open UI motion references for AI Automation Hub

These are behavior references, not visual templates. The app keeps its existing “Оперативный лист” system: graphite `#0A0B0C`, paper `#F3F0E8`, signal lime `#C6F24E`, hairline rules, Archivo and IBM Plex Mono. No gradients or copied brand artwork are introduced.

## Sources read

- Repository instructions: [21ar/open-ui/AI.md](https://github.com/21ar/open-ui/blob/main/AI.md). It recommends mapping resting/input/intermediate/commit/cancel states, tracking motion timing from recordings, preserving focus, supporting reduced motion and testing interruption.
- [ChatGPT DESIGN.md](https://github.com/21ar/open-ui/blob/main/guides/apps/chatgpt-49526526/DESIGN.md), reference `2174627008`: use controlled fade/slide, committed state and explicit status feedback rather than decorative motion.
- [Arc Search DESIGN.md](https://github.com/21ar/open-ui/blob/main/guides/apps/arc-search-c21a9d06/DESIGN.md), reference `2328325914`: progress copy and staggered source/result reveal while keeping one visual anchor.
- [Arc Search Summarize Interaction](https://github.com/21ar/open-ui/blob/main/guides/references/1690952624/DESIGN.md): shrink/fade the processing surface into a result state; keep completion and failure understandable.
- [Arc Search AI Generation Loader](https://github.com/21ar/open-ui/blob/main/guides/references/1024906453/DESIGN.md): staggered progress/status reveals and a persistent visual anchor; its gradients are intentionally not adopted.
- [Linear DESIGN.md](https://github.com/21ar/open-ui/blob/main/guides/apps/linear-af502f2b/DESIGN.md), reference `2317348407`, and [Issue Actions Popup](https://github.com/21ar/open-ui/blob/main/guides/references/1379141033/DESIGN.md): concise transitions, stable resting states, no overshoot under reduced motion.
- [ChatGPT Export Button Fill](https://github.com/21ar/open-ui/blob/main/guides/references/1406669000/DESIGN.md): progress must be explicit and completion announced once.

## Applied in the Android app

- Scenario index and recent execution rows enter with a short staggered fade/vertical settle; stable scenario IDs preserve composition identity.
- Telemetry values crossfade/slide when real execution data changes.
- Pending-confirmation banner expands/collapses instead of appearing abruptly.
- Live execution has an animated status surface, indeterminate progress indicator and an explicit Stop action. It remains driven by the existing runner state; it does not simulate progress.
- Motion durations follow Android's system animator setting via `hubMotionDuration`, so disabled animations resolve immediately.
- The Home dashboard now opens a side-effect-free pre-run review showing step effects, validation errors/warnings and missing secret names. Starting is disabled for invalid workflows or missing secrets; cancelling the review does not mark a run as active. The plan never displays request bodies or secret values.
- Graph edges use restrained cubic Bézier curves with crisp endpoint markers; direction is easier to scan on a narrow phone without changing saved node coordinates or gesture hit targets.
- Selected node borders and the active connection port animate their color/weight; pending connection state is still explicit and cancellable by tapping the source port again.
- Existing screen transitions in `AppNavigator.kt` and the drafting-grid/graph gestures are retained.

## Verification checklist

- [ ] Exact-head GitHub Actions Android compile and JVM unit tests.
- [ ] Verify the pre-run dialog on a narrow phone layout and confirm cancel never starts a scenario.
- [ ] Confirm curved edges remain aligned while dragging nodes, zooming and panning.
- [ ] Confirm pending confirmation banner appears/disappears with state changes.
- [ ] Confirm live run status exits on completion, cancellation and failure.
- [ ] Review on narrow phone layout, large font scale and with system animations disabled.
