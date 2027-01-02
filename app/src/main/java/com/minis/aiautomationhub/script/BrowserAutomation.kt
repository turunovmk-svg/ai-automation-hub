package com.minis.aiautomationhub.script

import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Accept only absolute HTTPS web URLs with a real host and no embedded credentials.
 * Keep the syntax/private-address policy aligned with HTTP actions; the pinned local
 * WebView proxy separately validates DNS answers and connects to the exact checked IP.
 */
internal fun isSecureBrowserUrl(url: String): Boolean {
    if (!UrlGuard.checkSyntax(url).valid) return false
    return runCatching {
        val uri = URI(url)
        uri.isAbsolute &&
            !uri.isOpaque &&
            uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null &&
            // PinnedWebViewProxy deliberately supports CONNECT port 443 only.
            (uri.port == -1 || uri.port == 443)
    }.getOrDefault(false)
}

/**
 * Prevent an older asynchronous URL validation from winning a race against a
 * newer navigation request or a document that has already started loading.
 */
internal class BrowserNavigationValidationGate {
    private val latestTicket = AtomicLong(0L)

    fun beginValidation(): Long = latestTicket.incrementAndGet()

    fun invalidate() {
        latestTicket.incrementAndGet()
    }

    fun isCurrent(ticket: Long): Boolean = latestTicket.get() == ticket
}

enum class BrowserOperation(val wireName: String) {
    READ_TEXT("read-text"),
    FILL("fill"),
    CLICK("click"),
    SUBMIT("submit");

    companion object {
        fun fromWireName(value: String): BrowserOperation =
            values().firstOrNull { it.wireName == value.lowercase(Locale.ROOT) }
                ?: throw IllegalArgumentException("Unsupported browser operation")
    }
}

/**
 * A write confirmation is valid only for the exact document snapshot it described.
 * Same-origin navigation and same-URL reloads must invalidate an outstanding approval.
 */
internal fun isBrowserConfirmationStillValid(
    expectedUrl: String,
    actualUrl: String,
    expectedGeneration: Int,
    actualGeneration: Int,
    expectedOrigin: String?,
    actualOrigin: String?
): Boolean = expectedUrl.isNotBlank() &&
    expectedUrl == actualUrl &&
    expectedGeneration == actualGeneration &&
    !expectedOrigin.isNullOrBlank() &&
    expectedOrigin == actualOrigin

/** Mutating browser operations must never run silently from a workflow. */
fun BrowserOperation.requiresExplicitConfirmation(): Boolean = this != BrowserOperation.READ_TEXT

/**
 * Defense-in-depth selector policy for credential/payment fields. Manual sign-in remains
 * available in WebView; workflow and AI-generated fills must not automate secret fields.
 */
internal fun isSensitiveBrowserSelector(selector: String): Boolean =
    Regex("""(?i)(password|passwd|passphrase|secret|token|api[_-]?key|authorization|credit.?card|card.?number|cvv|cvc|cc-(number|exp|csc)|one[-_ ]?time[-_ ]?(code|password|pin)|(^|[^a-z])otp([^a-z]|$)|security[-_ ]?code|(^|[^a-z])pin([^a-z]|$))""")
        .containsMatchIn(selector)

/** Remove control characters before untrusted labels are placed in a multi-line approval dialog. */
internal fun browserConfirmationLabel(value: String, maxLength: Int): String =
    buildString(value.length) {
        value.forEach { char -> append(if (char.isISOControl()) ' ' else char) }
    }.replace(Regex("\\s+"), " ").trim().take(maxLength)

/** The prompt intentionally omits any field value or page-derived content. */
fun BrowserOperation.confirmationPrompt(origin: String, selector: String): String {
    val action = when (this) {
        BrowserOperation.READ_TEXT -> "прочитать текст страницы"
        BrowserOperation.FILL -> "изменить поле ввода"
        BrowserOperation.CLICK -> "нажать элемент страницы"
        BrowserOperation.SUBMIT -> "отправить форму"
    }
    return "Сценарий запрашивает действие: $action.\nСайт: ${browserConfirmationLabel(origin, 200)}\nСелектор: ${browserConfirmationLabel(selector, 300)}\n\nСодержимое страницы считается недоверенным. Продолжай только если ожидаешь это действие.\nОграничение безопасности: локальный прокси проверяет DNS и закрепляет собственный исходящий сокет за проверенным IP, но это само по себе не доказывает, что фактическое соединение WebView использовало этот туннель и не закрепляет IP фактического соединения WebView. Действия доступны только после проверки CONNECT текущего хоста; не полагайся на эту защиту для чувствительных внутренних ресурсов. Поддерживается только HTTPS на порту 443."
}

data class BrowserActionRequest(
    val operation: BrowserOperation,
    val selector: String = "",
    val value: String = "",
    val maxChars: Int = 12_000,
    val confirmationAlreadyGranted: Boolean = false,
    val confirmedOrigin: String? = null,
    /** Exact page snapshot approved by the user; required for workflow write actions. */
    val confirmedUrl: String? = null,
    val confirmedPageGeneration: Int? = null
)


