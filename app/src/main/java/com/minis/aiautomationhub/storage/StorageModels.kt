package com.minis.aiautomationhub.storage

import java.time.Instant

/**
 * Версия схемы хранилища данных AI Automation Hub.
 *
 * Каждая схема имеет версию, которая увеличивается при изменении структуры данных.
 * При запуске приложения проверяется соответствие текущей версии схемы ожидаемой;
 * если версия ниже, выполняется миграция.
 */
data class SchemaVersion(
    /** Название хранилища (например, "scripts", "schedules", "settings") */
    val storeName: String,
    /** Версия схемы */
    val version: Int,
    /** Дата создания версии схемы */
    val createdAt: Instant,
    /** Описание изменений в этой версии */
    val description: String
) {
    companion object {
        /** Текущие версии схем для всех хранилищ */
        val CURRENT = mapOf(
            "scripts" to SchemaVersion("scripts", 1, Instant.parse("2026-12-27T00:00:00Z"), "Initial script storage"),
            "schedules" to SchemaVersion("schedules", 1, Instant.parse("2026-12-27T00:00:00Z"), "Initial schedule storage"),
            "settings" to SchemaVersion("settings", 1, Instant.parse("2026-12-27T00:00:00Z"), "Initial settings storage"),
            "ai_settings" to SchemaVersion("ai_settings", 1, Instant.parse("2026-12-27T00:00:00Z"), "Initial AI provider settings"),
            "checkpoints" to SchemaVersion("checkpoints", 1, Instant.parse("2026-12-27T00:00:00Z"), "Initial checkpoint storage"),
            "app_state" to SchemaVersion("app_state", 1, Instant.parse("2026-12-27T00:00:00Z"), "Initial application state")
        )

        fun getCurrentVersion(storeName: String): Int =
            CURRENT[storeName]?.version ?: 0
    }
}

/**
 * Запись о выполненной миграции.
 */
data class MigrationRecord(
    val storeName: String,
    val fromVersion: Int,
    val toVersion: Int,
    val migratedAt: Instant,
    val success: Boolean,
    val errorMessage: String? = null,
    val recordsMigrated: Int = 0
)

/**
 * Результат миграции хранилища.
 */
sealed class MigrationResult {
    data class Success(val recordsMigrated: Int) : MigrationResult()
    data class Failed(val error: String) : MigrationResult()
    data class NotNeeded(val currentVersion: Int) : MigrationResult()
}

/**
 * Результат экспорта данных.
 */
data class ExportResult(
    val success: Boolean,
    val exportedAt: Instant,
    val storeCount: Int,
    val totalRecords: Int,
    val secretsExcluded: Boolean = true,
    val error: String? = null,
    val exportJson: String? = null
)

/**
 * Результат импорта данных.
 */
data class ImportResult(
    val success: Boolean,
    val importedAt: Instant,
    val storeCount: Int,
    val totalRecords: Int,
    val skippedRecords: Int = 0,
    val errors: List<String> = emptyList(),
    val error: String? = null
)

/**
 * Результат резервного копирования.
 */
data class BackupResult(
    val success: Boolean,
    val backupId: String,
    val createdAt: Instant,
    val storeCount: Int,
    val totalRecords: Int,
    val secretsIncluded: Boolean = false,
    val error: String? = null,
    val backupJson: String? = null
)

/**
 * Результат восстановления из резервной копии.
 */
data class RestoreResult(
    val success: Boolean,
    val restoredAt: Instant,
    val storeCount: Int,
    val totalRecords: Int,
    val skippedRecords: Int = 0,
    val errors: List<String> = emptyList(),
    val error: String? = null
)

/**
 * Статус хранилища для отображения в интерфейсе.
 */
data class StorageStatus(
    val storeName: String,
    val currentVersion: Int,
    val expectedVersion: Int,
    val isUpToDate: Boolean,
    val recordCount: Int,
    val lastMigration: MigrationRecord?,
    val needsMigration: Boolean
)

/**
 * Состояние integrity checking.
 */
data class IntegrityCheckResult(
    val storeName: String,
    val isValid: Boolean,
    val corruptRecords: List<String>,
    val missingReferences: List<String>,
    val totalChecked: Int,
    val errors: List<String>
)

/**
 * Поддерживаемые форматы экспорта.
 */
enum class ExportFormat {
    JSON,
    JSON_ENCRYPTED
}

/**
 * Режим импорта.
 */
enum class ImportMode {
    /** Добавить новые, не трогать существующие */
    ADD_ONLY,
    /** Обновить существующие, добавить новые */
    UPDATE_OR_ADD,
    /** Заменить все существующие данными из импорта */
    REPLACE_ALL
}
