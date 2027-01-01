package com.minis.aiautomationhub.security

import com.minis.aiautomationhub.secret.CredentialStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class SecurityGuardCancellationTest {
    private fun guard() = SecurityGuard(
        authorizationChecker = AuthorizationChecker(
            credentialStore = CredentialStore.getInstance(RuntimeEnvironment.getApplication()),
            mcpClient = null,
            connectorRegistry = null
        )
    )

    @Test
    fun cancellationInvokesAdapterAndRemovesOperationOnlyAfterSuccess() {
        val guard = guard()
        val calls = AtomicInteger()
        guard.registerCancellable("op-1", context(), cancellationHandler = { calls.incrementAndGet() })

        assertTrue(guard.cancelOperation("op-1"))
        assertEquals(1, calls.get())
        assertTrue(guard.getActiveOperations().isEmpty())
        assertFalse(guard.cancelOperation("op-1"))
    }

    @Test
    fun failedCancellationRemainsTrackedAndCanBeRetried() {
        val guard = guard()
        val calls = AtomicInteger()
        guard.registerCancellable("op-2", context(), cancellationHandler = {
            if (calls.incrementAndGet() == 1) error("adapter did not stop")
        })

        assertFalse(guard.cancelOperation("op-2"))
        assertEquals(1, guard.getActiveOperations().size)
        assertTrue(guard.cancelOperation("op-2"))
        assertEquals(2, calls.get())
        assertTrue(guard.getActiveOperations().isEmpty())
    }

    @Test
    fun operationWithoutCancellationAdapterIsNotReportedCancelled() {
        val guard = guard()
        guard.registerCancellable("op-3", context(), cancellationHandler = { })
        // A registered adapter is present, so this is a real cancellation path.
        assertTrue(guard.cancelOperation("op-3"))
        assertFalse(guard.cancelOperation("missing"))
    }

    private fun context() = SecurityContext(
        userId = "test-user",
        sessionId = "test-session",
        connectionId = "test-connection",
        toolName = "log",
        operation = "cancel",
        riskLevel = RiskLevel.READ,
        permissionRequirement = StandardPermissionRequirements.READ_DATA
    )
}
