package com.minis.aiautomationhub.backend

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class SecureStringReadResult(val readable: Boolean, val value: String?)

/**
 * Шифрованные SharedPreferences для чувствительных данных
 * (JWT-токены, базовый URL бэкенда).
 *
 * Ключ шифрования хранится в Android Keystore (AES256-GCM),
 * сами файлы шифруются на устройстве. Токены не пишутся в обычный
 * SharedPreferences и не попадают в логи.
 *
 * minSdk 26 — EncryptedSharedPreferences полностью поддерживается.
 */
class SecurePreferences private constructor(context: Context) {

    companion object {
        @Volatile private var instance: SecurePreferences? = null

        fun getInstance(context: Context): SecurePreferences {
            return instance ?: synchronized(this) {
                instance ?: SecurePreferences(context.applicationContext).also { instance = it }
            }
        }
    }

    // Keystore-backed initialization can fail on damaged keys or some OEM builds.
    // Never let that exception crash a screen during composition, and never fall back
    // to plaintext SharedPreferences for credentials.
    private val prefs: SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            "ai_automation_hub_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrNull()

    /** False means secure storage could not be initialized; writes must not be treated as saved. */
    val isAvailable: Boolean get() = prefs != null

    /** Distinguish an absent key from a failed encrypted read. Recovery code must fail closed. */
    fun readStringResult(key: String): SecureStringReadResult {
        val store = prefs ?: return SecureStringReadResult(false, null)
        return try { SecureStringReadResult(true, store.getString(key, null)) }
        catch (_: Exception) { SecureStringReadResult(false, null) }
    }

    fun getString(key: String, defaultValue: String?): String? =
        runCatching { prefs?.getString(key, defaultValue) }.getOrNull() ?: defaultValue

    fun putString(key: String, value: String) {
        val store = prefs ?: throw IllegalStateException("Secure storage unavailable; value was not saved")
        store.edit().putString(key, value).apply()
    }

    /** Synchronous write for execution checkpoints that must persist before continuing. */
    fun putStringSync(key: String, value: String): Boolean =
        runCatching { prefs?.edit()?.putString(key, value)?.commit() ?: false }.getOrDefault(false)

    fun remove(key: String) {
        val store = prefs ?: throw IllegalStateException("Secure storage unavailable; value was not deleted")
        store.edit().remove(key).apply()
    }

    fun removeSync(key: String): Boolean =
        runCatching { prefs?.edit()?.remove(key)?.commit() ?: false }.getOrDefault(false)

    /** Clears encrypted credentials synchronously so callers can report failure accurately. */
    fun clearSync(): Boolean =
        runCatching { prefs?.edit()?.clear()?.commit() ?: false }.getOrDefault(false)
}