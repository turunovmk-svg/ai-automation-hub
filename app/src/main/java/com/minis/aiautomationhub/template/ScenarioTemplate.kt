package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue

/**
 * Параметр шаблона сценария.
 *
 * @property name имя параметра (используется в плейсхолдерах {{name}})
 * @property type тип значения: "string" | "number" | "boolean"
 * @property description человекочитаемое описание
 * @property required обязателен ли параметр
 * @property default значение по умолчанию (null если нет)
 * @property minLength минимальная длина для строк
 * @property maxLength максимальная длина для строк
 * @property minValue минимум для чисел
 * @property maxValue максимум для чисел
 * @property pattern необязательное регулярное выражение для проверки строкового параметра
 */
data class TemplateParameter(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = true,
    val default: ScriptValue? = null,
    val minLength: Int = 0,
    val maxLength: Int = 10_000,
    val minValue: Double? = null,
    val maxValue: Double? = null,
    val pattern: String? = null
) {
    companion object {
        const val TYPE_STRING = "string"
        const val TYPE_NUMBER = "number"
        const val TYPE_BOOLEAN = "boolean"

        private val NAME_PATTERN = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")

        fun validateSpec(param: TemplateParameter) {
            require(param.name.isNotBlank()) { "Template parameter name must not be blank" }
            require(NAME_PATTERN.matches(param.name)) {
                "Template parameter name must match [a-zA-Z_][a-zA-Z0-9_]*: ${param.name}"
            }
            require(param.type in setOf(TYPE_STRING, TYPE_NUMBER, TYPE_BOOLEAN)) {
                "Unsupported parameter type: ${param.type}"
            }
            require(param.maxLength >= param.minLength) { "maxLength must be >= minLength" }
            require(param.pattern == null || param.type == TYPE_STRING) { "pattern is only valid for string parameters" }
            param.pattern?.let { pattern ->
                require(runCatching { Regex(pattern) }.isSuccess) { "Invalid parameter pattern: ${param.name}" }
            }
            if (param.minValue != null && param.maxValue != null) {
                require(param.minValue <= param.maxValue) { "minValue must be <= maxValue" }
            }
        }
    }
}

/**
 * Шаблон сценария из встроенного каталога.
 *
 * Шаги содержат плейсхолдеры вида {{param}} в строковых значениях; {{json:param}} предназначен для JSON-экранирования параметра внутри JSON-строки.
 * При рендере плейсхолдер, занимающий всё значение, заменяется с сохранением типа параметра;
 * встроенный в строку плейсхолдер заменяется текстовым представлением.
 *
 * @property id уникальный идентификатор шаблона
 * @property name название
 * @property description краткое описание
 * @property purpose назначение / когда применять
 * @property example пример использования
 * @property parameters список параметров
 * @property steps шаблон шагов с плейсхолдерами
 */
data class ScenarioTemplate(
    val id: String,
    val name: String,
    val description: String,
    val purpose: String,
    val example: String,
    val parameters: List<TemplateParameter>,
    val steps: List<ScriptStep>
) {
    init {
        require(id.isNotBlank()) { "Template id must not be blank" }
        require(name.isNotBlank()) { "Template name must not be blank" }
        parameters.forEach { TemplateParameter.validateSpec(it) }
        // Проверяем отсутствие дублей имён параметров
        val names = parameters.map { it.name }
        require(names.size == names.toSet().size) { "Duplicate parameter names in template $id" }
    }
}

/**
 * Встроенный каталог шаблонов.
 * Содержит только шаблоны, структура которых поддерживается текущими моделями и исполнителем
 * (ScriptStep + ScriptEngine). HTTP-шаги и секреты поддерживаются исполнителем.
 */
object BuiltinTemplates {

    private fun strPlaceholder(param: String): ScriptValue = ScriptValue.Str("{{${param}}}")