/** Immutable snapshot captured before a user approves a browser write. */
data class BrowserPageSnapshot(
    val url: String,
    val pageGeneration: Int,
    val origin: String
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
    @Volatile private var pageUrlProvider: (() -> String?)? = null
    @Volatile private var pageGenerationProvider: (() -> Int?)? = null
    @Volatile private var activeProfileId: String = "main"
    @Volatile private var executor: (suspend (BrowserActionRequest) -> BrowserActionResult)? = null
    private var registrationGeneration: Long = 0L
    private val activeExecutions = mutableMapOf<Any, MutableSet<Job>>()

    @Synchronized
    fun register(
        ownerToken: Any,
        currentOrigin: () -> String? = { null },
        currentUrl: () -> String? = { null },
        currentPageGeneration: () -> Int? = { null },
        profileId: String = "main",
        actionExecutor: suspend (BrowserActionRequest) -> BrowserActionResult
    ) {
        // Replacing a browser owner (including a profile switch) invalidates operations
        // dispatched to the previous WebView. They must not outlive its authenticated session.
        val previousOwner = owner
        val normalizedProfileId = if (BrowserProfileCatalog.isKnown(profileId)) profileId else "main"
        val registrationChanged = previousOwner !== ownerToken ||
            activeProfileId != normalizedProfileId ||
            executor !== actionExecutor
        if (previousOwner != null && registrationChanged) {
            cancelExecutionsLocked(previousOwner)
        }
        if (registrationChanged) registrationGeneration++
        owner = ownerToken
        originProvider = currentOrigin
        pageUrlProvider = currentUrl
        pageGenerationProvider = currentPageGeneration
        activeProfileId = normalizedProfileId
        executor = actionExecutor
    }

    fun currentOrigin(): String? = runCatching { originProvider?.invoke() }.getOrNull()

    @Synchronized
    fun currentPageSnapshot(): BrowserPageSnapshot? {
        val url = runCatching { pageUrlProvider?.invoke() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        val generation = runCatching { pageGenerationProvider?.invoke() }.getOrNull() ?: return null
        val origin = runCatching { originProvider?.invoke() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        return BrowserPageSnapshot(url = url, pageGeneration = generation, origin = origin)
    }

    @Synchronized
    fun unregister(ownerToken: Any) {
        if (owner === ownerToken) {
            cancelExecutionsLocked(ownerToken)
            registrationGeneration++
            executor = null
            originProvider = null
            pageUrlProvider = null
            pageGenerationProvider = null
            activeProfileId = "main"
            owner = null
        }
    }

    private data class ExecutionSnapshot(
        val executor: suspend (BrowserActionRequest) -> BrowserActionResult,
        val owner: Any,
        val generation: Long,
        val profileId: String,
        val origin: String?
    )

    private fun cancelExecutionsLocked(ownerToken: Any) {
        activeExecutions.remove(ownerToken)?.toList()?.forEach { job ->
            job.cancel(CancellationException("Browser owner was replaced or closed"))
        }
    }

    suspend fun execute(request: BrowserActionRequest): BrowserActionResult {
        val snapshot = synchronized(this) {
            val activeExecutor = executor
                ?: return BrowserActionResult(
                    false, "Browser Manager is not open; open it and sign in before running this workflow."
                )
            val activeOwner = owner
                ?: return BrowserActionResult(
                    false, "Browser Manager is not open; open it and sign in before running this workflow."
                )
            ExecutionSnapshot(
                executor = activeExecutor,
                owner = activeOwner,
                generation = registrationGeneration,
                profileId = activeProfileId,
                // Capture origin in the same critical section as owner/profile to prevent
                // cross-profile attribution if a switch races with dispatch.
                origin = runCatching { originProvider?.invoke() }.getOrNull()
            )
        }
        return try {
            val result = coroutineScope {
                // LAZY lets us register cancellation ownership atomically before the executor can
                // touch the WebView. Closing/switching profiles cancels only this child operation.
                val operation = async(start = CoroutineStart.LAZY) {
                    withTimeout(30_000L) { snapshot.executor(request) }
                }
                val accepted = synchronized(this@BrowserAutomationCoordinator) {
                    if (owner !== snapshot.owner ||
                        registrationGeneration != snapshot.generation ||
                        executor !== snapshot.executor
                    ) {
                        false
                    } else {
                        activeExecutions.getOrPut(snapshot.owner) { mutableSetOf() }.add(operation)
                        true
                    }
                }
                if (!accepted) {
                    operation.cancel()
                    return@coroutineScope BrowserActionResult(
                        false, "Browser profile changed before the action could start."
                    )
                }
                operation.start()
                try {
                    try {
                        operation.await()
                    } catch (_: TimeoutCancellationException) {
                        // Preserve cancellation from a parent task deadline; only translate this coordinator's own timeout.
                        currentCoroutineContext().ensureActive()
                        BrowserActionResult(false, "Browser action timed out after 30 seconds")
                    }
                } finally {
                    synchronized(this@BrowserAutomationCoordinator) {
                        activeExecutions[snapshot.owner]?.let { jobs ->
                            jobs.remove(operation)
                            if (jobs.isEmpty()) activeExecutions.remove(snapshot.owner)
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            BrowserResultStore.record(
                profileId = snapshot.profileId,
                operation = request.operation,
                origin = snapshot.origin,
                result = result
            )
            result
        } catch (cancelled: CancellationException) {
            // Preserve a metadata-only audit record when an owner closes, a profile changes,
            // or the parent workflow is cancelled. Never store exception text or page output.
            BrowserResultStore.record(
                profileId = snapshot.profileId,
                operation = request.operation,
                origin = snapshot.origin,
                result = BrowserActionResult(false, "")
            )
            throw cancelled
        }
    }
}
