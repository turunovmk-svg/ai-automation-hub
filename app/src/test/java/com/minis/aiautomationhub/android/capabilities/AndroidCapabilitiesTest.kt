package com.minis.aiautomationhub.android.capabilities

import android.content.Context
import kotlinx.coroutines.runBlocking
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.minis.aiautomationhub.script.AppSecrets

/**
 * Тесты локальных Android-возможностей (ПРОМПТ 11/17).
 *
 * Покрывают:
 * - Модели возможностей (без Context)
 * - Проверку разрешений через CapabilityChecker (с минимальным FakeContext)
 * - Отказ пользователя (userConfirmed = false)
 * - Ошибки платформы (AccessibilityService выключен, токен не настроен)
 *
 * Тесты используют простые тестовые dvojники вместо mockk,
 * так как mockk не добавлен в зависимости проекта.
 */
class AndroidCapabilitiesTest {

    private lateinit var context: TestContext
    private lateinit var service: AndroidCapabilityService

    @Before
    fun setUp() {
        context = TestContext()
        service = AndroidCapabilityService(context)
    }

    // ==================== CAPABILITY MODELS ====================

    @Test
    fun `capability enum has all expected values`() {
        val values = AndroidCapability.values()
        assertTrue(values.any { it == AndroidCapability.LAUNCH_APP })
        assertTrue(values.any { it == AndroidCapability.OPEN_URL })
        assertTrue(values.any { it == AndroidCapability.POST_NOTIFICATION })
        assertTrue(values.any { it == AndroidCapability.EXECUTE_HTTP })
        assertTrue(values.any { it == AndroidCapability.PUBLISH_X_TEXT })
        assertTrue(values.any { it == AndroidCapability.ANDROID_APP_ACTION })
    }

    @Test
    fun `launch_app requires confirmation`() {
        assertTrue(AndroidCapability.LAUNCH_APP.requiresConfirmation)
        assertTrue(AndroidCapability.LAUNCH_APP.mustNeverRunSilently())
    }

    @Test
    fun `post_notification does not require confirmation`() {
        assertFalse(AndroidCapability.POST_NOTIFICATION.requiresConfirmation)
        assertFalse(AndroidCapability.POST_NOTIFICATION.mustNeverRunSilently())
    }

    @Test
    fun `android_app_action requires confirmation`() {
        assertTrue(AndroidCapability.ANDROID_APP_ACTION.requiresConfirmation)
        assertTrue(AndroidCapability.ANDROID_APP_ACTION.mustNeverRunSilently())
    }

    @Test
    fun `capability info has all fields`() {
        val info = CapabilityInfo(
            capability = AndroidCapability.LAUNCH_APP,
            status = CapabilityStatus.AVAILABLE,
            permissionGranted = true,
            sdkVersion = Build.VERSION.SDK_INT,
            minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
            explanation = "Test explanation"
        )
        assertEquals(AndroidCapability.LAUNCH_APP, info.capability)
        assertEquals(CapabilityStatus.AVAILABLE, info.status)
        assertTrue(info.permissionGranted)
        assertNull(info.unavailableReason)
    }

    @Test
    fun `capability result types`() {
        val success: CapabilityResult = CapabilityResult.Success(message = "OK", metadata = mapOf("key" to "value"))
        assertTrue(success is CapabilityResult.Success)
        assertEquals("OK", (success as CapabilityResult.Success).message)

        val error: CapabilityResult = CapabilityResult.Error(message = "Failed", code = "ERR")
        assertTrue(error is CapabilityResult.Error)
        assertEquals("Failed", (error as CapabilityResult.Error).message)
        assertEquals("ERR", (error as CapabilityResult.Error).code)

        val perm: CapabilityResult = CapabilityResult.PermissionRequired(
            permission = "android.permission.POST_NOTIFICATIONS",
            rationale = "Need notifications"
        )
        assertTrue(perm is CapabilityResult.PermissionRequired)
        assertEquals("android.permission.POST_NOTIFICATIONS", (perm as CapabilityResult.PermissionRequired).permission)

        val declined: CapabilityResult = CapabilityResult.UserDeclined()
        assertTrue(declined is CapabilityResult.UserDeclined)
    }

