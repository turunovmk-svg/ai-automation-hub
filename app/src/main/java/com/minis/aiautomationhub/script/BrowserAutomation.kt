package com.minis.aiautomationhub.script

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

enum class BrowserOperation(val wireName: String) {
    READ_TEXT("read-text"),
    FILL("fill"),
    CLICK("click"),
    SUBMIT("submit");

    companion object {
        fun fromWireName(value: String): BrowserOperation =
            values().firstOrNull { it.wireName == value.lowercase() }
                ?: throw IllegalArgumentException("Unsupported browser operation")
    }
}

data class BrowserActionRequest(
    val operation: BrowserOperation,
    val selector: String = "",
    val value: String = "",
    val maxChars: Int = 12_000
)

data class BrowserActionResult(
    val success: Boolean,
    val output: String
)

/**
 * Bridge to the active, user-controlled Browser Manager WebView.
 * The executor exists only while BrowserScreen is visible. It has no JS/native bridge
 * exposed to websites; workflow requests are dispatched by the app and bounded by timeout.
 */
object BrowserAutomationCoordinator {
    @Volatile private var owner: Any? = null
    @Volatile private var executor: (suspend (BrowserActionRequest) -> BrowserActionResult)? = null

    @Synchronized
    fun register(ownerToken: Any, actionExecutor: suspend (BrowserActionRequest) -> BrowserActionResult) {
        owner = ownerToken
        executor = actionExecutor
    }

    @Synchronized
    fun unregister(ownerToken: Any) {
        if (owner === ownerToken) {
            executor = null
            owner = null
        }
    }

    suspend fun execute(request: BrowserActionRequest): BrowserActionResult {
        val current = executor ?: return BrowserActionResult(
            false, "Browser Manager is not open; open it and sign in before running this workflow."
        )
        return try {
            withTimeout(30_000L) { current(request) }
        } catch (_: TimeoutCancellationException) {
            BrowserActionResult(false, "Browser action timed out after 30 seconds")
        }
    }
}
