package com.deepread.translation

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.KeyStore
import java.security.MessageDigest
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class TranslateResult(
    val text: String,
    val engine: String = "baidu"
)

class BaiduTranslateService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val keyAlias = "deepread_api_key"

    suspend fun translate(text: String, from: String = "en", to: String = "zh"): TranslateResult? =
        withContext(Dispatchers.IO) {
            try {
                Log.d("BaiduTranslate", "=== translate() start ===")
                Log.d("BaiduTranslate", "input text: \"$text\", from=$from, to=$to")

                val appid = getAppId()
                val key = getApiKey()
                Log.d("BaiduTranslate", "appid decrypted: ${appid != null}, key decrypted: ${key != null}")
                if (appid == null || key == null) {
                    Log.e("BaiduTranslate", "appid or key is null, aborting")
                    return@withContext null
                }
                Log.d("BaiduTranslate", "appid length=${appid.length}, key length=${key.length}")

                val salt = System.currentTimeMillis().toString()
                val signStr = "$appid$text$salt$key"
                val sign = md5(signStr)
                Log.d("BaiduTranslate", "sign string: $signStr")
                Log.d("BaiduTranslate", "sign md5: $sign")

                val encodedText = URLEncoder.encode(text, "UTF-8")
                val url = "https://fanyi-api.baidu.com/api/trans/vip/translate" +
                    "?q=$encodedText&from=$from&to=$to&appid=$appid&salt=$salt&sign=$sign"
                Log.d("BaiduTranslate", "url: $url")

                val request = Request.Builder()
                    .url(url)
                    .get()
                    .build()

                Log.d("BaiduTranslate", "sending request...")
                val response = client.newCall(request).execute()
                Log.d("BaiduTranslate", "response code: ${response.code}")

                val body = response.body?.string()
                if (body == null) {
                    Log.e("BaiduTranslate", "response body is null")
                    return@withContext null
                }
                Log.d("BaiduTranslate", "response body: $body")

                // 检查错误响应
                val errorCode = Regex(""""error_code"\s*:\s*"?(\d+)"?""").find(body)
                    ?.groupValues?.get(1)
                if (errorCode != null) {
                    val errorMsg = Regex(""""error_msg"\s*:\s*"([^"]+)"""").find(body)
                        ?.groupValues?.get(1) ?: "unknown"
                    Log.e("BaiduTranslate", "API ERROR: code=$errorCode, msg=$errorMsg")
                    return@withContext null
                }

                val transResult = Regex(""""dst"\s*:\s*"([^"]+)"""").find(body)
                if (transResult == null) {
                    Log.e("BaiduTranslate", "no trans_result found in response")
                    return@withContext null
                }
                val result = decodeUnicode(transResult.groupValues[1])
                Log.d("BaiduTranslate", "translation result: \"$result\"")
                Log.d("BaiduTranslate", "=== translate() success ===")

                TranslateResult(text = result, engine = "baidu")
            } catch (e: Exception) {
                Log.e("BaiduTranslate", "Translation failed: ${e.message}", e)
                null
            }
        }

    private fun getAppId(): String? {
        val prefs = context.getSharedPreferences("baidu_translate", Context.MODE_PRIVATE)
        val encrypted = prefs.getString("appid_encrypted", null)
        Log.d("BaiduTranslate", "getAppId: encrypted=${encrypted != null}")
        if (encrypted == null) return null
        return try {
            val result = decrypt(encrypted)
            Log.d("BaiduTranslate", "getAppId: decrypted length=${result.length}")
            result
        } catch (e: Exception) {
            Log.e("BaiduTranslate", "getAppId decrypt failed: ${e.message}", e)
            null
        }
    }

    private fun getApiKey(): String? {
        val prefs = context.getSharedPreferences("baidu_translate", Context.MODE_PRIVATE)
        val encrypted = prefs.getString("apikey_encrypted", null)
        Log.d("BaiduTranslate", "getApiKey: encrypted=${encrypted != null}")
        if (encrypted == null) return null
        return try {
            val result = decrypt(encrypted)
            Log.d("BaiduTranslate", "getApiKey: decrypted length=${result.length}")
            result
        } catch (e: Exception) {
            Log.e("BaiduTranslate", "getApiKey decrypt failed: ${e.message}", e)
            null
        }
    }

    fun setAppId(appId: String) {
        Log.d("BaiduTranslate", "setAppId: input length=${appId.length}")
        val encrypted = encrypt(appId)
        Log.d("BaiduTranslate", "setAppId: encrypted length=${encrypted.length}")
        context.getSharedPreferences("baidu_translate", Context.MODE_PRIVATE)
            .edit().putString("appid_encrypted", encrypted).apply()
    }

    fun setApiKey(apiKey: String) {
        Log.d("BaiduTranslate", "setApiKey: input length=${apiKey.length}")
        val encrypted = encrypt(apiKey)
        Log.d("BaiduTranslate", "setApiKey: encrypted length=${encrypted.length}")
        context.getSharedPreferences("baidu_translate", Context.MODE_PRIVATE)
            .edit().putString("apikey_encrypted", encrypted).apply()
    }

    fun isConfigured(): Boolean {
        return getAppId() != null && getApiKey() != null
    }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5")
        val bytes = digest.digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun decodeUnicode(input: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            if (i + 5 < input.length && input[i] == '\\' && input[i + 1] == 'u') {
                val hex = input.substring(i + 2, i + 6)
                val codePoint = hex.toInt(16)
                sb.appendCodePoint(codePoint)
                i += 6
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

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
