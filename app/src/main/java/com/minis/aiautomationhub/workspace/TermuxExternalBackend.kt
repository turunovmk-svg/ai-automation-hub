package com.minis.aiautomationhub.workspace

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed class TermuxCommandOutcome {
    data class Completed(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val outputTruncated: Boolean
    ) : TermuxCommandOutcome()
    data class Failed(val code: String, val message: String) : TermuxCommandOutcome()
    /** Timeout is not cancellation: Termux may continue running after this result. */
    data class TimedOutMayStillBeRunning(val timeoutMs: Long) : TermuxCommandOutcome()
}

internal object TermuxCommandResultRegistry {
    private val pending = ConcurrentHashMap<String, CompletableDeferred<TermuxCommandOutcome>>()

    /**
     * Bound in-flight callbacks so a caller flood or a broken external service cannot
     * grow the app process's pending-result registry without limit.
     */
    @Synchronized
    fun register(id: String): CompletableDeferred<TermuxCommandOutcome>? {
        if (id.isBlank() || pending.size >= MAX_PENDING_RESULTS || pending.containsKey(id)) return null
        return CompletableDeferred<TermuxCommandOutcome>().also { pending[id] = it }
    }

    @Synchronized
    fun complete(id: String, outcome: TermuxCommandOutcome) {
        pending.remove(id)?.complete(outcome)
    }

    @Synchronized
    fun forget(id: String) {
        pending.remove(id)?.cancel()
    }

    @Synchronized
    internal fun pendingCountForTest(): Int = pending.size

    const val MAX_PENDING_RESULTS = 32
}

/**
 * User-mediated adapter for Termux's documented RUN_COMMAND service.
 * No command is dispatched unless approved=true and Android's Termux permission is granted.
 */
data class TermuxRuntimeAvailability(
    val installed: Boolean,
    val runCommandPermissionGranted: Boolean
) {
    val canRequestCommand: Boolean get() = installed && runCommandPermissionGranted
}

