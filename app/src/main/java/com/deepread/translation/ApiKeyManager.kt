package com.deepread.translation

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Singleton

@Singleton
class ApiKeyManager(
    private val context: Context
) {
    private val keyAlias = "deepread_api_key"

    fun setKey(prefsName: String, key: String, value: String) {
        val encrypted = encrypt(value)
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit().putString("${key}_encrypted", encrypted).apply()
    }

    fun getKey(prefsName: String, key: String): String? {
        val encrypted = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .getString("${key}_encrypted", null) ?: return null
        return try {
            decrypt(encrypted)
        } catch (e: Exception) {
            Log.e("ApiKeyManager", "getKey($prefsName/$key) failed: ${e.message}", e)
            null
        }
    }

    fun isConfigured(prefsName: String, vararg keys: String): Boolean {
        return keys.all { getKey(prefsName, it) != null }
    }

    // --- LLM 引擎快捷方法 ---

    fun setLlmApiKey(engineId: String, apiKey: String) {
        setKey("llm_$engineId", "api_key", apiKey)
    }

    fun getLlmApiKey(engineId: String): String? {
        return getKey("llm_$engineId", "api_key")
    }

    fun setLlmModel(engineId: String, model: String) {
        context.getSharedPreferences("llm_$engineId", Context.MODE_PRIVATE)
            .edit().putString("model", model).apply()
    }

    fun getLlmModel(engineId: String): String? {
        return context.getSharedPreferences("llm_$engineId", Context.MODE_PRIVATE)
            .getString("model", null)
    }

    fun setLlmBaseUrl(engineId: String, baseUrl: String) {
        context.getSharedPreferences("llm_$engineId", Context.MODE_PRIVATE)
            .edit().putString("base_url", baseUrl).apply()
    }

    fun getLlmBaseUrl(engineId: String): String? {
        val v = context.getSharedPreferences("llm_$engineId", Context.MODE_PRIVATE)
            .getString("base_url", null)
        return v?.takeIf { it.isNotBlank() }
    }

    fun isLlmConfigured(engineId: String): Boolean {
        return getLlmApiKey(engineId) != null
    }

    // --- 加密/解密 ---

    private fun encrypt(plainText: String): String {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)

        if (!keyStore.containsAlias(keyAlias)) {
            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
            )
            keyGenerator.init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            keyGenerator.generateKey()
        }

        val secretKey = keyStore.getKey(keyAlias, null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray())
        val combined = iv + encrypted
        return Base64.encodeToString(combined, Base64.DEFAULT)
    }

    private fun decrypt(cipherText: String): String {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        val secretKey = keyStore.getKey(keyAlias, null) as SecretKey
        val combined = Base64.decode(cipherText, Base64.DEFAULT)
        val iv = combined.copyOfRange(0, 12)
        val encrypted = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted))
    }
}
