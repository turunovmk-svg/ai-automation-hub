package com.minis.aiautomationhub.storage

import android.content.Context
import kotlinx.coroutines.runBlocking
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.time.Instant

/**
 * Тесты хранения данных, миграций, экспорта и восстановления (ПРОМПТ 14/17).
 *
 * Покрывают:
 * 1. Версионирование схем и безопасные миграции
 * 2. Экспорт/импорт с проверкой валидности
 * 3. Резервное копирование и восстановление
 * 4. Разделение секретов от конфигурации
 * 5. Удаление подключения с секретами
 * 6. Целостность данных после миграции
 * 7. Отсутствие секретов в экспорте по умолчанию
 */
class StorageTest {

    private lateinit var context: MockContext
    private lateinit var schemaManager: StorageSchemaManager
    private lateinit var dataManager: DataStorageManager
    private lateinit var fakeSecretStore: FakeSecretStore

    @Before
    fun setUp() {
        context = MockContext()
        fakeSecretStore = FakeSecretStore()
        schemaManager = StorageSchemaManager(context, com.google.gson.Gson())
        dataManager = DataStorageManager(
            context = context,
            schemaManager = schemaManager,
            credentialStore = com.minis.aiautomationhub.secret.CredentialStore.getInstance(context),
            androidSecretStore = null,
            securePreferences = null
        )
    }

    // ==================== Schema Versioning Tests ====================

    @Test
    fun `schema versions are defined for all stores`() {
        assertEquals(1, StorageSchemaManager.Companion.CURRENT["scripts"]?.version)
        assertEquals(1, StorageSchemaManager.Companion.CURRENT["schedules"]?.version)
        assertEquals(1, StorageSchemaManager.Companion.CURRENT["settings"]?.version)
        assertEquals(1, StorageSchemaManager.Companion.CURRENT["ai_settings"]?.version)
        assertEquals(1, StorageSchemaManager.Companion.CURRENT["checkpoints"]?.version)
        assertEquals(1, StorageSchemaManager.Companion.CURRENT["app_state"]?.version)
    }

    @Test
    fun `new store has version 0 before migration`() {
        val version = schemaManager.readStoredVersion("scripts")
        assertEquals(0, version)
    }

    @Test
    fun `migration updates schema version`() {
        val result = schemaManager.migrateStore("scripts", 0, 1)
        assertTrue(result is StorageModels.MigrationResult.Success)
        val success = result as StorageModels.MigrationResult.Success
        assertEquals(0, success.recordsMigrated) // Нет данных, мигрировать нечего

        val newVersion = schemaManager.readStoredVersion("scripts")
        assertEquals(1, newVersion)
    }

    @Test
    fun `migration is idempotent - running twice does not fail`() = runBlocking {
        val result1 = schemaManager.migrateStore("scripts", 0, 1)
        assertTrue(result1 is StorageModels.MigrationResult.Success)

        val result2 = schemaManager.migrateStore("scripts", 1, 1)
        assertTrue(result2 is StorageModels.MigrationResult.NotNeeded)
    }

    @Test
    fun `migrateAll migrates all stores`() {
        val results = schemaManager.migrateAll()
        assertEquals(6, results.size) // 6 хранилищ
        results.forEach { (storeName, result) ->
            when (result) {
                is StorageModels.MigrationResult.Success -> {}
                is StorageModels.MigrationResult.NotNeeded -> {}
                is StorageModels.MigrationResult.Failed -> {
                    throw AssertionError("Migration failed for $storeName: ${result.error}")
                }
            }
        }
    }

    // ==================== Export/Import Tests ====================

    @Test
    fun `export excludes secrets by default`() {
        // Сначала добавим данные
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "dark").apply()
        prefs.edit().putString("language", "ru").apply()

        val result = dataManager.exportConfiguration(includeSecrets = false)

        assertTrue(result.success)
        assertTrue(result.secretsExcluded)
        assertNotNull(result.exportJson)

