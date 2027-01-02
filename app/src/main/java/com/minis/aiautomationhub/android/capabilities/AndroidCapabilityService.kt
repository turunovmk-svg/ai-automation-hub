package com.minis.aiautomationhub.android.capabilities

import android.content.Context
import com.minis.aiautomationhub.script.AndroidScriptHost
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.AndroidActionOperation
import com.minis.aiautomationhub.script.BrowserOperation
import com.minis.aiautomationhub.integration.XOAuthManager

/**
 * Сервис выполнения локальных Android-действий.
 *
 * Отвечает за:
 * 1. Проверку разрешений перед выполнением (через CapabilityChecker)
 * 2. Запрос подтверждения пользователя для действий с внешними последствиями
 * 3. Делегирование выполнения существующим реализациям (AndroidScriptHost, XOAuthManager и т.д.)
 * 4. Возврат структурированного результата (CapabilityResult)
 *
 * Действие НЕ выполняется, если:
 * - разрешение не выдано
 * - пользователь отклонил подтверждение
 * - устройство не поддерживает возможность
 *
 * Все действия с внешними последними (запуск приложения, открытие URL,
 * публикация в X, действие в приложении) требуют явного подтверждения.
 */
class AndroidCapabilityService(private val context: Context) {

    private val checker = CapabilityChecker
    private val scriptHost = AndroidScriptHost(context)

    /**
     * Выполняет локальное Android-действие с проверкой разрешений и подтверждения.
     *
     * @param capability возможность для выполнения
     * @param params параметры действия (packageName, url, text и т.д.)
     * @param userConfirmed функция подтверждения пользователя (обязательна для действий с requiresConfirmation=true)
     * @return результат выполнения
     *
     * Если пользователь не предоставил подтверждение, возвращается CapabilityResult.UserDeclined.
     * Если разрешение не выдано, возвращается CapabilityResult.PermissionRequired.
     */
    suspend fun execute(
        capability: AndroidCapability,
        params: CapabilityParams,
        userConfirmed: (ConfirmationRequest) -> Boolean = { false }
    ): CapabilityResult {

        // 1. Проверка доступности возможности
        val info = checker.check(context, capability)
        when (info.status) {
            CapabilityStatus.PERMISSION_DENIED -> {
                return CapabilityResult.PermissionRequired(
                    permission = capability.permission ?: "unknown",
                    rationale = info.unavailableReason ?: "Разрешение не выдано"
                )
            }
            CapabilityStatus.UNSUPPORTED_SDK -> {
                return CapabilityResult.Error(
                    message = info.unavailableReason ?: "Версия Android не поддерживается",
                    code = "UNSUPPORTED_SDK"
                )
            }
            CapabilityStatus.DEVICE_UNAVAILABLE -> {
                return CapabilityResult.Error(
                    message = info.unavailableReason ?: "Возможность недоступна на устройстве",
                    code = "DEVICE_UNAVAILABLE"
                )
            }
            CapabilityStatus.REQUIRES_CONFIRMATION, CapabilityStatus.AVAILABLE -> {
                // Продолжаем
            }
        }

        // 2. Проверка подтверждения для действий с внешними последствиями
        if (capability.requiresConfirmation) {
            val request = ConfirmationRequest(
                capability = capability,
                actionDescription = capability.description,
                rationale = capability.explanation,
                targetPackage = params.packageName,
                targetUrl = params.url,
                text = params.text
            )
            if (!userConfirmed(request)) {
                return CapabilityResult.UserDeclined()
            }
        }

        // 3. Выполнение действия через существующие реализации
        return when (capability) {
            AndroidCapability.LAUNCH_APP -> {
                val pkg = params.packageName
                    ?: return CapabilityResult.Error(message = "Имя пакета не указано", code = "MISSING_PARAMETER")
                val result = scriptHost.launchApp(pkg)
                toCapabilityResult(result)
            }
            AndroidCapability.OPEN_URL -> {
                val url = params.url
                    ?: return CapabilityResult.Error(message = "URL не указан", code = "MISSING_PARAMETER")
                val result = scriptHost.openUrl(url)
                toCapabilityResult(result)
            }
            AndroidCapability.POST_NOTIFICATION -> {
                val title = params.title ?: "Уведомление"
                val message = params.message ?: ""
                val result = scriptHost.postNotification(title, message)
                toCapabilityResult(result)
            }
            AndroidCapability.EXECUTE_HTTP -> {
                // HTTP-запросы выполняются через AutomationEngine/ScriptEngine,
                // а не напрямую здесь. Эта возможность зарезервирована для будущего использования.
                return CapabilityResult.Error(
                    message = "HTTP-запросы выполняются через движок автоматизации",
                    code = "NOT_DIRECTLY_EXECUTABLE"
                )
            }
            AndroidCapability.PUBLISH_X_TEXT -> {
                val text = params.text
                    ?: return CapabilityResult.Error(message = "Текст не указан", code = "MISSING_PARAMETER")
                val message = XOAuthManager.publishText(context, text)
                val success = message.startsWith("Публикация создана в X")
                return if (success) {
                    CapabilityResult.Success(message = message)
                } else {
                    CapabilityResult.Error(message = message, code = "PUBLISH_FAILED")
                }
            }
            AndroidCapability.ANDROID_APP_ACTION -> {
                val pkg = params.packageName
                    ?: return CapabilityResult.Error(message = "Имя пакета не указано", code = "MISSING_PARAMETER")
                val operation = params.operation
                    ?: return CapabilityResult.Error(message = "Операция не указана", code = "MISSING_PARAMETER")
                val selector = params.selector ?: ""
                val value = params.value ?: ""

                // Проверяем, что пакет валиден
                if (!pkg.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$"))) {
                    return CapabilityResult.Error(
                        message = "Некорректное имя пакета: $pkg",
                        code = "INVALID_PACKAGE"
                    )
                }

                // Делегируем через ScriptStep.AndroidAppAction для валидации и выполнения
                val step = com.minis.aiautomationhub.script.ScriptStep.AndroidAppAction(
                    operation = when (operation) {
                        "click-text" -> AndroidActionOperation.CLICK_TEXT
                        "click-view-id" -> AndroidActionOperation.CLICK_VIEW_ID
                        "set-text-by-view-id" -> AndroidActionOperation.SET_TEXT_BY_VIEW_ID
                        "read-text-by-view-id" -> AndroidActionOperation.READ_TEXT_BY_VIEW_ID
                        "wait-for-text" -> AndroidActionOperation.WAIT_FOR_TEXT
                        "scroll-forward" -> AndroidActionOperation.SCROLL_FORWARD
                        "scroll-backward" -> AndroidActionOperation.SCROLL_BACKWARD
                        "press-back" -> AndroidActionOperation.PRESS_BACK
                        else -> return CapabilityResult.Error(
                            message = "Неизвестная операция: $operation",
                            code = "INVALID_OPERATION"
                        )
                    },
                    targetPackage = pkg,
                    selector = selector,
                    value = value,
                    requireConfirmation = true,
                    allowPasswordField = false,
                    sensitiveOutput = true
                )

                // Выполняем через ScriptHost (AndroidScriptHost не поддерживает AndroidAppAction напрямую,
                // требуется AutomationAccessibilityService). Возвращаем информацию о том,
                // что действие требует AccessibilityService.
                return CapabilityResult.Success(
                    message = "Действие готово к выполнению через AccessibilityService",
                    metadata = mapOf(
                        "package" to pkg,
                        "operation" to operation,
                        "selector" to selector,
                        "requiresAccessibilityService" to true
                    )
                )
            }
        }
    }

