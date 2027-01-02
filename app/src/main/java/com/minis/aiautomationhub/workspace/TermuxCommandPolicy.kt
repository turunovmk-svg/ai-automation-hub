package com.minis.aiautomationhub.workspace

/** An explicit, argument-vector request for a user-installed Termux runtime. */
data class TermuxCommandRequest(
    val executable: String,
    val arguments: List<String>,
    val workingDirectory: String = "~",
    val timeoutMs: Long = 30_000L,
    val maxOutputChars: Int = 12_000,
    val label: String
)

sealed class TermuxCommandPolicyResult {
    data object Allowed : TermuxCommandPolicyResult()
    data class Rejected(val code: String, val message: String) : TermuxCommandPolicyResult()
}

/**
 * Validates requests before they cross the app boundary into Termux.
 * This policy is not a sandbox: the caller must obtain explicit user approval for every run.
 */
object TermuxCommandPolicy {
    private val executablePattern = Regex(Regex.escape("\$PREFIX") + "/bin/[A-Za-z0-9._+-]{1,80}")

    fun validate(request: TermuxCommandRequest): TermuxCommandPolicyResult {
        if (!executablePattern.matches(request.executable)) {
            return reject("INVALID_EXECUTABLE", "Исполняемый файл должен находиться в \$PREFIX/bin")
        }
        if (request.arguments.size > MAX_ARGUMENTS) return reject("ARGUMENT_LIMIT", "Слишком много аргументов")
        var argumentBytes = 0
        for (argument in request.arguments) {
            if (argument.indexOf('\u0000') >= 0) return reject("INVALID_ARGUMENT", "Аргумент содержит недопустимый символ")
            argumentBytes += argument.toByteArray(Charsets.UTF_8).size
            if (argumentBytes > MAX_ARGUMENT_BYTES) return reject("ARGUMENT_SIZE_LIMIT", "Аргументы слишком велики")
        }
        val cwd = request.workingDirectory
        if (cwd.indexOf('\u0000') >= 0 || cwd.contains('\\') || !(cwd == "~" || cwd.startsWith("~/"))) {
            return reject("INVALID_WORKDIR", "Рабочий каталог должен находиться внутри домашнего каталога Termux")
        }
        if (cwd.split('/').any { it == "." || it == ".." }) {
            return reject("WORKDIR_TRAVERSAL", "Переходы по относительным сегментам запрещены")
        }
        if (cwd.length > MAX_WORKDIR_CHARS) return reject("WORKDIR_TOO_LONG", "Путь рабочего каталога слишком длинный")
        if (request.timeoutMs !in 1_000L..120_000L) return reject("INVALID_TIMEOUT", "Тайм-аут должен быть от 1 до 120 секунд")
        if (request.maxOutputChars !in 1..MAX_OUTPUT_CHARS) return reject("INVALID_OUTPUT_LIMIT", "Недопустимый лимит вывода")
        if (request.label.isBlank() || request.label.length > MAX_LABEL_CHARS ||
            request.label.any { it.isISOControl() }) {
            return reject("INVALID_LABEL", "Название команды пустое или содержит недопустимые символы")
        }
        return TermuxCommandPolicyResult.Allowed
    }

    /**
     * RUN_COMMAND receives an argv and filesystem paths, not shell expressions. Expand the
     * friendly symbolic prefix/home only after validation so "$PREFIX" and "~" are never
     * accidentally passed literally to Termux's ProcessBuilder.
     */
    fun resolveExecutable(request: TermuxCommandRequest): String =
        request.executable.replace("$" + "PREFIX", TERMUX_PREFIX)

    fun resolveWorkingDirectory(request: TermuxCommandRequest): String =
        if (request.workingDirectory == "~") TERMUX_HOME
        else request.workingDirectory.replaceFirst("~/", "$TERMUX_HOME/")

    private fun reject(code: String, message: String) = TermuxCommandPolicyResult.Rejected(code, message)

    const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
    const val TERMUX_HOME = "/data/data/com.termux/files/home"
    const val MAX_ARGUMENTS = 64
    const val MAX_ARGUMENT_BYTES = 16_384
    const val MAX_WORKDIR_CHARS = 512
    const val MAX_LABEL_CHARS = 80
    const val MAX_OUTPUT_CHARS = 12_000
}
