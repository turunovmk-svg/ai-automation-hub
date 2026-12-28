# AI Automation Hub — Design Master Brief
Last updated: 2026-12-28
Status: canonical design handoff; concept/prototype stage, not yet integrated into Android UI.

## Why this document exists
This file is the durable handoff for design work if a ChatGPT thread, MiniS session, or design session becomes unavailable. Read this before making new screens or changing the visual language. Keep it in the repository so both collaborators can recover the same decisions from GitHub. Update it when a decision is accepted; do not rely on chat history as the only record.

## Product and design intent
AI Automation Hub is one free Android app that turns a plain-language request into a safe, observable automation workflow. It should feel like a polished operator's instrument—not a rushed prototype, generic AI chat, admin template, or pile of rounded cards.
The primary design question on every screen is: **What is the agent doing, what will happen next, and does it need me?**
Design for a real phone first. Desktop/tablet is an adaptation, never the layout source of truth.

## Non-negotiable project boundaries
- Repository: `turunovmk-svg/ai-automation-hub`
- Working branch / PR: `fix/p0-main-kotlin-compile-2026-12-22`, PR #23: https://github.com/turunovmk-svg/ai-automation-hub/pull/23
- Keep PR #23 open, Draft, and unmerged. Keep `main` base SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd` unchanged.
- No merge, deployment, release, APK packaging/upload, installation, or device testing without explicit user approval.
- Keep one Android application and the single `:app` Gradle module. Do not create a separate diagnostic app.
- GitHub branch/docs are the durable shared source. MagicPath is for design exploration and preview; it does not change Android source code.
- Never claim a visual is implemented in Android just because a MagicPath prototype exists. Label mock data and nonfunctional controls honestly.

## Canonical visual language
- Background graphite: `#0A0B0C`
- Accent lime: `#C6F24E`
- Primary light/paper text: `#F3F0E8`
- Typography: Archivo for interface hierarchy; IBM Plex Mono for technical labels, statuses, IDs, timestamps, and telemetry. Use bundled fonts already in the repository rather than device-dependent fallback.
- No gradients, no generic rounded-card grid, no decorative charts that imply data the app does not have, no unnecessary glow/neon effects.
- Prefer sharp, deliberate geometry; clear alignment; disciplined spacing; restrained borders; high contrast; purposeful negative space; meaningful status color only.
- Motion should explain state changes, be short and restrained, respect Android animator settings/reduced-motion preferences, and never block essential actions.
- Accessibility is a product quality requirement: scalable text, contrast, talkback/content descriptions, visible focus, touch targets, clear error states, and no color-only status communication.

## Information architecture (working proposal)
1. **Главная / Оперативный лист** — current agent/task state, the next action, whether user input is needed, and a compact recent activity feed. Do not invent metrics.
2. **План** — workflow steps, dependencies/branches, upcoming actions, and preflight warnings. The plan must distinguish a proposed action from an executed action.
3. **Память / Контекст** — what the agent is using as context, saved project facts/rules, provenance/confidence where relevant, and controls to inspect/correct it. Avoid presenting guesses as facts.
4. **История / Журнал** — real execution records, status, timestamps, duration, and safe diagnostic detail; filters must correspond to actual data.
5. **Approval gate** — an unmistakable pause state describing the exact pending action, target, reason, potential impact, and approve/reject choices. Approval must be bound to the exact pending action/snapshot, not a vague generic consent.
6. **Task detail / Persistent Mode** — progress through a multi-step task, last completed checkpoint, next step, pause/resume/stop, retry/recovery status, and resource/time limits when available.
7. **Scenario editor** — build and inspect a workflow without implying that a draft is already running. Graph canvas must remain usable on a narrow phone with a safe list/inspector alternative.

Navigation can change after usability review, but each screen must have a clear job and must not duplicate the same information in several places.

## Persistent Mode: design the lifecycle, not just the button
The UI should clearly differentiate:
- Draft / not started
- Preflight / validating
- Running
- Waiting for approval
- Paused by user
- Recovering after interruption
- Completed
- Failed / blocked
- Stopped / cancelled

For each state define: what the user sees, available actions, what is persisted, what happens after process death, and what must never auto-resume. Do not use one ambiguous spinner for all states. Recovery must explain what is known and what remains uncertain; never promise exactly-once external effects unless destination idempotency makes that guarantee real.

## Mobile-first acceptance criteria
Review at minimum a 320–360 dp narrow viewport and a typical 390 dp viewport; then check larger screens as adaptation. Actual device validation remains a separately approved gate.
- Primary task/status is visible without hunting or opening multiple cards.
- Main action and emergency stop/pause are reachable with one hand; destructive or external side-effect actions are explicit.
- Touch targets should be approximately 48 dp where practical; never compress critical actions to fit a decorative layout.
- No clipped labels, overlapping controls, horizontal scrolling for ordinary content, or tiny technical text.
- Use system insets/safe areas correctly; bottom navigation and scroll content must not cover one another.
- Large font/display scaling must preserve hierarchy and critical action visibility; long text wraps intentionally.
- Loading, empty, offline, permission-denied, timeout, partial failure, stale state, and recovery cases receive designed states.
- Keyboard, IME, back navigation, TalkBack/content descriptions, and reduced motion are considered.
- Keep a stable screen hierarchy; do not let live telemetry cause layout jumps.
- Confirm dialogs explain consequences and identify the target action. Never use a generic “Are you sure?” when the exact action can be named.

