package com.minis.aiautomationhub.android.capabilities

import android.content.ContextCompat
import android.os.Build

/**
 * Перечень локальных действий Android, которые реально можно реализовать
 * с текущим SDK и deklarированными в манифесте разрешениями.
 *
 * Каждое действие имеет:
 * - [permission] — необходимое разрешение (или null, если не требуется)
 * - [minSdkVersion] — минимальная версия Android
 * - [description] — описание для пользователя на русском языке
 * - [requiresConfirmation] — требует ли явного подтверждения перед выполнением
 * - [isAvailable] — доступно ли на текущем устройстве
 *
 * Действия, которые НЕ могут быть безопасно реализованы (чтение экрана без
 * AccessibilityService, отправка SMS, изменение системных настроек без
 * разрешения и т.д.) НЕ добавляются в этот перечень — для них нет
 * фиктивных кнопок в интерфейсе.
 */
enum class AndroidCapability(
    val permission: String?,
    val minSdkVersion: Int,
    val description: String,
    val requiresConfirmation: Boolean,
    val explanation: String
) {
    /**
     * Запуск установленного приложения по имени пакета.
     * Разрешение не требуется, но приложение должно быть установлено.
     */
    LAUNCH_APP(
        permission = null,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Запуск приложения",
        requiresConfirmation = true,
        explanation = "Приложение откроется на экране устройства. Подтвердите, чтобы продолжить."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            return context.packageManager.getLaunchIntentForPackage(targetPackage) != null
        }
        val targetPackage: String? = null
    },

    /**
     * Открытие URL во внешнем браузере.
     * Разрешение не требуется. Проверяется UrlGuard (SSRF-защита).
     */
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

    /**
     * Показ системного уведомления.
     * Требует POST_NOTIFICATIONS (Android 13+).
     */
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

    /**
     * Выполнение HTTP-запроса.
     * Требует INTERNET (уже deklarировано в манифесте).
     */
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

    /**
     * Публикация текста в X (Twitter).
     * Требует OAuth-токена и явного подтверждения пользователя.
     */
    PUBLISH_X_TEXT(
        permission = null,
        minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
        description = "Публикация в X",
        requiresConfirmation = true,
        explanation = "Текст будет опубликован в вашем аккаунте X. Требуется вход через X и явное подтверждение публикации."
    ) {
        override fun isAvailable(context: android.content.Context): Boolean {
            // Проверяется наличие токена через AppSecrets
            return com.minis.aiautomationhub.script.AppSecrets.has("X_ACCESS_TOKEN")
        }
        val text: String? = null
    },

    /**
     * Выполнение действия в другом Android-приложении через AccessibilityService.
     * Требует явного включения AccessibilityService пользователем в настройках Android.
     */
    ANDROID_APP_ACTION(
        permission = android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE,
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
    }

    abstract fun isAvailable(context: android.content.Context): Boolean
}

/**
 * Статус возможности на текущем устройстве.
 */
enum class CapabilityStatus {
    /** Возможность доступна и готова к использованию. */
    AVAILABLE,
    /** Разрешение не выдано пользователем. */
    PERMISSION_DENIED,
    /** Возможность недоступна на этой версии Android. */
    UNSUPPORTED_SDK,
    /** Возможность недоступна из-за состояния устройства (например, AccessibilityService выключен). */
    DEVICE_UNAVAILABLE,
    /** Возможность требует подтверждения пользователя перед выполнением. */
    REQUIRES_CONFIRMATION
}

/**
 * Информация о возможности для отображения в интерфейсе.
 */
data class CapabilityInfo(
    val capability: AndroidCapability,
    val status: CapabilityStatus,
    val permissionGranted: Boolean,
    val sdkVersion: Int,
    val minSdkVersion: Int,
    val explanation: String,
    /** Человекочитаемое сообщение о причине недоступности (если status != AVAILABLE). */
    val unavailableReason: String? = null
)

/**
 * Результат выполнения действия.
 */
sealed class CapabilityResult {
    data class Success(val message: String, val metadata: Map<String, Any> = emptyMap()) : CapabilityResult()
    data class Error(val message: String, val code: String? = null) : CapabilityResult()
    data class PermissionRequired(val permission: String, val rationale: String) : CapabilityResult()
    data class UserDeclined(val message: String = "Пользователь отклонил действие") : CapabilityResult()
}

/**
 * Требование к подтверждению для действия с внешними последствиями.
 */
data class ConfirmationRequest(
    val capability: AndroidCapability,
    val actionDescription: String,
    val rationale: String,
    val targetPackage: String? = null,
    val targetUrl: String? = null,
    val text: String? = null
)

/**
 * Проверка, требует ли действие явного подтверждения пользователя.
 */
fun AndroidCapability.requiresUserConfirmation(): Boolean = this.requiresConfirmation

/**
 * Проверяет, выполнено ли действие через подтверждение (нельзя выполнять скрытно).
 */
fun AndroidCapability.mustNeverRunSilently(): Boolean = this.requiresConfirmation
