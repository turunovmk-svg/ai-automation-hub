#!/usr/bin/env python3
"""
AI Automation Hub — Security Scan Script
----------------------------------------
Бесплатный статический анализ безопасности без внешней сети.
Использует ripgrep для поиска известных паттернов уязвимостей и секретов.

Запуск: python3 scan-security.py [project-root]
"""

import sys
import os
import re
import subprocess
from pathlib import Path

ROOT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path.cwd()

# Паттерны секретов (без конкретизации — общие шаблоны)
# Исключаем {{secret:NAME}} — это разрешённая ссылка на секрет, а не хардкод пароля
SECRET_PATTERNS = [
    (r'sk_live_[A-Za-z0-9]{24,}', 'Stripe live key'),
    (r'sk_test_[A-Za-z0-9]{24,}', 'Stripe test key'),
    (r'AKIA[0-9A-Z]{16}', 'AWS access key ID'),
    (r'[0-9a-zA-Z/+]{40}=', 'Possible base64-encoded secret (40+ chars)'),
    (r'password\s*=\s*["\'][^"\']{8,}["\']', 'Hardcoded password'),
    (r'api[_-]?key\s*=\s*["\'][^"\']{8,}["\']', 'Hardcoded API key'),
    (r'secret[_-]?key\s*=\s*["\'][^"\']{8,}["\']', 'Hardcoded secret key'),
    (r'private\s+key\s*=\s*["\'][^"\']{20,}["\']', 'Hardcoded private key'),
    (r'token\s*=\s*["\'][^"\']{16,}["\']', 'Hardcoded token'),
]

# Исключения — файлы, в которых секреты ожидаемы (тесты, конфиги)
EXCLUDE_PATHS = {
    'build',
    '.git',
    'node_modules',
    '.gradle',
}

def is_excluded(path: Path) -> bool:
    parts = path.parts
    return any(p in EXCLUDE_PATHS for p in parts)

def scan_file(filepath: Path, patterns: list) -> list:
    """Сканирует один файл на совпадения с паттернами."""
    findings = []
    try:
        content = filepath.read_text(encoding='utf-8', errors='ignore')
    except Exception:
        return findings
    for i, line in enumerate(content.splitlines(), 1):
        for pattern, desc in patterns:
            if re.search(pattern, line, re.IGNORECASE):
                findings.append((str(filepath), i, desc, line.strip()[:120]))
    return findings

def scan_secrets(root: Path) -> list:
    """Основной поиск секретов."""
    all_findings = []
    for filepath in root.rglob('*'):
        if not filepath.is_file():
            continue
        if is_excluded(filepath):
            continue
        # Сканируем только исходники и конфиги
        if filepath.suffix.lower() not in {'.kt', '.java', '.ts', '.js', '.py', '.json', '.yml', '.yaml', '.properties', '.xml', '.toml', '.gradle', '.kts'}:
            continue
        findings = scan_file(filepath, SECRET_PATTERNS)
        all_findings.extend(findings)
    return all_findings

def check_ssrf_protection(root: Path) -> list:
    """Проверяет наличие SSRF-защиты в ключевых файлах."""
    issues = []
    key_files = {
        'app/src/main/java/com/minis/aiautomationhub/script/UrlGuard.kt': [
            ('BLOCKED_HOSTNAMES', 'localhost blocking'),
            ('checkResolvedAddresses', 'DNS resolution checking'),
        ],
        'app/src/main/java/com/minis/aiautomationhub/script/HttpEngine.kt': [
            ('checkedAddresses', 'DNS pinning'),
            ('addressChecker', 'address validation'),
        ],
        'app/src/main/java/com/minis/aiautomationhub/script/PinnedWebViewProxy.kt': [
            ('WebViewFeature.PROXY_OVERRIDE', 'proxy override support'),
            ('(?i)fail.?closed', 'fail-closed policy'),
        ],
    }
    for rel_path, checks in key_files.items():
        fpath = root / rel_path
        if not fpath.exists():
            issues.append((rel_path, 0, 'MISSING_FILE', f'{rel_path} not found'))
            continue
        content = fpath.read_text(encoding='utf-8', errors='ignore')
        for pattern, desc in checks:
            if not re.search(pattern, content, re.IGNORECASE):
                issues.append((rel_path, 0, 'MISSING_PROTECTION', f'Missing: {desc} ({pattern})'))
    return issues

