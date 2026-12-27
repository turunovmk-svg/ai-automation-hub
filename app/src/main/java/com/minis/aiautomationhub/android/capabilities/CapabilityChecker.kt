package com.minis.aiautomationhub.android.capabilities

import android.content.Context
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager
import com.minis.aiautomationhub.script.AppSecrets

/**
 * Проверка доступности локальных Android-возможностей.
 *
 * Проверяет:
 * - наличие deklarированных в манифесте разрешений
 * - состояние устройства (AccessibilityService включен/выключен)
 * - версию Android
 * - наличие необходимых токенов (для X и т.д.)
 *
 * Не выполняет никаких действий с внешними последствиями — только проверяет.
 */
object CapabilityChecker {

    /**
     * Проверяет статус конкретной возможности на текущем устройстве.
     *
     * @param context контекст приложения
     * @param capability проверяемая возможность
     * @return CapabilityInfo с текущим статусом и объяснением
     */
    fun check(context: Context, capability: AndroidCapability): CapabilityInfo {
        val sdkVersion = Build.VERSION.SDK_INT
        val minSdk = capability.minSdkVersion

        // 1. Проверка версии Android
        if (sdkVersion < minSdk) {
            return CapabilityInfo(
                capability = capability,
                status = CapabilityStatus.UNSUPPORTED_SDK,
                permissionGranted = false,
                sdkVersion = sdkVersion,
                minSdkVersion = minSdk,
                explanation = capability.explanation,
                unavailableReason = "Требуется Android ${minSdk} или выше, текущая версия: ${sdkVersion}"
            )
        }

        // 2. Проверка разрешения (если требуется)
        capability.permission?.let { permission ->
            val granted = ContextCompat.checkSelfPermission(context, permission)
                == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                return CapabilityInfo(
                    capability = capability,
                    status = CapabilityStatus.PERMISSION_DENIED,
                    permissionGranted = false,
                    sdkVersion = sdkVersion,
                    minSdkVersion = minSdk,
                    explanation = capability.explanation,
                    unavailableReason = "Разрешение не выдано: ${permissionName(permission)}"
                )
            }
        }

        // 3. Проверка состояния устройства (для AccessibilityService и т.д.)
        when (capability) {
            AndroidCapability.ANDROID_APP_ACTION -> {
                val manager = context.getSystemService(
                    Context.ACCESSIBILITY_SERVICE
                ) as AccessibilityManager
                if (!manager.isEnabled) {
                    return CapabilityInfo(
                        capability = capability,
                        status = CapabilityStatus.DEVICE_UNAVAILABLE,
                        permissionGranted = true,
                        sdkVersion = sdkVersion,
                        minSdkVersion = minSdk,
                        explanation = capability.explanation,
                        unavailableReason = "Служба доступности не включена. Включите её в настройках Android: Настройки → Доступность → AI Automation Hub"
                    )
                }
            }
            AndroidCapability.PUBLISH_X_TEXT -> {
                if (!AppSecrets.has("X_ACCESS_TOKEN")) {
                    return CapabilityInfo(
                        capability = capability,
                        status = CapabilityStatus.DEVICE_UNAVAILABLE,
                        permissionGranted = true,
                        sdkVersion = sdkVersion,
                        minSdkVersion = minSdk,
                        explanation = capability.explanation,
                        unavailableReason = "Токен X не настроен. Выполните вход через X в настройках интеграций."
                    )
                }
            }
            else -> Unit
        }

        // 4. Проверка через метод isAvailable (если переопределен)
        if (!capability.isAvailable(context)) {
            return CapabilityInfo(
                capability = capability,
                status = CapabilityStatus.DEVICE_UNAVAILABLE,
                permissionGranted = true,
                sdkVersion = sdkVersion,
                minSdkVersion = minSdk,
                explanation = capability.explanation,
                unavailableReason = "Возможность недоступна на текущем устройстве"
            )
        }

        // 5. Все проверки пройдены
        val requiresConfirm = capability.requiresConfirmation
        return CapabilityInfo(
            capability = capability,
            status = if (requiresConfirm) CapabilityStatus.REQUIRES_CONFIRMATION else CapabilityStatus.AVAILABLE,
            permissionGranted = true,
            sdkVersion = sdkVersion,
            minSdkVersion = minSdk,
            explanation = capability.explanation,
            unavailableReason = null
        )
    }

    /**
     * Проверяет все возможности и возвращает карту результатов.
     * Используется для отображения в настройках возможности.
     */
    fun checkAll(context: Context): Map<AndroidCapability, CapabilityInfo> {
        return AndroidCapability.values().associate { capability ->
            capability to check(context, capability)
        }
    }

    /**
     * Возвращает человекочитаемое имя разрешения для отображения пользователю.
     */
    private fun permissionName(permission: String): String {
        return when (permission) {
            android.Manifest.permission.POST_NOTIFICATIONS -> "Разрешение на уведомления (Android 13+)"
            android.Manifest.permission.INTERNET -> "Доступ в интернет"
            android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE -> "Служба доступности"
            else -> permission
        }
    }
}
