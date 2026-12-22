package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `validates long sequential graph without recursive stack growth`() {
        val steps = (0 until 12_000).map { index -> delay("d$index") }
        val script = ScriptDefinition(
            id = "long-sequence",
            name = "Long sequence",
            steps = steps
        )

        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }

        assertTrue("Expected no errors for a long sequential graph, found: $errors", errors.isEmpty())
    }


    @Test
    fun `validator handles deeply nested workflows and recognizes nested connection IDs`() {
        var nested: ScriptStep = ScriptStep.HttpRequest(
            method = "GET",
            url = "",
            id = "deep-http"
        )
        repeat(2_500) { index ->
            nested = ScriptStep.Loop(
                count = 1,
                body = listOf(nested),
                id = "nested-loop-$index"
            )
        }
        val script = ScriptDefinition(
            id = "deeply-nested",
            name = "Deeply nested",
            steps = listOf(nested),
            connections = mapOf("deep-http" to listOf("nested-loop-0"))
        )

        val issues = ScriptGraphValidator.validate(script)

        assertTrue(issues.any { it.stepId == "deep-http" && it.severity == Severity.ERROR })
        assertFalse(issues.any { it.message.contains("Соединение начинается") })
        assertFalse(issues.any { it.message.contains("Соединение указывает") })
    }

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
    fun `graph builder includes recursively nested branch and loop nodes`() {
        val deepest = delay("deepest")
        val nestedCondition = ScriptStep.Condition(
            left = ScriptValue.Bool(true),
            operator = "==",
            right = ScriptValue.Bool(true),
            onTrue = listOf(deepest),
            onFalse = emptyList(),
            id = "nested-condition"
        )
        val loop = ScriptStep.Loop(count = 2, body = listOf(nestedCondition), id = "loop")
        val confirmChild = delay("confirm-child")
        val cancelChild = delay("cancel-child")
        val confirmation = ScriptStep.UserConfirmation(
            "Continue?",
            onConfirm = listOf(confirmChild),
            onCancel = listOf(cancelChild),
            id = "confirmation"
        )
        val root = ScriptStep.Condition(
            left = ScriptValue.Bool(true),
            operator = "==",
            right = ScriptValue.Bool(true),
            onTrue = listOf(loop),
            onFalse = listOf(confirmation),
            id = "root"
        )

        val graph = ScriptGraphBuilder.build(
            ScriptDefinition(id = "nested-graph", name = "Nested graph", steps = listOf(root))
        )
        val nodesById = graph.nodes.associateBy { it.stepId }

        listOf("root", "loop", "nested-condition", "deepest", "confirmation", "confirm-child", "cancel-child")
            .forEach { id -> assertTrue("Missing graph node $id", nodesById.containsKey(id)) }
        assertEquals(listOf("confirm", "cancel"), nodesById.getValue("confirmation").ports.map { it.id })
        assertTrue(graph.edges.contains(GraphEdge("root", "true", "loop")))
        assertTrue(graph.edges.contains(GraphEdge("loop", "body", "nested-condition")))
        assertTrue(graph.edges.contains(GraphEdge("nested-condition", "true", "deepest")))
        assertTrue(graph.edges.contains(GraphEdge("confirmation", "confirm", "confirm-child")))
        assertTrue(graph.edges.contains(GraphEdge("confirmation", "cancel", "cancel-child")))
        assertEquals(graph.edges.size, graph.edges.toSet().size)
    }

    @Test
    fun `condition and confirmation branches reconnect to following siblings`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Bool(true),
            operator = "==",
            right = ScriptValue.Bool(true),
            onTrue = listOf(delay("true-first"), delay("true-last")),
            onFalse = listOf(delay("false-last")),
            id = "condition"
        )
        val confirmation = ScriptStep.UserConfirmation(
            prompt = "Continue?",
            onConfirm = listOf(delay("confirmed")),
            onCancel = listOf(delay("cancelled")),
            id = "confirmation"
        )
        val tail = delay("tail")
        val graph = ScriptGraphBuilder.build(
            ScriptDefinition(
                id = "branch-continuation",
                name = "Branch continuation",
                steps = listOf(condition, confirmation, tail)
            )
        )

        assertTrue(graph.edges.contains(GraphEdge("true-first", "out", "true-last")))
        assertTrue(graph.edges.contains(GraphEdge("true-last", "out", "confirmation")))
        assertTrue(graph.edges.contains(GraphEdge("false-last", "out", "confirmation")))
        assertTrue(graph.edges.contains(GraphEdge("confirmed", "out", "tail")))
        assertTrue(graph.edges.contains(GraphEdge("cancelled", "out", "tail")))
        assertFalse(graph.edges.contains(GraphEdge("condition", "out", "confirmation")))
        assertFalse(graph.edges.contains(GraphEdge("confirmation", "out", "tail")))
    }

    @Test
    fun `deep nested branch continuations avoid recursive stack growth`() {
        var nested: ScriptStep = delay("deep-true")
        repeat(1_500) { index ->
            nested = ScriptStep.Condition(
                left = ScriptValue.Bool(true),
                operator = "==",
                right = ScriptValue.Bool(true),
                onTrue = listOf(nested),
                onFalse = listOf(delay("false-$index")),
                id = "nested-condition-$index"
            )
        }

        val graph = ScriptGraphBuilder.build(
            ScriptDefinition(
                id = "deep-branch-continuation",
                name = "Deep branch continuation",
                steps = listOf(nested, delay("tail"))
            )
        )

        assertEquals(3_002, graph.nodes.size)
        assertTrue(graph.edges.contains(GraphEdge("deep-true", "out", "tail")))
        assertTrue(graph.edges.contains(GraphEdge("false-1499", "out", "tail")))
    }

    @Test
    fun `valid loop and foreach bodies are not rejected as graph cycles`() {
        val loopScript = ScriptDefinition(
            id = "valid-loop",
            name = "Valid loop",
            steps = listOf(
                ScriptStep.Loop(count = 2, body = listOf(delay("loop-body")), id = "loop")
            )
        )
        val foreachScript = ScriptDefinition(
            id = "valid-foreach",
            name = "Valid foreach",
            steps = listOf(
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(delay("foreach-body")),
                    id = "foreach"
                )
            )
        )

        listOf(loopScript, foreachScript).forEach { script ->
            val errors = ScriptGraphValidator.validate(script)
                .filter { it.severity == Severity.ERROR }
            assertTrue("Structured iteration is valid; found: $errors", errors.isEmpty())
        }
    }

    @Test
    fun `user-created cycle around a structured loop is still rejected`() {
        val script = ScriptDefinition(
            id = "loop-user-cycle",
            name = "Loop with manual cycle",
            steps = listOf(
                ScriptStep.Loop(count = 1, body = listOf(delay("loop-body")), id = "loop"),
                delay("after-loop")
            ),
            connections = mapOf("after-loop" to listOf("loop"))
        )

        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(
            "Expected user-created cycle to remain invalid; found: $errors",
            errors.any { it.message.contains("цикл", ignoreCase = true) }
        )
    }

    @Test
    fun `loop has separate body and done ports with a body return edge`() {
        val body = delay("loop-body")
        val loop = ScriptStep.Loop(count = 2, body = listOf(body), id = "loop")
        val tail = delay("after-loop")
        val graph = ScriptGraphBuilder.build(
            ScriptDefinition(id = "loop-graph", name = "Loop graph", steps = listOf(loop, tail))
        )
        val loopNode = graph.nodes.first { it.stepId == "loop" }

        assertEquals(listOf("body", "done"), loopNode.ports.map { it.id })
        assertTrue(graph.edges.contains(GraphEdge("loop", "body", "loop-body")))
        assertTrue(graph.edges.contains(GraphEdge("loop-body", "out", "loop")))
        assertTrue(graph.edges.contains(GraphEdge("loop", "done", "after-loop")))
        assertFalse(graph.edges.contains(GraphEdge("loop", "out", "loop-body")))
        assertFalse(graph.edges.contains(GraphEdge("loop", "out", "after-loop")))

        val branchLoop = ScriptStep.Loop(count = 1, body = listOf(delay("nested-loop-body")), id = "branch-loop")
        val condition = ScriptStep.Condition(
            left = ScriptValue.Bool(true),
            operator = "==",
            right = ScriptValue.Bool(true),
            onTrue = listOf(branchLoop),
            onFalse = listOf(delay("other-branch")),
            id = "condition-with-loop"
        )
        val branchGraph = ScriptGraphBuilder.build(
            ScriptDefinition(
                id = "condition-loop-graph",
                name = "Condition loop graph",
                steps = listOf(condition, delay("after-condition"))
            )
        )
        assertTrue(branchGraph.edges.contains(GraphEdge("branch-loop", "done", "after-condition")))
        assertFalse(branchGraph.edges.contains(GraphEdge("branch-loop", "out", "after-condition")))

        val foreach = ScriptStep.Foreach(
            collectionVariable = "items",
            itemVariable = "item",
            body = listOf(delay("foreach-body")),
            id = "foreach"
        )
        val foreachGraph = ScriptGraphBuilder.build(
            ScriptDefinition(
                id = "foreach-graph",
                name = "Foreach graph",
                steps = listOf(foreach, delay("after-foreach"))
            )
        )
        val foreachNode = foreachGraph.nodes.first { it.stepId == "foreach" }
        assertEquals(listOf("body", "done"), foreachNode.ports.map { it.id })
        assertTrue(foreachGraph.edges.contains(GraphEdge("foreach", "body", "foreach-body")))
        assertTrue(foreachGraph.edges.contains(GraphEdge("foreach-body", "out", "foreach")))
        assertTrue(foreachGraph.edges.contains(GraphEdge("foreach", "done", "after-foreach")))
        assertFalse(foreachGraph.edges.contains(GraphEdge("foreach", "out", "after-foreach")))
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


    @Test
    fun `default example placeholders cannot be executed`() {
        val script = ScriptDefinition(
            id = "placeholder-actions",
            name = "Unconfigured actions",
            steps = listOf(
                ScriptStep.HttpRequest("GET", "https://example.com", id = "http-placeholder"),
                ScriptStep.OpenUrl("https://example.com/", id = "url-placeholder"),
                ScriptStep.LaunchApp("com.example.app", id = "launch-placeholder"),
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.WAIT_FOR_TEXT,
                    targetPackage = "com.example.app",
                    selector = "Continue",
                    id = "android-placeholder"
                )
            )
        )

        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        val rejectedIds = errors.mapNotNull { it.stepId }.toSet()
        assertTrue("HTTP example URL must be rejected: $errors", "http-placeholder" in rejectedIds)
        assertTrue("External URL example must be rejected: $errors", "url-placeholder" in rejectedIds)
        assertTrue("Launch app placeholder must be rejected: $errors", "launch-placeholder" in rejectedIds)
        assertTrue("Android action placeholder must be rejected: $errors", "android-placeholder" in rejectedIds)
    }
    @Test
    fun `validation messages do not echo URLs credentials or imported identifiers`() {
        val privateUrl = "https://user:private-token-value@service.example/private-token-value"
        val privateId = "private-token-step-id"
        val script = ScriptDefinition(
            id = "redaction-test",
            name = "Redaction test",
            steps = listOf(
                ScriptStep.HttpRequest("GET", privateUrl, id = privateId),
                ScriptStep.Delay(1, id = privateId)
            ),
            connections = mapOf("private-token-source-id" to listOf("private-token-target-id"))
        )

        val unreachableScript = ScriptDefinition(
            id = "unreachable-redaction",
            name = "Unreachable redaction",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("left"),
                    operator = "==",
                    right = ScriptValue.Str("right"),
                    onTrue = listOf(ScriptStep.Delay(1, id = "true-branch")),
                    onFalse = listOf(ScriptStep.Delay(1, id = "false-branch")),
                    id = "condition"
                ),
                ScriptStep.Log("private-log-message-xyz", id = "unreachable-log")
            )
        )
        val messages = (
            ScriptGraphValidator.validate(script) +
                ScriptGraphValidator.validate(unreachableScript)
            ).joinToString(" ") { it.message }

        assertTrue(messages.contains("корректный http(s) URL"))
        assertTrue(messages.contains("Дубликат идентификатора шага"))
        assertFalse("A following sibling is reachable after branch completion", messages.contains("недостижим"))
        assertFalse(messages.contains("private-token-value"))
        assertFalse(messages.contains("service.example"))
        assertFalse(messages.contains(privateId))
        assertFalse(messages.contains("private-token-source-id"))
        assertFalse(messages.contains("private-token-target-id"))
        assertFalse(messages.contains("private-log-message-xyz"))
    }


    @Test
    fun `graph labels do not expose URLs credentials or user-provided step text`() {
        val privateUrl = "https://user:private-token-value@service.example/private-token-value"
        val privateLog = "private-log-payload-xyz"
        val privatePost = "private-publish-payload-xyz"
        val script = ScriptDefinition(
            id = "safe-graph-labels",
            name = "Safe graph labels",
            steps = listOf(
                ScriptStep.HttpRequest(method = "GET", url = privateUrl, id = "http"),
                ScriptStep.OpenUrl(privateUrl, id = "open"),
                ScriptStep.Log(privateLog, id = "log"),
                ScriptStep.XPublishText(privatePost, id = "publish")
            )
        )

        val labels = ScriptGraphBuilder.build(script).nodes.joinToString(" ") { it.label }

        assertTrue(labels.contains("HTTP-запрос"))
        assertTrue(labels.contains("Открыть URL"))
        assertTrue(labels.contains("Запись в журнал"))
        assertTrue(labels.contains("Публикация в X"))
        assertFalse(labels.contains("private-token-value"))
        assertFalse(labels.contains("service.example"))
        assertFalse(labels.contains(privateLog))
        assertFalse(labels.contains(privatePost))
    }

    @Test
    fun `rejects an empty workflow before execution`() {
        val script = ScriptDefinition(
            id = "empty-workflow",
            name = "Empty workflow",
            steps = emptyList()
        )

        val issues = ScriptGraphValidator.validate(script)
        assertTrue(
            "An empty workflow must have a blocking validation error: $issues",
            issues.any { it.severity == Severity.ERROR && it.stepId == null && it.message.contains("Сценарий пуст") }
        )
    }

}
