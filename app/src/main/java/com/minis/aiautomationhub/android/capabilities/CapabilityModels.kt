package com.minis.aiautomationhub.android.capabilities

import androidx.core.content.ContextCompat
import android.os.Build

enum class AndroidCapability(
    val permission: String?,
    val minSdkVersion: Int,
    val description: String,
    val requiresConfirmation: Boolean,
    val explanation: String
) {
    LAUNCH_APP(
        permission = null,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Запуск приложения",
        requiresConfirmation = true,
        explanation = "Приложение откроется на экране устройства. Подтвердите, чтобы продолжить."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            return targetPackage != null && context.packageManager.getLaunchIntentForPackage(targetPackage) != null
        }
        val targetPackage: String? = null
    },

    OPEN_URL(
        permission = null,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Открытие ссылки в браузере",
        requiresConfirmation = true,
        explanation = "Ссылка откроется во внешнем браузере. Подтвердите, чтобы продолжить."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            return intent.resolveActivity(context.packageManager) != null
        }
        val targetUrl: String? = null
    },

    POST_NOTIFICATION(
        permission = android.Manifest.permission.POST_NOTIFICATIONS,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Показ уведомления",
        requiresConfirmation = false,
        explanation = "Приложение покажет системное уведомление. На Android 13+ требуется разрешение на уведомления."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            return true
        }
        val channelId: String? = null
    },

    EXECUTE_HTTP(
        permission = android.Manifest.permission.INTERNET,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Выполнение HTTP-запроса",
        requiresConfirmation = true,
        explanation = "Приложение отправит сетевой запрос к указанному адресу. Подтвердите, чтобы продолжить."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.INTERNET
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        val targetUrl: String? = null
    },

    PUBLISH_X_TEXT(
        permission = null,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Публикация в X",
        requiresConfirmation = true,
        explanation = "Текст будет опубликован в вашем аккаунте X. Требуется вход через X и явное подтверждение публикации."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            return com.minis.aiautomationhub.script.AppSecrets.has("X_ACCESS_TOKEN")
        }
        val text: String? = null
    },

    ANDROID_APP_ACTION(
        // BIND_ACCESSIBILITY_SERVICE is a system protection permission, not a user-granted runtime permission.
        // Availability is determined from ENABLED_ACCESSIBILITY_SERVICES in CapabilityChecker.
        permission = null,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Действие в приложении (доступность)",
        requiresConfirmation = true,
        explanation = "Действие выполнится в другом приложении через службу доступности. Требуется включить службу в настройках Android и явное подтверждение."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            val manager = context.getSystemService(
                android.content.Context.ACCESSIBILITY_SERVICE
            ) as android.view.accessibility.AccessibilityManager
            return manager.isEnabled
        }
        val targetPackage: String? = null
        val operation: String? = null
    };

    abstract fun isAvailable(context: android.content.Context): Boolean
}

enum class CapabilityStatus {
    AVAILABLE,
    PERMISSION_DENIED,
    UNSUPPORTED_SDK,
    DEVICE_UNAVAILABLE,
    REQUIRES_CONFIRMATION
}

data class CapabilityInfo(
    val capability: AndroidCapability,
    val status: CapabilityStatus,
    val permissionGranted: Boolean,
    val sdkVersion: Int,
    val minSdkVersion: Int,
    val explanation: String,
    val unavailableReason: String? = null
)

sealed class CapabilityResult {
    data class Success(val message: String, val metadata: Map<String, Any> = emptyMap()) : CapabilityResult()
    data class Error(val message: String, val code: String? = null) : CapabilityResult()
    data class PermissionRequired(val permission: String, val rationale: String) : CapabilityResult()
    data class UserDeclined(val message: String = "Пользователь отклонил действие") : CapabilityResult()
}

data class ConfirmationRequest(
    val capability: AndroidCapability,
    val actionDescription: String,
    val rationale: String,
    val targetPackage: String? = null,
    val targetUrl: String? = null,
    val text: String? = null
)

fun AndroidCapability.requiresUserConfirmation(): Boolean = this.requiresConfirmation

fun AndroidCapability.mustNeverRunSilently(): Boolean = this.requiresConfirmation
