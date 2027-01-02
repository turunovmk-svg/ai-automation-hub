package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptStep
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutesScreenLabelTest {
    @Test
    fun `save feedback label never echoes URL credentials or user payloads`() {
        val privateUrl = "https://user:private-token-value@service.example/private-token-value"
        val privateMessage = "private-payload-message"
        val labels = listOf(
            stepLabelOf(ScriptStep.HttpRequest("GET", privateUrl, id = "http")),
            stepLabelOf(ScriptStep.OpenUrl(privateUrl, id = "open")),
            stepLabelOf(ScriptStep.Log(privateMessage, id = "log")),
            stepLabelOf(ScriptStep.XPublishText(privateMessage, id = "publish")),
            stepLabelOf(ScriptStep.SetVariable("private-variable-name", com.minis.aiautomationhub.script.ScriptValue.Str("x"), id = "var"))
        )

        assertEquals(listOf("HTTP-запрос", "открытие URL", "журнал", "публикация в X", "переменная"), labels)
        val joined = labels.joinToString(" ")
        assertFalse(joined.contains("private-token-value"))
        assertFalse(joined.contains("service.example"))
        assertFalse(joined.contains(privateMessage))
        assertFalse(joined.contains("private-variable-name"))
    }
}
