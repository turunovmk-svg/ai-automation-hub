# P0 fix notes — AH-P0-FIX-01

Base: `circleci/cloud-build-config` @ `9bfaf7b507371ec2b2161557292ab1df763e72c6`
Review commit (not merged): `d6e2ac3e4947fefe2e9cec68ad0119602649af23`

## Findings on the base itself

- `HttpEngine.pinnedDns` in the base already routes **both** branches through
  `dnsResolver` + `addressChecker` (`resolveCheckedAddresses`); the unchecked
  `InetAddress.getAllByName` fallback exists only in the review commit.
  Therefore `HttpEngine.kt` is intentionally unchanged here.
- `ScriptRunnerWorker.onStopped()` exists in the base and calls
  `ScriptRunner.cancel(scriptId)`. It is intentionally unchanged here.
  **Compile blocker:** with the pinned WorkManager version, `onStopped` is
  `final` in `CoroutineWorker` (`ScriptRunnerWorker.kt:69`), so the base
  does not compile as-is. Fixing the Worker API mismatch is out of scope for
  this minimal change and must be handled separately.
- Additional base compile errors were observed in unrelated files
  (VaultCrypto, IntegrationChecker, TikTokPublisher, UI screens); they block
  any unit-test run on this base.

## Changes

- `ScriptStep.Delay` and HTTP retry delay now poll `ctx.isCancelled()` in
  50 ms quanta (`DELAY_CANCEL_QUANTUM_MS`) and throw `CancellationException`
  promptly instead of waiting out the full delay. This closes the stop path
  where `onStopped` sets the cancel flag but a long Delay ignores it.
- Behavioural tests added:
  - `HttpEngineTest.rejectsMixedPublicAndPrivateDnsAnswersAsAWhole`
  - `HttpEngineTest.customResolverFailureDoesNotFallBackToUncheckedSystemDns`
  - `HttpEngineTest.redirectToBlockedHostStopsBeforeConnectingToTarget`
  - `ScriptEngineTest.cancellation during delay prevents following steps`

## Wrapper

Not added in this commit by design. Verified blob from audit:
`a4b76b9530d66f5e68d973ea569d8e19de379189`, SHA-256
`2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046`
(43 583 bytes, Gradle 8.11.1 wrapper properties already in base).
Add it as a separate change.

## Verification status

Targeted unit tests were attempted locally
(`HttpEngineTest`, `ScriptEngineTest`, `ScriptBackgroundRunContractTest`)
and did **not** execute: compilation of the untouched base fails before
tests run (see above). No test result is claimed.
