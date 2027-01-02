package com.minis.aiautomationhub.script

/**
 * Shared capability and side-effect contract for workflow tools.
 *
 * This is descriptive policy metadata consumed by preflight and audit surfaces. It does
 * not grant permissions by itself; the execution boundary must still enforce consent and
 * platform/provider authorization. Unknown effects are never classified as safely retryable.
 */
enum class ToolCapability {
    LOCAL_STATE,
    LOCAL_NOTIFICATION,
    APP_LAUNCH,
    ANDROID_READ,
    ANDROID_WRITE,
    NETWORK_READ,
    NETWORK_WRITE,
    BROWSER_READ,
    BROWSER_WRITE,
    EXTERNAL_PUBLISH,
    TERMINAL_COMMAND,
    CONTROL_FLOW,
    WAIT,
    AUDIT_LOG
}

enum class ToolSideEffect {
    NONE,
    LOCAL,
    EXTERNAL
}

enum class ToolRetrySafety {
    SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT,
    REQUIRES_IDEMPOTENCY_KEY,
    NEVER_AUTOMATIC
}

data class ToolExecutionContract(
    val capability: ToolCapability,
    val sideEffect: ToolSideEffect,
    val retrySafety: ToolRetrySafety,
    val requiresConfirmation: Boolean,
    val supportsCancellation: Boolean = true,
    val timeoutMs: Long,
    val maxOutputChars: Int = 12_000
) {
    init {
        require(timeoutMs in 1L..120_000L)
        require(maxOutputChars in 1..100_000)
        require(!(sideEffect == ToolSideEffect.NONE && retrySafety == ToolRetrySafety.REQUIRES_IDEMPOTENCY_KEY))
    }

    companion object {
        const val DEFAULT_STEP_TIMEOUT_MS = 30_000L
        const val DEFAULT_MAX_OUTPUT_CHARS = 12_000

        fun forStep(step: ScriptStep): ToolExecutionContract = when (step) {
            is ScriptStep.SetVariable -> contract(ToolCapability.LOCAL_STATE, ToolSideEffect.LOCAL, ToolRetrySafety.NEVER_AUTOMATIC, false)
            is ScriptStep.Notification -> contract(ToolCapability.LOCAL_NOTIFICATION, ToolSideEffect.EXTERNAL, ToolRetrySafety.NEVER_AUTOMATIC, true)
            is ScriptStep.Delay -> contract(ToolCapability.WAIT, ToolSideEffect.NONE, ToolRetrySafety.SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT, false, timeout = 120_000L)
            is ScriptStep.Log -> contract(ToolCapability.AUDIT_LOG, ToolSideEffect.LOCAL, ToolRetrySafety.SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT, false)
            is ScriptStep.Condition, is ScriptStep.Loop, is ScriptStep.Foreach, is ScriptStep.UserConfirmation ->
                contract(ToolCapability.CONTROL_FLOW, ToolSideEffect.LOCAL, ToolRetrySafety.NEVER_AUTOMATIC, false)
            is ScriptStep.HttpRequest -> {
                val method = step.method.uppercase()
                val readOnly = method == "GET" || method == "HEAD" || method == "OPTIONS"
                contract(
                    if (readOnly) ToolCapability.NETWORK_READ else ToolCapability.NETWORK_WRITE,
                    ToolSideEffect.EXTERNAL,
                    if (readOnly) ToolRetrySafety.SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT
                    else ToolRetrySafety.REQUIRES_IDEMPOTENCY_KEY,
                    true
                )
            }
            is ScriptStep.OpenUrl -> contract(ToolCapability.NETWORK_WRITE, ToolSideEffect.EXTERNAL, ToolRetrySafety.NEVER_AUTOMATIC, true)
            is ScriptStep.BrowserAction -> {
                val readOnly = step.operation == BrowserOperation.READ_TEXT
                contract(
                    if (readOnly) ToolCapability.BROWSER_READ else ToolCapability.BROWSER_WRITE,
                    if (readOnly) ToolSideEffect.NONE else ToolSideEffect.EXTERNAL,
                    if (readOnly) ToolRetrySafety.SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT else ToolRetrySafety.NEVER_AUTOMATIC,
                    !readOnly
                )
            }
            is ScriptStep.AndroidAppAction -> {
                val readOnly = step.operation == AndroidActionOperation.READ_TEXT_BY_VIEW_ID ||
                    step.operation == AndroidActionOperation.WAIT_FOR_TEXT
                contract(
                    if (readOnly) ToolCapability.ANDROID_READ else ToolCapability.ANDROID_WRITE,
                    if (readOnly) ToolSideEffect.NONE else ToolSideEffect.EXTERNAL,
                    if (readOnly) ToolRetrySafety.SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT else ToolRetrySafety.NEVER_AUTOMATIC,
                    !readOnly
                )
            }
            is ScriptStep.LaunchApp -> contract(ToolCapability.APP_LAUNCH, ToolSideEffect.EXTERNAL, ToolRetrySafety.NEVER_AUTOMATIC, true)
            is ScriptStep.TermuxCommand -> contract(ToolCapability.TERMINAL_COMMAND, ToolSideEffect.EXTERNAL, ToolRetrySafety.NEVER_AUTOMATIC, true, timeout = step.timeoutMs.coerceIn(1L, 120_000L), maxOutputChars = step.maxOutputChars.coerceIn(1, 100_000), supportsCancellation = false)
            is ScriptStep.XPublishText -> contract(ToolCapability.EXTERNAL_PUBLISH, ToolSideEffect.EXTERNAL, ToolRetrySafety.NEVER_AUTOMATIC, true)
        }

        private fun contract(
            capability: ToolCapability,
            sideEffect: ToolSideEffect,
            retrySafety: ToolRetrySafety,
            confirmation: Boolean,
            timeout: Long = DEFAULT_STEP_TIMEOUT_MS,
            maxOutputChars: Int = DEFAULT_MAX_OUTPUT_CHARS,
            supportsCancellation: Boolean = true
        ) = ToolExecutionContract(
            capability = capability,
            sideEffect = sideEffect,
            retrySafety = retrySafety,
            requiresConfirmation = confirmation,
            timeoutMs = timeout,
            maxOutputChars = maxOutputChars,
            supportsCancellation = supportsCancellation
        )
    }
}


/**
 * True when a step is a leaf tool whose execution can be bounded by the generic timeout.
 * Control-flow parents and steps with their own transport/lifecycle timeout are excluded.
 */
internal fun ScriptStep.usesLeafToolTimeout(): Boolean = when (this) {
    is ScriptStep.Condition,
    is ScriptStep.Loop,
    is ScriptStep.Foreach,
    is ScriptStep.UserConfirmation,
    is ScriptStep.Delay,
    is ScriptStep.HttpRequest,
    // Termux owns a timeout result that explicitly reports that the external process may survive it.
    is ScriptStep.TermuxCommand -> false
    else -> true
}
