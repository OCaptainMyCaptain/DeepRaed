package com.deepread.translation

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Singleton
class BaiduTranslateService(
    private val apiKeyManager: ApiKeyManager
) : TranslationEngine {

    override val id = "baidu"
    override val displayName = "百度翻译"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val TAG = "BaiduTranslate"
        private const val PREFS = "baidu_translate"
    }

    fun setAppId(appId: String) = apiKeyManager.setKey(PREFS, "appid", appId)
    fun setApiKey(apiKey: String) = apiKeyManager.setKey(PREFS, "apikey", apiKey)
    private fun getAppId(): String? = apiKeyManager.getKey(PREFS, "appid")
    private fun getApiKey(): String? = apiKeyManager.getKey(PREFS, "apikey")

    override fun isConfigured(): Boolean {
        return getAppId() != null && getApiKey() != null
    }

    /** 返回带错误信息的统一结果，供 UI 透传展示。 */
    suspend fun translateOutcome(text: String, from: String = "en", to: String = "zh"): TranslationOutcome {
        val result = translate(text, from, to)
        return if (result != null) {
            TranslationOutcome.Success(result)
        } else {
            TranslationOutcome.Failure("baidu", "百度翻译失败，请检查 AppID / API Key 配置")
        }
    }

    override suspend fun translate(text: String, from: String, to: String): TranslateResult? =
        withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "=== translate() start ===")
                val appid = getAppId()
                val key = getApiKey()
                if (appid == null || key == null) {
                    Log.e(TAG, "appid or key is null")
                    return@withContext null
                }

                val salt = System.currentTimeMillis().toString()
                val sign = md5("$appid$text$salt$key")
                val encodedText = URLEncoder.encode(text, "UTF-8")
                val url = "https://fanyi-api.baidu.com/api/trans/vip/translate" +
                    "?q=$encodedText&from=$from&to=$to&appid=$appid&salt=$salt&sign=$sign"

                val request = Request.Builder().url(url).get().build()
                val response = client.newCall(request).execute()
                val body = response.body?.string() ?: return@withContext null

                val errorCode = Regex(""""error_code"\s*:\s*"?(\d+)"?""").find(body)?.groupValues?.get(1)
                if (errorCode != null) {
                    val errorMsg = Regex(""""error_msg"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1) ?: "unknown"
                    Log.e(TAG, "API ERROR: code=$errorCode, msg=$errorMsg")
                    return@withContext null
                }

                val transResult = Regex(""""dst"\s*:\s*"([^"]+)"""").find(body)
                if (transResult == null) {
                    Log.e(TAG, "no trans_result found")
                    return@withContext null
                }
                val result = decodeUnicode(transResult.groupValues[1])
                Log.d(TAG, "result: \"$result\"")
                TranslateResult(text = result, engine = "baidu")
            } catch (e: Exception) {
                Log.e(TAG, "Translation failed: ${e.message}", e)
                null
            }
        }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5")
        return digest.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun decodeUnicode(input: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            if (i + 5 < input.length && input[i] == '\\' && input[i + 1] == 'u') {
                sb.appendCodePoint(input.substring(i + 2, i + 6).toInt(16))
                i += 6
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }
}
