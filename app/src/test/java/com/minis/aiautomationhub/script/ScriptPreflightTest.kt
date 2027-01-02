package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptPreflightTest {
    @Test
    fun `preflight is descriptive and flags external side effects without executing them`() {
        val secretLikeUrl = "https://service.example/private-token-value"
        val script = ScriptDefinition(
            id = "preflight",
            name = "Preview",
            steps = listOf(
                ScriptStep.Log("private-token-value", id = "log"),
                ScriptStep.HttpRequest(method = "POST", url = secretLikeUrl, id = "http")
            )
        )

        val preview = ScriptPreflight.inspect(script)

        assertEquals(2, preview.stepCount)
        assertTrue(preview.canRun)
        assertEquals(listOf("log", "http"), preview.actions.map { it.stepId })
        assertFalse(preview.actions[0].requiresConfirmation)
        assertTrue(preview.actions[1].requiresConfirmation)
        assertTrue(preview.actions[1].effect.contains("Сетевой"))
        assertFalse(preview.actions.joinToString(" ") { it.label + " " + it.effect }.contains(secretLikeUrl))
        assertFalse(preview.actions.joinToString(" ") { it.label + " " + it.effect }.contains("private-token-value"))
    }

    @Test
    fun `preflight blocks invalid workflows and includes nested actions`() {
        val script = ScriptDefinition(
            id = "invalid-preview",
            name = "Invalid",
            steps = listOf(
                ScriptStep.Loop(
                    count = 1,
                    body = listOf(ScriptStep.HttpRequest(method = "GET", url = "", id = "nested-http")),
                    id = "loop"
                )
            )
        )

        val preview = ScriptPreflight.inspect(script)

        assertFalse(preview.canRun)
        assertTrue(preview.validationIssues.any { it.stepId == "nested-http" && it.severity == Severity.ERROR })
        assertEquals(listOf("loop", "nested-http"), preview.actions.map { it.stepId })
    }

    @Test
    fun `warnings are visible but do not block a valid workflow`() {
        val script = ScriptDefinition(
            id = "warning-preview",
            name = "Warning preview",
            steps = listOf(
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                    targetPackage = "com.android.settings",
                    selector = "title",
                    allowPasswordField = true,
                    id = "read-step"
                )
            )
        )

        val preview = ScriptPreflight.inspect(script)

        assertEquals(1, preview.warningCount)
        assertTrue(preview.validationIssues.any { it.severity == Severity.WARNING })
        assertTrue(preview.canRun)
    }

    @Test
    fun `preflight flattens deeply nested workflows without recursive stack growth`() {
        var nested: ScriptStep = ScriptStep.HttpRequest(method = "GET", url = "", id = "deep-http")
        repeat(2_500) { index ->
            nested = ScriptStep.Loop(count = 1, body = listOf(nested), id = "preflight-loop-$index")
        }
        val script = ScriptDefinition(id = "deep-preflight", name = "Deep preflight", steps = listOf(nested))

        val preview = ScriptPreflight.inspect(script)

        assertEquals(2_501, preview.stepCount)
        assertFalse(preview.canRun)
        assertTrue(preview.actions.any { it.stepId == "deep-http" })
        assertTrue(preview.validationIssues.any { it.stepId == "deep-http" && it.severity == Severity.ERROR })
    }

    @Test
    fun `preflight blocks missing secrets in nested steps without exposing values`() {
        val script = ScriptDefinition(
            id = "missing-secret-preview",
            name = "Credential check",
            steps = listOf(
                ScriptStep.Loop(
                    count = 1,
                    body = listOf(
                        ScriptStep.Notification(
                            title = "{{secret:NOTICE_TITLE}}",
                            text = "token={{secret:API_TOKEN}}",
                            id = "nested-notification"
                        )
                    ),
                    id = "loop"
                )
            )
        )

        val preview = ScriptPreflight.inspect(script, setOf("NOTICE_TITLE"))

        assertFalse(preview.canRun)
        assertEquals(listOf("API_TOKEN"), preview.missingSecrets)
        assertFalse(preview.missingSecrets.joinToString().contains("token="))
        assertEquals(setOf("API_TOKEN", "NOTICE_TITLE"), ScriptSecretRequirements.requiredNames(script))
    }

    @Test
    fun `secret requirement scan returns names only and supports duplicate references`() {
        val script = ScriptDefinition(
            id = "secret-dedupe",
            name = "Secret dedupe",
            steps = listOf(
                ScriptStep.Log("{{secret:API_TOKEN}}", id = "log-1"),
                ScriptStep.Log("{{secret:API_TOKEN}}", id = "log-2")
            )
        )

        assertEquals(setOf("API_TOKEN"), ScriptSecretRequirements.requiredNames(script))
        assertEquals(emptyList<String>(), ScriptSecretRequirements.missingNames(script, setOf("API_TOKEN")))
    }

    @Test
    fun `corrupted secrets are excluded from preflight availability`() {
        val known = setOf("GOOD_TOKEN", "BROKEN_TOKEN", "NOTICE_TITLE")
        val corrupted = setOf("BROKEN_TOKEN")

        val usable = ScriptSecretRequirements.usableNames(known, corrupted)

        assertEquals(setOf("GOOD_TOKEN", "NOTICE_TITLE"), usable)
        assertEquals(listOf("BROKEN_TOKEN"), ScriptSecretRequirements.missingNames(
            ScriptDefinition(
                id = "corrupt-secret",
                name = "Corrupt secret",
                steps = listOf(ScriptStep.Log("{{secret:BROKEN_TOKEN}}", id = "log"))
            ),
            usable
        ))
    }


    @Test
    fun `preflight rejects custom manual graphs before side effects`() {
        val script = ScriptDefinition(
            id = "manual-structured-graph",
            name = "Unsupported graph",
            steps = listOf(
                ScriptStep.Loop(count = 1, body = listOf(ScriptStep.Log("nested", id = "nested-log")), id = "loop"),
                ScriptStep.Log("after", id = "after")
            ),
            connections = mapOf("loop" to listOf("after"))
        )

        val preview = ScriptPreflight.inspect(script)

        assertFalse(preview.canRun)
        assertTrue(preview.validationIssues.any {
            it.severity == Severity.ERROR && it.message.contains("плоского графа")
        })
    }

    @Test
    fun `preflight rejects empty workflow and never executes a step`() {
        val preview = ScriptPreflight.inspect(ScriptDefinition(id = "empty", name = "Empty"))

        assertEquals(0, preview.stepCount)
        assertFalse(preview.canRun)
        assertTrue(preview.validationIssues.any { it.message.contains("Сценарий пуст") })
    }

    @Test
    fun `preflight distinguishes read-only Android operations from state-changing navigation`() {
        val script = ScriptDefinition(
            id = "android-action-risk",
            name = "Android action risk",
            steps = listOf(
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                    targetPackage = "com.android.settings",
                    selector = "title",
                    id = "read"
                ),
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.WAIT_FOR_TEXT,
                    targetPackage = "com.android.settings",
                    selector = "Network",
                    id = "wait"
                ),
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.SCROLL_FORWARD,
                    targetPackage = "com.android.settings",
                    selector = "",
                    id = "scroll"
                ),
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.PRESS_BACK,
                    targetPackage = "com.android.settings",
                    selector = "",
                    id = "back"
                )
            )
        )

        val preview = ScriptPreflight.inspect(script)
        val actions = preview.actions.associateBy { it.stepId }

        assertFalse(actions.getValue("read").requiresConfirmation)
        assertFalse(actions.getValue("wait").requiresConfirmation)
        assertTrue(actions.getValue("scroll").requiresConfirmation)
        assertTrue(actions.getValue("back").requiresConfirmation)
        assertTrue(actions.getValue("read").effect.contains("Чтение"))
        assertTrue(actions.getValue("back").effect.contains("Навигационное"))
    }
    @Test
    fun `preflight labels mutually exclusive branches and repeated loop bodies`() {
        val script = ScriptDefinition(
            id = "control-flow-preview",
            name = "Control flow",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("ready"),
                    operator = "==",
                    right = ScriptValue.Str("ready"),
                    onTrue = listOf(ScriptStep.Log("yes", id = "yes-branch")),
                    onFalse = listOf(
                        ScriptStep.Loop(
                            count = 3,
                            body = listOf(ScriptStep.Log("repeat", id = "loop-body")),
                            id = "retry-loop"
                        )
                    ),
                    id = "condition"
                )
            )
        )

        val preview = ScriptPreflight.inspect(script)
        val actions = preview.actions.associateBy { it.stepId }

        assertTrue(actions.getValue("yes-branch").executionPath.contains("ветка «Да»"))
        assertTrue(actions.getValue("loop-body").executionPath.contains("ветка «Нет»"))
        assertTrue(actions.getValue("loop-body").executionPath.contains("Цикл → повторение до 3 раз"))
        assertEquals(listOf("condition", "yes-branch", "retry-loop", "loop-body"), preview.actions.map { it.stepId })
        assertFalse(actions.getValue("yes-branch").executionPath.contains("ready"))
    }

}
