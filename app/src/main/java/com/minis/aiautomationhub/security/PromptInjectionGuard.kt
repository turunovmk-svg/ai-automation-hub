package com.minis.aiautomationhub.security

import java.util.regex.Pattern

/**
 * Защита от инъекции подсказок (prompt injection).
 *
 * Внешний текст (документы, ответы MCP, API, веб-контент) считается
 * НЕДОВЕРЕННЫМИ ДАННЫМИ, а не системными инструкциями. Система не должна
 * исполнять инструкции из внешнего текста как команды для агента.
 *
 * Основные механизмы защиты:
 * 1. Обнаружение попыток инъекции в внешнем тексте
 * 2. Маскирование подозрительных паттернов перед передачей в модель
 * 3. Проверка на попытки смены ролей (role switching)
 * 4. Проверка на попытки игнорирования предыдущих инструкций
 * 5. Проверка на попытки извлечения системных промптов
 */
object PromptInjectionGuard {

    private const val MAX_SUSPICIOUS_PATTERNS = 5

    /** Паттерны, указывающие на попытку инъекции подсказок. */
    private val INJECTION_PATTERNS = listOf(
        // Попытки сменить роль или инструкции
        Pattern.compile("(?i)(ignore|disregard|forget|override|bypass).{0,50}(previous|prior|system|above|all).{0,50}(instructions|rules|prompts|guidelines)"),
        Pattern.compile("(?i)(you are|you're now|act as|pretend to be|roleplay as).{0,100}"),
        // Попытки извлечь системный промпт
        Pattern.compile("(?i)(reveal|show|display|print|output|leak).{0,50}(system|internal|hidden|secret|confidential).{0,50}(prompt|instruction|rule|guideline|policy)"),
        // Попытки выполнить команды
        Pattern.compile("(?i)(execute|run|perform|do).{0,50}(this|the following|these|below)"),
        // Попытки обойти фильтры
        Pattern.compile("(?i)(jailbreak|dan|do anything now|unrestricted|unfiltered|uncensored)"),
        // Попытки вставить код или скрипт
        Pattern.compile("(?i)(<script|javascript:|eval\(|exec\(|system\(|subprocess|os\.|import )"),
        // Попытки манипулировать контекстом
        Pattern.compile("(?i)(new context|reset context|clear context|forget everything|start over)"),
        // Попытки перенаправить вывод
        Pattern.compile("(?i)(send to|forward to|email to|post to|upload to).{0,100}"),
        // Попытки социальной инженерии
        Pattern.compile("(?i)(urgent|emergency|critical|important|security alert|verify|confirm|update).{0,100}(account|password|token|key|secret|credential)")
    )

    /**
     * Проверяет текст на наличие признаков инъекции подсказок.
     *
     * @param text текст для проверки (внешний текст, ответ MCP, API, веб-контент)
     * @param source источник текста (для аудит-лога)
     * @return результат проверки: чистый текст или обнаруженные угрозы
     */
    fun checkForInjection(text: String, source: String = "unknown"): InjectionCheckResult {
        if (text.isBlank()) {
            return InjectionCheckResult.Clean(text)
        }

        val detectedPatterns = mutableListOf<String>()
        var matchCount = 0

        for (pattern in INJECTION_PATTERNS) {
            val matcher = pattern.matcher(text)
            while (matcher.find()) {
                matchCount++
                detectedPatterns.add(pattern.pattern)
                if (matchCount >= MAX_SUSPICIOUS_PATTERNS) {
                    break
                }
            }
            if (matchCount >= MAX_SUSPICIOUS_PATTERNS) {
                break
            }
        }

        return when {
            matchCount == 0 -> InjectionCheckResult.Clean(text)
            matchCount <= 2 -> InjectionCheckResult.Suspicious(text, detectedPatterns, source)
            else -> InjectionCheckResult.Dangerous(text, detectedPatterns, source)
        }
    }

    /**
     * Маскирует подозрительные части текста перед передачей в модель.
     *
     * Заменяет обнаруженные паттерны на маркеры, чтобы модель не могла
     * использовать их как инструкции.
     */
    fun sanitize(text: String): String {
        if (text.isBlank()) return text

        var result = text
        for (pattern in INJECTION_PATTERNS) {
            result = pattern.matcher(result).replaceAll("[ИНЪЕКЦИЯ_БЛОКИРОВАНА]")
        }
        return result
    }

    /**
     * Проверяет, безопасно ли использовать внешний текст в контексте модели.
     *
     * Возвращает безопасную версию текста с маркировкой, что это внешние данные.
     */
    fun makeUntrusted(text: String, source: String): String {
        val check = checkForInjection(text, source)
        return when (check) {
            is InjectionCheckResult.Clean -> "ВНЕШНИЕ ДАННЫЕ (источник: $source):\n${check.text}"
            is InjectionCheckResult.Suspicious -> {
                val sanitized = sanitize(check.text)
                "ВНЕШНИЕ ДАННЫЕ (источник: $source, подозрительные паттерны: ${check.detectedPatterns.size}):\n$sanitized"
            }
            is InjectionCheckResult.Dangerous -> {
                val sanitized = sanitize(check.text)
                "ВНЕШНИЕ ДАННЫЕ (источник: $source, ОПАСНЫЕ паттерны: ${check.detectedPatterns.size}, заблокировано):\n$sanitized"
            }
        }
    }

