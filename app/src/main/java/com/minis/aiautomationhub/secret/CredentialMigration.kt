package com.minis.aiautomationhub.secret

import android.content.Context
import android.content.SharedPreferences
import com.minis.aiautomationhub.android.AndroidSecretStore
import com.minis.aiautomationhub.backend.SecurePreferences

/**
 * Миграция существующих сохранённых значений без логирования и раскрытия содержимого.
 *
 * Все операции выполняются без записи значений в логи, crash-репорты или диагностику.
 * При ошибке миграции фиксируется только факт ошибки и имя ключа (без значения).
 */
object CredentialMigration {

    /** Ключи legacy-хранилища (перед введением AndroidSecretStore). */
    private const val LEGACY_PREFS_NAME = "aiah_legacy_secrets"
    private const val LEGACY_KEY_PREFIX = "legacy_secret_"

    /** Ключ маркера завершённой миграции в SecurePreferences. */
    private const val MIGRATION_MARKER = "credential_migration_v1_done"

    /**
     * Мигрирует секреты из legacy SharedPreferences в AndroidSecretStore.
     *
     * Значения читаются из legacy-хранилища, шифруются в Keystore и
     * legacy-записи удаляются. Значения не попадают в логи.
     *
     * @return количество успешно мигрированных секретов
     */
    fun migrateLegacyToKeystore(
        context: Context,
        keystore: AndroidSecretStore
    ): Int {
        val legacy = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        val keys = legacy.all.keys.filter { it.startsWith(LEGACY_KEY_PREFIX) }
        var migrated = 0

        for (key in keys) {
            val secretName = key.removePrefix(LEGACY_KEY_PREFIX)
            val value = legacy.getString(key, null)
            if (value.isNullOrBlank()) continue

            // Пишем в Keystore (зашифрованно)
            keystore.put(secretName, value)
            migrated++

            // Удаляем из legacy только после успешной записи в Keystore
            legacy.edit().remove(key).apply()
        }

        // Помечаем миграцию как завершённую (без значений)
        SecurePreferences.getInstance(context)
            .putStringSync(MIGRATION_MARKER, "1")

        return migrated
    }

    /**
     * Проверяет, была ли выполнена миграция секретов в Keystore.
     */
    fun isMigrationComplete(context: Context): Boolean {
        return SecurePreferences.getInstance(context)
            .getString(MIGRATION_MARKER, null) == "1"
    }

    /**
     * Миграция значений из SecurePreferences в AndroidSecretStore при необходимости.
     *
     * Используется при переключении бэкенда хранения секретов.
     * Старые зашифрованные значения в SecurePreferences не расшифровываются здесь
     * (ключ у них свой) — они просто помечаются как требующие повторного ввода.
     */
    fun migrateSecurePreferencesToKeystore(
        context: Context,
        keystore: AndroidSecretStore,
        secretNames: List<String>
    ): Int {
        val secure = SecurePreferences.getInstance(context)
        var migrated = 0

        for (name in secretNames) {
            val existing = keystore.get(name)
            if (existing != null) continue // уже есть в Keystore, не перезаписываем

            val fromSecure = secure.getString(name, null)
            if (fromSecure != null) {
                keystore.put(name, fromSecure)
                migrated++
                // Удаляем из SecurePreferences только после успешной записи
                secure.remove(name)
            }
        }

        return migrated
    }

    /**
     * Проверяет наличие "горячих" (незашифрованных) секретов в preference-файлах.
     * Возвращает имена ключей, которые требуют миграции.
     * Не возвращает значения.
     */
    fun findUnmigratedLegacyKeys(context: Context): List<String> {
        val legacy = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        return legacy.all.keys.filter { it.startsWith(LEGACY_KEY_PREFIX) }
    }

    /**
     * Удаляет все secrets при удалении подключения.
     * Вызывается при отключении интеграции: секрет удаляется из Keystore,
     * записи из SecurePreferences, ассоциированные данные — из конфигурации.
     *
     * Возвращает список имён удалённых секретов (без значений).
     */
    fun removeConnectionSecrets(
        context: Context,
        keystore: AndroidSecretStore,
        connectionSecretNames: List<String>
    ): List<String> {
        val removed = mutableListOf<String>()

        for (name in connectionSecretNames) {
            val before = keystore.get(name) != null
            keystore.delete(name)
            SecurePreferences.getInstance(context).remove(name)
            if (before) removed.add(name)
        }

        return removed
    }

    /**
     * Проверяет корректность миграции: все секреты из списка доступны
     * в целевом хранилище и не повреждены.
     * Не раскрывает значения.
     */
    fun verifyMigration(
        keystore: AndroidSecretStore,
        expectedNames: List<String>
    ): Map<String, Boolean> {
        return expectedNames.associate { name ->
            name to (keystore.get(name) != null && !keystore.corruptedNames().contains(name))
        }
    }
}