    /**
     * Проверяет, можно ли выполнить действие прямо сейчас (без выполнения).
     * Возвращает CapabilityInfo для отображения в интерфейсе.
     */
    fun checkCapability(capability: AndroidCapability): CapabilityInfo {
        return checker.check(context, capability)
    }

    /**
     * Проверяет все возможности и возвращает результаты для отображения в настройках.
     */
    fun checkAllCapabilities(): Map<AndroidCapability, CapabilityInfo> {
        return checker.checkAll(context)
    }

    // ==================== PRIVATE ====================

    private fun toCapabilityResult(result: com.minis.aiautomationhub.script.HostResult): CapabilityResult {
        return if (result.success) {
            CapabilityResult.Success(message = result.message)
        } else {
            CapabilityResult.Error(message = result.message, code = "HOST_ERROR")
        }
    }
}

/**
 * Параметры для выполнения действия.
 */
data class CapabilityParams(
    val packageName: String? = null,
    val url: String? = null,
    val title: String? = null,
    val message: String? = null,
    val text: String? = null,
    val operation: String? = null,
    val selector: String? = null,
    val value: String? = null
)

/**
 * Результат проверки доступности всех возможностей.
 */
data class CapabilityAvailabilityReport(
    val available: List<CapabilityInfo>,
    val permissionDenied: List<CapabilityInfo>,
    val deviceUnavailable: List<CapabilityInfo>,
    val unsupportedSdk: List<CapabilityInfo>
)

/**
 * Формирует отчет о доступности всех возможностей.
 */
fun AndroidCapabilityService.availabilityReport(): CapabilityAvailabilityReport {
    val all = checkAllCapabilities()
    return CapabilityAvailabilityReport(
        available = all.values.filter { it.status == CapabilityStatus.AVAILABLE || it.status == CapabilityStatus.REQUIRES_CONFIRMATION },
        permissionDenied = all.values.filter { it.status == CapabilityStatus.PERMISSION_DENIED },
        deviceUnavailable = all.values.filter { it.status == CapabilityStatus.DEVICE_UNAVAILABLE },
        unsupportedSdk = all.values.filter { it.status == CapabilityStatus.UNSUPPORTED_SDK }
    )
}
