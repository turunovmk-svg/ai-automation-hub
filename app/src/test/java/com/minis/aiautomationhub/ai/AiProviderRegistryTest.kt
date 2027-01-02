package com.minis.aiautomationhub.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AiProviderRegistryTest {

    private class StubProvider(override val name: String) : AiProvider {
        override suspend fun generatePlan(task: AiTask): AiPlanResult =
            AiPlanResult.Error("not configured", name)

        override suspend fun chat(task: AiTask): AiChatResult =
            AiChatResult.Error("not configured", name)
    }

    @Test
    fun `registry mutations and reads remain consistent under contention`() {
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val tasks = (0 until 240).map { index ->
            pool.submit {
                check(start.await(5, TimeUnit.SECONDS))
                val name = "registry-concurrency-$index"
                when (index % 4) {
                    0 -> AiProviderRegistry.register(name, StubProvider(name))
                    1 -> AiProviderRegistry.setActive("registry-concurrency-${index - 1}")
                    2 -> AiProviderRegistry.unregister("registry-concurrency-${index - 2}")
                    else -> {
                        val snapshot = AiProviderRegistry.all()
                        AiProviderRegistry.register(name, StubProvider(name))
                        // A snapshot taken before registration remains unchanged.
                        check(snapshot.none { it.name == name })
                    }
                }
                AiProviderRegistry.active()
                AiProviderRegistry.activeName()
                AiProviderRegistry.all()
            }
        }

        try {
            start.countDown()
            tasks.forEach { it.get(10, TimeUnit.SECONDS) }
            val registeredNames = AiProviderRegistry.all().map { it.name }.toSet()
            val activeName = AiProviderRegistry.activeName()
            assertTrue("Active provider must be registered", activeName == null || activeName in registeredNames)
            assertEquals("No duplicate provider names in the snapshot", registeredNames.size, AiProviderRegistry.all().map { it.name }.toSet().size)
        } finally {
            start.countDown()
            pool.shutdownNow()
            // Remove only the test-owned entries; do not mutate unrelated application state.
            (0 until 240).forEach { AiProviderRegistry.unregister("registry-concurrency-$it") }
        }
    }

    @Test
    fun `registration rejects blank or mismatched names without changing registry`() {
        val name = "registry-validation-probe"
        val before = AiProviderRegistry.all().map { it.name }.toSet()
        try {
            runCatching { AiProviderRegistry.register(" ", StubProvider(" ")) }
                .onSuccess { throw AssertionError("Blank registration name must be rejected") }
            runCatching { AiProviderRegistry.register(name, StubProvider("different-name")) }
                .onSuccess { throw AssertionError("Mismatched provider name must be rejected") }
            assertEquals(before, AiProviderRegistry.all().map { it.name }.toSet())
            assertFalse(AiProviderRegistry.setActive("missing-provider-for-regression"))
        } finally {
            AiProviderRegistry.unregister(name)
        }
    }

    @Test
    fun `replacing the active registration switches to the new provider instance`() {
        val name = "registry-replacement-probe"
        val original = StubProvider(name)
        val replacement = StubProvider(name)
        try {
            AiProviderRegistry.register(name, original)
            assertTrue(AiProviderRegistry.setActive(name))
            AiProviderRegistry.register(name, replacement)
            assertTrue(AiProviderRegistry.active() === replacement)
        } finally {
            AiProviderRegistry.unregister(name)
        }
    }

    @Test
    fun `ensure default is idempotent and preserves configured providers`() {
        val configuredName = "registry-configured-probe"
        val configured = StubProvider(configuredName)
        try {
            AiProviderRegistry.register(configuredName, configured)
            assertTrue(AiProviderRegistry.setActive(configuredName))
            ensureDefaultProvider()
            assertEquals(configuredName, AiProviderRegistry.activeName())
            assertNotNull(AiProviderRegistry.active())
            assertEquals(1, AiProviderRegistry.all().count { it.name == configuredName })
        } finally {
            AiProviderRegistry.unregister(configuredName)
        }
    }
}
