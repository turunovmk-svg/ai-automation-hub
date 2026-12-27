package com.minis.aiautomationhub.storage

import android.content.Context
import com.minis.aiautomationhub.android.AndroidSecretStore
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.secret.CredentialStore
import com.minis.aiautomationhub.secret.SecretMasker

/**
 * Единый менеджер хранения данных AI Automation Hub.
 *
 * Объединяет все хранилища приложения под одним интерфейсом:
 * - Сценарии и их история (ScriptRepository)
 * - Расписания и фоновые задачи (SchedulerService)
 * - Настройки приложения (SharedPreferences)
 * - Настройки AI-провайдера (SharedPreferences)
 * - Чекпоинты выполнения (SharedPreferences)
 * - Состояние приложения (SharedPreferences)
 * - Токены и учетные данные (SecurePreferences + AndroidSecretStore)
 *
 * Секреты хранятся отдельно от обычной конфигурации:
 * - Обычная конфигурация: SharedPreferences (не зашифрованные настройки)
 * - Секреты (API-ключи, токены): Android Keystore через AndroidSecretStore
 * - Токены авторизации: EncryptedSharedPreferences через SecurePreferences
 *
 * Все операции с секретами никогда не записывают значения в логи.
 */
class DataStorageManager private constructor(
    private val context: Context,
    private val schemaManager: StorageSchemaManager,
    private val credentialStore: CredentialStore,
    private val androidSecretStore: AndroidSecretStore?,
    private val securePreferences: SecurePreferences?
) {

    companion object {
        @Volatile private var instance: DataStorageManager? = null

        fun getInstance(context: Context): DataStorageManager {
            return instance ?: synchronized(this) {
                instance ?: DataStorageManager(
                    context = context.applicationContext,
                    schemaManager = StorageSchemaManager.getInstance(context.applicationContext),
                    credentialStore = CredentialStore.getInstance(context.applicationContext),
                    androidSecretStore = null, // Инициализируется отдельно при необходимости
                    securePreferences = SecurePreferences.getInstance(context.applicationContext)
                ).also { instance = it }
            }
        }
    }

    /**
     * Инициализирует хранилище при запуске приложения.
     *
     * Выполняет:
     * 1. Проверку и миграцию схем всех хранилищ
     * 2. Проверку целостности данных
     * 3. Восстановление после сбоя предыдущей миграции (если необходимо)
     *
     * @return результат инициализации
     */
    fun initialize(): StorageInitializationResult {
        val schemaResults = schemaManager.migrateAll()
        val integrityResults = schemaManager.checkIntegrityAll()

        var hasErrors = false
        val errorMessages = mutableListOf<String>()

        schemaResults.forEach { (storeName, result) ->
            when (result) {
                is StorageModels.MigrationResult.Failed -> {
                    hasErrors = true
                    errorMessages.add("${storeName}: ${result.error}")
                }
                is StorageModels.MigrationResult.Success -> {
                    // Успешная миграция
                }
                is StorageModels.MigrationResult.NotNeeded -> {
                    // Актуальная версия
                }
            }
        }

        integrityResults.forEach { (storeName, result) ->
            if (!result.isValid) {
                hasErrors = true
                errorMessages.add("${storeName}: ${result.errors.joinToString(", ")}")
            }
        }

        return StorageInitializationResult(
            success = !hasErrors,
            schemaResults = schemaResults,
            integrityResults = integrityResults,
            errors = errorMessages
        )
    }

    /**
     * Экспортирует все несекретные данные в JSON.
     *
     * Секреты (API-ключи, токены, заголовки авторизации) по умолчанию
     * НЕ включаются в экспорт. Для их включения требуется явный вызов
     * с includeSecrets = true и паролем шифрования.
     */
    fun exportConfiguration(
        includeSecrets: Boolean = false,
        passphrase: String? = null
    ): StorageModels.ExportResult {
        // Секреты никогда не включаются в нешифрованный экспорт
        if (!includeSecrets) {
            return schemaManager.exportAll(
                format = com.minis.aiautomationhub.storage.StorageModels.ExportFormat.JSON,
                includeSecrets = false
            )
        }

        // Для зашифрованного экспорта требуется пароль
        if (passphrase.isNullOrBlank()) {
            return StorageModels.ExportResult(
                success = false,
                exportedAt = java.time.Instant.now(),
                storeCount = 0,
                totalRecords = 0,
                secretsExcluded = true,
                error = "Для экспорта секретов требуется пароль шифрования"
            )
        }

        return schemaManager.exportAll(
            format = com.minis.aiautomationhub.storage.StorageModels.ExportFormat.JSON_ENCRYPTED,
            includeSecrets = true,
            passphrase = passphrase
        )
    }

    /**
     * Импортирует конфигурацию из JSON.
     *
     * Проверяет:
     * - Версию формата импорта
     * - Валидность JSON для каждого ключа
     * - Отсутствие опасных операций (встраивание учетных данных в URL)
     * - Неподдерживаемые версии схем
     *
     * Секреты из импорта не применяются автоматически - пользователь должен
     * ввести их заново через интерфейс.
     */
    fun importConfiguration(
        json: String,
        mode: com.minis.aiautomationhub.storage.StorageModels.ImportMode = com.minis.aiautomationhub.storage.StorageModels.ImportMode.UPDATE_OR_ADD,
        validateOnly: Boolean = false
    ): StorageModels.ImportResult {
        return schemaManager.importAll(json, mode, validateOnly)
    }

    /**
     * Создает резервную копию всех данных.
     *
     * По умолчанию секреты НЕ включаются в резервную копию.
     * Для включения секретов требуется явный вызов с includeSecrets = true.
     */
    fun createBackup(includeSecrets: Boolean = false): StorageModels.BackupResult {
        return schemaManager.createBackup(includeSecrets = includeSecrets)
    }

    /**
     * Восстанавливает данные из резервной копии.
     */
    fun restoreFromBackup(backupJson: String, mode: com.minis.aiautomationhub.storage.StorageModels.ImportMode = com.minis.aiautomationhub.storage.StorageModels.ImportMode.UPDATE_OR_ADD): StorageModels.RestoreResult {
        return schemaManager.restoreFromBackup(backupJson, mode)
    }

    /**
     * Возвращает статус всех хранилищ.
     */
    fun getAllStorageStatus(): List<StorageModels.StorageStatus> {
        return schemaManager.getAllStorageStatus()
    }

    /**
     * Проверяет целостность всех хранилищ.
     */
    fun checkIntegrityAll(): Map<String, StorageModels.IntegrityCheckResult> {
        return schemaManager.checkIntegrityAll()
    }

    /**
     * Удаляет подключение и все связанные данные, включая секреты.
     *
     * Удаляет:
     * - Конфигурацию подключения
     * - Статус подключения
     * - Связанные чекпоинты
     * - Записи выполнения
     * - Секреты, связанные с подключением (из CredentialStore)
     */
    fun removeConnection(connectionId: String): Boolean {
        // Удаляем секреты, связанные с подключением
        credentialStore.removeConnection(listOf(connectionId))

        // Удаляем данные из всех хранилищ
        return schemaManager.removeConnection(connectionId)
    }

    /**
     * Очищает все данные приложения (кроме секретов в Keystore).
     *
     * Секреты в Android Keystore НЕ удаляются этим вызовом -
     * для их удаления требуется отдельное действие пользователя.
     */
    fun purgeAllNonSecretData(): Boolean {
        return schemaManager.purgeAll()
    }

    /**
     * Удаляет все данные включая секреты (требует подтверждения).
     *
     * Очищает:
     * - Все SharedPreferences хранилища
     * - Все секреты в Android Keystore
     * - Все токены в SecurePreferences
     */
    fun purgeAllIncludingSecrets(): Boolean {
        val success = schemaManager.purgeAll()

        // Очищаем секреты из CredentialStore
        val secretNames = credentialStore.secretNames()
        credentialStore.removeConnection(secretNames)

        return success
    }

    /**
     * Возвращает маскированный отчет о хранилищах для отображения в UI.
     * Секретные значения никогда не включаются.
     */
    fun getStorageReport(): StorageReport {
        val statuses = getAllStorageStatus()
        val integrity = checkIntegrityAll()

        return StorageReport(
            stores = statuses,
            integrity = integrity,
            totalRecords = statuses.sumOf { it.recordCount },
            needsMigration = statuses.any { it.needsMigration },
            hasErrors = integrity.values.any { !it.isValid }
        )
    }

    /**
     * Маскирует секрет в строке для безопасного логирования.
     */
    fun maskSecret(text: String?): String? {
        return text?.let { SecretMasker.maskSecret(it) }
    }

    /**
     * Сохраняет секрет в защищенном хранилище.
     *
     * Значение никогда не записывается в логи.
     */
    fun saveSecret(name: String, value: String) {
        credentialStore.saveSecret(name, value)
    }

    /**
     * Получает секрет из защищенного хранилища.
     *
     * Возвращает SecretValue, у которого toString() возвращает маскированное представление.
     */
    fun getSecret(name: String): com.minis.aiautomationhub.secret.SecretValue? {
        return credentialStore.getSecret(name)
    }

    /**
     * Удаляет секрет из защищенного хранилища.
     */
    fun deleteSecret(name: String) {
        credentialStore.deleteSecret(name)
    }

    /**
     * Сохраняет токен в защищенном хранилище.
     */
    fun saveToken(key: String, value: String): Boolean {
        return credentialStore.saveToken(key, value)
    }

    /**
     * Получает токен из защищенного хранилища.
     */
    fun getToken(key: String): String? {
        return credentialStore.getToken(key)
    }

    /**
     * Удаляет токен из защищенного хранилища.
     */
    fun deleteToken(key: String) {
        credentialStore.deleteToken(key)
    }
}

/**
 * Результат инициализации хранилища.
 */
data class StorageInitializationResult(
    val success: Boolean,
    val schemaResults: Map<String, StorageModels.MigrationResult>,
    val integrityResults: Map<String, StorageModels.IntegrityCheckResult>,
    val errors: List<String>
)

/**
 * Отчет о состоянии хранения для отображения в UI.
 */
data class StorageReport(
    val stores: List<StorageModels.StorageStatus>,
    val integrity: Map<String, StorageModels.IntegrityCheckResult>,
    val totalRecords: Int,
    val needsMigration: Boolean,
    val hasErrors: Boolean
)
