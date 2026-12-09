package com.minis.aiautomationhub.backend

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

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

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        prefs = EncryptedSharedPreferences.create(
            context,
            "ai_automation_hub_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getString(key: String, defaultValue: String?): String? =
        prefs.getString(key, defaultValue) ?: defaultValue

    fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    /** Synchronous write for execution checkpoints that must persist before continuing. */
    fun putStringSync(key: String, value: String): Boolean =
        prefs.edit().putString(key, value).commit()

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun removeSync(key: String): Boolean = prefs.edit().remove(key).commit()
}