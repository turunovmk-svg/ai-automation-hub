package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.*
import org.junit.Test

class TemplateRendererTest {

    private val template = BuiltinTemplates.findById("variable-notification")!!

    // 1. Корректная подстановка параметров с сохранением типов
    @Test
    fun renderPreservesTypes() {
        val params = mapOf(
            "varName" to ScriptValue.Str("count"),
            "value" to ScriptValue.Num(5.0),
            "title" to ScriptValue.Str("Готово"),
            "message" to ScriptValue.Str("Счётчик = 5")
        )
        val def = TemplateRenderer.render(template, params, "Мой сценарий")
        assertEquals("Мой сценарий", def.name)
        assertTrue(def.id.startsWith("tpl-variable-notification-"))
        assertEquals(2, def.steps.size)

        val sv = def.steps[0] as ScriptStep.SetVariable
        assertEquals("count", sv.key)
        assertEquals(ScriptValue.Num(5.0), sv.value) // тип number сохранён

        val notif = def.steps[1] as ScriptStep.Notification
        assertEquals("Готово", notif.title)
        assertEquals("Счётчик = 5", notif.message)
    }

    // 2. Новый ID — шаблон не изменяется
    @Test
    fun renderGeneratesNewIdAndDoesNotMutateTemplate() {
        val params = mapOf(
            "varName" to ScriptValue.Str("x"),
            "value" to ScriptValue.Num(1.0),
            "title" to ScriptValue.Str("t"),
            "message" to ScriptValue.Str("m")
        )
        val originalSteps = template.steps.toList()
        val d1 = TemplateRenderer.render(template, params, "A")
        val d2 = TemplateRenderer.render(template, params, "B")
        assertNotEquals(d1.id, d2.id)
        assertEquals(originalSteps, template.steps) // шаблон не изменился
        // плейсхолдеры в шаблоне остались нетронутыми
        val sv = template.steps[0] as ScriptStep.SetVariable
        assertEquals("{{varName}}", sv.key)
    }

    // 3. Экранирование специальных символов — строка подставляется как данные, не как JSON
    @Test
    fun specialCharactersAreEscapedAsData() {
        val params = mapOf(
            "varName" to ScriptValue.Str("v"),
            "value" to ScriptValue.Num(0.0),
            "title" to ScriptValue.Str("Кавычки \" и } скобка { и \\ бэкслэш"),
            "message" to ScriptValue.Str("line1\nline2 {{notAParam}}")
        )
        val def = TemplateRenderer.render(template, params, "T")
        val notif = def.steps[1] as ScriptStep.Notification
        assertEquals("Кавычки \" и } скобка { и \\ бэкслэш", notif.title)
        // неизвестный плейсхолдер остаётся как есть
        assertEquals("line1\nline2 {{notAParam}}", notif.message)
        // сериализация должна дать валидный JSON (без инъекции)
        val json = com.minis.aiautomationhub.script.ScriptJsonParser.serialize(def)
        val reparsed = com.minis.aiautomationhub.script.ScriptJsonParser.parse(json)
        assertEquals(notif.title, (reparsed.steps[1] as ScriptStep.Notification).title)
    }

    // 4. Частичная подстановка в строке -> строка
    @Test
    fun partialPlaceholderBecomesString() {
        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("score"),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check")
        val cond = def.steps[1] as ScriptStep.Condition
        // onTrue сообщение содержит встроенный плейсхолдер -> строка
        val notifTrue = cond.onTrue[0] as ScriptStep.Notification
        assertEquals("score >= 50.0", notifTrue.message)
    }

    // 5. Delay sentinel заменяется числовым параметром
    @Test
    fun delaySentinelReplacedByMsParam() {
        val t = BuiltinTemplates.findById("delay")!!
        val params = mapOf("ms" to ScriptValue.Num(5000.0))
        val def = TemplateRenderer.render(t, params, "Wait")
        val d = def.steps[0] as ScriptStep.Delay
        assertEquals(5000L, d.ms)
    }

