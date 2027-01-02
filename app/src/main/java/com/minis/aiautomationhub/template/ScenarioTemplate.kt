package com.minis.aiautomationhub.template

/**
 * Шаблон сценария + пользовательские параметры.
 *
 * Шаблон описывает метаданные; Factual шаги генерируются
 * [BuiltinTemplates.createScenario] с подстановкой параметров
 * (заглушки со значениями по умолчанию не выдаются за рабочие шаги).
 */
enum class TemplateAudience { BEGINNER, ADVANCED }

data class ScenarioTemplate(
    val id: String,
    val name: String,
    val description: String,
    val parameters: List<TemplateParameter> = emptyList(),
    val audience: TemplateAudience = TemplateAudience.BEGINNER
)

/**
 * Параметр шаблона.
 *
 * @param id ключ в map параметров (например "varName")
 * @param label человекочитаемая подпись поля
 * @param default значение по умолчанию (только предзаполнение формы)
 * @param type подсказка типа ("Строка", "Число", "URL"…)
 */
data class TemplateParameter(
    val id: String,
    val label: String,
    val default: String = "",
    val type: String = "Строка"
)