package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit-тесты валидатора графа сценария.
 *
 * Запускаются на JVM (./gradlew testDebugUnitTest).
 * Проверяют: обязательные параметры, циклы, битые соединения, дубликаты ID.
 */
class ScriptGraphValidatorTest {

    private fun delay(id: String) = ScriptStep.Delay(1000L, id = id)

    @Test
    fun `valid script has no errors`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Валидный сценарий",
            steps = listOf(delay("d1"), delay("d2"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue("Ожидалось отсутствие ошибок, найдено: $errors", errors.isEmpty())
    }

    @Test
    fun `X publishing step rejects empty or oversized posts`() {
        val valid = ScriptDefinition("x-valid", "X post", steps = listOf(ScriptStep.XPublishText("Hello", id = "x1")))
        assertTrue(ScriptGraphValidator.validate(valid).none { it.severity == Severity.ERROR })
        val invalid = ScriptDefinition("x-invalid", "X post", steps = listOf(ScriptStep.XPublishText("x".repeat(281), id = "x2")))
        assertTrue(ScriptGraphValidator.validate(invalid).any { it.severity == Severity.ERROR })
    }

    @Test
    fun `Android action validates package timeout and required selector`() {
        val valid = ScriptDefinition(
            id = "android-valid",
            name = "Android action",
            steps = listOf(
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.WAIT_FOR_TEXT,
                    targetPackage = "com.example.target",
                    selector = "Continue",
                    timeoutMs = 5_000,
                    id = "android-step"
                )
            )
        )
        assertTrue(ScriptGraphValidator.validate(valid).none { it.severity == Severity.ERROR })

        val invalid = valid.copy(steps = listOf(
            ScriptStep.AndroidAppAction(
                operation = AndroidActionOperation.CLICK_TEXT,
                targetPackage = "com..target",
                selector = "",
                timeoutMs = 60_000,
                id = "android-invalid"
            )
        ))
        val errors = ScriptGraphValidator.validate(invalid).filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("package", ignoreCase = true) })
        assertTrue(errors.any { it.message.contains("timeout", ignoreCase = true) })
        assertTrue(errors.any { it.message.contains("selector", ignoreCase = true) })
    }

    @Test
    fun `http request without url produces error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Битый HTTP",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "", id = "h1"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("URL") })
    }

    @Test
    fun `http request with non-http scheme produces error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "FTP HTTP",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "ftp://example.com", id = "h1"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("http") })
    }

    @Test
    fun `set variable without name produces error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Битая переменная",
            steps = listOf(ScriptStep.SetVariable(name = "", value = ScriptValue.Str("0"), id = "v1"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("имя") })
    }

    @Test
    fun `cycle through connections produces error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Цикл",
            steps = listOf(delay("d1"), delay("d2")),
            connections = mapOf("d1" to listOf("d2"), "d2" to listOf("d1"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue("Ожидалась ошибка цикла, получено: $errors", errors.any { it.message.contains("цикл", ignoreCase = true) })
    }

    @Test
    fun `broken connection to missing step produces warning`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Битая связь",
            steps = listOf(delay("d1")),
            connections = mapOf("d1" to listOf("missing-step"))
        )
        val warnings = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.WARNING }
        assertTrue("Ожидалось предупреждение о битой связи, получено: $warnings",
            warnings.any { it.message.contains("неизвестный", ignoreCase = true) })
    }

    @Test
    fun `condition with empty branches produces error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Пустое условие",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"),
                    operator = ">=",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "c1"
                )
            )
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.message.contains("ветви") })
    }

    @Test
    fun `graph builder creates true and false ports for condition`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Str("{{x}}"),
            operator = ">=",
            right = ScriptValue.Num(1.0),
            onTrue = listOf(delay("t1")),
            onFalse = listOf(delay("f1")),
            id = "c1"
        )
        val script = ScriptDefinition(id = "s1", name = "Условие", steps = listOf(condition))
        val graph = ScriptGraphBuilder.build(script)

        val conditionNode = graph.nodes.first { it.stepId == "c1" }
        assertEquals(listOf("true", "false"), conditionNode.ports.map { it.id })

        val trueEdge = graph.edges.firstOrNull { it.fromStepId == "c1" && it.fromPortId == "true" }
        val falseEdge = graph.edges.firstOrNull { it.fromStepId == "c1" && it.fromPortId == "false" }
        assertEquals("t1", trueEdge?.toStepId)
        assertEquals("f1", falseEdge?.toStepId)

        val branchLabels = graph.nodes.filter { it.isBranchChild }.map { it.branchLabel }.toSet()
        assertTrue(branchLabels.contains("TRUE"))
        assertTrue(branchLabels.contains("FALSE"))
    }

    @Test
    fun `sequential steps are connected in order`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Последовательность",
            steps = listOf(delay("d1"), delay("d2"), delay("d3"))
        )
        val graph = ScriptGraphBuilder.build(script)
        val sequential = graph.edges.filter { it.fromPortId == "out" }
        assertEquals(2, sequential.size)
        assertEquals("d2", sequential[0].toStepId)
        assertEquals("d3", sequential[1].toStepId)
    }

    @Test
    fun `duplicate step ids produce error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Дубликаты",
            steps = listOf(delay("dup"), delay("dup"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue("Ожидалась ошибка дубликата, получено: $errors", errors.any { it.message.contains("Дубликат") })
    }

    @Test
    fun `manual connections do not create false cycle`() {
        // Сценарий с последовательностью + ручной связью вперёд — циклов быть не должно
        val script = ScriptDefinition(
            id = "s1",
            name = "С прямой связью",
            steps = listOf(delay("d1"), delay("d2"), delay("d3")),
            connections = mapOf("d1" to listOf("d3"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue("Ложное срабатывание цикла: $errors", errors.isEmpty())
    }

    @Test
    fun `self connection produces cycle error`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Самоссылка",
            steps = listOf(delay("d1")),
            connections = mapOf("d1" to listOf("d1"))
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue("Ожидалась ошибка цикла, получено: $errors",
            errors.any { it.message.contains("цикл", ignoreCase = true) })
    }
    @Test
    fun `validates nested HTTP URLs inside loop bodies`() {
        val nested = ScriptStep.HttpRequest(method = "GET", url = "javascript:alert(1)", id = "nested-http")
        val script = ScriptDefinition(
            id = "s1",
            name = "nested validation",
            steps = listOf(ScriptStep.Loop(count = 1, body = listOf(nested), id = "loop"))
        )
        val issues = ScriptGraphValidator.validate(script)
        assertTrue(issues.any { it.stepId == "nested-http" && it.severity == Severity.ERROR })
    }

    @Test
    fun `detects duplicate IDs inside confirmation branches and loop bodies`() {
        val sharedId = "duplicate"
        val script = ScriptDefinition(
            id = "s1",
            name = "nested duplicate",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Continue?",
                    onConfirm = listOf(ScriptStep.Log("confirm", id = sharedId)),
                    onCancel = emptyList(),
                    id = "confirm"
                ),
                ScriptStep.Loop(count = 1, body = listOf(ScriptStep.Log("loop", id = sharedId)), id = "loop")
            )
        )
        val issues = ScriptGraphValidator.validate(script)
        assertTrue(issues.any { it.stepId == sharedId && it.severity == Severity.ERROR && it.message.contains("Дубликат") })
    }

    @Test
    fun `rejects invalid nested variable names`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "nested variable",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Continue?",
                    onConfirm = listOf(ScriptStep.SetVariable("not valid", ScriptValue.Str("x"), id = "bad-var")),
                    onCancel = emptyList(),
                    id = "confirm"
                )
            )
        )
        val issues = ScriptGraphValidator.validate(script)
        assertTrue(issues.any { it.stepId == "bad-var" && it.severity == Severity.ERROR })
    }

    @Test
    fun `rejects inline credentials in imported HTTP headers query and body`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "inline credentials",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://example.com/api",
                    headers = mapOf("Authorization" to "Bearer hardcoded"),
                    query = mapOf("access_token" to "hardcoded"),
                    body = """{"password":"hardcoded"}""",
                    id = "unsafe-http"
                )
            )
        )
        val errors = ScriptGraphValidator.validate(script).filter { it.severity == Severity.ERROR }
        assertTrue(errors.any { it.stepId == "unsafe-http" && it.message.contains("учётные данные") })
    }

    @Test
    fun `allows HTTP credential placeholders in header query and body`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "placeholder credentials",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://example.com/api",
                    headers = mapOf("Authorization" to "Bearer {{secret:API_TOKEN}}"),
                    query = mapOf("access_token" to "{{secret:API_TOKEN}}"),
                    body = """{"password":"{{secret:LOGIN_PASSWORD}}"}""",
                    id = "safe-http"
                )
            )
        )
        val errors = ScriptGraphValidator.validate(script).filter { it.severity == Severity.ERROR }
        assertTrue(errors.none { it.stepId == "safe-http" })
    }

    @Test
    fun `rejects ordinary variables in sensitive HTTP fields`() {
        val script = ScriptDefinition(
            id = "s1", name = "unsafe variable credential",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api?access_token={{tokenVar}}",
                headers = mapOf("Authorization" to "Bearer {{tokenVar}}"),
                body = """{"token":"{{tokenVar}}"}""", id = "unsafe-var"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "unsafe-var" && it.severity == Severity.ERROR })
    }

    @Test
    fun `rejects literal credential URL query values but allows secret placeholders`() {
        val literal = ScriptDefinition(
            id = "s1", name = "literal URL token",
            steps = listOf(ScriptStep.HttpRequest("GET", "https://example.com/api?access_token=hardcoded", id = "literal"))
        )
        val placeholder = ScriptDefinition(
            id = "s2", name = "placeholder URL token",
            steps = listOf(ScriptStep.HttpRequest("GET", "https://example.com/api?access_token={{secret:API_TOKEN}}", id = "placeholder"))
        )
        assertTrue(ScriptGraphValidator.validate(literal).any { it.stepId == "literal" && it.severity == Severity.ERROR })
        assertTrue(ScriptGraphValidator.validate(placeholder).none { it.stepId == "placeholder" && it.severity == Severity.ERROR })
    }

    // --- Cross-component consistency (AH-HEADER-RULES-CONSISTENCY-02) ---

    @Test
    fun `graph accepts Authorization Bearer secret placeholder`() {
        val script = ScriptDefinition(
            id = "s1", name = "auth secret",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("Authorization" to "Bearer {{secret:API_TOKEN}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects Authorization variable placeholder`() {
        val script = ScriptDefinition(
            id = "s1", name = "auth variable",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("Authorization" to "{{tokenVar}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects Authorization Bearer with trailing text`() {
        val script = ScriptDefinition(
            id = "s1", name = "auth trailing",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("Authorization" to "Bearer {{secret:API_TOKEN}} extra"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph accepts variable placeholder in non-auth sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header variable",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-Session-Token" to "{{sessionToken}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph accepts secret placeholder in non-auth sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header secret",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-API-Key" to "{{secret:API_KEY}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects prefix before placeholder in sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header prefix",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-API-Key" to "prefix {{secret:API_TOKEN}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects suffix after placeholder in sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header suffix",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-API-Key" to "{{secret:API_TOKEN}} suffix"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects two placeholders in sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header double",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-API-Key" to "{{secret:KEY1}}{{secret:KEY2}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects unclosed brace in sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header unclosed",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-API-Key" to "{{secret:API_TOKEN"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects invalid variable name in sensitive header`() {
        val script = ScriptDefinition(
            id = "s1", name = "header invalid var",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-API-Key" to "{{123invalid}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph accepts empty variable name placeholder at template level`() {
        // An empty variable value resolved at runtime is a runtime concern,
        // not a template validation failure. The template {{emptyVar}} has
        // a valid non-empty variable name and correct syntax.
        val script = ScriptDefinition(
            id = "s1", name = "header empty var",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                headers = mapOf("X-Custom-Token" to "{{emptyVar}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    // --- Sensitive body fields with variables (AH-HEADER-RULES-CONSISTENCY-04) ---

    @Test
    fun `graph accepts secret placeholder in sensitive body field`() {
        val script = ScriptDefinition(
            id = "s1", name = "body secret placeholder",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"password":"{{secret:API_KEY}}"}""",
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph accepts variable placeholder in sensitive body field`() {
        val script = ScriptDefinition(
            id = "s1", name = "body variable placeholder",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"api_key":"{{apiToken}}"}""",
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects literal token in sensitive body field`() {
        val script = ScriptDefinition(
            id = "s1", name = "body literal token",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"password":"hardcoded-secret"}""",
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects variable prefix in sensitive body field`() {
        val script = ScriptDefinition(
            id = "s1", name = "body variable prefix",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"password":"prefix {{secret:API_KEY}}"}""",
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects variable suffix in sensitive body field`() {
        val script = ScriptDefinition(
            id = "s1", name = "body variable suffix",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"api_key":"{{secret:API_KEY}} suffix"}""",
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph rejects authorization with variable placeholder`() {
        val script = ScriptDefinition(
            id = "s1", name = "body auth variable",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"password":"{{apiToken}}"}""",
                headers = mapOf("Authorization" to "{{apiToken}}"),
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).any { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `graph accepts non-sensitive body field without credentials`() {
        val script = ScriptDefinition(
            id = "s1", name = "body non-sensitive",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/api",
                body = """{"message":"hello world"}""",
                id = "step1"
            ))
        )
        assertTrue(ScriptGraphValidator.validate(script).none { it.stepId == "step1" && it.severity == Severity.ERROR })
    }

    @Test
    fun `connections to nested steps are recognized for cycle validation`() {
        val nested = delay("nested-delay")
        val script = ScriptDefinition(
            id = "nested-connection-cycle",
            name = "Связь с вложенным шагом",
            steps = listOf(
                ScriptStep.Loop(count = 1, body = listOf(nested), id = "loop"),
                delay("after-loop")
            ),
            connections = mapOf(
                "nested-delay" to listOf("after-loop"),
                "after-loop" to listOf("nested-delay")
            )
        )

        val issues = ScriptGraphValidator.validate(script)
        assertTrue(
            "Вложенный шаг должен распознаваться, а цикл — обнаруживаться: $issues",
            issues.any { it.severity == Severity.ERROR && it.message.contains("цикл", ignoreCase = true) }
        )
        assertTrue(
            "Связь с существующим вложенным шагом не должна считаться неизвестной: $issues",
            issues.none { it.message.contains("неизвестного шага nested-delay", ignoreCase = true) ||
                it.message.contains("неизвестный шаг nested-delay", ignoreCase = true) }
        )
    }


    @Test
    fun `rejects inline API keys in underscore query parameter names`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "underscore API key",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    query = mapOf("api_key" to "hardcoded-secret"),
                    id = "unsafe-query"
                )
            )
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(
            "Underscore spelling must not bypass inline credential validation: $errors",
            errors.any { it.stepId == "unsafe-query" && it.message.contains("учётные данные") }
        )
    }

    @Test
    fun `rejects hyphenated credential names in literal URL queries`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "hyphenated URL credential",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api?access-token=hardcoded-secret",
                    id = "unsafe-url-query"
                )
            )
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(
            "Hyphenated URL credential names must not bypass validation: $errors",
            errors.any { it.stepId == "unsafe-url-query" && it.message.contains("учётные данные") }
        )
    }

    @Test
    fun `rejects separator variants of authorization header names`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "authorization aliases",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    headers = mapOf(
                        "authori_zation" to "Bearer hardcoded-secret",
                        "proxy_authorization" to "{{tokenVar}}"
                    ),
                    id = "unsafe-auth-aliases"
                )
            )
        )
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(
            "Separator variants must retain strict authorization validation: $errors",
            errors.any { it.stepId == "unsafe-auth-aliases" && it.message.contains("учётные данные") }
        )
    }

    @Test
    fun `cross origin redirect strips separator variants of sensitive headers`() {
        val headers = mutableMapOf(
            "authori_zation" to "Bearer {{secret:API_TOKEN}}",
            "proxy_authorization" to "Bearer {{secret:PROXY_TOKEN}}",
            "X_API_KEY" to "{{secret:API_KEY}}",
            "Accept" to "application/json"
        )

        stripSensitiveHeadersOnCrossOriginRedirect(headers)

        assertEquals(mapOf("Accept" to "application/json"), headers)
    }

    @Test
    fun `graph exposes Loop Foreach and confirmation branch children`() {
        val script = ScriptDefinition(
            id = "nested-graph",
            name = "nested graph",
            steps = listOf(
                ScriptStep.Loop(count = 2, body = listOf(ScriptStep.Log("loop child", id = "loop-child")), id = "loop"),
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.Log("foreach child", id = "foreach-child")),
                    id = "foreach"
                ),
                ScriptStep.UserConfirmation(
                    prompt = "Continue?",
                    onConfirm = listOf(ScriptStep.Log("confirmed", id = "confirmed-child")),
                    onCancel = listOf(ScriptStep.Log("cancelled", id = "cancelled-child")),
                    id = "confirm"
                )
            )
        )
        val graph = ScriptGraphBuilder.build(script)
        val ids = graph.nodes.map { it.stepId }.toSet()
        assertTrue(ids.containsAll(setOf("loop-child", "foreach-child", "confirmed-child", "cancelled-child")))
        assertTrue(graph.edges.contains(GraphEdge("loop", "body", "loop-child")))
        assertTrue(graph.edges.contains(GraphEdge("foreach", "body", "foreach-child")))
        assertTrue(graph.edges.contains(GraphEdge("confirm", "confirm", "confirmed-child")))
        assertTrue(graph.edges.contains(GraphEdge("confirm", "cancel", "cancelled-child")))
        assertTrue(graph.nodes.filter { it.stepId.endsWith("-child") }.all { it.isBranchChild })
    }

    @Test
    fun `validator rejects blank and malformed step IDs`() {
        val blank = ScriptDefinition(
            id = "blank-id",
            name = "Blank ID",
            steps = listOf(ScriptStep.Log("message", id = ""))
        )
        val malformed = ScriptDefinition(
            id = "bad-id",
            name = "Bad ID",
            steps = listOf(ScriptStep.Log("message", id = "step with spaces"))
        )

        assertTrue(ScriptGraphValidator.validate(blank).any {
            it.severity == Severity.ERROR && it.message.contains("Step ID")
        })
        assertTrue(ScriptGraphValidator.validate(malformed).any {
            it.severity == Severity.ERROR && it.message.contains("Step ID")
        })
    }


    @Test
    fun `validator rejects custom edges that the engine would ignore`() {
        val script = ScriptDefinition(
            id = "non-executable-edge",
            name = "Non-executable edge",
            steps = listOf(
                ScriptStep.Log("first", id = "first"),
                ScriptStep.Log("second", id = "second")
            ),
            connections = mapOf("second" to listOf("first"))
        )

        val issues = ScriptGraphValidator.validate(script)
        assertTrue(issues.any {
            it.severity == Severity.ERROR && it.message.contains("не исполняется движком")
        })
    }



    @Test
    fun `free-form reorder rejects a condition as either endpoint`() {
        val condition = ScriptStep.Condition(
            left = "x",
            operator = "==",
            right = "1",
            onTrue = listOf(ScriptStep.Log("yes", id = "yes")),
            onFalse = listOf(ScriptStep.Log("no", id = "no")),
            id = "condition"
        )
        val ordinary = ScriptStep.Log("ordinary", id = "ordinary")
        val script = ScriptDefinition(
            id = "reorder-condition",
            name = "Reorder condition",
            steps = listOf(ordinary, condition)
        )

        assertNull(reorderTopLevelStepAfter(script, "ordinary", "condition"))
        assertNull(reorderTopLevelStepAfter(script, "condition", "ordinary"))
    }

}
