package com.minis.aiautomationhub.script

import java.net.URI
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** Browser sessions may carry credentials; reject cleartext and non-web schemes. */
internal fun isSecureBrowserUrl(url: String): Boolean =
    runCatching {
        val uri = URI(url.trim())
        uri.isAbsolute &&
            uri.scheme.equals("https", ignoreCase = true) &&
            !uri.isOpaque &&
            !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null &&
            (uri.port == -1 || uri.port in 1..65535)
    }.getOrDefault(false)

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

/** Mutating browser operations must never run silently from a workflow. */
fun BrowserOperation.requiresExplicitConfirmation(): Boolean = this != BrowserOperation.READ_TEXT

/** The prompt intentionally omits any field value or page-derived content. */
fun BrowserOperation.confirmationPrompt(origin: String, selector: String): String {
    val action = when (this) {
        BrowserOperation.READ_TEXT -> "прочитать текст страницы"
        BrowserOperation.FILL -> "изменить поле ввода"
        BrowserOperation.CLICK -> "нажать элемент страницы"
        BrowserOperation.SUBMIT -> "отправить форму"
    }
    return "Сценарий запрашивает действие: $action.\nСайт: ${origin.take(200)}\nСелектор: ${selector.take(300)}\n\nСодержимое страницы считается недоверенным. Продолжай только если ожидаешь это действие.\nОграничение безопасности: WebView проверяет DNS, но не закрепляет IP фактического соединения; не используй для внутренних сетей или критичных операций."
}

data class BrowserActionRequest(
    val operation: BrowserOperation,
    val selector: String = "",
    val value: String = "",
    val maxChars: Int = 12_000,
    val confirmationAlreadyGranted: Boolean = false,
    val confirmedOrigin: String? = null,
    /** Bind an approval to the exact document state observed before the dialog. */
    val confirmedUrl: String? = null,
    val confirmedPageGeneration: Int? = null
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
    @Volatile private var originProvider: (() -> String?)? = null
    @Volatile private var executor: (suspend (BrowserActionRequest) -> BrowserActionResult)? = null

    @Synchronized
    fun register(
        ownerToken: Any,
        currentOrigin: () -> String? = { null },
        actionExecutor: suspend (BrowserActionRequest) -> BrowserActionResult
    ) {
        owner = ownerToken
        originProvider = currentOrigin
        executor = actionExecutor
    }

    fun currentOrigin(): String? = runCatching { originProvider?.invoke() }.getOrNull()
    @Synchronized
    fun unregister(ownerToken: Any) {
        if (owner === ownerToken) {
            executor = null
            originProvider = null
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
