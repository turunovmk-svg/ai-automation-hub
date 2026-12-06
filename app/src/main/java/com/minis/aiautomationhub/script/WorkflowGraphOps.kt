package com.minis.aiautomationhub.script

/**
 * Операции редактирования графа по ID узла (путь "0.t.1").
 * Работают с канонической моделью (деревом шагов), чтобы граф и список
 * не расходились.
 */
object WorkflowGraphOps {

    /** Разобрать id узла в сегменты пути. Бросает при некорректном id. */
    fun parseId(id: String): List<Any> {
        return id.split('.').map { seg ->
            seg.toIntOrNull() ?: seg // число = индекс в списке, строка = ключ ветки (t/f/b/c/x)
        }
    }

    private fun branchList(step: ScriptStep, key: String): List<ScriptStep>? = when (step) {
        is ScriptStep.Condition -> when (key) {
            "t" -> step.onTrue
            "f" -> step.onFalse
            else -> null
        }
        is ScriptStep.Loop -> if (key == "b") step.body else null
        is ScriptStep.ForEach -> if (key == "b") step.body else null
        is ScriptStep.UserConfirmation -> when (key) {
            "c" -> step.onConfirm
            "x" -> step.onCancel
            else -> null
        }
        else -> null
    }

    private fun withBranch(step: ScriptStep, key: String, newList: List<ScriptStep>): ScriptStep =
        when (step) {
            is ScriptStep.Condition -> when (key) {
                "t" -> step.copy(onTrue = newList)
                "f" -> step.copy(onFalse = newList)
                else -> step
            }
            is ScriptStep.Loop -> if (key == "b") step.copy(body = newList) else step
            is ScriptStep.ForEach -> if (key == "b") step.copy(body = newList) else step
            is ScriptStep.UserConfirmation -> when (key) {
                "c" -> step.copy(onConfirm = newList)
                "x" -> step.copy(onCancel = newList)
                else -> step
            }
            else -> step
        }

    /** Найти узел по id. */
    fun findNode(steps: List<ScriptStep>, id: String): ScriptStep? {
        val path = parseId(id)
        var list: List<ScriptStep> = steps
        var current: ScriptStep? = null
        for (seg in path) {
            when (seg) {
                is Int -> {
                    current = list.getOrNull(seg) ?: return null
                }
                is String -> {
                    val branch = branchList(current ?: return null, seg) ?: return null
                    list = branch
                }
            }
        }
        return current
    }

    /** Удалить узел по id. Возвращает новый список (без узла) или null, если id корневой и список станет пустым — тогда возвращает null (нельзя удалить последний). */
    fun removeNode(steps: List<ScriptStep>, id: String): List<ScriptStep>? {
        // A workflow must always retain at least one root step.
        if (!id.contains('.') && steps.size <= 1) return null
        return updateAt(steps, id) { list, index -> list.toMutableList().apply { removeAt(index) } }
    }

    /** Дублировать узел (вставить копию сразу после него). */
    fun duplicateNode(steps: List<ScriptStep>, id: String): List<ScriptStep>? {
        val node = findNode(steps, id) ?: return null
        return updateAt(steps, id) { list, index -> list.toMutableList().apply { add(index + 1, node) } }
    }

    /** Переместить узел на delta позиций в пределах своего списка. */
    fun moveNode(steps: List<ScriptStep>, id: String, delta: Int): List<ScriptStep>? {
        return updateAt(steps, id) { list, index ->
            val to = index + delta
            if (to < 0 || to >= list.size) return@updateAt list
            list.toMutableList().apply { add(to, removeAt(index)) }
        }
    }

    /** Заменить узел новым шагом. */
    fun replaceNode(steps: List<ScriptStep>, id: String, newStep: ScriptStep): List<ScriptStep>? {
        return updateAt(steps, id) { list, index -> list.toMutableList().apply { set(index, newStep) } }
    }

    /**
     * Применить операцию к узлу по id, рекурсивно спускаясь по пути.
     * Возвращает новый список или null, если путь некорректен.
     */
    private fun updateAt(
        steps: List<ScriptStep>,
        id: String,
        op: (list: List<ScriptStep>, index: Int) -> List<ScriptStep>
    ): List<ScriptStep>? {
        // Validate the complete path before constructing a modified tree. Previously,
        // an invalid branch could return a copied but unchanged root list, making the
        // editor believe that an operation succeeded.
        if (findNode(steps, id) == null) return null
        val path = parseId(id)
        if (path.isEmpty()) return null
        val last = path.last()
        if (last !is Int) return null
        return updateAtRec(steps, path.dropLast(1), last, op)
    }

    private fun updateAtRec(
        list: List<ScriptStep>,
        path: List<Any>,
        last: Int,
        op: (list: List<ScriptStep>, index: Int) -> List<ScriptStep>
    ): List<ScriptStep> {
        if (path.isEmpty()) {
            return op(list, last)
        }
        val seg = path.first()
        if (seg !is Int) return list
        val step = list.getOrNull(seg) ?: return list
        val newStep = updateAtBranchRec(step, path.drop(1), last, op)
        return list.toMutableList().apply { set(seg, newStep) }
    }

    private fun updateAtBranchRec(
        step: ScriptStep,
        path: List<Any>,
        last: Int,
        op: (list: List<ScriptStep>, index: Int) -> List<ScriptStep>
    ): ScriptStep {
        if (path.isEmpty()) return step
        val seg = path.first()
        if (seg !is String) return step
        val branch = branchList(step, seg) ?: return step
        val newBranch = updateAtRec(branch, path.drop(1), last, op)
        return withBranch(step, seg, newBranch)
    }
}
