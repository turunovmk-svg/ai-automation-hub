package com.minis.aiautomationhub.secret

import android.content.Context
import com.minis.aiautomationhub.android.AndroidSecretStore
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.script.SecretStore


/**
 * Единое хранилище учётных данных.
 *
 * Объединяет AndroidSecretStore (Keystore, API-ключи, секреты сценариев)
 * и SecurePreferences (EncryptedSharedPreferences, JWT-токены, URL бэкенда)
 * под одним интерфейсом. Не создаёт параллельных реализаций — делегирует
 * существующим хранилищам.
 */
class CredentialStore private constructor(
    private val context: Context,
    private val keystore: SecretStore,
    private val securePrefs: SecurePreferences
) {

    companion object {
        @Volatile private var instance: CredentialStore? = null

        fun getInstance(context: Context): CredentialStore {
            return instance ?: synchronized(this) {
                instance ?: CredentialStore(
                    context.applicationContext,
                    com.minis.aiautomationhub.script.AppSecrets,
                    SecurePreferences.getInstance(context)
                ).also { instance = it }
            }
        }
    }

    // ==================== Токены (SecurePreferences) ====================

    /** Сохраняет Bearer/JWT-токен. Возвращает true при успешной записи. */
    fun saveToken(key: String, value: String): Boolean {
        if (key.isBlank() || value.isBlank()) return false
        securePrefs.putString("token:$key", value)
        securePrefs.putString("token:$key:updated", System.currentTimeMillis().toString())
        return true
    }

    /** Получает токен по ключу. */
    fun getToken(key: String): String? {
        return securePrefs.getString("token:$key", null)
    }

    /** Удаляет токен. */
    fun deleteToken(key: String) {
        securePrefs.remove("token:$key")
        securePrefs.remove("token:$key:updated")
    }

    /** Проверяет, существует ли токен. */
    fun hasToken(key: String): Boolean = getToken(key) != null

    // ==================== Секреты (Android Keystore) ====================

    /** Сохраняет секрет в Keystore (AES-256-GCM). */
    fun saveSecret(name: String, value: String) {
        if (name.isBlank() || value.isBlank()) return
        keystore.put(name, value)
    }

    /** Получает секрет из Keystore. */
    fun getSecret(name: String): SecretValue? {
        val value = keystore.get(name)
        return if (value == null) null else SecretValue.of(value)
    }

    /** Удаляет секрет из Keystore. */
    fun deleteSecret(name: String) {
        keystore.delete(name)
    }

    /** Все имена секретов (без значений). */
    fun secretNames(): List<String> = keystore.names()

    /** Повреждённые секреты (не удалось расшифровать). */
    fun corruptedSecretNames(): Set<String> = keystore.corruptedNames()

    // ==================== Единые операции ====================

    /**
     * Атомарно заменяет весь набор секретов.
     * Используется при импорте конфигурации или сбросе.
     */
    fun replaceAllSecrets(values: Map<String, String>) {
        keystore.replaceAll(values)
    }

    /**
     * Удаляет все secrets, связанные с подключением (при отключении интеграции).
     * Возвращает имена удалённых секретов (без значений).
     */
    fun removeConnection(secretNames: List<String>): List<String> {
        val removed = mutableListOf<String>()
        for (name in secretNames) {
            if (keystore.get(name) != null) {
                keystore.delete(name)
                removed.add(name)
            }
            securePrefs.remove(name)
        }
        return removed
    }

    /**
     * Removes all Keystore secrets and encrypted tokens/configuration.
     * Every item is attempted even if another removal fails.
     */
    fun purgeAllCredentials(): Boolean {
        var success = true
        val names = runCatching { keystore.names() }.getOrElse {
            success = false
            emptyList()
        }
        for (name in names) {
            val removed = runCatching {
                keystore.delete(name)
                true
            }.getOrDefault(false)
            if (!removed) success = false
        }
        if (!securePrefs.clearSync()) success = false
        return success
    }

    /**
     * Получает SecretValue с проверкой на повреждение.
     * Если_secret повреждён — возвращает null и не пытается восстановить.
     */
    fun getSecretSafe(name: String): SecretValue? {
        if (keystore.corruptedNames().contains(name)) return null
        return getSecret(name)
    }

    /**
     * Проверяет, настроен ли секрет (существует и не повреждён).
     */
    fun isSecretConfigured(name: String): Boolean =
        keystore.get(name) != null && !keystore.corruptedNames().contains(name)

    /** Контекст (для доступа к SharedPreferences при необходимости). */
    fun context(): Context = context
}

/**
 * Режим доступа к секрету для UI (без раскрытия значения).
 */
enum class SecretAccessMode { Hidden, Revealed }
