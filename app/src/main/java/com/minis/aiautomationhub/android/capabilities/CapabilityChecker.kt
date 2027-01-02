package com.minis.aiautomationhub.android.capabilities

import android.content.Context
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.content.ComponentName
import android.view.accessibility.AccessibilityManager
import com.minis.aiautomationhub.android.AutomationAccessibilityService
import com.minis.aiautomationhub.script.AppSecrets

object CapabilityChecker {

    fun check(context: Context, capability: AndroidCapability): CapabilityInfo {
        val sdkVersion = Build.VERSION.SDK_INT
        val minSdk = capability.minSdkVersion

        if (sdkVersion < minSdk) {
            return CapabilityInfo(
                capability = capability,
                status = CapabilityStatus.UNSUPPORTED_SDK,
                permissionGranted = false,
                sdkVersion = sdkVersion,
                minSdkVersion = minSdk,
                explanation = capability.explanation,
                unavailableReason = "Требуется Android $minSdk или выше, текущая версия: $sdkVersion"
            )
        }

        capability.permission?.let { permission ->
            val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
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

        when (capability) {
            AndroidCapability.ANDROID_APP_ACTION -> {
                val manager = context.getSystemService(
                    Context.ACCESSIBILITY_SERVICE
                ) as AccessibilityManager
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
                val serviceComponent = ComponentName(
                    context,
                    AutomationAccessibilityService::class.java
                ).flattenToString()
                if (!manager.isEnabled || !accessibilityServiceComponentEnabled(enabledServices, serviceComponent)) {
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

    fun checkAll(context: Context): Map<AndroidCapability, CapabilityInfo> {
        return AndroidCapability.values().associate { capability ->
            capability to check(context, capability)
        }
    }

    private fun permissionName(permission: String): String {
        return when (permission) {
            android.Manifest.permission.POST_NOTIFICATIONS -> "Разрешение на уведомления (Android 13+)"
            android.Manifest.permission.INTERNET -> "Доступ в интернет"
            android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE -> "Служба доступности"
            else -> permission
        }
    }
}


/** True only when the exact component appears in Android's colon-separated enabled-services setting. */
internal fun accessibilityServiceComponentEnabled(enabledServices: String?, componentName: String): Boolean {
    if (componentName.isBlank()) return false
    return enabledServices?.split(':')?.any { it.equals(componentName, ignoreCase = true) } == true
}