    // ==================== CAPABILITY CHECKER ====================

    @Test
    fun `check launch_app returns device unavailable when no package installed`() {
        // LAUNCH_APP doesn't require permission, but isAvailable checks if package can be launched
        // With TestContext (no packages installed), isAvailable returns false -> DEVICE_UNAVAILABLE
        val info = CapabilityChecker.check(context, AndroidCapability.LAUNCH_APP)
        assertNotNull(info)
        assertEquals(CapabilityStatus.DEVICE_UNAVAILABLE, info.status)
    }

    @Test
    fun `check post_notification permission denied on Android 13+`() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val info = CapabilityChecker.check(context, AndroidCapability.POST_NOTIFICATION)
            assertEquals(CapabilityStatus.PERMISSION_DENIED, info.status)
            assertFalse(info.permissionGranted)
            assertNotNull(info.unavailableReason)
        } else {
            val info = CapabilityChecker.check(context, AndroidCapability.POST_NOTIFICATION)
            assertTrue(info.status == CapabilityStatus.AVAILABLE || info.status == CapabilityStatus.REQUIRES_CONFIRMATION)
        }
    }

    @Test
    fun `check publish_x_text unavailable without token`() {
        val info = CapabilityChecker.check(context, AndroidCapability.PUBLISH_X_TEXT)
        assertEquals(CapabilityStatus.DEVICE_UNAVAILABLE, info.status)
        assertNotNull(info.unavailableReason)
        assertTrue(info.unavailableReason!!.contains("токен"))
    }

    @Test
    fun `check android_app_action unavailable when accessibility disabled`() {
        val info = CapabilityChecker.check(context, AndroidCapability.ANDROID_APP_ACTION)
        assertEquals(CapabilityStatus.DEVICE_UNAVAILABLE, info.status)
        assertNotNull(info.unavailableReason)
        assertTrue(info.unavailableReason!!.contains("доступност"))
    }

    @Test
    fun `check_all_returns_map`() {
        val all = CapabilityChecker.checkAll(context)
        assertTrue(all.isNotEmpty())
        assertEquals(AndroidCapability.values().size, all.size)
    }

    // ==================== ANDROID CAPABILITY SERVICE — CONFIRMATION ====================

    @Test
    fun `execute without confirmation returns user declined`() = runBlocking {
        val result = service.execute(
            capability = AndroidCapability.LAUNCH_APP,
            params = CapabilityParams(packageName = "com.example.app")
        ) { _ -> false }
        assertTrue(result is CapabilityResult.UserDeclined)
    }

    @Test
    fun `execute with confirmation does not return user declined`() = runBlocking {
        val result = service.execute(
            capability = AndroidCapability.LAUNCH_APP,
            params = CapabilityParams(packageName = "com.example.app")
        ) { _ -> true }
        // With TestContext (no packages), isAvailable returns false -> error, not UserDeclined
        assertFalse(result is CapabilityResult.UserDeclined)
    }

    @Test
    fun `execute publish_x_text without token returns error`() = runBlocking {
        val result = service.execute(
            capability = AndroidCapability.PUBLISH_X_TEXT,
            params = CapabilityParams(text = "Test post")
        ) { _ -> true }
        assertTrue(result is CapabilityResult.Error)
        assertNotNull((result as CapabilityResult.Error).message)
    }

    @Test
    fun `execute post_notification without confirmation does not return user declined`() = runBlocking {
        val result = service.execute(
            capability = AndroidCapability.POST_NOTIFICATION,
            params = CapabilityParams(title = "Test", message = "Hello")
        )
        assertNotNull(result)
        assertFalse(result is CapabilityResult.UserDeclined)
    }

    @Test
    fun `execute android_app_action requires confirmation`() = runBlocking {
        val result = service.execute(
            capability = AndroidCapability.ANDROID_APP_ACTION,
            params = CapabilityParams(packageName = "com.example.app", operation = "click-text", selector = "button")
        ) { _ -> false }
        assertTrue(result is CapabilityResult.UserDeclined)
    }

    // ==================== AVAILABILITY REPORT ====================

    @Test
    fun `availability_report_groups_by_status`() {
        val report = service.availabilityReport()
        assertNotNull(report.available)
        assertNotNull(report.permissionDenied)
        assertNotNull(report.deviceUnavailable)
        assertNotNull(report.unsupportedSdk)
        val total = report.available.size + report.permissionDenied.size +
            report.deviceUnavailable.size + report.unsupportedSdk.size
        assertEquals(AndroidCapability.values().size, total)
    }

    // ==================== TEST CONTEXT ====================

    /**
     * Минимальный тестовый двойник Context.
     * Переопределяет только методы, которые реально вызываются в тестах:
     * - getSystemService для NOTIFICATION_SERVICE и ACCESSIBILITY_SERVICE
     * - checkSelfPermission для проверки разрешений через ContextCompat
     * - getPackageManager для проверки установленных приложений
     */
    private class TestContext : Context() {
        override fun getSystemService(name: String): Any? {
            return when (name) {
                Context.NOTIFICATION_SERVICE -> FakeNotificationManager()
                Context.ACCESSIBILITY_SERVICE -> FakeAccessibilityManager(false)
                else -> null
            }
        }

        override fun checkSelfPermission(permission: String): Int =
            PackageManager.PERMISSION_DENIED

        override fun getPackageManager(): PackageManager = FakePackageManager()

        override fun getPackageName(): String = "com.minis.aiautomationhub.test"

        override fun getContentResolver(): android.content.ContentResolver = FakeContentResolver()
    }

    private class FakePackageManager : PackageManager() {
        override fun checkPermission(permission: String, pkgName: String): Int =
            PackageManager.PERMISSION_DENIED

        override fun getLaunchIntentForPackage(packageName: String): android.content.Intent? = null

        override fun resolveActivity(intent: android.content.Intent, flags: Int): android.content.pm.ResolveInfo? = null
    }

    private class FakeAccessibilityManager(private val enabled: Boolean) : AccessibilityManager(null) {
        override fun isEnabled(): Boolean = enabled
    }

    private class FakeNotificationManager : android.app.NotificationManager(null) {
        override fun notify(id: Int, notification: android.app.Notification?) {}
        override fun cancel(id: Int) {}
        override fun cancelAll() {}
        override fun getNotificationChannel(channelId: String): android.app.NotificationChannel? = null
        override fun createNotificationChannel(channel: android.app.NotificationChannel) {}
        override fun deleteNotificationChannel(channelId: String) {}
        override fun createNotificationChannels(channels: java.util.List<android.app.NotificationChannel>) {}
        override fun getNotificationChannels(): java.util.List<android.app.NotificationChannel> = emptyList()
    }

    private class FakeContentResolver : android.content.ContentResolver() {
        override fun query(uri: android.net.Uri?, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): android.database.Cursor? = null
        override fun getType(uri: android.net.Uri?): String? = null
        override fun insert(uri: android.net.Uri?, values: android.content.ContentValues?): android.net.Uri? = null
        override fun bulkInsert(uri: android.net.Uri?, values: Array<out android.content.ContentValues>?): Int = 0
        override fun delete(uri: android.net.Uri?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: android.net.Uri?, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun openFileDescriptor(uri: android.net.Uri?, mode: String?, signalHandler: android.os.CancellationSignal?): android.os.ParcelFileDescriptor? = null
        override fun openAssetFileDescriptor(uri: android.net.Uri?, mode: String?, signalHandler: android.os.CancellationSignal?): android.content.res.AssetFileDescriptor? = null
        override fun openTypedAssetFileDescriptor(uri: android.net.Uri?, mimeType: String?, opts: android.os.Bundle?, signalHandler: android.os.CancellationSignal?): android.content.res.AssetFileDescriptor? = null
    }
}
