package com.minis.aiautomationhub.script

import com.minis.aiautomationhub.workspace.TermuxCommandOutcome
import com.minis.aiautomationhub.workspace.TermuxCommandRequest

/**
 * Граница исполнения сценариев: всё, что имеет внешний побочный эффект
 * (сеть, системные уведомления, запуск приложений, чтение секретов),
 * выполняется через этот интерфейс.
 *
 * Ядро движка остаётся чистым и тестируемым в JVM: для тестов и для
 * режима "без внешних эффектов" используется [UnsupportedScriptHost],
 * а на устройстве — Android-реализация.
 */
interface ScriptHost {

    /**
     * Показывает системное уведомление.
     */
    fun postNotification(title: String, message: String): HostResult

    /**
     * Запускает установленное приложение по имени пакета.
     */
    fun launchApp(packageName: String): HostResult

    /**
     * Открывает URL во внешнем браузере/системном обработчике.
     */
    fun openUrl(url: String): HostResult =
        HostResult(false, "UNSUPPORTED_STEP: open-url requires Android context")

    /**
     * Выполняет HTTP-запрос. Реализация обязана применять ограничения
     * безопасности (SSRF, таймаут, лимит размера ответа).
     */
    fun executeHttp(request: HttpRequestSpec): HttpResult

    /** Cancellation-aware overload. Existing test/dry-run hosts remain source-compatible. */
    fun executeHttp(request: HttpRequestSpec, isCancelled: () -> Boolean): HttpResult {
        if (isCancelled()) return HttpResult(false, 0, "", "Request cancelled")
        return executeHttp(request)
    }

    /** Publish text to X only after the workflow engine has obtained user confirmation. */
    suspend fun publishXText(text: String): HostResult =
        HostResult(false, "UNSUPPORTED_STEP: X publishing requires the Android integration host")

    /** Cancellation-aware overload; test/dry-run hosts retain the one-argument implementation. */
    suspend fun publishXText(text: String, isCancelled: () -> Boolean): HostResult {
        if (isCancelled()) return HostResult(false, "X publication cancelled before sending")
        return publishXText(text)
    }

    /** Execute a Termux command only after the workflow step obtained explicit consent. */
    suspend fun executeTermux(request: TermuxCommandRequest, approved: Boolean): TermuxCommandOutcome =
        TermuxCommandOutcome.Failed("TERMUX_UNSUPPORTED", "Termux execution is unavailable in this host")

    /** Execute a user-approved action in the currently open authenticated Browser Manager. */
    suspend fun executeBrowser(request: BrowserActionRequest): BrowserActionResult =
        BrowserActionResult(false, "Browser automation is unavailable in this host")

    /**
     * Возвращает значение секрета по имени или null, если секрет не найден.
     * Значение секрета не должно попадать в логи.
     */
    fun resolveSecret(name: String): String?

    /**
     * True — значение секрета не удалось прочитать (повреждение/утрата ключа),
     * а не «секрет намеренно не задан». Движок не подставляет пустое значение
     * молча: шаг завершается явной ошибкой.
     */
    fun isSecretCorrupted(name: String): Boolean = false
}

/**
 * Результат операции с побочным эффектом.
 */
data class HostResult(
    val success: Boolean,
    val message: String
)

/**
 * Описание HTTP-запроса для [ScriptHost.executeHttp].
 * URL уже разрешён (подстановки переменных и секретов выполнены).
 */
data class HttpRequestSpec(
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: String?,
    val timeoutMs: Long,
    val query: Map<String, String> = emptyMap(),
    /** Preserves taint metadata after secret-derived templates have been resolved. */
    val containsSecretDerivedSubstitution: Boolean = false
)

/**
 * Результат HTTP-запроса.
 */
data class HttpResult(
    val success: Boolean,
    val statusCode: Int,
    val body: String,
    val errorMessage: String? = null,
    /** True only when the transport identified a transient network failure safe to retry. */
    val retryableNetworkError: Boolean = false
)

/**
 * Хранилище секретов (API-ключи, токены).
 * Значения никогда не попадают в логи или в историю выполнения.
 */
interface SecretStore {
    fun get(name: String): String?
    fun put(name: String, value: String)
    fun delete(name: String)
    fun names(): List<String>

    /** Replace all secrets as one logical operation using the implementation's atomic persistence primitive. */
    fun replaceAll(values: Map<String, String>)

    /**
     * Имена секретов, значение которых не удалось прочитать
     * (повреждённые данные / утраченный ключ). По умолчанию пусто:
     * in-memory хранилища не различают эти случаи.
     */
    fun corruptedNames(): Set<String> = emptySet()
}

/**
 * Реализация [SecretStore] в памяти — для JVM-тестов и режима без
 * постоянного хранилища.
 */
class InMemorySecretStore(
    initial: Map<String, String> = emptyMap()
) : SecretStore {
    private val values = LinkedHashMap<String, String>(initial)

    override fun get(name: String): String? = values[name]

    override fun put(name: String, value: String) {
        values[name] = value
    }

    override fun delete(name: String) {
        values.remove(name)
    }

    override fun names(): List<String> = values.keys.toList()

    @Synchronized
    override fun replaceAll(values: Map<String, String>) {
        this.values.clear()
        this.values.putAll(values)
    }
}

/**
 * Хост-заглушка ("dry run"): используется в JVM-тестах и как безопасный
 * дефолт, чтобы сценарий не мог случайно выполнить сетевой запрос.
 *
 * Уведомление в этом режиме считается доставленным в журнал выполнения
 * (внешнего эффекта нет), а запуск приложения и HTTP-запрос завершаются
 * ошибкой, поскольку требуют Android-хоста.
 */
object UnsupportedScriptHost : ScriptHost {
    override fun postNotification(title: String, message: String): HostResult {
        return HostResult(true, "Notification simulated: no Android host configured")
    }

    override fun launchApp(packageName: String): HostResult {
        return HostResult(false, "UNSUPPORTED_STEP: launch-app requires Android context")
    }

    override fun openUrl(url: String): HostResult {
        return HostResult(false, "UNSUPPORTED_STEP: open-url requires Android context")
    }

    override fun executeHttp(request: HttpRequestSpec): HttpResult {
        return HttpResult(
            success = false,
            statusCode = 0,
            body = "",
            errorMessage = "HTTP_UNSUPPORTED: no network host configured"
        )
    }

    override fun resolveSecret(name: String): String? = null
}
