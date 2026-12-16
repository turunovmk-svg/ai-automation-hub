package com.minis.aiautomationhub.android

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.minis.aiautomationhub.script.AndroidActionOperation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal fun isSensitiveAccessibilityField(vararg descriptors: CharSequence?): Boolean {
    val metadata = descriptors.filterNotNull().joinToString(" ").lowercase()
        .replace('-', '_').replace(' ', '_')
    return Regex(
        """(?:^|[^a-z0-9])(?:password|passwd|passcode|pin|one[_ ]?time[_ ]?(?:password|code|pin)?|onetime(?:password|code|pin)?|otp|verification[_ ]?code|verificationcode|security[_ ]?code|securitycode|auth[_ ]?code|cvv|cvc|card[_ ]?(?:number|no)|cardnumber|credit[_ ]?card|creditcard|creditcardnumber|debit[_ ]?card|debitcard|debitcardnumber|bank[_ ]?account|bankaccount|accountnumber|routing[_ ]?number|routingnumber|private[_ ]?key|privatekey|api[_ ]?key|apikey|access[_ ]?token|accesstoken|refresh[_ ]?token|refreshtoken|client[_ ]?secret|clientsecret|consumer[_ ]?key|consumerkey|auth[_ ]?token|authtoken|secret|credential)(?:$|[^a-z0-9])"""
    ).containsMatchIn(metadata)
}

data class AccessibilityActionResult(
    val success: Boolean,
    val output: String = "",
    val safeMessage: String = "Android accessibility action failed"
)

/**
 * Executes only explicit workflow actions, only while the expected target package
 * is the foreground window, and never interprets page/app text as instructions.
 */
class AutomationAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are intentionally not executed as commands; the service is action-driven.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun executeNow(
        targetPackage: String,
        operation: AndroidActionOperation,
        selector: String,
        value: String,
        allowPasswordField: Boolean
    ): AccessibilityActionResult {
        val root = rootInActiveWindow
            ?: return AccessibilityActionResult(false, safeMessage = "No active Android window")
        val activePackage = root.packageName?.toString().orEmpty()
        if (activePackage != targetPackage) {
            recycleNode(root)
            return AccessibilityActionResult(false, safeMessage = "Target app is not in the foreground")
        }
        if (operation == AndroidActionOperation.PRESS_BACK) {
            val ok = performGlobalAction(GLOBAL_ACTION_BACK)
            recycleNode(root)
            return AccessibilityActionResult(ok, safeMessage = "Android Back action failed")
        }
        val nodes = when (operation) {
            AndroidActionOperation.CLICK_TEXT, AndroidActionOperation.WAIT_FOR_TEXT ->
                runCatching { root.findAccessibilityNodeInfosByText(selector) }.getOrNull().orEmpty()
            AndroidActionOperation.CLICK_VIEW_ID,
            AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
            AndroidActionOperation.READ_TEXT_BY_VIEW_ID ->
                runCatching { root.findAccessibilityNodeInfosByViewId(selector) }.getOrNull().orEmpty()
            AndroidActionOperation.SCROLL_FORWARD,
            AndroidActionOperation.SCROLL_BACKWARD -> if (selector.isBlank()) listOf(root)
                else runCatching { root.findAccessibilityNodeInfosByViewId(selector) }.getOrNull().orEmpty()
            AndroidActionOperation.PRESS_BACK -> emptyList()
        }
        val node = nodes.firstOrNull()
        if (node == null) {
            nodes.forEach { if (it !== root) recycleNode(it) }
            recycleNode(root)
            return AccessibilityActionResult(false, safeMessage = "Android UI element was not found")
        }
        val result = try {
            when (operation) {
                AndroidActionOperation.CLICK_TEXT, AndroidActionOperation.CLICK_VIEW_ID ->
                    AccessibilityActionResult(clickNodeOrParent(node), safeMessage = "Android UI click failed")
                AndroidActionOperation.SET_TEXT_BY_VIEW_ID -> {
                    if (node.isPassword || allowPasswordField || isSensitiveAccessibilityField(
                            node.viewIdResourceName, node.hintText, node.contentDescription, node.text
                        )
                    ) {
                        AccessibilityActionResult(false, safeMessage = "Sensitive-field automation is disabled for security")
                    } else if (!node.isEditable) {
                        AccessibilityActionResult(false, safeMessage = "Selected UI element is not editable")
                    } else {
                        val args = Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                        }
                        AccessibilityActionResult(
                            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args),
                            safeMessage = "Android text input failed"
                        )
                    }
                }
                AndroidActionOperation.READ_TEXT_BY_VIEW_ID ->
                    if (node.isPassword || isSensitiveAccessibilityField(
                            node.viewIdResourceName, node.hintText, node.contentDescription, node.text
                        )
                    ) {
                        AccessibilityActionResult(false, safeMessage = "Reading sensitive Android fields is disabled for security")
                    } else {
                        AccessibilityActionResult(true, node.text?.toString() ?: node.contentDescription?.toString().orEmpty())
                    }
                AndroidActionOperation.WAIT_FOR_TEXT ->
                    if (node.isPassword || isSensitiveAccessibilityField(
                            node.viewIdResourceName, node.hintText, node.contentDescription, node.text
                        )
                    ) {
                        AccessibilityActionResult(false, safeMessage = "Reading sensitive Android fields is disabled for security")
                    } else {
                        AccessibilityActionResult(true, node.text?.toString() ?: selector)
                    }
                AndroidActionOperation.SCROLL_FORWARD ->
                    AccessibilityActionResult(node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD), safeMessage = "Android scroll failed")
                AndroidActionOperation.SCROLL_BACKWARD ->
                    AccessibilityActionResult(node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD), safeMessage = "Android scroll failed")
                AndroidActionOperation.PRESS_BACK ->
                    AccessibilityActionResult(false, safeMessage = "Android Back action failed")
            }
        } finally {
            nodes.forEach { if (it !== root) recycleNode(it) }
            recycleNode(root)
        }
        return result
    }

    private fun clickNodeOrParent(start: AccessibilityNodeInfo): Boolean {
        var node: AccessibilityNodeInfo? = start
        var ownsNode = false
        repeat(8) {
            val current = node ?: return false
            if (current.isClickable) {
                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (ownsNode) recycleNode(current)
                return clicked
            }
            val parent = current.parent
            if (ownsNode) recycleNode(current)
            node = parent
            ownsNode = true
        }
        node?.let(::recycleNode)
        return false
    }

    @Suppress("DEPRECATION")
    private fun recycleNode(node: AccessibilityNodeInfo) {
        runCatching { node.recycle() }
    }

    companion object {
        @Volatile private var activeService: AutomationAccessibilityService? = null

        suspend fun execute(
            targetPackage: String,
            operation: AndroidActionOperation,
            selector: String,
            value: String,
            timeoutMs: Long,
            allowPasswordField: Boolean
        ): AccessibilityActionResult {
            val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(250L, 30_000L)
            while (true) {
                val result = withContext(Dispatchers.Main.immediate) {
                    val service = activeService
                        ?: return@withContext AccessibilityActionResult(false, safeMessage = "Enable AI Automation Hub Accessibility service in Android Settings")
                    service.executeNow(targetPackage, operation, selector, value, allowPasswordField)
                }
                if (result.success) return result
                val waitingForForeground = result.safeMessage == "Target app is not in the foreground"
                val waitingForElement = operation == AndroidActionOperation.WAIT_FOR_TEXT &&
                    result.safeMessage == "Android UI element was not found"
                if (!waitingForForeground && !waitingForElement) return result
                if (System.currentTimeMillis() >= deadline) {
                    return AccessibilityActionResult(
                        false,
                        safeMessage = if (waitingForForeground) {
                            "Timed out waiting for the target Android app to become active"
                        } else {
                            "Timed out waiting for Android UI text"
                        }
                    )
                }
                delay(250L)
            }
        }
    }
}
