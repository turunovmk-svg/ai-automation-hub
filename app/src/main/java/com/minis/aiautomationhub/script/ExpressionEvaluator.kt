package com.minis.aiautomationhub.script

/**
 * Ограниченный язык выражений для шага "condition".
 *
 * Поддерживаемый формат: <левое> <оператор> <правое>
 * Операторы: ==, !=, >, >=, <, <=
 * Левое/правое: переменная ({{имя}}) или литерал (true, false, число, строка в кавычках).
 *
 * Не использует eval и не исполняет произвольный код.
 */
class ExpressionEvaluator {

    /**
     * Операторы сравнения.
     */
    enum class Operator {
        EQ, NE, GT, GTE, LT, LTE
    }

    /**
     * Результат вычисления выражения.
     */
    data class EvaluationResult(
        val success: Boolean,
        val booleanValue: Boolean? = null,
        val errorMessage: String? = null
    )

    /**
     * Вычисляет выражение в контексте переменных.
     */
    fun evaluate(expression: String, context: ExecutionContext): EvaluationResult {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) {
            return EvaluationResult(false, errorMessage = "Condition expression is empty")
        }

        val operator = detectOperator(trimmed)
        if (operator == null) {
            return EvaluationResult(false, errorMessage = "Unknown condition operator in: $trimmed")
        }

        val parts = splitByOperator(trimmed, operator)
        if (parts.size != 2) {
            return EvaluationResult(false, errorMessage = "Condition must have exactly one operator: $trimmed")
        }

        val leftStr = parts[0].trim()
        val rightStr = parts[1].trim()

        val leftValue = parseValue(leftStr, context) ?: return EvaluationResult(
            false, errorMessage = "Cannot parse left operand: $leftStr"
        )
        val rightValue = parseValue(rightStr, context) ?: return EvaluationResult(
            false, errorMessage = "Cannot parse right operand: $rightStr"
        )

        return try {
            EvaluationResult(true, booleanValue = compare(leftValue, rightValue, operator))
        } catch (e: Exception) {
            EvaluationResult(false, errorMessage = "Condition evaluation failed: ${e.message}")
        }
    }

    private fun detectOperator(expression: String): Operator? {
        val twoChar = listOf(">=", "<=", "==", "!=")
        for (op in twoChar) {
            if (expression.contains(op)) {
                return when (op) {
                    ">=" -> Operator.GTE
                    "<=" -> Operator.LTE
                    "==" -> Operator.EQ
                    "!=" -> Operator.NE
                    else -> null
                }
            }
        }
        val oneChar = listOf(">", "<")
        for (op in oneChar) {
            if (expression.contains(op)) {
                return when (op) {
                    ">" -> Operator.GT
                    "<" -> Operator.LT
                    else -> null
                }
            }
        }
        return null
    }

    private fun splitByOperator(expression: String, operator: Operator): List<String> {
        val opStr = when (operator) {
            Operator.EQ -> "=="
            Operator.NE -> "!="
            Operator.GTE -> ">="
            Operator.LTE -> "<="
            Operator.GT -> ">"
            Operator.LT -> "<"
        }
        var inString = false
        var escapeNext = false
        var splitIndex = -1
        for (i in expression.indices) {
            val c = expression[i]
            if (escapeNext) {
                escapeNext = false
                continue
            }
            if (c == '\\') {
                escapeNext = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (opStr.length == 2 && i + 1 < expression.length) {
                    val twoChar = expression.subSequence(i, i + 2).toString()
                    if (twoChar == opStr) {
                        splitIndex = i
                        break
                    }
                }
                if (opStr.length == 1 && c == opStr[0]) {
                    val isPartOfTwoChar = if (i + 1 < expression.length) {
                        val next = expression[i + 1]
                        next == '=' || next == '!' || next == '>' || next == '<'
                    } else false
                    if (!isPartOfTwoChar) {
                        splitIndex = i
                        break
                    }
                }
            }
        }
        if (splitIndex < 0) {
            return listOf(expression)
        }
        val opLen = opStr.length
        return listOf(expression.substring(0, splitIndex), expression.substring(splitIndex + opLen))
    }

    private fun parseValue(str: String, context: ExecutionContext): ScriptValue? {
        val trimmed = str.trim()
        return when {
            trimmed.startsWith("{{") && trimmed.endsWith("}}") -> {
                val varName = trimmed.substring(2, trimmed.length - 2).trim()
                context.get(varName) ?: ScriptValue.Null
            }
            "true" == trimmed -> ScriptValue.Bool(value = true)
            "false" == trimmed -> ScriptValue.Bool(value = false)
            "null" == trimmed -> ScriptValue.Null
            trimmed.startsWith("\"") && trimmed.endsWith("\"") -> {
                ScriptValue.Str(value = trimmed.substring(1, trimmed.length - 1))
            }
            else -> {
                val num = trimmed.toDoubleOrNull()
                if (num != null) ScriptValue.Num(value = num) else null
            }
        }
    }

    private fun compare(left: ScriptValue, right: ScriptValue, op: Operator): Boolean {
        return when {
            left is ScriptValue.Bool && right is ScriptValue.Bool -> {
                compareBooleans(left.value, right.value, op)
            }
            left is ScriptValue.Num && right is ScriptValue.Num -> {
                compareNumbers(left.value, right.value, op)
            }
            left is ScriptValue.Str && right is ScriptValue.Str -> {
                compareStrings(left.value, right.value, op)
            }
            left is ScriptValue.Null && right is ScriptValue.Null -> {
                compareNulls(op)
            }
            else -> {
                when (op) {
                    Operator.EQ -> false
                    Operator.NE -> true
                    else -> throw IllegalArgumentException("Cannot compare ${left.javaClass.simpleName} with ${right.javaClass.simpleName} using $op")
                }
            }
        }
    }

    private fun compareBooleans(a: Boolean, b: Boolean, op: Operator): Boolean {
        return when (op) {
            Operator.EQ -> a == b
            Operator.NE -> a != b
            else -> throw IllegalArgumentException("Boolean comparison supports only == and !=")
        }
    }

    private fun compareNumbers(a: Double, b: Double, op: Operator): Boolean {
        return when (op) {
            Operator.EQ -> a == b
            Operator.NE -> a != b
            Operator.GT -> a > b
            Operator.GTE -> a >= b
            Operator.LT -> a < b
            Operator.LTE -> a <= b
        }
    }

    private fun compareStrings(a: String, b: String, op: Operator): Boolean {
        return when (op) {
            Operator.EQ -> a == b
            Operator.NE -> a != b
            else -> throw IllegalArgumentException("String comparison supports only == and !=")
        }
    }

    private fun compareNulls(op: Operator): Boolean {
        return when (op) {
            Operator.EQ -> true
            Operator.NE -> false
            else -> throw IllegalArgumentException("Null comparison supports only == and !=")
        }
    }
}
