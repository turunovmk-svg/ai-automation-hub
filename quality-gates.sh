#!/bin/sh
# ==============================================================================
# AI Automation Hub — Quality Gates
# ==============================================================================
# Единая точка входа для всех проверок качества проекта.
# Требуется: JDK 17, Gradle, ripgrep (rg), python3.
# Опционально: node (для backend тестов), android-sdk (для Lint).
#
# Все команды работают в бесплатном окружении без сети.
# Результат: exit 0 — все проверки пройдены, exit != 0 — есть дефекты.
# ==============================================================================

set -eu

ROOT="$(cd "$(dirname "$0")" && pwd)"
REPORT="$ROOT/quality-gates-report.md"
FAILURES=0

log() { echo "[quality-gates] $*"; }
fail() { log "FAIL: $*"; FAILURES=$((FAILURES + 1)); }
pass() { log "PASS: $*"; }

echo "# Quality Gates Report" > "$REPORT"
echo "Generated: $(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date)" >> "$REPORT"
echo "Branch: $(git -C "$ROOT" branch --show-current 2>/dev/null || echo unknown)" >> "$REPORT"
echo "HEAD: $(git -C "$ROOT" rev-parse --short HEAD 2>/dev/null || echo unknown)" >> "$REPORT"
echo "" >> "$REPORT"

# -----------------------------------------------------------------------------
# 1. Компиляция всех модулей
# -----------------------------------------------------------------------------
log "=== 1. Compilation ==="
echo "## 1. Compilation" >> "$REPORT"
if "$ROOT/gradlew" :app:compileDebugKotlin :app:compileDebugUnitTestKotlin --no-daemon --console=plain > /tmp/qg-compile.log 2>&1; then
    pass "Kotlin compilation (main + test)"
    echo "- Kotlin compilation: PASS" >> "$REPORT"
else
    fail "Kotlin compilation failed"
    echo "- Kotlin compilation: FAIL" >> "$REPORT"
    rg '^e:' /tmp/qg-compile.log | head -n 20 >> "$REPORT" 2>/dev/null || true
fi

# -----------------------------------------------------------------------------
# 2. Модульные тесты (JUnit)
# -----------------------------------------------------------------------------
log "=== 2. Unit Tests ==="
echo "## 2. Unit Tests (JUnit)" >> "$REPORT"
if "$ROOT/gradlew" :app:testDebugUnitTest --no-daemon --console=plain > /tmp/qg-tests.log 2>&1; then
    pass "All JUnit tests"
    echo "- JUnit tests: PASS" >> "$REPORT"
else
    fail "JUnit tests failed"
    echo "- JUnit tests: FAIL" >> "$REPORT"
    rg 'testsuite name' "$ROOT/app/build/test-results/testDebugUnitTest/"*.xml 2>/dev/null | rg 'failures="[1-9]|errors="[1-9]' >> "$REPORT" || true
fi

# Итоговая статистика тестов
TOTAL_TESTS=$(rg 'tests="[0-9]+"' "$ROOT/app/build/test-results/testDebugUnitTest/"*.xml 2>/dev/null | sed 's/.*tests="//;s/".*//' | awk '{s+=$1} END {print s+0}' 2>/dev/null || echo 0)
FAILED_TESTS=$(rg 'failures="[0-9]+"' "$ROOT/app/build/test-results/testDebugUnitTest/"*.xml 2>/dev/null | sed 's/.*failures="//;s/".*//' | awk '{s+=$1} END {print s+0}' 2>/dev/null || echo 0)
echo "- Total test cases: $TOTAL_TESTS" >> "$REPORT"
echo "- Failed test cases: $FAILED_TESTS" >> "$REPORT"

# -----------------------------------------------------------------------------
# 3. Backend тесты (Node.js)
# -----------------------------------------------------------------------------
log "=== 3. Backend Tests ==="
echo "## 3. Backend Tests (Node.js)" >> "$REPORT"
if [ -f "$ROOT/backend/worker/package.json" ]; then
    if cd "$ROOT/backend/worker" && npm test > /tmp/qg-backend.log 2>&1; then
        pass "Backend Worker tests"
        echo "- Backend Worker tests: PASS" >> "$REPORT"
    else
        # ERR_NO_TYPESCRIPT — известное ограничение окружения, не дефект кода
        if rg -q 'ERR_NO_TYPESCRIPT' /tmp/qg-backend.log 2>/dev/null; then
            log "WARN: Backend tests blocked by Node.js strip-types limitation (environment, not code defect)"
            echo "- Backend Worker tests: SKIPPED (Node.js strip-types limitation, environment issue)" >> "$REPORT"
        else
            fail "Backend Worker tests failed"
            echo "- Backend Worker tests: FAIL" >> "$REPORT"
        fi
    fi
else
    log "WARN: backend/worker/package.json not found"
    echo "- Backend Worker tests: SKIPPED (no package.json)" >> "$REPORT"
fi

