package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Тесты операций редактирования графа по id узлов.
 */
class WorkflowGraphOpsTest {

    private fun sample() = listOf(
        ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
        ScriptStep.Condition(
            left = ScriptValue.Str("{{x}}"), operator = ">", right = ScriptValue.Num(0.0),
            onTrue = listOf(ScriptStep.Notification("y", "1"), ScriptStep.Delay(5)),
            onFalse = listOf(ScriptStep.Notification("n", "0"))
        ),
        ScriptStep.Loop(2, listOf(ScriptStep.Notification("l", "m")))
    )

    @Test
    fun `findNode by path`() {
        val steps = sample()
        assertNotNull(WorkflowGraphOps.findNode(steps, "0"))
        assertNotNull(WorkflowGraphOps.findNode(steps, "1"))
        assertNotNull(WorkflowGraphOps.findNode(steps, "1.t.0"))
        assertNotNull(WorkflowGraphOps.findNode(steps, "1.t.1"))
        assertNotNull(WorkflowGraphOps.findNode(steps, "1.f.0"))
        assertNotNull(WorkflowGraphOps.findNode(steps, "2.b.0"))
        assertNull(WorkflowGraphOps.findNode(steps, "9"))
        assertNull(WorkflowGraphOps.findNode(steps, "1.t.9"))
    }

    @Test
    fun `removeNode deletes nested node`() {
        val steps = sample()
        val after = WorkflowGraphOps.removeNode(steps, "1.t.0")!!
        val cond = after[1] as ScriptStep.Condition
        assertEquals(1, cond.onTrue.size)
        assertEquals(1, cond.onFalse.size)
    }

    @Test
    fun `duplicateNode inserts copy after`() {
        val steps = sample()
        val after = WorkflowGraphOps.duplicateNode(steps, "0")!!
        assertEquals(4, after.size)
        assertEquals(after[0], after[1])
    }

    @Test
    fun `moveNode reorders within siblings`() {
        val steps = sample()
        val after = WorkflowGraphOps.moveNode(steps, "0", 1)!!
        assertEquals(ScriptStep.Condition::class, after[0]::class)
        assertEquals(ScriptStep.SetVariable::class, after[1]::class)
        // за пределы — без изменений
        val same = WorkflowGraphOps.moveNode(steps, "0", -1)!!
        assertEquals(steps[0], same[0])
    }

    @Test
    fun `replaceNode swaps step`() {
        val steps = sample()
        val after = WorkflowGraphOps.replaceNode(steps, "2.b.0", ScriptStep.Delay(99))!!
        val loop = after[2] as ScriptStep.Loop
        assertEquals(99L, (loop.body[0] as ScriptStep.Delay).ms)
    }

    @Test
    fun `invalid nested path never returns a false successful edit`() {
        val steps = sample()
        assertNull(WorkflowGraphOps.removeNode(steps, "1.unknown.0"))
        assertNull(WorkflowGraphOps.duplicateNode(steps, "1.unknown.0"))
        assertNull(WorkflowGraphOps.moveNode(steps, "1.unknown.0", 1))
        assertNull(WorkflowGraphOps.replaceNode(steps, "1.unknown.0", ScriptStep.Delay(10)))
        assertEquals(steps, sample())
    }

    @Test
    fun `cannot remove the final root step`() {
        assertNull(WorkflowGraphOps.removeNode(listOf(ScriptStep.Delay(1)), "0"))
    }

    @Test
    fun `ops produce graph-consistent results`() {
        val steps = sample()
        val after = WorkflowGraphOps.duplicateNode(WorkflowGraphOps.removeNode(steps, "1.f.0")!!, "0")!!
        val graph = WorkflowGraphBuilder.build(after)
        // все узлы достижимы
        val reachable = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(graph.nodes.first().id)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (reachable.add(cur)) graph.edges.filter { it.from == cur }.forEach { queue.add(it.to) }
        }
        assertEquals(graph.nodes.size, reachable.size)
    }
}
