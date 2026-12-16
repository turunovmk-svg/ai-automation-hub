package com.minis.aiautomationhub.script

import java.net.URI
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Browser sessions may carry credentials; accept only absolute HTTPS URLs with a real
 * host and no embedded user-info. Scheme-only checks would accept values such as
 * https:///path or https://user:password@example.com.
 */
internal fun isSecureBrowserUrl(url: String): Boolean =
    runCatching {
        val uri = URI(url)
        uri.isAbsolute &&
            uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo == null &&
            uri.rawAuthority?.isNotBlank() == true
    }.getOrDefault(false)

/**
 * A manual write confirmation is valid only for the same HTTPS origin and a currently
 * verified pinned-proxy connection. Callers must capture the origin when showing consent.
 */
internal fun isBrowserConfirmationStillValid(
    confirmedOrigin: String?,
    currentOrigin: String?,
    confirmedPageGeneration: Int,
    currentPageGeneration: Int,
    proxyReady: Boolean,
    proxyVerified: Boolean
): Boolean =
    proxyReady &&
        proxyVerified &&
        !confirmedOrigin.isNullOrBlank() &&
        confirmedOrigin.equals(currentOrigin, ignoreCase = true) &&
        confirmedPageGeneration == currentPageGeneration

/**
 * Remote AI consent is bound to the exact page snapshot shown to the user.
 * Any navigation or loss of proxy proof invalidates consent before sending page data.
 */
internal fun isBrowserPageConsentStillValid(
    consentedUrl: String?,
    currentUrl: String?,
    consentedPageGeneration: Int,
    currentPageGeneration: Int,
    proxyVerified: Boolean
): Boolean =
    proxyVerified &&
        !consentedUrl.isNullOrBlank() &&
        consentedUrl == currentUrl &&
        consentedPageGeneration == currentPageGeneration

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
    return "Сценарий запрашивает действие: $action.\nСайт: ${origin.take(200)}\nСелектор: ${selector.take(300)}\n\nСодержимое страницы считается недоверенным. Продолжай только если ожидаешь это действие.\nЗащита сети: HTTPS-туннель проходит через локальный прокси, который проверяет DNS-ответ и подключается к уже проверенному IP; при отсутствии подтверждения туннеля действие блокируется."
}

data class BrowserActionRequest(
    val operation: BrowserOperation,
    val selector: String = "",
    val value: String = "",
    val maxChars: Int = 12_000,
    val confirmationAlreadyGranted: Boolean = false,
    val confirmedOrigin: String? = null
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