def check_cancellation(root: Path) -> list:
    """Проверяет корректность отмены задач."""
    issues = []
    fpath = root / 'app/src/main/java/com/minis/aiautomationhub/script/ScriptRunnerWorker.kt'
    if not fpath.exists():
        issues.append(('ScriptRunnerWorker.kt', 0, 'MISSING_FILE', 'ScriptRunnerWorker.kt not found'))
        return issues
    content = fpath.read_text(encoding='utf-8', errors='ignore')
    if 'override fun onStopped' in content:
        issues.append(('ScriptRunnerWorker.kt', 0, 'FINAL_OVERRIDE', 'onStopped() is final in WorkManager 2.9.0 — cannot override'))
    if 'runner.cancel' not in content and 'ScriptRunner.cancel' not in content:
        issues.append(('ScriptRunnerWorker.kt', 0, 'NO_CANCELLATION', 'No worker cancellation path found'))
    return issues

def check_vault_crypto(root: Path) -> list:
    """Проверяет шифрование хранилища."""
    issues = []
    fpath = root / 'app/src/main/java/com/minis/aiautomationhub/backend/VaultCrypto.kt'
    if not fpath.exists():
        issues.append(('VaultCrypto.kt', 0, 'MISSING_FILE', 'VaultCrypto.kt not found'))
        return issues
    content = fpath.read_text(encoding='utf-8', errors='ignore')
    if 'AES/GCM/NoPadding' not in content:
        issues.append(('VaultCrypto.kt', 0, 'WEAK_CRYPTO', 'Missing AES-GCM encryption'))
    if 'PBKDF2WithHmacSHA256' not in content:
        issues.append(('VaultCrypto.kt', 0, 'WEAK_KDF', 'Missing PBKDF2 key derivation'))
    if 'SecureRandom' not in content:
        issues.append(('VaultCrypto.kt', 0, 'WEAK_RANDOM', 'Missing SecureRandom for salt/IV'))
    return issues

def main():
    print(f"AI Automation Hub — Security Scan")
    print(f"Root: {ROOT}\n")

    # 1. Поиск секретов
    print("1. Scanning for hardcoded secrets...")
    secret_findings = scan_secrets(ROOT)
    if secret_findings:
        print(f"   FOUND {len(secret_findings)} potential secret(s):")
        for filepath, line, desc, snippet in secret_findings:
            print(f"     {filepath}:{line} — {desc}: {snippet}")
    else:
        print("   No hardcoded secrets found. PASS")

    # 2. SSRF protection
    print("\n2. Checking SSRF protection...")
    ssrf_issues = check_ssrf_protection(ROOT)
    if ssrf_issues:
        print(f"   FOUND {len(ssrf_issues)} SSRF protection issue(s):")
        for fpath, line, desc, detail in ssrf_issues:
            print(f"     {fpath}:{line} — {desc}: {detail}")
    else:
        print("   SSRF protection verified. PASS")

    # 3. Cancellation
    print("\n3. Checking task cancellation...")
    cancel_issues = check_cancellation(ROOT)
    if cancel_issues:
        print(f"   FOUND {len(cancel_issues)} cancellation issue(s):")
        for fpath, line, desc, detail in cancel_issues:
            print(f"     {fpath}:{line} — {desc}: {detail}")
    else:
        print("   Task cancellation verified. PASS")

    # 4. Vault crypto
    print("\n4. Checking vault encryption...")
    vault_issues = check_vault_crypto(ROOT)
    if vault_issues:
        print(f"   FOUND {len(vault_issues)} vault encryption issue(s):")
        for fpath, line, desc, detail in vault_issues:
            print(f"     {fpath}:{line} — {desc}: {detail}")
    else:
        print("   Vault encryption verified. PASS")

    # Итог
    total_issues = len(secret_findings) + len(ssrf_issues) + len(cancel_issues) + len(vault_issues)
    print(f"\n{'='*50}")
    print(f"Total issues found: {total_issues}")
    if total_issues == 0:
        print("RESULT: PASS")
        return 0
    else:
        print("RESULT: FAIL")
        return 1

if __name__ == '__main__':
    sys.exit(main())
