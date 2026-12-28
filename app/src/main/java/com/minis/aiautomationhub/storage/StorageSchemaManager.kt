package com.minis.aiautomationhub.storage

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.minis.aiautomationhub.script.ModelGson
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

private val SECRET_KEY_PATTERN = Regex(
    "(?i)(secret|token|api[_-]?key|authorization|password|credential|cookie)"
)

/**
 * Менеджер схем хранения данных AI Automation Hub.
 *
 * Отвечает за:
 * 1. Версионирование схем всех хранилищ
 * 2. Безопасные миграции между версиями
 * 3. Проверку целостности данных
 * 4. Резервное копирование и восстановление
 * 5. Экспорт/импорт с защитой секретов
 *
 * Все операции атомарны: при сбое миграции данные не теряются.
 * Секреты никогда не включаются в нешифрованный экспорт.
 */
class StorageSchemaManager private constructor(
    private val context: Context,
    private val gson: Gson = ModelGson.gson
) {

    companion object {
        @Volatile private var instance: StorageSchemaManager? = null

        fun getInstance(context: Context): StorageSchemaManager {
            return instance ?: synchronized(this) {
                instance ?: StorageSchemaManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val migrationRecords = ConcurrentHashMap<String, MutableList<MigrationRecord>>()

    /**
     * Проверяет и выполняет миграцию всех хранилищ до текущих версий схем.
     *
     * Возвращает список результатов миграции для каждого хранилища.
     */
    fun migrateAll(): Map<String, MigrationResult> {
        val results = mutableMapOf<String, MigrationResult>()
        SchemaVersion.CURRENT.keys.forEach { storeName ->
            results[storeName] = migrateStore(storeName)
        }
        return results
    }

    /**
     * Мигрирует конкретное хранилище до текущей версии схемы.
     */
    fun migrateStore(storeName: String): MigrationResult {
        val expectedVersion = SchemaVersion.getCurrentVersion(storeName)
        val currentVersion = readStoredVersion(storeName)

        if (currentVersion >= expectedVersion) {
            return MigrationResult.NotNeeded(currentVersion)
        }

        // Snapshot the original preferences so a failed migration can be rolled back.
        val storePrefs = getStorePreferences(storeName)
        val originalValues = storePrefs.all.toMap()
        return try {
            // The backup must be durably written before any migration mutation begins.
            createPreMigrationBackup(storeName, currentVersion)
            val recordsMigrated = when (storeName) {
                "scripts" -> migrateScripts(currentVersion, expectedVersion)
                "schedules" -> migrateSchedules(currentVersion, expectedVersion)
                "settings" -> migrateSettings(currentVersion, expectedVersion)
                "ai_settings" -> migrateAISettings(currentVersion, expectedVersion)
                "checkpoints" -> migrateCheckpoints(currentVersion, expectedVersion)
                "app_state" -> migrateAppState(currentVersion, expectedVersion)
                else -> 0
            }

            writeStoredVersion(storeName, expectedVersion)

            val record = MigrationRecord(
                storeName = storeName,
                fromVersion = currentVersion,
                toVersion = expectedVersion,
                migratedAt = Instant.now(),
                success = true,
                recordsMigrated = recordsMigrated
            )
            migrationRecords.getOrPut(storeName) { mutableListOf() }.add(record)

            MigrationResult.Success(recordsMigrated)
        } catch (e: Exception) {
            val rollbackSucceeded = restoreStoreSnapshot(storePrefs, originalValues)
            val versionRollbackSucceeded = runCatching {
                writeStoredVersion(storeName, currentVersion)
            }.isSuccess
            val rollbackErrors = buildList {
                e.message?.let(::add)
                if (!rollbackSucceeded) add("rollback of store data failed")
                if (!versionRollbackSucceeded) add("rollback of schema version failed")
            }
            val errorMessage = rollbackErrors.joinToString("; ").ifBlank { "unknown migration error" }
            val record = MigrationRecord(
                storeName = storeName,
                fromVersion = currentVersion,
                toVersion = expectedVersion,
                migratedAt = Instant.now(),
                success = false,
                errorMessage = errorMessage
            )
            migrationRecords.getOrPut(storeName) { mutableListOf() }.add(record)

            MigrationResult.Failed(
                "Миграция ${storeName} с ${currentVersion} на ${expectedVersion} не удалась: ${errorMessage}"
            )
        }
    }

    /**
     * Проверяет целостность всех хранилищ.
     */
    fun checkIntegrityAll(): Map<String, IntegrityCheckResult> {
        val results = mutableMapOf<String, IntegrityCheckResult>()
        SchemaVersion.CURRENT.keys.forEach { storeName ->
            results[storeName] = checkIntegrity(storeName)
        }
        return results
    }

    /**
     * Проверяет целостность конкретного хранилища.
     */
    fun checkIntegrity(storeName: String): IntegrityCheckResult {
        val prefs = getStorePreferences(storeName)
        val allKeys = prefs.all.keys
        val corruptRecords = mutableListOf<String>()
        val missingReferences = mutableListOf<String>()
        var validCount = 0
        val errors = mutableListOf<String>()

        allKeys.forEach { key ->
            val value = prefs.all[key] as? String
            if (value == null) {
                corruptRecords.add(key)
                errors.add("Ключ ${key}: ожидалась строковая JSON-запись")
                return@forEach
            }
            // Проверяем, что значение является валидным JSON (для хранилищ с JSON)
            when (storeName) {
                "scripts", "schedules", "settings", "ai_settings", "checkpoints" -> {
                    try {
                        val parsedRecord = JsonParser.parseString(value)
                        if (!parsedRecord.isJsonNull && !parsedRecord.isJsonArray) {
                            // SharedPreferences values may be JSON strings, numbers, booleans,
                            // or objects. Null and arrays are not supported configuration records.
                            validCount++
                        } else {
                            corruptRecords.add(key)
                            errors.add("Ключ ${key}: ожидался JSON-объект или скалярное значение")
                        }
                    } catch (e: Exception) {
                        corruptRecords.add(key)
                        errors.add("Ключ ${key}: невалидный JSON: ${e.message}")
                    }
                }
                else -> validCount++
            }
        }

        return IntegrityCheckResult(
            storeName = storeName,
            isValid = corruptRecords.isEmpty() && missingReferences.isEmpty(),
            corruptRecords = corruptRecords,
            missingReferences = missingReferences,
            totalChecked = allKeys.size,
            errors = errors
        )
    }

    /**
     * Возвращает статус всех хранилищ.
     */
    fun getAllStorageStatus(): List<StorageStatus> {
        return SchemaVersion.CURRENT.keys.map { storeName ->
            getStorageStatus(storeName)
        }
    }

    /**
     * Возвращает статус конкретного хранилища.
     */
    fun getStorageStatus(storeName: String): StorageStatus {
        val currentVersion = readStoredVersion(storeName)
        val expectedVersion = SchemaVersion.getCurrentVersion(storeName)
        val prefs = getStorePreferences(storeName)
        val recordCount = prefs.all.keys.size
        val lastMigration = migrationRecords[storeName]?.lastOrNull()

        return StorageStatus(
            storeName = storeName,
            currentVersion = currentVersion,
            expectedVersion = expectedVersion,
            isUpToDate = currentVersion >= expectedVersion,
            recordCount = recordCount,
            lastMigration = lastMigration,
            needsMigration = currentVersion < expectedVersion
        )
    }

    /**
     * Экспортирует все хранилища в JSON.
     *
     * @param format формат экспорта (JSON или JSON_ENCRYPTED)
     * @param includeSecrets включать ли секреты в экспорт (по умолчанию false)
     * @param passphrase пароль для шифрования (требуется для JSON_ENCRYPTED)
     * @return результат экспорта
     */
    fun exportAll(
        format: ExportFormat = ExportFormat.JSON,
        includeSecrets: Boolean = false,
        passphrase: String? = null
    ): ExportResult {
        val exportedAt = Instant.now()
        // Never label plaintext JSON as encrypted or include secrets in a plaintext export.
        // Encryption must be implemented and tested before this format can be enabled.
        if (format == ExportFormat.JSON_ENCRYPTED) {
            return ExportResult(
                success = false,
                exportedAt = exportedAt,
                storeCount = 0,
                totalRecords = 0,
                secretsExcluded = true,
                error = "Зашифрованный экспорт пока не поддерживается"
            )
        }
        if (includeSecrets) {
            return ExportResult(
                success = false,
                exportedAt = exportedAt,
                storeCount = 0,
                totalRecords = 0,
                secretsExcluded = true,
                error = "Секреты нельзя экспортировать в незашифрованном формате"
            )
        }

        var totalRecords = 0
        val allData = mutableMapOf<String, Any>()

        try {
            SchemaVersion.CURRENT.keys.forEach { storeName ->
                val prefs = getStorePreferences(storeName)
                val storeData = mutableMapOf<String, Any>()
                prefs.all.keys.forEach { key ->
                    // Defence in depth: configuration records with secret-like keys
                    // must not leak through a plain JSON export.
                    if (SECRET_KEY_PATTERN.containsMatchIn(key)) return@forEach
                    val value = prefs.getString(key, null)
                    if (value != null) {
                        storeData[key] = value
                        totalRecords++
                    }
                }
                allData[storeName] = storeData
            }

            val exportData = mapOf(
                "formatVersion" to 1,
                "exportedAt" to exportedAt.toString(),
                "includeSecrets" to includeSecrets,
                "data" to allData
            )

            val json = gson.toJson(exportData)

            return ExportResult(
                success = true,
                exportedAt = exportedAt,
                storeCount = allData.size,
                totalRecords = totalRecords,
                secretsExcluded = !includeSecrets,
                exportJson = json
            )
        } catch (e: Exception) {
            return ExportResult(
                success = false,
                exportedAt = exportedAt,
                storeCount = 0,
                totalRecords = 0,
                secretsExcluded = true,
                error = "Ошибка экспорта: ${e.message}"
            )
        }
    }

    /**
     * Импортирует данные из JSON.
     *
     * @param json JSON строка с данными для импорта
     * @param mode режим импорта (ADD_ONLY, UPDATE_OR_ADD, REPLACE_ALL)
     * @param validateOnly если true, только проверяет валидность без импорта
     * @return результат импорта
     */
    fun importAll(
        json: String,
        mode: ImportMode = ImportMode.UPDATE_OR_ADD,
        validateOnly: Boolean = false
    ): ImportResult {
        val importedAt = Instant.now()

        return try {
            val parsed = gson.fromJson(json, Map::class.java)
                ?: throw IllegalArgumentException("Некорректный JSON импорта")

            val formatVersion = (parsed["formatVersion"] as? Number)?.toInt() ?: 0
            if (formatVersion != 1) {
                throw IllegalArgumentException("Неподдерживаемую версию формата импорта: $formatVersion")
            }

            val data = parsed["data"] as? Map<*, *>
                ?: throw IllegalArgumentException("Отсутствуют данные для импорта")

            var totalRecords = 0
            var skippedRecords = 0
            val errors = mutableListOf<String>()
            val pendingEditors = mutableListOf<Pair<SharedPreferences, SharedPreferences.Editor>>()

            data.entries.forEach storeLoop@ { (storeName, storeData) ->
                val storeMap = storeData as? Map<*, *> ?: run {
                    skippedRecords++
                    return@storeLoop
                }

                val storeKey = storeName as? String ?: run {
                    skippedRecords++
                    return@storeLoop
                }
                if (storeKey !in SchemaVersion.CURRENT) {
                    errors.add("Неизвестное хранилище для импорта: ${storeKey}")
                    skippedRecords++
                    return@storeLoop
                }

                val prefs = getStorePreferences(storeKey)
                val editor = prefs.edit()

                if (mode == ImportMode.REPLACE_ALL) {
                    editor.clear()
                }

                storeMap.entries.forEach recordLoop@ { (key, value) ->
                    val keyStr = key as? String ?: run {
                        skippedRecords++
                        return@recordLoop
                    }
                    val valueStr = value as? String ?: run {
                        skippedRecords++
                        return@recordLoop
                    }

                    // Never import credentials into ordinary, unencrypted preferences.
                    if (SECRET_KEY_PATTERN.containsMatchIn(keyStr)) {
                        skippedRecords++
                        return@recordLoop
                    }

                    // Each record must be a JSON object, not a primitive, array, or null.
                    val trimmedValue = valueStr.trim()
                    // Gson's parser is lenient and can treat bare text such as
                    // "not-json" as an unquoted string. Reject invalid literals
                    // before parsing, while still allowing valid JSON scalar values.
                    val validLiteral = when {
                        trimmedValue.startsWith("n") -> trimmedValue == "null"
                        trimmedValue.startsWith("t") -> trimmedValue == "true"
                        trimmedValue.startsWith("f") -> trimmedValue == "false"
                        trimmedValue.firstOrNull()?.isLetter() == true -> false
                        else -> true
                    }
                    val parsedRecord = if (validLiteral) {
                        try {
                            JsonParser.parseString(trimmedValue)
                        } catch (e: Exception) {
                            null
                        }
                    } else null
                    if (parsedRecord == null || parsedRecord.isJsonNull || parsedRecord.isJsonArray) {
                        errors.add("Ключ ${storeKey}/${keyStr}: ожидался JSON-объект или скалярное значение")
                        skippedRecords++
                        return@recordLoop
                    }

                    if (mode == ImportMode.ADD_ONLY && prefs.contains(keyStr)) {
                        skippedRecords++
                        return@recordLoop
                    }

                    editor.putString(keyStr, valueStr)
                    totalRecords++
                }

                if (!validateOnly) {
                    pendingEditors.add(prefs to editor)
                }
            }

            // Validate the complete import before mutating any store. In particular,
            // REPLACE_ALL must never clear existing data when another record is invalid.
            if (errors.isNotEmpty()) {
                return ImportResult(
                    success = false,
                    importedAt = importedAt,
                    storeCount = data.size,
                    totalRecords = 0,
                    skippedRecords = skippedRecords,
                    errors = errors
                )
            }

            if (validateOnly) {
                return ImportResult(
                    success = errors.isEmpty(),
                    importedAt = importedAt,
                    storeCount = data.size,
                    totalRecords = totalRecords,
                    skippedRecords = skippedRecords,
                    errors = errors
                )
            }

            // Snapshot affected stores so a failed commit cannot leave a partial import.
            val snapshots = pendingEditors.associate { (prefs, _) ->
                prefs to prefs.all.mapValues { (_, value) ->
                    if (value is Set<*>) value.toSet() else value
                }
            }
            for ((prefs, editor) in pendingEditors) {
                if (!editor.commit()) {
                    var rollbackSucceeded = true
                    snapshots.forEach { (targetPrefs, snapshot) ->
                        if (!restoreStoreSnapshot(targetPrefs, snapshot)) {
                            rollbackSucceeded = false
                        }
                    }
                    return ImportResult(
                        success = false,
                        importedAt = importedAt,
                        storeCount = data.size,
                        totalRecords = 0,
                        skippedRecords = skippedRecords,
                        errors = listOf(
                            "Не удалось сохранить импортированные данные" +
                                if (rollbackSucceeded) "; изменения отменены" else "; откат выполнен не полностью"
                        )
                    )
                }
            }

            return ImportResult(
                success = true,
                importedAt = importedAt,
                storeCount = data.size,
                totalRecords = totalRecords,
                skippedRecords = skippedRecords,
                errors = emptyList()
            )
        } catch (e: Exception) {
            return ImportResult(
                success = false,
                importedAt = importedAt,
                storeCount = 0,
                totalRecords = 0,
                error = "Ошибка импорта: ${e.message}"
            )
        }
    }

    /**
     * Создает полную резервную копию всех хранилищ.
     */
    fun createBackup(includeSecrets: Boolean = false): BackupResult {
        val backupId = java.util.UUID.randomUUID().toString().take(8)
        val createdAt = Instant.now()

        return try {
            val exportResult = exportAll(ExportFormat.JSON, includeSecrets = includeSecrets)

            if (!exportResult.success) {
                return BackupResult(
                    success = false,
                    backupId = backupId,
                    createdAt = createdAt,
                    storeCount = 0,
                    totalRecords = 0,
                    secretsIncluded = includeSecrets,
                    error = exportResult.error
                )
            }

            BackupResult(
                success = true,
                backupId = backupId,
                createdAt = createdAt,
                storeCount = exportResult.storeCount,
                totalRecords = exportResult.totalRecords,
                secretsIncluded = includeSecrets,
                backupJson = exportResult.exportJson
            )
        } catch (e: Exception) {
            BackupResult(
                success = false,
                backupId = backupId,
                createdAt = createdAt,
                storeCount = 0,
                totalRecords = 0,
                secretsIncluded = false,
                error = "Ошибка создания резервной копии: ${e.message}"
            )
        }
    }

    /**
     * Восстанавливает данные из резервной копии.
     */
    fun restoreFromBackup(
        backupJson: String,
        mode: ImportMode = ImportMode.UPDATE_OR_ADD
    ): RestoreResult {
        val restoredAt = Instant.now()

        return try {
            val importResult = importAll(backupJson, mode = mode)

            return RestoreResult(
                success = importResult.success,
                restoredAt = restoredAt,
                storeCount = importResult.storeCount,
                totalRecords = importResult.totalRecords,
                skippedRecords = importResult.skippedRecords,
                errors = importResult.errors,
                error = importResult.error
            )
        } catch (e: Exception) {
            RestoreResult(
                success = false,
                restoredAt = restoredAt,
                storeCount = 0,
                totalRecords = 0,
                error = "Ошибка восстановления: ${e.message}"
            )
        }
    }

    /**
     * Удаляет все данные указанного хранилища (включая связанные секреты).
     */
    fun purgeStore(storeName: String): Boolean {
        if (storeName !in SchemaVersion.CURRENT) return false
        val prefs = getStorePreferences(storeName)
        return prefs.edit().clear().commit()
    }

    /**
     * Удаляет подключение и все связанные с ним данные.
     *
     * Удаляет:
     * - Конфигурацию подключения из schedules
     * - Статус подключения
     * - Связанные чекпоинты
     * - Записи выполнения
     */
    fun removeConnection(connectionId: String): Boolean {
        val prefs = getStorePreferences("schedules")
        val editor = prefs.edit()

        // Удаляем конфигурацию подключения
        editor.remove("${connectionId}")
        editor.remove("enabled_${connectionId}")
        editor.remove("interval_${connectionId}")

        val scheduleSnapshot = prefs.all
        val success = editor.commit()

        // Удаляем связанные чекпоинты и учитываем результат обеих операций.
        val checkpointPrefs = getStorePreferences("checkpoints")
        val checkpointSnapshot = checkpointPrefs.all
        val checkpointSuccess = checkpointPrefs.edit().remove(connectionId).commit()

        if (success && checkpointSuccess) return true

        // Best-effort rollback prevents reporting a successful removal after a partial write.
        val scheduleRollback = restoreStoreSnapshot(prefs, scheduleSnapshot)
        val checkpointRollback = restoreStoreSnapshot(checkpointPrefs, checkpointSnapshot)
        return success && checkpointSuccess && scheduleRollback && checkpointRollback
    }

    /**
     * Очищает все данные приложения (кроме секретов в Keystore).
     */
    fun purgeAll(): Boolean {
        // Do not use all { ... }: it short-circuits at the first failed store,
        // leaving later stores untouched while making the partial purge hard to diagnose.
        var success = true
        SchemaVersion.CURRENT.keys.forEach { storeName ->
            if (!purgeStore(storeName)) success = false
        }
        return success
    }

    // ==================== PRIVATE ====================

    private fun getStorePreferences(storeName: String): SharedPreferences {
        val prefName = when (storeName) {
            "scripts" -> "ai_automation_hub_scripts"
            "schedules" -> "ai_automation_hub_schedules"
            "settings" -> "ai_automation_hub_settings"
            "ai_settings" -> "ai_automation_hub_ai"
            "checkpoints" -> "ai_automation_hub_checkpoints"
            "app_state" -> "ai_automation_hub_app"
            else -> storeName
        }
        return context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
    }

    private fun readStoredVersion(storeName: String): Int {
        val prefs = context.getSharedPreferences("ai_automation_hub_schema", Context.MODE_PRIVATE)
        return prefs.getInt("schema_version_${storeName}", 0)
    }

    private fun writeStoredVersion(storeName: String, version: Int) {
        val prefs = context.getSharedPreferences("ai_automation_hub_schema", Context.MODE_PRIVATE)
        check(prefs.edit().putInt("schema_version_${storeName}", version).commit()) {
            "Не удалось сохранить версию схемы для ${storeName}"
        }
    }

    private fun createPreMigrationBackup(storeName: String, currentVersion: Int): String {
        val prefs = getStorePreferences(storeName)
        val allData = prefs.all.mapValues { (_, value) -> value ?: "" }
        val backupData = mapOf(
            "storeName" to storeName,
            "version" to currentVersion,
            "backedUpAt" to Instant.now().toString(),
            "data" to allData
        )
        val backupId = java.util.UUID.randomUUID().toString().take(8)
        val backupPrefs = context.getSharedPreferences("ai_automation_hub_backups", Context.MODE_PRIVATE)
        check(backupPrefs.edit().putString("backup_${backupId}", gson.toJson(backupData)).commit()) {
            "Не удалось сохранить резервную копию хранилища ${storeName}"
        }
        return backupId
    }

    private fun restoreStoreSnapshot(
        prefs: SharedPreferences,
        snapshot: Map<String, *>
    ): Boolean {
        val editor = prefs.edit().clear()
        snapshot.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> {
                    if (value.all { it is String }) {
                        @Suppress("UNCHECKED_CAST")
                        editor.putStringSet(key, value as Set<String>)
                    }
                }
            }
        }
        return editor.commit()
    }

    private fun migrateScripts(fromVersion: Int, toVersion: Int): Int {
        // Схема версий скриптов: v1 -> v2 (добавление layout, connections)
        var migrated = 0
        if (fromVersion < 2) {
            val prefs = getStorePreferences("scripts")
            prefs.all.keys.forEach { key ->
                if (key.startsWith("script_")) {
                    prefs.getString(key, null)?.let { json ->
                        // Malformed legacy records may be skipped, but persistence failures
                        // must escape so the enclosing migration can roll back.
                        val script = try {
                            gson.fromJson(json, ScriptDefinitionData::class.java)
                        } catch (e: Exception) {
                            null
                        }
                        if (script != null) {
                            // Добавляем отсутствующие поля
                            val updated = script.copy(
                                layout = script.layout ?: emptyMap(),
                                connections = script.connections ?: emptyMap(),
                                status = script.status ?: "QUEUED"
                            )
                            check(prefs.edit().putString(key, gson.toJson(updated)).commit()) {
                                "Не удалось сохранить мигрированную запись ${key}"
                            }
                            migrated++
                        }
                    }
                }
            }
        }
        return migrated
    }

    private fun migrateSchedules(fromVersion: Int, toVersion: Int): Int {
        return 0 // Пока нет изменений схемы
    }

    private fun migrateSettings(fromVersion: Int, toVersion: Int): Int {
        return 0
    }

    private fun migrateAISettings(fromVersion: Int, toVersion: Int): Int {
        return 0
    }

    private fun migrateCheckpoints(fromVersion: Int, toVersion: Int): Int {
        return 0
    }

    private fun migrateAppState(fromVersion: Int, toVersion: Int): Int {
        return 0
    }
}

/**
 * Вспомогательный класс для десериализации ScriptDefinition при миграции.
 */
private data class ScriptDefinitionData(
    val id: String? = null,
    val name: String? = null,
    val version: Int? = null,
    val steps: List<Map<String, Any>>? = null,
    val status: String? = null,
    val layout: Map<String, Any>? = null,
    val connections: Map<String, List<String>>? = null
)
