# Quality Gates Report
Generated: 2026-12-15T11:49:15Z
Branch: fix/consistent-sensitive-header-rules
HEAD: f2c7c31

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
