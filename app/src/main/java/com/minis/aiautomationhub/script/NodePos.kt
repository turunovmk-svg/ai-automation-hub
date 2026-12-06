package com.minis.aiautomationhub.script

/**
 * Позиция узла на графовом полотне редактора (в пикселях канваса).
 * Хранится в ScriptDefinition.layout (опционально, обратная совместимость).
 */
data class NodePos(val x: Float, val y: Float)

/**
 * История изменений (undo/redo) для редактора: стек снапшотов.
 * Чистая, тестируемая в JVM.
 */
class EditHistory<T>(initial: T, private val limit: Int = 100) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()
    var current: T = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Зафиксировать новое состояние (сбрасывает redo). */
    fun push(next: T) {
        undoStack.addLast(current)
        if (undoStack.size > limit) undoStack.removeFirst()
        current = next
        redoStack.clear()
    }

    fun undo(): T? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(current)
        current = undoStack.removeLast()
        return current
    }

    fun redo(): T? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(current)
        current = redoStack.removeLast()
        return current
    }
}