/** Reports only facts the app can observe; Termux's allow-external-apps toggle cannot be queried. */
class TermuxExternalBackend(private val context: Context) {
    fun inspectAvailability(): TermuxRuntimeAvailability {
        val installed = runCatching {
            context.packageManager.getApplicationInfo(TERMUX_PACKAGE, 0)
        }.isSuccess
        val permissionGranted = ContextCompat.checkSelfPermission(context, RUN_COMMAND_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        return TermuxRuntimeAvailability(installed, permissionGranted)
    }

    suspend fun execute(request: TermuxCommandRequest, approved: Boolean): TermuxCommandOutcome {
        if (!approved) return TermuxCommandOutcome.Failed("USER_DECLINED", "Команда отклонена пользователем")
        when (val validation = TermuxCommandPolicy.validate(request)) {
            is TermuxCommandPolicyResult.Rejected ->
                return TermuxCommandOutcome.Failed(validation.code, validation.message)
            TermuxCommandPolicyResult.Allowed -> Unit
        }
        val installed = runCatching {
            context.packageManager.getApplicationInfo(TERMUX_PACKAGE, 0)
        }.isSuccess
        if (!installed) return TermuxCommandOutcome.Failed("TERMUX_UNAVAILABLE", "Termux не установлен")
        if (ContextCompat.checkSelfPermission(context, RUN_COMMAND_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            return TermuxCommandOutcome.Failed("TERMUX_PERMISSION_REQUIRED", "Разрешите запуск команд в Termux в настройках Android")
        }

        val executionId = UUID.randomUUID().toString()
        val deferred = TermuxCommandResultRegistry.register(executionId)
            ?: return TermuxCommandOutcome.Failed(
                "TERMUX_BUSY",
                "Слишком много ожидающих результатов Termux; дождитесь завершения текущих команд"
            )
        try {
            // Keep callback creation inside the cleanup boundary: PendingIntent construction
            // can fail too, and must not leave an unreachable registry entry behind.
            val callbackIntent = Intent(context, TermuxCommandResultService::class.java)
                .putExtra(TermuxCommandResultService.EXTRA_EXECUTION_ID, executionId)
            val flags = PendingIntent.FLAG_ONE_SHOT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getService(
                context,
                nextPendingIntentRequestCode.getAndIncrement(),
                callbackIntent,
                flags
            )
            val commandIntent = Intent(ACTION_RUN_COMMAND)
                .setClassName(TERMUX_PACKAGE, TERMUX_RUN_COMMAND_SERVICE)
                .putExtra(EXTRA_COMMAND_PATH, TermuxCommandPolicy.resolveExecutable(request))
                .putExtra(EXTRA_ARGUMENTS, request.arguments.toTypedArray())
                .putExtra(EXTRA_WORKDIR, TermuxCommandPolicy.resolveWorkingDirectory(request))
                .putExtra(EXTRA_BACKGROUND, true)
                .putExtra(EXTRA_COMMAND_LABEL, request.label)
                .putExtra(EXTRA_PENDING_INTENT, callback)

            val started = context.startService(commandIntent)
            if (started == null) {
                TermuxCommandResultRegistry.forget(executionId)
                return TermuxCommandOutcome.Failed("TERMUX_START_FAILED", "Termux не принял команду")
            }
        } catch (_: SecurityException) {
            TermuxCommandResultRegistry.forget(executionId)
            return TermuxCommandOutcome.Failed("TERMUX_PERMISSION_REQUIRED", "Termux отклонил запрос на запуск")
        } catch (_: IllegalStateException) {
            TermuxCommandResultRegistry.forget(executionId)
            return TermuxCommandOutcome.Failed("BACKGROUND_START_BLOCKED", "Android запретил запуск службы Termux в фоне")
        } catch (_: Exception) {
            TermuxCommandResultRegistry.forget(executionId)
            return TermuxCommandOutcome.Failed("TERMUX_START_FAILED", "Не удалось передать команду в Termux")
        }

        return try {
            withTimeout(request.timeoutMs) {
                when (val outcome = deferred.await()) {
                    is TermuxCommandOutcome.Completed -> outcome.bounded(request.maxOutputChars)
                    else -> outcome
                }
            }
        } catch (_: TimeoutCancellationException) {
            TermuxCommandResultRegistry.forget(executionId)
            TermuxCommandOutcome.TimedOutMayStillBeRunning(request.timeoutMs)
        } catch (cancelled: CancellationException) {
            // The caller's cancellation does not stop the external Termux process. Drop the
            // callback registration, propagate cancellation, and never claim process termination.
            TermuxCommandResultRegistry.forget(executionId)
            throw cancelled
        }
    }

    private fun TermuxCommandOutcome.Completed.bounded(limit: Int): TermuxCommandOutcome.Completed {
        val combinedLength = stdout.length + stderr.length
        if (combinedLength <= limit) return this
        val boundedStdout = stdout.take(limit)
        val boundedStderr = stderr.take((limit - boundedStdout.length).coerceAtLeast(0))
        return copy(stdout = boundedStdout, stderr = boundedStderr, outputTruncated = true)
    }

    companion object {
        private val nextPendingIntentRequestCode = AtomicInteger(1_000)
        const val TERMUX_PACKAGE = "com.termux"
        const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
        const val TERMUX_RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
        const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
        const val TERMUX_RESULT_BUNDLE = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE"
        const val RESULT_STDOUT = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_STDOUT"
        const val RESULT_STDERR = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_STDERR"
        const val RESULT_STDOUT_ORIGINAL_LENGTH = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_STDOUT_ORIGINAL_LENGTH"
        const val RESULT_STDERR_ORIGINAL_LENGTH = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_STDERR_ORIGINAL_LENGTH"
        const val RESULT_EXIT_CODE = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_EXIT_CODE"
        const val RESULT_ERROR = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_ERR"
        const val RESULT_ERROR_MESSAGE = "com.termux.service.EXTRA_PLUGIN_RESULT_BUNDLE_ERRMSG"
    }
}

internal fun termuxOutcomeFromBundle(bundle: Bundle?): TermuxCommandOutcome {
    if (bundle == null) return TermuxCommandOutcome.Failed("TERMUX_RESULT_MISSING", "Termux не вернул результат команды")
    if (!bundle.containsKey(TermuxExternalBackend.RESULT_ERROR) || !bundle.containsKey(TermuxExternalBackend.RESULT_EXIT_CODE)) {
        return TermuxCommandOutcome.Failed("TERMUX_RESULT_MALFORMED", "Termux вернул неполный результат команды")
    }
    val internalError = bundle.getInt(TermuxExternalBackend.RESULT_ERROR, -1)
    if (internalError != -1) {
        return TermuxCommandOutcome.Failed("TERMUX_EXECUTION_ERROR", "Termux не смог выполнить команду")
    }
    val rawStdout = bundle.getString(TermuxExternalBackend.RESULT_STDOUT).orEmpty()
    val rawStderr = bundle.getString(TermuxExternalBackend.RESULT_STDERR).orEmpty()
    val stdoutOriginal = bundle.getString(TermuxExternalBackend.RESULT_STDOUT_ORIGINAL_LENGTH)?.toLongOrNull()
    val stderrOriginal = bundle.getString(TermuxExternalBackend.RESULT_STDERR_ORIGINAL_LENGTH)?.toLongOrNull()
    // Treat the callback bundle as untrusted input. Bound the result before it enters UI/state;
    // reserve stdout first, then give stderr only the remaining budget.
    val stdout = rawStdout.take(TermuxCommandPolicy.MAX_OUTPUT_CHARS)
    val stderr = rawStderr.take((TermuxCommandPolicy.MAX_OUTPUT_CHARS - stdout.length).coerceAtLeast(0))
    return TermuxCommandOutcome.Completed(
        exitCode = bundle.getInt(TermuxExternalBackend.RESULT_EXIT_CODE, -1),
        stdout = stdout,
        stderr = stderr,
        outputTruncated = rawStdout.length > stdout.length || rawStderr.length > stderr.length ||
            (stdoutOriginal != null && stdoutOriginal > rawStdout.length) ||
            (stderrOriginal != null && stderrOriginal > rawStderr.length)
    )
}
