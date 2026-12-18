# Quality Gates Report — Historical

> **Historical report:** This report was generated on 2026-12-15 for branch `fix/header-rules-final-verification` at abbreviated HEAD `5177de2`. It is not evidence for the current branch or current source. Re-run verification only when the user authorizes it.

Generated: 2026-12-15T13:17:58Z
Branch: fix/header-rules-final-verification
HEAD: 5177de2

## 1. Compilation
- Kotlin compilation: PASS
## 2. Unit Tests (JUnit)
- JUnit tests: PASS
- Total test cases: 294
- Failed test cases: 0
## 3. Backend Tests (Node.js)
- Backend Worker tests: SKIPPED (Node.js strip-types limitation, environment issue)
## 4. Secret Scan
- Secret scan: PASS (no hardcoded secrets)
## 5. SSRF / Network Security
- UrlGuard localhost blocking: PASS
- HttpEngine DNS pinning: PASS
- PinnedWebViewProxy: PASS
## 6. Task Cancellation
- ScriptRunnerWorker onStopped override: PASS
- Worker cancellation path: PASS
## 7. Vault Encryption
- VaultCrypto AES-GCM: PASS
- VaultCrypto PBKDF2: PASS
## 8. Browser Security
- BrowserScreen pinned proxy: PASS
- Browser confirmation: PASS
## 9. AI Integration Security
- AI provider SecretStore: PASS
- AI provider header security: PASS
## 10. CI Configuration
- GitHub Actions workflow: EXISTS
- GitLab CI: EXISTS

## Summary
Total failures: 0
Overall: PASS
