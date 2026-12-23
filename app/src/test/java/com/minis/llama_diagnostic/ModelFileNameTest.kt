package com.minis.llama.diagnostic

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelFileNameTest {
    @Test
    fun `strips path components and preserves gguf extension`() {
        assertEquals("model.gguf", sanitizeModelFileName("../model.gguf"))
        assertEquals("Qwen_模型.gguf", sanitizeModelFileName("folder\\Qwen 模型.gguf"))
    }

    @Test
    fun `normalizes unsafe characters and bounds file name length`() {
        val name = sanitizeModelFileName("../../../bad name?.gguf")
        assertEquals("bad_name_.gguf", name)
        assertEquals(120, sanitizeModelFileName("x".repeat(200) + ".bin").length)
    }

    @Test
    fun `empty names fall back to a safe gguf name`() {
        assertEquals("model.gguf", sanitizeModelFileName("..."))
    }
}


class ModelStorageRequirementTest {
    @Test
    fun `known model size includes copy headroom`() {
        assertEquals(250L * 1024 * 1024, requiredModelStorageBytes(100L * 1024 * 1024))
    }

    @Test
    fun `unknown size uses a conservative default`() {
        assertEquals(2L * 1024 * 1024 * 1024, requiredModelStorageBytes(-1L))
        assertEquals(2L * 1024 * 1024 * 1024, requiredModelStorageBytes(0L))
    }

    @Test
    fun `oversized metadata saturates instead of overflowing`() {
        assertEquals(Long.MAX_VALUE, requiredModelStorageBytes(Long.MAX_VALUE))
    }
}