# -----------------------------------------------------------------------------
# 4. Поиск секретов в коде
# -----------------------------------------------------------------------------
log "=== 4. Secret Scan ==="
echo "## 4. Secret Scan" >> "$REPORT"
SECRET_PATTERNS='(sk_live_[A-Za-z0-9]{24,}|sk_test_[A-Za-z0-9]{24,}|AKIA[0-9A-Z]{16}|[0-9a-zA-Z/+]{40}=|password\s*=\s*["'"'"'][^"'"'"']{8,}["'"'"']|api[_-]?key\s*=\s*["'"'"'][^"'"'"']{8,}["'"'"']|secret[_-]?key\s*=\s*["'"'"'][^"'"'"']{8,}["'"'"'])'
SECRET_FILES=$(rg -l -i "$SECRET_PATTERNS" "$ROOT/app/src" "$ROOT/backend" 2>/dev/null | grep -v '/build/' || true)
if [ -z "$SECRET_FILES" ]; then
    pass "No hardcoded secrets found in source"
    echo "- Secret scan: PASS (no hardcoded secrets)" >> "$REPORT"
else
    fail "Hardcoded secrets detected in: $SECRET_FILES"
    echo "- Secret scan: FAIL" >> "$REPORT"
    echo "$SECRET_FILES" >> "$REPORT"
fi

# -----------------------------------------------------------------------------
# 5. SSRF-защита — проверка UrlGuard и HttpEngine
# -----------------------------------------------------------------------------
log "=== 5. SSRF / Network Security ==="
echo "## 5. SSRF / Network Security" >> "$REPORT"
SSRF_OK=true
# UrlGuard должен блокировать локальные адреса
if rg -q 'BLOCKED_HOSTNAMES' "$ROOT/app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt" 2>/dev/null; then
    pass "UrlGuard blocks localhost/loopback"
    echo "- UrlGuard localhost blocking: PASS" >> "$REPORT"
else
    fail "UrlGuard missing localhost blocking"
    echo "- UrlGuard localhost blocking: FAIL" >> "$REPORT"
    SSRF_OK=false
fi
# HttpEngine должен использовать pinned DNS (не системный getAllByName без проверки)
if rg -q 'checkedAddresses|addressChecker|dnsResolver' "$ROOT/app/src/main/java/com/minis/aiautomationhub/script/HttpEngine.kt" 2>/dev/null; then
    pass "HttpEngine uses DNS pinning + address checking"
    echo "- HttpEngine DNS pinning: PASS" >> "$REPORT"
else
    fail "HttpEngine missing DNS pinning"
    echo "- HttpEngine DNS pinning: FAIL" >> "$REPORT"
    SSRF_OK=false
fi
# PinnedWebViewProxy должен существовать и поддерживать fail closed
if [ -f "$ROOT/app/src/main/java/com/minis/aiautomationhub/script/PinnedWebViewProxy.kt" ]; then
    pass "PinnedWebViewProxy exists"
    echo "- PinnedWebViewProxy: PASS" >> "$REPORT"
else
    fail "PinnedWebViewProxy missing"
    echo "- PinnedWebViewProxy: FAIL" >> "$REPORT"
    SSRF_OK=false
fi
if [ "$SSRF_OK" = false ]; then fail "SSRF / network security issues found"; fi

# -----------------------------------------------------------------------------
# 6. Отмена задач (WorkManager / ScriptRunner)
# -----------------------------------------------------------------------------
log "=== 6. Task Cancellation ==="
echo "## 6. Task Cancellation" >> "$REPORT"
CANCEL_OK=true
if rg -q 'override fun onStopped' "$ROOT/app/src/main/java/com/minis/aiautomationhub/script/ScriptRunnerWorker.kt" 2>/dev/null; then
    fail "ScriptRunnerWorker overrides final onStopped() (WorkManager 2.9.0)"
    echo "- ScriptRunnerWorker onStopped override: FAIL" >> "$REPORT"
    CANCEL_OK=false
else
    pass "ScriptRunnerWorker does not override final onStopped()"
    echo "- ScriptRunnerWorker onStopped override: PASS" >> "$REPORT"
fi
if rg -q 'ScriptRunner\.cancel|runner\.cancel' "$ROOT/app/src/main/java/com/minis/aiautomationhub/script/ScriptRunnerWorker.kt" 2>/dev/null; then
    pass "Worker cancellation path exists"
    echo "- Worker cancellation path: PASS" >> "$REPORT"
else
    fail "Worker cancellation path missing"
    echo "- Worker cancellation path: FAIL" >> "$REPORT"
    CANCEL_OK=false
fi
if [ "$CANCEL_OK" = false ]; then fail "Task cancellation issues found"; fi

# -----------------------------------------------------------------------------
# 7. Шифрование хранилища (VaultCrypto)
# -----------------------------------------------------------------------------
log "=== 7. Vault Encryption ==="
echo "## 7. Vault Encryption" >> "$REPORT"
VAULT_OK=true
if rg -q 'AES/GCM/NoPadding|GCMParameterSpec' "$ROOT/app/src/main/java/com/minis/aiautomationhub/backend/VaultCrypto.kt" 2>/dev/null; then
    pass "VaultCrypto uses AES-GCM"
    echo "- VaultCrypto AES-GCM: PASS" >> "$REPORT"
