package com.minis.aiautomationhub.skills

import org.json.JSONArray
import org.json.JSONObject

/**
 * Декларативный манифест навыка MiniS.
 *
 * Навык описывается манифестом (метаданные + параметры + разрешения), но НЕ содержит
 * исполняемого кода. Параметр "sandbox" и чёрный список разрешений гарантируют, что
 * импортированный манифест не может затребовать сеть, секреты или произвольное выполнение.
 *
 * Формат вдохновлён Agent Skills / obsidian-skills, но не копирует его один в один:
 * он адаптирован под локального детерминированного исполнителя сценариев.
 *
 * @property id уникальный идентификатор навыка (slug)
 * @property version версия в формате semver (major.minor.patch)
 * @property name человекочитаемое имя
 * @property description краткое описание
 * @property author автор (опционально)
 * @property parameters список параметров навыка
 * @property requiredPermissions требуемые разрешения (только из белого списка, без сети/секретов)
 * @property allowedTools допустимые инструменты/шаги (только поддерживаемые исполнителем)
 * @property sandbox всегда true для импортируемых навыков — изоляция обязательна
 */
data class SkillManifest(
    val id: String,
    val version: String,
    val name: String,
    val description: String,
    val author: String?,
    val parameters: List<SkillParameter>,
    val requiredPermissions: List<String>,
    val allowedTools: List<String>,
    val sandbox: Boolean
) {
    companion object {
        private val ID_PATTERN = Regex("^[a-z0-9][a-z0-9-]{0,63}$")
        private val VERSION_PATTERN = Regex("^\\d+\\.\\d+\\.\\d+$")
        private val PARAM_NAME_PATTERN = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")

        /** Разрешения, которые навык может затребовать (белый список). Сеть и секреты — запрещены. */
        val ALLOWED_PERMISSIONS = setOf(
            "notifications",        // показ уведомлений о выполнении
            "exact-alarm",          // точные будильники (Android 12+)
            "foreground-service"    // foreground service для длительных задач
        )

        /** Запрещённые разрешения — никогда не должны попадать в манифест. */
        val FORBIDDEN_PERMISSIONS = setOf(
            "internet", "network", "network-state",
            "read-contacts", "write-contacts",
            "read-sms", "send-sms",
            "camera", "microphone", "record-audio",
            "read-external-storage", "write-external-storage",
            "access-fine-location", "access-coarse-location",
            "read-phone-state", "call-phone",
            "secrets", "keystore", "credentials"
        )

        /** Инструменты/шаги, которые поддерживает текущий исполнитель (ScriptStep). */
        val ALLOWED_TOOLS = setOf(
            "set-variable", "delay", "condition", "notification",
            "user-confirmation", "launch-app"
        )

        private const val MAX_MANIFEST_SIZE = 32 * 1024
        private const val MAX_PARAMS = 20

        /**
         * Парсит и валидирует манифест из JSON-строки.
         * Бросает IllegalArgumentException с понятным сообщением при любой ошибке.
         * Никакой код из манифеста не исполняется — только чтение полей.
         */
        fun parse(json: String): SkillManifest {
            if (json.isBlank()) throw IllegalArgumentException("Manifest is empty")
            if (json.length > MAX_MANIFEST_SIZE) {
                throw IllegalArgumentException("Manifest exceeds ${MAX_MANIFEST_SIZE} bytes")
            }
            val obj = try {
                JSONObject(json)
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid manifest JSON: ${e.message}")
            }

            val id = obj.getString("id").trim()
            if (!ID_PATTERN.matches(id)) {
                throw IllegalArgumentException("Invalid skill id (slug, lowercase, 1-64 chars): \"$id\"")
            }

            val version = obj.getString("version").trim()
            if (!VERSION_PATTERN.matches(version)) {
                throw IllegalArgumentException("Invalid version (expected major.minor.patch): \"$version\"")
            }

            val name = obj.getString("name").trim()
            if (name.isBlank()) throw IllegalArgumentException("Skill name must not be blank")

            val description = obj.getString("description").trim()
            if (description.isBlank()) throw IllegalArgumentException("Skill description must not be blank")

            val author = if (obj.has("author") && !obj.isNull("author")) obj.getString("author").trim() else null

            // sandbox обязан быть true — иначе отклоняем (нет безопасного исполнителя для "false")
            val sandbox = obj.optBoolean("sandbox", true)
            if (!sandbox) {
                throw IllegalArgumentException("sandbox=false is not allowed: no safe executor for unsandboxed skills")
            }

            // parameters
            val paramsArray = obj.optJSONArray("parameters") ?: JSONArray()
            if (paramsArray.length() > MAX_PARAMS) {
                throw IllegalArgumentException("Too many parameters (max $MAX_PARAMS)")
            }
            val params = mutableListOf<SkillParameter>()
            val seenNames = mutableSetOf<String>()
            for (i in 0 until paramsArray.length()) {
                val p = paramsArray.getJSONObject(i)
                val pname = p.getString("name").trim()
                if (!PARAM_NAME_PATTERN.matches(pname)) {
                    throw IllegalArgumentException("Invalid parameter name: \"$pname\"")
                }
                if (!seenNames.add(pname)) {
                    throw IllegalArgumentException("Duplicate parameter name: $pname")
                }
                val ptype = p.getString("type").trim()
                if (ptype !in setOf("string", "number", "boolean")) {
                    throw IllegalArgumentException("Unsupported parameter type \"$ptype\" for $pname (allowed: string, number, boolean)")
                }
                val pdesc = p.optString("description", "").trim()
                val preq = p.optBoolean("required", true)
                params.add(SkillParameter(pname, ptype, pdesc, preq))
            }

            // requiredPermissions — только белый список, чёрный список отклоняется явно
            val perms = mutableListOf<String>()
            val permsArray = obj.optJSONArray("requiredPermissions") ?: JSONArray()
            for (i in 0 until permsArray.length()) {
                val perm = permsArray.getString(i).trim().lowercase()
                if (perm in FORBIDDEN_PERMISSIONS) {
                    throw IllegalArgumentException("Forbidden permission in manifest: $perm")
                }
                if (perm !in ALLOWED_PERMISSIONS) {
                    throw IllegalArgumentException("Unknown/unsupported permission: $perm (allowed: $ALLOWED_PERMISSIONS)")
                }
                perms.add(perm)
            }

            // allowedTools — только поддерживаемые исполнителем шаги
            val tools = mutableListOf<String>()
            val toolsArray = obj.optJSONArray("allowedTools") ?: JSONArray()
            for (i in 0 until toolsArray.length()) {
                val tool = toolsArray.getString(i).trim()
                if (tool !in ALLOWED_TOOLS) {
                    throw IllegalArgumentException("Unsupported tool \"$tool\" (allowed: $ALLOWED_TOOLS)")
                }
                tools.add(tool)
            }

            // Отклоняем попытку встроить исполняемый код в манифест
            for (key in obj.keys()) {
                if (key in setOf("code", "script", "exec", "shell", "javascript", "url", "endpoint", "command")) {
                    throw IllegalArgumentException("Manifest must not contain executable/network field: $key")
                }
            }

            return SkillManifest(
                id = id,
                version = version,
                name = name,
                description = description,
                author = author,
                parameters = params,
                requiredPermissions = perms,
                allowedTools = tools,
                sandbox = true
            )
        }
    }
}

/**
 * Параметр навыка в манифесте.
 */
data class SkillParameter(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean
)
