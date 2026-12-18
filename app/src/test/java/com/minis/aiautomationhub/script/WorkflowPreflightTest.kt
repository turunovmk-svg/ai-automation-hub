package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowPreflightTest {
    @Test
    fun emptyWorkflowIsFlaggedBeforeExecution() {
        val report = WorkflowPreflight.analyze(
            ScriptDefinition(id = "empty", name = "Empty", steps = emptyList())
        )

        assertEquals(0, report.totalSteps)
        assertTrue(report.warnings.any { it.startsWith("ОШИБКА:") })
    }

    @Test
    fun postRequestIsReportedAsNetworkAndPotentialExternalWrite() {
        val script = ScriptDefinition(
            id = "post",
            name = "POST",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://example.com/api",
                    body = """{"status":"demo"}"""
                )
            )
        )

        val report = WorkflowPreflight.analyze(script)

        assertEquals(1, report.totalSteps)
        assertEquals(1, report.networkSteps)
        assertEquals(1, report.externalWrites)
        assertEquals(1, report.confirmationSteps)
        assertTrue(report.warnings.any { it.startsWith("СЕТЬ:") })
        assertTrue(report.warnings.any { it.startsWith("ВНЕШНИЕ ИЗМЕНЕНИЯ:") })
        assertTrue(report.findings.any { it.category == "HTTP POST" })
        assertTrue(report.findings.any { it.category == "ВНЕШНЕЕ ИЗМЕНЕНИЕ" })
    }

    @Test
    fun secretReferencesAreCountedWithoutReturningTheirNames() {
        val script = ScriptDefinition(
            id = "secret",
            name = "Secret reference",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    headers = mapOf("Authorization" to "Bearer {{secret:PRIVATE_TOKEN}}")
                )
            )
        )

        val report = WorkflowPreflight.analyze(script)

        assertEquals(1, report.secretReferences)
        assertTrue(report.warnings.none { it.contains("PRIVATE_TOKEN") })
        assertTrue(report.findings.none { it.explanation.contains("PRIVATE_TOKEN") || it.category.contains("PRIVATE_TOKEN") })
    }
}