    // 6. Обязательный параметр не заполнен -> ошибка
    @Test
    fun missingRequiredParamThrows() {
        try {
            TemplateRenderer.validateParameters(template, mapOf("varName" to "x"))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("value"))
        }
    }

    // 7. Неверный тип числа -> ошибка
    @Test
    fun invalidNumberThrows() {
        try {
            TemplateRenderer.validateParameters(template, mapOf(
                "varName" to "x", "value" to "abc",
                "title" to "t", "message" to "m"
            ))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("числом"))
        }
    }

    // 8. Неизвестный параметр -> ошибка (опечатка не молчит)
    @Test
    fun unknownParamThrows() {
        try {
            TemplateRenderer.validateParameters(template, mapOf(
                "varName" to "x", "value" to "1",
                "title" to "t", "message" to "m", "extra" to "z"
            ))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Неизвестный параметр"))
        }
    }

    // 9. Выход за границы числа -> ошибка
    @Test
    fun outOfRangeNumberThrows() {
        val t = BuiltinTemplates.findById("delay")!!
        try {
            TemplateRenderer.validateParameters(t, mapOf("ms" to "999999"))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("больше максимума"))
        }
    }

    // 10. Предпросмотр не сохраняет и даёт валидный JSON
    @Test
    fun previewProducesValidJsonWithoutSaving() {
        val params = mapOf(
            "varName" to ScriptValue.Str("x"),
            "value" to ScriptValue.Num(2.0),
            "title" to ScriptValue.Str("t"),
            "message" to ScriptValue.Str("m")
        )
        val json = TemplateRenderer.previewJson(template, params, "Preview")
        val parsed = com.minis.aiautomationhub.script.ScriptJsonParser.parse(json)
        assertEquals("Preview", parsed.name)
        assertEquals(2, parsed.steps.size)
    }

    // 11. Пустое имя сценария -> ошибка
    @Test
    fun blankNameThrows() {
        val params = mapOf(
            "varName" to ScriptValue.Str("x"), "value" to ScriptValue.Num(1.0),
            "title" to ScriptValue.Str("t"), "message" to ScriptValue.Str("m")
        )
        try {
            TemplateRenderer.render(template, params, "   ")
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("пустым"))
        }
    }

    // 12. Boolean параметр
    @Test
    fun booleanParamValidation() {
        val spec = TemplateParameter("flag", TemplateParameter.TYPE_BOOLEAN, "флаг")
        val t = ScenarioTemplate(
            id = "t", name = "t", description = "d", purpose = "p", example = "e",
            parameters = listOf(spec),
            steps = listOf(ScriptStep.SetVariable("f", ScriptValue.Str("{{flag}}")))
        )
        val params = TemplateRenderer.validateParameters(t, mapOf("flag" to "true"))
        assertEquals(ScriptValue.Bool(true), params["flag"])
    }

    // 13. conditional-check: левый операнд — ссылка на переменную, а не строковый литерал
    @Test
    fun conditionalCheckLeftOperandIsVariableReference() {
        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check")
        val cond = def.steps[1] as ScriptStep.Condition
        // left должен быть Str("{{testScore}}") — ссылка на переменную, а не Str("testScore") — литерал
        assertTrue(cond.left is ScriptValue.Str)
        val leftStr = (cond.left as ScriptValue.Str).value
        assertEquals("{{testScore}}", leftStr)
        // right должен быть числом 50.0
        assertTrue(cond.right is ScriptValue.Num)
        assertEquals(50.0, (cond.right as ScriptValue.Num).value, 0.001)
    }

    // 14. conditional-check: JSON превью содержит ссылку на переменную (тип string со значением {{testScore}})
    @Test
    fun conditionalCheckPreviewContainsVariableReference() {
        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(30.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val json = TemplateRenderer.previewJson(t, params, "Check")
        // левый операнд должен иметь тип string со значением {{testScore}} (ссылка на переменную)
        assertTrue(json.contains("\"type\":\"string\",\"value\":\"{{testScore}}\""))
        // не должен содержать строковый литерал "testScore" без фигурных скобок в left
        assertFalse(json.contains("\"left\":{\"type\":\"string\",\"value\":\"testScore\"}"))
    }

    // 15. conditional-check: variableValue и threshold независимые параметры
    @Test
    fun conditionalCheckIndependentParameters() {
        val t = BuiltinTemplates.findById("conditional-check")!!
        // переменная testScore = 30, порог = 50 (независимые значения)
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(30.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check")
        val cond = def.steps[1] as ScriptStep.Condition
        // left — ссылка на переменную
        assertTrue(cond.left is ScriptValue.Str)
        assertEquals("{{testScore}}", (cond.left as ScriptValue.Str).value)
        // right — числовой порог 50.0
        assertTrue(cond.right is ScriptValue.Num)
        assertEquals(50.0, (cond.right as ScriptValue.Num).value, 0.001)
        // SetVariable устанавливает testScore = 30.0 (из variableValue)
        val sv = def.steps[0] as ScriptStep.SetVariable
        assertEquals("testScore", sv.key)
        assertTrue(sv.value is ScriptValue.Num)
        assertEquals(30.0, (sv.value as ScriptValue.Num).value, 0.001)
    }

    // 16. variable-notification и delay не сломались (регрессия)
    @Test
    fun otherTemplatesUnchanged() {
        val tn = BuiltinTemplates.findById("variable-notification")!!
        val pn = mapOf(
            "varName" to ScriptValue.Str("count"),
            "value" to ScriptValue.Num(5.0),
            "title" to ScriptValue.Str("Готово"),
            "message" to ScriptValue.Str("Счётчик = 5")
        )
        val dn = TemplateRenderer.render(tn, pn, "VN")
        assertEquals(2, dn.steps.size)
        val sv = dn.steps[0] as ScriptStep.SetVariable
        assertEquals("count", sv.key)
        assertEquals(ScriptValue.Num(5.0), sv.value)

        val td = BuiltinTemplates.findById("delay")!!
        val pd = mapOf("ms" to ScriptValue.Num(5000.0))
        val dd = TemplateRenderer.render(td, pd, "Delay")
        assertEquals(1, dd.steps.size)
        val dstep = dd.steps[0] as ScriptStep.Delay
        assertEquals(5000L, dstep.ms)
    }


    @Test
    fun githubReadOnlyTemplatePreservesEncryptedSecretPlaceholder() {
        val github = BuiltinTemplates.findById("github-list-repositories")
        assertNotNull("GitHub read-only template should be available", github)
        val definition = TemplateRenderer.render(github!!, emptyMap(), "List my repositories")
        val request = definition.steps.filterIsInstance<ScriptStep.HttpRequest>().single()
        assertEquals("GET", request.method)
        assertEquals("https://api.github.com/user/repos?per_page=30", request.url)
        assertEquals(
            "Bearer {{secret:integration_github_secret}}",
            request.headers["Authorization"]
        )
        assertTrue(request.failOnHttpError)
    }


    @Test
    fun telegramTemplateProducesValidJsonForQuotedMessageText() {
        val telegram = BuiltinTemplates.findById("telegram-notification")!!
        val params = TemplateRenderer.validateParameters(
            telegram,
            mapOf("chatId" to "12345", "message" to "He said \"hello\"\\next")
        )
        val definition = TemplateRenderer.render(telegram, params, "Telegram JSON escaping")
        val request = definition.steps.filterIsInstance<ScriptStep.HttpRequest>().single()
        assertFalse("Template parameters should be rendered before execution", request.body!!.contains("{{json:"))
        val parsed = org.json.JSONObject(request.body!!)
        assertEquals("12345", parsed.getString("chat_id"))
        assertEquals("He said \"hello\"\\next", parsed.getString("text"))
    }


    @Test
    fun githubIssueTemplateRequiresConfirmationAndEscapesJsonBody() {
        val template = BuiltinTemplates.findById("github-create-issue")!!
        val title = "Bug: \"quoted\""
        val bodyText = "Line one\\nLine two \\ \"quoted\""
        val params = TemplateRenderer.validateParameters(
            template,
            mapOf("owner" to "octocat", "repo" to "hello-world", "title" to title, "body" to bodyText)
        )
        val definition = TemplateRenderer.render(template, params, "Create issue")
        val confirmation = definition.steps.single() as ScriptStep.UserConfirmation
        assertTrue(confirmation.prompt.contains("octocat/hello-world"))
        assertTrue(confirmation.prompt.contains(title))
        assertTrue("Confirmation must show the issue body before POST", confirmation.prompt.contains(bodyText))

        val request = confirmation.onConfirm.first() as ScriptStep.HttpRequest
        assertEquals("POST", request.method)
        assertEquals("https://api.github.com/repos/octocat/hello-world/issues", request.url)
        assertFalse("Template parameters should be rendered before execution", request.body!!.contains("{{json:"))
        assertEquals("Bearer {{secret:integration_github_secret}}", request.headers["Authorization"])
        val parsed = org.json.JSONObject(request.body!!)
        assertEquals(title, parsed.getString("title"))
        assertEquals(bodyText, parsed.getString("body"))
        assertTrue(request.failOnHttpError)
    }


    @Test
    fun githubPullRequestTemplateUsesReadOnlyEndpointAndSecretPlaceholder() {
        val template = BuiltinTemplates.findById("github-list-pulls")!!
        val params = TemplateRenderer.validateParameters(
            template,
            mapOf("owner" to "octocat", "repo" to "hello-world")
        )
        val definition = TemplateRenderer.render(template, params, "Open PRs")
        val request = definition.steps.filterIsInstance<ScriptStep.HttpRequest>().single()
        assertEquals("GET", request.method)
        assertEquals(
            "https://api.github.com/repos/octocat/hello-world/pulls?state=open&per_page=30",
            request.url
        )
        assertEquals("Bearer {{secret:integration_github_secret}}", request.headers["Authorization"])
        assertTrue(request.failOnHttpError)
    }


    @Test
    fun githubTemplatesRejectPathSeparatorsInRepositoryParameters() {
        val template = BuiltinTemplates.findById("github-create-issue")!!
        assertThrows(IllegalArgumentException::class.java) {
            TemplateRenderer.validateParameters(
                template,
                mapOf("owner" to "../octocat", "repo" to "hello-world", "title" to "Issue")
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TemplateRenderer.validateParameters(
                template,
                mapOf("owner" to "octocat", "repo" to "hello/world", "title" to "Issue")
            )
        }
    }

    @Test
    fun xPostTemplateRequiresConfirmationAndEscapesPostText() {
        val template = BuiltinTemplates.findById("x-publish-post")!!
        val postText = "Quoted \"hello\"\nsecond line"
        val params = TemplateRenderer.validateParameters(template, mapOf("text" to postText))
        val definition = TemplateRenderer.render(template, params, "X post")
        val confirmation = definition.steps.single() as ScriptStep.UserConfirmation
        assertTrue(confirmation.prompt.contains(postText))
        val request = confirmation.onConfirm.first() as ScriptStep.HttpRequest
        assertEquals("POST", request.method)
        assertEquals("https://api.x.com/2/tweets", request.url)
        assertEquals("Bearer {{secret:twitter_oauth_access_token}}", request.headers["Authorization"])
        assertEquals(postText, org.json.JSONObject(request.body!!).getString("text"))
        assertTrue(request.failOnHttpError)
        assertTrue(confirmation.onCancel.isNotEmpty())
    }

    @Test
    fun xPostTemplateRejectsTextLongerThan280Characters() {
        val template = BuiltinTemplates.findById("x-publish-post")!!
        try {
            TemplateRenderer.validateParameters(template, mapOf("text" to "x".repeat(281)))
            fail("Expected X post length validation to fail")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("text"))
        }
    }


    @Test
    fun tikTokProfileTemplateUsesReadOnlyEndpointAndSecretPlaceholder() {
        val template = BuiltinTemplates.findById("tiktok-profile")!!
        val definition = TemplateRenderer.render(template, emptyMap(), "TikTok profile")
        val request = definition.steps.filterIsInstance<ScriptStep.HttpRequest>().single()

        assertEquals("GET", request.method)
        assertEquals(
            "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name,avatar_url",
            request.url
        )
        assertEquals("Bearer {{secret:integration_tiktok_secret}}", request.headers["Authorization"])
        assertTrue(request.failOnHttpError)
        assertTrue(definition.steps.any { it is ScriptStep.Notification })
    }

}
