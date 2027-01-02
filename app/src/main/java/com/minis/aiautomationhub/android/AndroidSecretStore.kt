package com.minis.aiautomationhub.android

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.minis.aiautomationhub.script.SecretStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Хранилище секретов поверх Android Keystore.
 *
 * Мастер-ключ AES-256 создаётся в AndroidKeyStore (аппаратная защита,
 * ключ не извлекается). Значения секретов шифруются AES/GCM и хранятся
 * как Base64(IV || ciphertext) в приватных SharedPreferences приложения.
 *
 * Значения секретов никогда не выводятся в логи.
 */
class AndroidSecretStore(context: Context) : SecretStore {

    companion object {
        private const val PREFS_NAME = "aiah_secrets"
        private const val KEY_ALIAS = "aiah_master_key"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val GCM_TAG_BITS = 128
        private const val IV_BYTES = 12
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Имена секретов, значение которых не удалось расшифровать
     * (повреждённые данные, утраченный/пересозданный мастер-ключ).
     * Отличает «ошибку хранилища» от «секрет намеренно не задан».
     */
    private val corrupted: MutableSet<String> = mutableSetOf()

    /** Имена секретов с нерасшифровываемым значением. */
    override fun corruptedNames(): Set<String> = synchronized(corrupted) { corrupted.toSet() }

    @Synchronized
    private fun masterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val keyGenerator = KeyGenerator.getInstance("AES", KEYSTORE)
        keyGenerator.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return keyGenerator.generateKey()
    }

    override fun get(name: String): String? {
        val encoded = prefs.getString(name, null) ?: return null
        return try {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            val iv = bytes.copyOfRange(0, IV_BYTES)
            val cipherText = bytes.copyOfRange(IV_BYTES, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val value = String(cipher.doFinal(cipherText), Charsets.UTF_8)
            synchronized(corrupted) { corrupted.remove(name) }
            value
        } catch (e: Exception) {
            // Повреждённые данные или утраченный ключ: не молчим — фиксируем
            synchronized(corrupted) { corrupted.add(name) }
            null
        }
    }

    override fun put(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = iv + cipherText
        val persisted = prefs.edit()
            .putString(name, Base64.encodeToString(combined, Base64.DEFAULT))
            .commit()
        if (!persisted) throw IllegalStateException("Secret could not be persisted")
        synchronized(corrupted) { corrupted.remove(name) }
    }

    override fun delete(name: String) {
        if (!prefs.edit().remove(name).commit()) {
            throw IllegalStateException("Secret deletion could not be persisted")
        }
        synchronized(corrupted) { corrupted.remove(name) }
    }

    /** Encrypt the complete replacement first, then commit it in one SharedPreferences transaction. */
    override fun replaceAll(values: Map<String, String>) {
        val key = masterKey()
        val encrypted = values.mapValues { (_, value) ->
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        }
        val editor = prefs.edit().clear()
        encrypted.forEach { (name, bytes) ->
            editor.putString(name, Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
        if (!editor.commit()) throw IllegalStateException("Secret store replacement could not be committed")
        synchronized(corrupted) { corrupted.clear() }
    }

    override fun names(): List<String> {
        return prefs.all.keys.toList()
    }
}