    val all: List<ScenarioTemplate> = listOf(
        ScenarioTemplate(
            id = "variable-notification",
            name = "Переменная + Уведомление",
            description = "Устанавливает переменную и показывает уведомление с результатом.",
            purpose = "Быстро зафиксировать значение и известить пользователя о нём.",
            example = "varName=count, value=5, title=Готово, message=Счётчик = 5",
            parameters = listOf(
                TemplateParameter("varName", TemplateParameter.TYPE_STRING, "Имя переменной", minLength = 1, maxLength = 64),
                TemplateParameter("value", TemplateParameter.TYPE_NUMBER, "Числовое значение переменной", minValue = -1e9, maxValue = 1e9),
                TemplateParameter("title", TemplateParameter.TYPE_STRING, "Заголовок уведомления", minLength = 1, maxLength = 200),
                TemplateParameter("message", TemplateParameter.TYPE_STRING, "Текст уведомления", minLength = 1, maxLength = 1000)
            ),
            steps = listOf(
                ScriptStep.SetVariable(key = "{{varName}}", value = strPlaceholder("value")),
                ScriptStep.Notification(title = "{{title}}", message = "{{message}}")
            )
        ),
        ScenarioTemplate(
            id = "delay",
            name = "Задержка",
            description = "Выполняет паузу заданной длительности (до 60 секунд).",
            purpose = "Разделить действия во времени, например между уведомлениями.",
            example = "ms=5000 (5 секунд)",
            parameters = listOf(
                TemplateParameter("ms", TemplateParameter.TYPE_NUMBER, "Длительность задержки в миллисекундах (0..60000)", minValue = 0.0, maxValue = 60000.0)
            ),
            steps = listOf(
                // ms = -1 — маркер- sentinel: при рендере заменяется числовым параметром "ms"
                ScriptStep.Delay(ms = TemplateRenderer.DELAY_PARAM_SENTINEL)
            )
        ),
        ScenarioTemplate(
            id = "conditional-check",
            name = "Проверка условия",
            description = "Сравнивает переменную с порогом и уведомляет о результате (да/нет).",
            purpose = "Простая проверка значения с разным уведомлением на успех/ошибку.",
            example = "varName=score, variableValue=50, threshold=50",
            parameters = listOf(
                TemplateParameter("varName", TemplateParameter.TYPE_STRING, "Имя числовой переменной для проверки", minLength = 1, maxLength = 64),
                TemplateParameter("variableValue", TemplateParameter.TYPE_NUMBER, "Значение числовой переменной", minValue = -1e9, maxValue = 1e9),
                TemplateParameter("threshold", TemplateParameter.TYPE_NUMBER, "Пороговое значение", minValue = -1e9, maxValue = 1e9)
            ),
            steps = listOf(
                ScriptStep.SetVariable(key = "{{varName}}", value = strPlaceholder("variableValue")),
                ScriptStep.Condition(
                    // left — ссылка на переменную, имя которой хранится в параметре varName.
                    // При рендере {{varName}} подставляется в строку, давая {{<имя>}},
                    // что executeCondition/renderValue интерпретирует как ссылку на переменную.
                    left = ScriptValue.Str("{{{{varName}}}}"),
                    operator = ">=",
                    right = strPlaceholder("threshold"),
                    onTrue = listOf(ScriptStep.Notification(title = "OK", message = "{{varName}} >= {{threshold}}")),
                    onFalse = listOf(ScriptStep.Notification(title = "FAIL", message = "{{varName}} < {{threshold}}"))
                )
            )
        ),
        ScenarioTemplate(
            id = "telegram-notification",
            name = "Уведомление в Telegram",
            description = "Отправляет сообщение в Telegram Bot API. Токен бота читается из секрета telegramBotToken (экран «Секреты»), а не хранится в сценарии.",
            purpose = "Доставлять результаты выполнения в чат Telegram. Требуется интернет и созданный бот.",
            example = "chatId=123456789, message=Бэкап завершён",
            parameters = listOf(
                TemplateParameter("chatId", TemplateParameter.TYPE_STRING, "ID чата получателя (число или @channel)", minLength = 1, maxLength = 64),
                TemplateParameter("message", TemplateParameter.TYPE_STRING, "Текст сообщения", minLength = 1, maxLength = 4000)
            ),
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://api.telegram.org/bot{{secret:telegramBotToken}}/sendMessage",
                    headers = mapOf("Content-Type" to "application/json"),
                    body = "{\"chat_id\":\"{{json:chatId}}\",\"text\":\"{{json:message}}\"}",
                    timeoutMs = 20_000,
                    maxRetries = 2,
                    retryDelayMs = 2_000,
                    storeResponseAs = "telegramResponse",
                    storeStatusAs = "telegramStatus",
                    extract = mapOf("messageId" to "result.message_id"),
                    failOnHttpError = true
                ),
                ScriptStep.Notification(title = "Telegram", message = "Сообщение отправлено")
            )
        ),
        ScenarioTemplate(
            id = "github-list-repositories",
            name = "GitHub: мои репозитории",
            description = "Получает список репозиториев через GitHub REST API, сохраняет полный JSON и показывает первый элемент.",
            purpose = "Начать автоматизацию GitHub с безопасного read-only запроса. Полный ответ доступен как переменная githubRepositories. Требуется подключённый GitHub PAT и интернет.",
            example = "Подключите GitHub в Настройки → Интеграции, затем запустите сценарий.",
            parameters = emptyList(),
            steps = listOf(
                ScriptStep.SetVariable("firstRepository", ScriptValue.Str("нет репозиториев")),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.github.com/user/repos?per_page=30",
                    headers = mapOf(
                        "Accept" to "application/vnd.github+json",
                        "Authorization" to "Bearer {{secret:integration_github_secret}}",
                        "X-GitHub-Api-Version" to "2022-11-28",
                        "User-Agent" to "AI-Automation-Hub-Android"
                    ),
                    timeoutMs = 15_000,
                    storeResponseAs = "githubRepositories",
                    storeStatusAs = "githubStatus",
                    extract = mapOf("firstRepository" to "0.full_name"),
                    failOnHttpError = true
                ),
                ScriptStep.Notification(
                    title = "GitHub",
                    message = "Первый репозиторий: {{firstRepository}} · HTTP {{githubStatus}}"
                )
            )
        ),
        ScenarioTemplate(
            id = "github-list-pulls",
            name = "GitHub: открытые pull requests",
            description = "Получает открытые pull requests, сохраняет полный JSON и показывает первый элемент.",
            purpose = "Проверять код-ревью и состояние PR через read-only GitHub REST API. Полный ответ доступен как переменная githubPullRequests. Требуется подключённый PAT и доступ к репозиторию.",
            example = "owner=octocat, repo=hello-world",
            parameters = listOf(
                TemplateParameter("owner", TemplateParameter.TYPE_STRING, "Владелец репозитория", minLength = 1, maxLength = 39, pattern = "^[A-Za-z0-9-]+$"),
                TemplateParameter("repo", TemplateParameter.TYPE_STRING, "Название репозитория", minLength = 1, maxLength = 100, pattern = "^[A-Za-z0-9._-]+$")
            ),
            steps = listOf(
                ScriptStep.SetVariable("firstPullTitle", ScriptValue.Str("открытых pull requests нет")),
                ScriptStep.SetVariable("firstPullNumber", ScriptValue.Str("—")),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.github.com/repos/{{owner}}/{{repo}}/pulls?state=open&per_page=30",
                    headers = mapOf(
                        "Accept" to "application/vnd.github+json",
                        "Authorization" to "Bearer {{secret:integration_github_secret}}",
                        "X-GitHub-Api-Version" to "2022-11-28",
                        "User-Agent" to "AI-Automation-Hub-Android"
                    ),
                    timeoutMs = 15_000,
                    storeResponseAs = "githubPullRequests",
                    storeStatusAs = "githubPullStatus",
                    extract = mapOf(
                        "firstPullTitle" to "0.title",
                        "firstPullNumber" to "0.number"
                    ),
                    failOnHttpError = true
                ),
                ScriptStep.Notification(
                    title = "GitHub",
                    message = "Первый открытый PR: #{{firstPullNumber}} {{firstPullTitle}} · HTTP {{githubPullStatus}}"
                )
            )
        ),
        ScenarioTemplate(
            id = "github-create-issue",
            name = "GitHub: создать issue",
            description = "Создаёт issue в выбранном репозитории. Перед POST-запросом сценарий обязательно спрашивает подтверждение.",
            purpose = "Создать issue через GitHub REST API с явным подтверждением в переднем плане. Требуется подключённый PAT с Issues: write для выбранного репозитория; выдавайте эти права только если нужны.",
            example = "owner=octocat, repo=hello-world, title=Новая задача, body=Описание задачи",
            parameters = listOf(
                TemplateParameter("owner", TemplateParameter.TYPE_STRING, "Владелец репозитория", minLength = 1, maxLength = 39, pattern = "^[A-Za-z0-9-]+$"),
                TemplateParameter("repo", TemplateParameter.TYPE_STRING, "Название репозитория", minLength = 1, maxLength = 100, pattern = "^[A-Za-z0-9._-]+$"),
                TemplateParameter("title", TemplateParameter.TYPE_STRING, "Заголовок issue", minLength = 1, maxLength = 256),
                TemplateParameter(
                    "body",
                    TemplateParameter.TYPE_STRING,
                    "Описание issue (можно оставить пустым)",
                    required = false,
                    default = ScriptValue.Str(""),
                    maxLength = 1_000
                )
            ),
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Создать issue в GitHub: {{owner}}/{{repo}} — {{title}}?\n\nОписание:\n{{body}}",
                    onConfirm = listOf(
                        ScriptStep.HttpRequest(
                            method = "POST",
                            url = "https://api.github.com/repos/{{owner}}/{{repo}}/issues",
                            headers = mapOf(
                                "Accept" to "application/vnd.github+json",
                                "Authorization" to "Bearer {{secret:integration_github_secret}}",
                                "X-GitHub-Api-Version" to "2022-11-28",
                                "User-Agent" to "AI-Automation-Hub-Android",
                                "Content-Type" to "application/json"
                            ),
                            body = "{\"title\":\"{{json:title}}\",\"body\":\"{{json:body}}\"}",
                            timeoutMs = 15_000,
                            storeResponseAs = "githubIssueResponse",
                            storeStatusAs = "githubIssueStatus",
                            failOnHttpError = true
                        ),
                        ScriptStep.Notification(
                            title = "GitHub",
                            message = "Issue создан. HTTP {{githubIssueStatus}}"
                        )
                    ),
                    onCancel = listOf(
                        ScriptStep.Notification(title = "GitHub", message = "Создание issue отменено.")
                    )
                )
            )
        ),
        ScenarioTemplate(
            id = "x-publish-post",
            name = "X: опубликовать пост",
            description = "Публикует текст в X через OAuth 2.0. Перед отправкой показывает полный текст и требует подтверждение.",
            purpose = "Опубликовать короткий пост в X на переднем плане с явным подтверждением. Фоновые запуски не поддерживают этот шаг; требуется X OAuth с разрешением tweet.write и интернет.",
            example = "text=Автоматизация готова",
            parameters = listOf(
                TemplateParameter("text", TemplateParameter.TYPE_STRING, "Текст публикации (до 280 символов)", minLength = 1, maxLength = 280)
            ),
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Опубликовать следующий пост в X?\n\n{{text}}",
                    onConfirm = listOf(
                        ScriptStep.HttpRequest(
                            method = "POST",
                            url = "https://api.x.com/2/tweets",
                            headers = mapOf(
                                "Authorization" to "Bearer {{secret:twitter_oauth_access_token}}",
                                "Content-Type" to "application/json",
                                "Accept" to "application/json"
                            ),
                            body = "{\"text\":\"{{json:text}}\"}",
                            timeoutMs = 20_000,
                            storeResponseAs = "xPostResponse",
                            storeStatusAs = "xPostStatus",
                            extract = mapOf("xPostId" to "data.id"),
                            failOnHttpError = true
                        ),
                        ScriptStep.Notification(
                            title = "X",
                            message = "Запрос публикации завершён. HTTP {{xPostStatus}} · ID {{xPostId}}"
                        )
                    ),
                    onCancel = listOf(
                        ScriptStep.Notification(title = "X", message = "Публикация отменена.")
                    )
                )
            )
        ),
        ScenarioTemplate(
            id = "tiktok-profile",
            name = "TikTok: профиль",
            description = "Получает базовый профиль TikTok через Open API и сохраняет полный JSON-ответ.",
            purpose = "Проверить доступ к профилю TikTok в сценарии. Требуется access token со scope user.info.basic и интернет; публикация видео этим шаблоном не выполняется.",
            example = "Подключите TikTok в Настройки → Интеграции, затем запустите сценарий.",
            parameters = emptyList(),
            steps = listOf(
                ScriptStep.SetVariable("tiktokDisplayName", ScriptValue.Str("имя недоступно")),
                ScriptStep.SetVariable("tiktokOpenId", ScriptValue.Str("—")),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name,avatar_url",
                    headers = mapOf(
                        "Authorization" to "Bearer {{secret:integration_tiktok_secret}}",
                        "Accept" to "application/json"
                    ),
                    timeoutMs = 20_000,
                    storeResponseAs = "tiktokProfileResponse",
                    storeStatusAs = "tiktokProfileStatus",
                    extract = mapOf(
                        "tiktokDisplayName" to "data.user.display_name",
                        "tiktokOpenId" to "data.user.open_id"
                    ),
                    failOnHttpError = true
                ),
                ScriptStep.Notification(
                    title = "TikTok",
                    message = "Профиль: {{tiktokDisplayName}} · HTTP {{tiktokProfileStatus}}"
                )
            )
        )
    )

    fun findById(id: String): ScenarioTemplate? = all.firstOrNull { it.id == id }
}
