package com.minis.llama.diagnostic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnavailableInferenceEngineTest {
    @Test
    fun `missing native runtime is an explicit recoverable state`() {
        val engine = UnavailableInferenceEngine("native library missing")

        val state = engine.state.value
        assertTrue(state is InferenceEngine.EngineState.Error)
        assertEquals("native library missing", (state as InferenceEngine.EngineState.Error).message)
        assertEquals("N/A", engine.getPssKb())

        try {
            engine.prepareContext()
            throw AssertionError("Expected unavailable engine to reject inference")
        } catch (expected: IllegalStateException) {
            assertEquals("native library missing", expected.message)
        }

        // Cleanup must remain safe even when native initialization never succeeded.
        engine.cancelGeneration()
        engine.unload()
        engine.shutdown()
    }
}


class ModelFileNameSanitizerTest {
    @Test
    fun `path components cannot escape the private model directory`() {
        assertEquals("model.gguf", sanitizeModelFileName("../../model.gguf"))
        assertEquals("model.gguf", sanitizeModelFileName("..\\\\model.gguf"))
        assertEquals("model.gguf", sanitizeModelFileName("   "))
        assertEquals("model.gguf", sanitizeModelFileName("___"))
        assertEquals("model.gguf", sanitizeModelFileName("...\\\\   ..."))
    }

    @Test
    fun `safe GGUF names remain readable and bounded`() {
        assertEquals("small-model_2.gguf", sanitizeModelFileName("small-model 2.gguf"))
        assertTrue(sanitizeModelFileName("a".repeat(200) + ".gguf").length <= 120)
    }
}