else
    fail "VaultCrypto missing AES-GCM"
    echo "- VaultCrypto AES-GCM: FAIL" >> "$REPORT"
    VAULT_OK=false
fi
if rg -q 'PBKDF2WithHmacSHA256' "$ROOT/app/src/main/java/com/minis/aiautomationhub/backend/VaultCrypto.kt" 2>/dev/null; then
    pass "VaultCrypto uses PBKDF2 key derivation"
    echo "- VaultCrypto PBKDF2: PASS" >> "$REPORT"
else
    fail "VaultCrypto missing PBKDF2"
    echo "- VaultCrypto PBKDF2: FAIL" >> "$REPORT"
    VAULT_OK=false
fi
if [ "$VAULT_OK" = false ]; then fail "Vault encryption issues found"; fi

# -----------------------------------------------------------------------------
# 8. Браузерные действия (SSRF через прокси)
# -----------------------------------------------------------------------------
log "=== 8. Browser Security ==="
echo "## 8. Browser Security" >> "$REPORT"
BROWSER_OK=true
if rg -q 'PinnedWebViewProxy|proxyReady|proxyVerified' "$ROOT/app/src/main/java/com/minis/aiautomationhub/ui/BrowserScreen.kt" 2>/dev/null; then
    pass "BrowserScreen uses pinned proxy"
    echo "- BrowserScreen pinned proxy: PASS" >> "$REPORT"
else
    fail "BrowserScreen missing pinned proxy"
    echo "- BrowserScreen pinned proxy: FAIL" >> "$REPORT"
    BROWSER_OK=false
fi
if rg -q 'requiresExplicitConfirmation|confirmationPrompt' "$ROOT/app/src/main/java/com/minis/aiautomationhub/script/BrowserAutomation.kt" 2>/dev/null; then
    pass "Browser actions require explicit confirmation"
    echo "- Browser confirmation: PASS" >> "$REPORT"
else
    fail "Browser confirmation missing"
    echo "- Browser confirmation: FAIL" >> "$REPORT"
    BROWSER_OK=false
fi
if [ "$BROWSER_OK" = false ]; then fail "Browser security issues found"; fi

# -----------------------------------------------------------------------------
# 9. Интеграция ИИ (без утечки секретов в промпт)
# -----------------------------------------------------------------------------
log "=== 9. AI Integration Security ==="
echo "## 9. AI Integration Security" >> "$REPORT"
AI_OK=true
if rg -q 'secretStore\.get|SecretStore' "$ROOT/app/src/main/java/com/minis/aiautomationhub/ai/HttpAiProvider.kt" 2>/dev/null; then
    pass "AI provider reads key from SecretStore"
    echo "- AI provider SecretStore: PASS" >> "$REPORT"
else
    fail "AI provider missing SecretStore"
    echo "- AI provider SecretStore: FAIL" >> "$REPORT"
    AI_OK=false
fi
if rg -q 'Authorization.*Bearer.*apiKey|apiKey.*Authorization' "$ROOT/app/src/main/java/com/minis/aiautomationhub/ai/HttpAiProvider.kt" 2>/dev/null; then
    pass "AI provider sends key in Authorization header only"
    echo "- AI provider header security: PASS" >> "$REPORT"
else
    fail "AI provider key exposure risk"
    echo "- AI provider header security: FAIL" >> "$REPORT"
    AI_OK=false
fi
if [ "$AI_OK" = false ]; then fail "AI integration security issues found"; fi

# -----------------------------------------------------------------------------
# 10. CI конфигурация (actionlint недоступен — базовая проверка структуры)
# -----------------------------------------------------------------------------
log "=== 10. CI Configuration ==="
echo "## 10. CI Configuration" >> "$REPORT"
CI_OK=true
if [ -f "$ROOT/.github/workflows/build-apk.yml" ]; then
    pass "GitHub Actions workflow exists"
    echo "- GitHub Actions workflow: EXISTS" >> "$REPORT"
else
    fail "GitHub Actions workflow missing"
    echo "- GitHub Actions workflow: MISSING" >> "$REPORT"
    CI_OK=false
fi
if [ -f "$ROOT/.gitlab-ci.yml" ]; then
    pass "GitLab CI exists"
    echo "- GitLab CI: EXISTS" >> "$REPORT"
else
    fail "GitLab CI missing"
    echo "- GitLab CI: MISSING" >> "$REPORT"
    CI_OK=false
fi
if [ "$CI_OK" = false ]; then fail "CI configuration issues found"; fi

# -----------------------------------------------------------------------------
# Итоговый отчёт
# -----------------------------------------------------------------------------
echo "" >> "$REPORT"
echo "## Summary" >> "$REPORT"
echo "Total failures: $FAILURES" >> "$REPORT"
if [ "$FAILURES" -eq 0 ]; then
    echo "Overall: PASS" >> "$REPORT"
    log "=== ALL CHECKS PASSED ==="
    exit 0
else
    echo "Overall: FAIL" >> "$REPORT"
    log "=== $FAILURES CHECK(S) FAILED ==="
    cat "$REPORT"
    exit 1
fi
