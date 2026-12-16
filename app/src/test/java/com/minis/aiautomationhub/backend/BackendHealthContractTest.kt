package com.minis.aiautomationhub.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendHealthContractTest {
    @Test
    fun `accepts only the health contract implemented by this client`() {
        val response = BackendResponse(
            success = true,
            statusCode = 200,
            body = """{"success":true,"service":"ai-automation-hub-backend","version":1}""",
            error = null
        )

        assertTrue(isCompatibleBackendHealth(response))
    }

    @Test
    fun `rejects legacy worker health response even when service name matches`() {
        val response = BackendResponse(
            success = true,
            statusCode = 200,
            body = """{"status":"ok","service":"ai-automation-hub-backend","version":"1.0.0"}""",
            error = null
        )

        assertFalse(isCompatibleBackendHealth(response))
    }

    @Test
    fun `rejects health payloads with coercible but incorrectly typed fields`() {
        val wrongSuccessType = BackendResponse(
            success = true,
            statusCode = 200,
            body = """{"success":"true","service":"ai-automation-hub-backend","version":1}""",
            error = null
        )
        val wrongServiceType = BackendResponse(
            success = true,
            statusCode = 200,
            body = """{"success":true,"service":7,"version":1}""",
            error = null
        )
        val fractionalVersion = BackendResponse(
            success = true,
            statusCode = 200,
            body = """{"success":true,"service":"ai-automation-hub-backend","version":1.5}""",
            error = null
        )

        assertFalse(isCompatibleBackendHealth(wrongSuccessType))
        assertFalse(isCompatibleBackendHealth(wrongServiceType))
        assertFalse(isCompatibleBackendHealth(fractionalVersion))
    }

    @Test
    fun `rejects unhealthy response and malformed payload`() {
        assertFalse(isCompatibleBackendHealth(BackendResponse(
            success = false,
            statusCode = 503,
            body = """{"success":false,"service":"ai-automation-hub-backend","version":1}""",
            error = "unavailable"
        )))
        assertFalse(isCompatibleBackendHealth(BackendResponse(
            success = true,
            statusCode = 200,
            body = "not-json",
            error = null
        )))
    }
}