## Visual quality gate before implementation
For every screen, produce and review:
1. Purpose and primary user question.
2. Information hierarchy and priority action.
3. Default, loading, empty, error, disabled, waiting-for-approval, and completed states as applicable.
4. Narrow-phone layout and large-font layout.
5. Touch-target, contrast, semantics, keyboard/back, and safe-area review.
6. A visual consistency pass against this brief and the other accepted screens.
7. Explicit list of prototype-only behavior vs behavior connected to real app state.

Avoid coding the first attractive screenshot before the whole navigation and state model is coherent. Design the system and key states first, then implement in cohesive batches.

## Existing MagicPath exploration
These are design references, not production screens:
- **Agent OS — Mobile First** (current mobile concept; four tabs: Главная, План, Память, История; includes explicit demo-mode labeling): https://designs.magicpath.ai/v1/gently-soil-1984
  - MagicPath project ID: `488366624609542144`
  - Component ID: `488368363186302976`
  - Revision ID: `488370028287238144` (latest mobile-first pass, build completed 2026-12-28)
- **Command Center** (broader dashboard exploration): https://designs.magicpath.ai/v1/dreamily-ground-9906
  - Component ID: `488367080165486592`
  - Revision ID: `488367080165486593`
- **Agent OS — Persistent Intelligence** (desktop/responsive exploration; use as information architecture reference, not as mobile-first authority): https://designs.magicpath.ai/v1/richly-moon-1080
  - Component ID: `488367637303275520`
- **Earlier compact concept**: https://designs.magicpath.ai/v1/gently-castle-6945
  - Component ID: `488366711200944128`
- MagicPath project ID is `488366624609542144`. Open the project/components from these URLs if a session must be recovered. If a URL no longer works, search MagicPath by the stored project/component IDs; do not recreate blindly.

## Current truth / not yet proven
- The mobile-first MagicPath prototype has a new design pass at revision `488370028287238144` (build completed 2026-12-28). Changes: clearer task state and progress hierarchy, explicit prototype/demo-data warning, approval details disclosure, more coherent plan/memory/audit screens, responsive 320–360 dp adjustments, safe-area-aware bottom navigation, focus states, and reduced-motion handling. This is a visual prototype with demo data and demo interactions; it is **not** wired to the Android app's real runner, checkpoint store, approval queue, or memory engine.
- The Android repository already has a Compose operator UI and bundled Archivo / IBM Plex Mono. The final design should refine and unify existing screens, not introduce a parallel UI framework or duplicate design system.
- A prior index says actual narrow-device and large-font visual review is still unverified. Do not report device-level UX as passed based on source CI or a MagicPath screenshot.
- The app's runtime/backend readiness and CI status are tracked separately in `PROJECT_INDEX.md`, `docs/REQUIREMENTS_LEDGER.md`, and `docs/CONTINUITY.md`. Read those for current engineering truth; this brief is not a substitute for them.

## Recommended design sequence
1. Audit current Compose screens and navigation against the information architecture above; inventory existing reusable components and real state sources.
2. Resolve the end-to-end task lifecycle and approval semantics before finalizing status UI.
3. Review the mobile prototype on narrow widths and large text; remove visual noise, improve readability, and verify all screen-to-screen consistency.
4. Create a compact design-system inventory: colors, type scale, spacing, borders, shapes, status semantics, motion, buttons, fields, banners, list rows, sheets/dialogs, empty/error/loading states.
5. Map each accepted prototype component to existing Compose screens/state models; record any new component and why it is necessary.
6. Implement in cohesive batches in the existing `:app` module; keep mock-only states out of production and preserve actual data provenance.
7. Run only approved source-level GitHub Actions checks on the exact branch SHA. No APK/device/release actions without approval.
8. Update this file and `PROJECT_INDEX.md` with the resulting commit SHA, exact CI run, unresolved issues, and next actions.

## Handoff protocol for ChatGPT and MiniS
At the start of a new session:
1. Read `AGENTS.md`, `README.md`, `PROJECT_INDEX.md`, `docs/CONTINUITY.md`, and this file from the current PR branch.
2. Verify PR #23 state, base SHA, current branch HEAD, and exact-head CI from GitHub before editing.
3. Open the MagicPath mobile-first component using the stored URL/IDs; compare against the current Android source rather than assuming the preview is authoritative.
4. Continue from repository facts, not memory alone. Preserve uncommitted work and unknown files; do not rewrite history.
5. After a coherent design/implementation batch, commit the durable spec/status update to the same PR branch, verify the exact resulting SHA and CI, and report only evidence-backed status.

### План следующих действий
- Keep the mobile-first concept as the leading design direction; do not treat any existing prototype as final.
- Perform a screen/state inventory and mobile usability audit, then converge on one consistent visual system.
- Integrate the accepted design into the existing Compose app only after mapping each screen to real state and actions.
- Keep PR #23 draft/open/unmerged and `main` unchanged; no APK packaging, device testing, merge, deployment, or release without explicit approval.