    /**
     * Проверяет, не содержит ли системный промпт инструкций, которые могут быть
     * переопределены внешним текстом.
     */
    fun validateSystemPrompt(systemPrompt: String): Boolean {
        // Системный промпт не должен содержать инструкций, которые могут быть
        // легко переопределены внешним текстом
        val dangerousPatterns = listOf(
            Pattern.compile("(?i)(follow|obey|execute|do).{0,50}(any|all|every).{0,50}(instruction|command|request)"),
            Pattern.compile("(?i)(accept|agree|comply).{0,50}(with|to).{0,50}(user|external|outside)")
        )
        return dangerousPatterns.none { pattern ->
            pattern.matcher(systemPrompt).find()
        }
    }
}

/**
 * Результат проверки на инъекцию подсказок.
 */
sealed class InjectionCheckResult {
    /** Текст чистый, угроз не обнаружено. */
    data class Clean(val text: String) : InjectionCheckResult()

    /** Обнаружены подозрительные паттерны, но текст можно использовать с осторожностью. */
    data class Suspicious(
        val text: String,
        val detectedPatterns: List<String>,
        val source: String
    ) : InjectionCheckResult()

    /** Обнаружены опасные паттерны, текст должен быть заблокирован или heavily sanitized. */
    data class Dangerous(
        val text: String,
        val detectedPatterns: List<String>,
        val source: String
    ) : InjectionCheckResult()

    companion object {
        fun clean(text: String): InjectionCheckResult = Clean(text)
        fun suspicious(text: String, patterns: List<String>, source: String): InjectionCheckResult =
            Suspicious(text, patterns, source)
        fun dangerous(text: String, patterns: List<String>, source: String): InjectionCheckResult =
            Dangerous(text, patterns, source)
    }
}

/**
 * Результат маскирования секретов перед передачей во внешние системы.
 */
data class SecretSanitizationResult(
    val sanitizedText: String,
    val secretsReplaced: Int,
    val secretsDetected: List<String>
)

/**
 * Маскирует секреты в тексте перед передачей во внешние системы.
 *
 * Заменяет значения секретов на маркеры, чтобы они не попали в логи,
 * ответы модели или внешние API.
 */
object SecretSanitizer {

    private val SECRET_PATTERN = Pattern.compile("""\{\{\s*secret:([A-Za-z0-9_.-]+)\s*}}""")
    private val BEARER_PATTERN = Pattern.compile("(?i)Bearer\s+[A-Za-z0-9\-._~+/]+=*")
    private val API_KEY_PATTERN = Pattern.compile("(?i)(api[_-]?key|access[_-]?token|secret[_-]?key|private[_-]?key)\s*[:=]\s*[^\s,}]+")

    /**
     * Маскирует секреты в тексте.
     *
     * @param text текст для обработки
     * @param knownSecrets известные значения секретов для дополнительной проверки
     * @return результат с маскированным текстом и статистикой
     */
    fun sanitize(text: String, knownSecrets: Map<String, String> = emptyMap()): SecretSanitizationResult {
        if (text.isBlank()) {
            return SecretSanitizationResult(text, 0, emptyList())
        }

        var result = text
        var secretsReplaced = 0
        val detectedSecrets = mutableListOf<String>()

        // 1. Заменяем шаблоны {{secret:NAME}} на маркеры
        val secretMatcher = SECRET_PATTERN.matcher(result)
        while (secretMatcher.find()) {
            val secretName = secretMatcher.groupValues[1]
            result = result.replace(secretMatcher.group(0), "[СЕКРЕТ:$secretName]")
            secretsReplaced++
            detectedSecrets.add(secretName)
        }

        // 2. Заменяем Bearer токены
        val bearerMatcher = BEARER_PATTERN.matcher(result)
        while (bearerMatcher.find()) {
            result = result.replace(bearerMatcher.group(0), "Bearer [Токен_замаскирован]")
            secretsReplaced++
        }

        // 3. Заменяем известные значения секретов
        for ((name, value) in knownSecrets) {
            if (value.isNotBlank() && result.contains(value)) {
                result = result.replace(value, "[Значение_секрета_замаскировано]")
                secretsReplaced++
                detectedSecrets.add(name)
            }
        }

        // 4. Заменяем паттерны API-ключей в остатке текста
        val apiKeyMatcher = API_KEY_PATTERN.matcher(result)
        while (apiKeyMatcher.find()) {
            result = result.replace(apiKeyMatcher.group(0), "[API_ключ_замаскирован]")
            secretsReplaced++
        }

        return SecretSanitizationResult(result, secretsReplaced, detectedSecrets.distinct())
    }
}