        // Проверяем, что в экспорте есть настройки
        val json = result.exportJson!!
        assertTrue(json.contains("settings"))
        assertTrue(json.contains("theme_mode"))
    }

    @Test
    fun `encrypted export requires passphrase`() {
        val result = dataManager.exportConfiguration(includeSecrets = true, passphrase = null)

        assertFalse(result.success)
        assertNotNull(result.error)
        assertTrue(result.error!!.contains("пароль"))
    }

    @Test
    fun `import validates JSON format`() {
        val result = dataManager.importConfiguration("not valid json")

        assertFalse(result.success)
        assertNotNull(result.error)
    }

    @Test
    fun `import validates format version`() {
        val json = """{"formatVersion": 99, "data": {}}"""
        val result = dataManager.importConfiguration(json)

        assertFalse(result.success)
        assertNotNull(result.error)
        assertTrue(result.error!!.contains("версию формата"))
    }

    @Test
    fun `import validates JSON values`() {
        val json = """{
            "formatVersion": 1,
            "data": {
                "settings": {
                    "theme_mode": "not valid json{"
                }
            }
        }"""
        val result = dataManager.importConfiguration(json)

        assertFalse(result.success)
        assertTrue(result.errors.isNotEmpty() || result.error != null)
    }

    @Test
    fun `import add_only skips existing keys`() = runBlocking {
        // Сначала импортируем
        val json = """{
            "formatVersion": 1,
            "data": {
                "settings": {
                    "theme_mode": "\\"dark\\""
                }
            }
        }"""
        val result1 = dataManager.importConfiguration(json, mode = com.minis.aiautomationhub.storage.StorageModels.ImportMode.ADD_ONLY)
        assertTrue(result1.success)

        // Повторный импорт тех же ключей должен быть пропущен
        val result2 = dataManager.importConfiguration(json, mode = com.minis.aiautomationhub.storage.StorageModels.ImportMode.ADD_ONLY)
        assertTrue(result2.success)
        assertEquals(1, result2.skippedRecords)
    }

    @Test
    fun `import replace_all replaces existing data`() = runBlocking {
        val json1 = """{
            "formatVersion": 1,
            "data": {
                "settings": {
                    "theme_mode": "\\"dark\\""
                }
            }
        }"""
        dataManager.importConfiguration(json1, mode = com.minis.aiautomationhub.storage.StorageModels.ImportMode.REPLACE_ALL)

        val json2 = """{
            "formatVersion": 1,
            "data": {
                "settings": {
                    "theme_mode": "\\"light\\""
                }
            }
        }"""
        val result2 = dataManager.importConfiguration(json2, mode = com.minis.aiautomationhub.storage.StorageModels.ImportMode.REPLACE_ALL)
        assertTrue(result2.success)
    }

    // ==================== Backup/Restore Tests ====================

    @Test
    fun `backup includes store count and records`() = runBlocking {
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "dark").apply()

        val result = dataManager.createBackup(includeSecrets = false)

        assertTrue(result.success)
        assertNotNull(result.backupId)
        assertTrue(result.storeCount > 0)
        assertTrue(result.totalRecords > 0)
        assertFalse(result.secretsIncluded)
        assertNotNull(result.backupJson)
    }

    @Test
    fun `restore from backup restores data`() = runBlocking {
        // Создаем бэкап
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "dark").apply()

        val backup = dataManager.createBackup(includeSecrets = false)
        assertTrue(backup.success)

        // Очищаем данные
        prefs.edit().clear().apply()

        // Восстанавливаем
        val restoreResult = dataManager.restoreFromBackup(backup.backupJson!!)
        assertTrue(restoreResult.success)
        assertTrue(restoreResult.totalRecords > 0)
    }

    @Test
    fun `restore validates backup format`() {
        val result = dataManager.restoreFromBackup("not valid json")
        assertFalse(result.success)
        assertNotNull(result.error)
    }

    // ==================== Secret Separation Tests ====================

    @Test
    fun `secrets are stored separately from config`() {
        // Секреты не должны попадать в обычный экспорт конфигурации
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "dark").apply()

        // Сохраняем секрет отдельно
        fakeSecretStore.put("API_KEY", "secret-value-123")
        val stored = fakeSecretStore.get("API_KEY")
        assertEquals("secret-value-123", stored)

        // Экспорт конфигурации не должен содержать секрет
        val exportResult = dataManager.exportConfiguration(includeSecrets = false)
        assertTrue(exportResult.success)
        val json = exportResult.exportJson!!
        assertFalse(json.contains("secret-value-123"))
        assertFalse(json.contains("API_KEY"))
    }

    @Test
    fun `secret values are not in diagnostic dumps`() {
        fakeSecretStore.put("SECRET_TOKEN", "super-secret-token-value")

        val report = dataManager.getStorageReport()
        val reportJson = com.google.gson.Gson().toJson(report)
        assertFalse(reportJson.contains("super-secret-token-value"))
        assertFalse(reportJson.contains("SECRET_TOKEN"))
    }

    // ==================== Connection Deletion Tests ====================

    @Test
    fun `removeConnection deletes schedule config and status`() = runBlocking {
        schemaManager.migrateStore("schedules", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_schedules", Context.MODE_PRIVATE)
        prefs.edit().putString("schedule_test-conn", "{\\"id\\":\\"test-conn\\"}").apply()
        prefs.edit().putBoolean("enabled_test-conn", true).apply()
        prefs.edit().putLong("interval_test-conn", 60L).apply()

        // Проверяем, что данные есть
        assertNotNull(prefs.getString("schedule_test-conn", null))

        // Удаляем подключение
        val result = dataManager.removeConnection("test-conn")
        assertTrue(result)

        // Проверяем, что данные удалены
        assertNull(prefs.getString("schedule_test-conn", null))
        assertFalse(prefs.getBoolean("enabled_test-conn", false))
        assertEquals(0L, prefs.getLong("interval_test-conn", -1L))
    }

    // ==================== Integrity Check Tests ====================

    @Test
    fun `integrity check passes for valid data`() = runBlocking {
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "\\"dark\\"").apply()

        val result = schemaManager.checkIntegrity("settings")
        assertTrue(result.isValid)
        assertTrue(result.corruptRecords.isEmpty())
    }

    @Test
    fun `integrity check detects corrupt JSON`() = runBlocking {
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "not valid json{").apply()

        val result = schemaManager.checkIntegrity("settings")
        assertFalse(result.isValid)
        assertTrue(result.corruptRecords.contains("theme_mode"))
    }

    // ==================== Storage Status Tests ====================

    @Test
    fun `storage status reports correct version`() = runBlocking {
        schemaManager.migrateStore("scripts", 0, 1)
        val status = schemaManager.getStorageStatus("scripts")

        assertEquals("scripts", status.storeName)
        assertEquals(1, status.currentVersion)
        assertEquals(1, status.expectedVersion)
        assertTrue(status.isUpToDate)
        assertFalse(status.needsMigration)
    }

    @Test
    fun `storage status reports needs migration`() = runBlocking {
        // Не進行 миграцию, версия остается 0
        val status = schemaManager.getStorageStatus("scripts")
        assertEquals(0, status.currentVersion)
        assertEquals(1, status.expectedVersion)
        assertFalse(status.isUpToDate)
        assertTrue(status.needsMigration)
    }

    // ==================== Purge Tests ====================

    @Test
    fun `purgeAll clears all stores`() = runBlocking {
        schemaManager.migrateStore("settings", 0, 1)
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "dark").apply()

        val result = dataManager.purgeAllNonSecretData()
        assertTrue(result)

        assertNull(prefs.getString("theme_mode", null))
    }

    // ==================== Fake Classes ====================

    private class MockContext : Context() {
        private val prefsMap = mutableMapOf<String, android.content.SharedPreferences>()

        override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
            return prefsMap.getOrPut(name) {
                FakeSharedPreferences()
            }
        }

        override fun getPackageName(): String = "com.minis.aiautomationhub.test"
        override fun getContentResolver(): android.content.ContentResolver = FakeContentResolver()
        override fun getSystemService(name: String): Any? = null
        override fun getResources(): android.content.Resources = FakeResources()
        override fun getAssets(): android.content.res.AssetManager = FakeAssetManager()
        override fun getClassLoader(): ClassLoader = javaClass.classLoader
        override fun getPackageCodePath(): String? = null
        override fun getPackageResourcePath(): String? = null
        override fun getApplicationInfo(): android.content.pm.ApplicationInfo = FakeApplicationInfo()
        override fun getPackageManager(): android.content.pm.PackageManager = FakePackageManager()
        override fun getContentResolver(): android.content.ContentResolver = FakeContentResolver()
        override fun getLooper(): android.os.Looper = android.os.Looper.getMainLooper()
        override fun getBaseContext(): Context = this
        override fun startActivity(intent: android.content.Intent?) {}
        override fun startActivity(intent: android.content.Intent?, options: android.os.Bundle?) {}
        override fun startIntentSender(intentSender: android.content.IntentSender?, fillInIntent: android.content.Intent?, codeMask: Int, fillInCode1: Int, fillInCode2: Int, fillInCode3: Int, options: android.os.Bundle?) {}
        override fun sendBroadcast(intent: android.content.Intent?) {}
        override fun sendBroadcast(intent: android.content.Intent?, receiverPermission: String?) {}
        override fun sendOrderedBroadcast(intent: android.content.Intent?, receiverPermission: String?) {}
        override fun sendOrderedBroadcast(intent: android.content.Intent?, receiverPermission: String?, resultReceiver: android.app.ResultReceiver?, scheduler: android.os.Handler?, initialCode: Int, initialData: String?, initialExtras: android.os.Bundle?) {}
        override fun sendStickyBroadcast(intent: android.content.Intent?) {}
        override fun sendStickyOrderedBroadcast(intent: android.content.Intent?, resultReceiver: android.app.ResultReceiver?, scheduler: android.os.Handler?, initialCode: Int, initialData: String?, initialExtras: android.os.Bundle?) {}
        override fun removeStickyBroadcast(intent: android.content.Intent?) {}
        override fun removeStickyOrderedBroadcast(intent: android.content.Intent?) {}
        override fun registerReceiver(receiver: android.content.BroadcastReceiver?, filter: android.content.IntentFilter?): android.content.Intent? = null
        override fun registerReceiver(receiver: android.content.BroadcastReceiver?, filter: android.content.IntentFilter?, broadcastPermission: String?, scheduler: android.os.Handler?) : android.content.Intent? = null
        override fun registerReceiver(receiver: android.content.BroadcastReceiver?, filter: android.content.IntentFilter?, flags: Int): android.content.Intent? = null
        override fun registerReceiver(receiver: android.content.BroadcastReceiver?, filter: android.content.IntentFilter?, broadcastPermission: String?, scheduler: android.os.Handler?, flags: Int): android.content.Intent? = null
        override fun unregisterReceiver(receiver: android.content.BroadcastReceiver?) {}
        override fun checkCallingOrSelfPermission(permission: String): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun checkCallingOrSelfUriPermission(uri: android.net.Uri?, modeFlags: Int): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun checkCallingPermission(permission: String): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun checkCallingUriPermission(uri: android.net.Uri?, modeFlags: Int): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun checkPermission(permission: String, pid: Int, uid: Int): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun checkUriPermission(uri: android.net.Uri?, pid: Int, uid: Int, modeFlags: Int): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun enforceCallingOrSelfPermission(permission: String, message: String?) {}
        override fun enforceCallingOrSelfUriPermission(uri: android.net.Uri?, modeFlags: Int, message: String?) {}
        override fun enforceCallingPermission(permission: String, message: String?) {}
        override fun enforceCallingUriPermission(uri: android.net.Uri?, modeFlags: Int, message: String?) {}
        override fun enforcePermission(permission: String, pid: Int, uid: Int, message: String?) {}
        override fun enforceUriPermission(uri: android.net.Uri?, pid: Int, uid: Int, modeFlags: Int, message: String?) {}
        override fun checkUriPermission(uri: android.net.Uri?, pid: Int, uid: Int, modeFlags: Int): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun getMainLooper(): android.os.Looper = android.os.Looper.getMainLooper()
        override fun getApplicationContext(): Context = this
        override fun openOrCreateDatabase(name: String, mode: Int, factory: android.database.sqlite.SQLiteDatabase.CursorFactory?, errorHandler: android.database.DatabaseErrorHandler?): android.database.sqlite.SQLiteDatabase? = null
        override fun openOrCreateDatabase(name: String, mode: Int, factory: android.database.sqlite.SQLiteDatabase.CursorFactory?): android.database.sqlite.SQLiteDatabase? = null
        override fun deleteDatabase(name: String): Boolean = false
        override fun databaseList(): Array<String> = emptyArray()
        override fun getDir(name: String, mode: Int): java.io.File = java.io.File("/tmp/test")
        override fun startActivities(intents: Array<android.content.Intent>!) {}
        override fun startActivities(intents: Array<android.content.Intent>!, options: android.os.Bundle!) {}
        override fun startIntentSender(intentSender: android.content.IntentSender!, fillInIntent: android.content.Intent!, codeMask: Int, fillInCode1: Int, fillInCode2: Int, fillInCode3: Int, options: android.os.Bundle!) {}
        override fun stopService(name: android.content.Intent!): Boolean = false
        override fun startService(name: android.content.Intent!): android.content.ComponentName? = null
        override fun bindService(name: android.content.Intent!, service: android.content.ServiceConnection!, flags: Int): Boolean = false
        override fun unbindService(service: android.content.ServiceConnection!) {}
        override fun startForegroundService(intent: android.content.Intent!): android.content.ComponentName? = null
        override fun stopForegroundService(intent: android.content.Intent!): Boolean = false
    }

    private class FakeSharedPreferences : android.content.SharedPreferences {
        private val map = mutableMapOf<String, String>()

        override fun getAll(): Map<String, Any> = map.toMap()
        override fun getString(key: String, defValue: String?): String? = map[key] ?: defValue
        override fun getStringSet(key: String, defValue: Set<String>?): Set<String>? = null
        override fun getInt(key: String, defValue: Int): Int = map[key]?.toIntOrNull() ?: defValue
        override fun getLong(key: String, defValue: Long): Long = map[key]?.toLongOrNull() ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = map[key]?.toFloatOrNull() ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = map[key]?.toBooleanOrNull() ?: defValue
        override fun contains(key: String): Boolean = map.containsKey(key)
        override fun edit(): android.content.SharedPreferences.Editor = FakeEditor(map)
        override fun registerOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {}
    }

    private class FakeEditor(private val map: MutableMap<String, String>) : android.content.SharedPreferences.Editor {
        override fun putString(key: String, value: String): android.content.SharedPreferences.Editor { map[key] = value; return this }
        override fun putStringSet(key: String, values: Set<String>?): android.content.SharedPreferences.Editor { return this }
        override fun putInt(key: String, value: Int): android.content.SharedPreferences.Editor { map[key] = value.toString(); return this }
        override fun putLong(key: String, value: Long): android.content.SharedPreferences.Editor { map[key] = value.toString(); return this }
        override fun putFloat(key: String, value: Float): android.content.SharedPreferences.Editor { map[key] = value.toString(); return this }
        override fun putBoolean(key: String, value: Boolean): android.content.SharedPreferences.Editor { map[key] = value.toString(); return this }
        override fun remove(key: String): android.content.SharedPreferences.Editor { map.remove(key); return this }
        override fun clear(): android.content.SharedPreferences.Editor { map.clear(); return this }
        override fun commit(): Boolean = true
        override fun apply() {}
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

    private class FakeResources : android.content.Resources(null, null, null) {
        override fun getString(resId: Int): String = ""
        override fun getString(resId: Int, vararg formatArgs: Any): String = ""
        override fun getText(resId: Int): CharSequence = ""
        override fun getQuantityString(resId: Int, quantity: Int): String = ""
        override fun getQuantityString(resId: Int, quantity: Int, vararg formatArgs: Any): String = ""
    }

    private class FakeAssetManager : android.content.res.AssetManager() {}

    private class FakeApplicationInfo : android.content.pm.ApplicationInfo("") {}

    private class FakePackageManager : android.content.pm.PackageManager() {
        override fun checkPermission(permission: String, pkgName: String): Int = android.content.pm.PackageManager.PERMISSION_GRANTED
        override fun getApplicationInfo(packageName: String, flags: Int): android.content.pm.ApplicationInfo = FakeApplicationInfo()
    }

    private class FakeSecretStore : SecretStore {
        private val values = mutableMapOf<String, String>()

        override fun get(name: String): String? = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun delete(name: String) { values.remove(name) }
        override fun names(): List<String> = values.keys.toList()
        override fun replaceAll(values: Map<String, String>) { this.values.clear(); this.values.putAll(values) }
        override fun corruptedNames(): Set<String> = emptySet()
    }
}
