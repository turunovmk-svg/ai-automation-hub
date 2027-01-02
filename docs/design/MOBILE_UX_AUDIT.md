# AI Automation Hub — Mobile UX Audit & Design Decisions

Date: 2026-12-28  
Branch: `fix/p0-main-kotlin-compile-2026-12-22`  
Scope: source-level design audit and next-step decisions; no device/emulator validation claimed.

## Evidence inspected

The current Android UI is already implemented with Jetpack Compose in the existing `:app` module. The source tree contains a shared design system/theme and separate screens for the main dashboard, workflow/routes, history, confirmations, permissions, settings, connections, browser, integrations, secrets, schedules, scenario details, and other tools. Relevant files include:

- `app/src/main/java/com/minis/aiautomationhub/ui/DesignSystem.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/HubTheme.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/CommonComponents.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/AppNavigator.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/BottomNavigationBar.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/HomeScreen.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/RoutesScreen.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/HistoryScreen.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/ConfirmationsScreen.kt`
- `app/src/main/java/com/minis/aiautomationhub/ui/RunPreflightDialog.kt`

Bundled font assets exist at `app/src/main/res/font/archivo_variable.ttf` and `ibm_plex_mono_{regular,medium,bold}.ttf`. Production UI should use these bundled assets rather than remote font loading.

## Design conclusions

1. **Refine the existing Compose UI; do not add a parallel web-style UI.** MagicPath is a visual reference and a place to explore information architecture, not a production runtime dependency.
2. **Preserve the established design language.** Graphite background `#0A0B0C`, lime accent `#C6F24E`, warm primary text `#F3F0E8`, Archivo + IBM Plex Mono, disciplined linework, no gradients, no generic rounded-card grid.
3. **Treat the mobile prototype as a concept, not an exact screen specification.** Its four-tab navigation is useful as an information-architecture sketch, but the real app has a broader feature set. Do not hide important existing functionality merely to copy the prototype's navigation.
4. **Converge on a hierarchy before moving components.** Main dashboard answers “what is happening / what needs me”; task detail owns lifecycle and recovery; plan owns ordered steps; approvals own one exact pending action; history owns recorded events; context/memory owns inspectable facts and provenance.
5. **Use real state for status and progress.** Never ship sample percentages, fake timestamps, fabricated checkpoints, or demo approvals in production. If data is unavailable, show a clear unknown/loading/empty/error state.
6. **Use the bundled fonts.** Avoid remote Google Fonts imports in production Android UI and avoid runtime/network dependency for typography.
7. **Approval must explain the exact action.** Include target, scope, reason, expected effect, and relevant risk; the decision must map to the exact pending operation. No generic consent that could be mistaken for approval of unrelated actions.
8. **Persistent Mode needs explicit lifecycle states.** Draft, preflight, running, waiting for approval, paused, recovering, completed, failed/blocked, and stopped should each have distinct wording, iconography/shape, and available actions. Color alone is insufficient.
9. **Mobile-first acceptance is a source + visual gate.** Check 320/360/390 dp, large font/display scaling, IME/keyboard, safe insets, one-hand reach, TalkBack semantics, touch targets, and long labels. Source-level CI is not device-level proof.
10. **Avoid navigation proliferation.** The app has many existing destinations. Group by user intent and frequency, preserve discoverability for secondary tools, and keep high-risk/permission/secret controls deliberate rather than placing every destination in a bottom bar.

## Current audit status

- [x] Located existing Compose navigation, shared theme/design system, common components, and key screen files.
- [x] Confirmed bundled Archivo and IBM Plex Mono font assets are available.
- [x] Recorded mobile-first principles and the new MagicPath revision in the master brief.
- [ ] Full composable-by-composable visual audit of every screen.
- [ ] Confirm all text sizes scale correctly and all primary controls meet touch-target/accessibility expectations.
- [ ] Review exact navigation destinations and back-stack behavior in the running app.
- [ ] Validate 320/360/390 dp layouts with screenshots or preview tests.
- [ ] Map the final design to real runner/checkpoint/approval/memory state models.
- [ ] Implement accepted changes in cohesive batches and run exact-head CI.

## MagicPath current concept

- URL: https://designs.magicpath.ai/v1/gently-soil-1984
- Project ID: `488366624609542144`
- Component ID: `488368363186302976`
- Latest revision ID: `488370028287238144`
- Build completed; rendered visual review remains incomplete.
- Prototype-only actions and sample state must not be mistaken for connected Android functionality.

## Implemented navigation correction (2026-12-28)

- The mobile dock previously rendered five routes and a sixth item labelled «Ещё», but that item navigated directly to Settings; the computed overflow list was unused. This made the remaining declared destinations inaccessible from the dock itself.
- «Ещё» now opens a real Material 3 dropdown containing every overflow route, with the current overflow destination highlighted. Primary destinations expose their selected state through Compose semantics; menu entries retain at least a 48 dp minimum height.
- Navigation partitioning is extracted into `primaryNavigationRoutes()` and `overflowNavigationRoutes()`. `BottomNavigationRoutesTest` asserts that all enum destinations appear exactly once and that advanced routes remain reachable.
- Source change commits: `97ead222f9b99c2c655db4f5674bd87c44110105`, `590357500457587d8def95f849a29232a7c10dc8`, `ec97ecefe3ce84769b9ae7ef0d6ece6e73529a64`, `ed18f97a9f35fa90ee2118debd2b17f9dd47d194`.
- Validation is source/CI-only. No emulator screenshots, device tests, APK packaging, installation, or deployment are claimed.

## Guardrails

Keep PR #23 open, Draft, and unmerged. Preserve base `main` SHA `991d9fb1de1bfb79c3580bd33a62e14d49ab06fd`. Keep one Android app in `:app`. No merge, release, deployment, APK packaging/upload, installation, or device testing without explicit approval.

## План следующих действий

1. Inspect the current navigation model and the key Compose screen implementations in full, starting with Home, Routes/task lifecycle, Confirmations/Preflight, History, DesignSystem, and CommonComponents.
2. Define a compact design token and component inventory against existing source (colors, typography, spacing, status treatments, buttons, fields, banners, list rows, dialogs, empty/error/loading states).
3. Reconcile the four-tab concept with all existing destinations and the actual navigation graph; decide the hierarchy before changing production UI.
4. Implement the first coherent Compose batch in the existing `:app` module, with no fake/demo state.
5. Run source-level CI on the exact new SHA and report unverified device-level checks separately.
