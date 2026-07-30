package com.deepread.translation

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * 百度大模型翻译：百度翻译开放平台「大模型文本翻译API」（product 133）。
 * 端点与「百度翻译」同属一个开放平台，鉴权复用同一套 APPID + 密钥（md5 sign）。
 * 文档：https://fanyi-api.baidu.com/product/133
 */
@Singleton
class BaiduLlmService(
    private val apiKeyManager: ApiKeyManager
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val TAG = "BaiduLlm"
        // 与 BaiduTranslateService 共享同一套百度翻译开放平台凭据
        private const val PREFS = "baidu_translate"
        private const val API_URL = "https://fanyi-api.baidu.com/ait/api/aiTextTranslate"

        /**
         * AI 分析指令：百度翻译网页端「AI 大模型翻译」的增强展示（词义辨析/用法例句/语境说明）
         * 在开放平台 API 中无法通过独立字段获取，故借用 model_type=llm 的 reference 翻译指令，
         * 让大模型在翻译之外顺带产出分析内容。
         */
        private const val ANALYSIS_REFERENCE =
            "请对原文进行深度解析并以中文输出，包含：1）词义辨析 2）常见用法与例句 3）语境与语体说明。直接给出分析内容，无需重复翻译。"
    }

    fun setAppId(appId: String) = apiKeyManager.setKey(PREFS, "appid", appId)
    fun setApiKey(apiKey: String) = apiKeyManager.setKey(PREFS, "apikey", apiKey)
    private fun getAppId(): String? = apiKeyManager.getKey(PREFS, "appid")
    private fun getApiKey(): String? = apiKeyManager.getKey(PREFS, "apikey")

    fun isConfigured(): Boolean = getAppId() != null && getApiKey() != null

    /** 大模型文本翻译（model_type=llm）。 */
    suspend fun translate(text: String, from: String = "en", to: String = "zh"): TranslationOutcome =
        withContext(Dispatchers.IO) {
            when (val r = callTranslate(text, from, to)) {
                is ApiResult.Ok -> TranslationOutcome.Success(TranslateResult(text = r.content, engine = "baidu_llm"))
                is ApiResult.Err -> TranslationOutcome.Failure("baidu_llm", r.message)
            }
        }

    /**
     * AI 分析：复用百度大模型翻译接口的 reference 指令，让大模型产出
     * 词义辨析 / 用法例句 / 语境说明（对标网页端「AI 大模型翻译」的增强展示）。
     */
    suspend fun analyzeGrammar(text: String): String = withContext(Dispatchers.IO) {
        when (val r = callTranslate(text, from = "auto", to = "zh", reference = ANALYSIS_REFERENCE)) {
            is ApiResult.Ok -> r.content
            is ApiResult.Err -> "AI 分析失败：${r.message}"
        }
    }

    private sealed class ApiResult {
        data class Ok(val content: String) : ApiResult()
        data class Err(val message: String) : ApiResult()
    }

    private fun callTranslate(text: String, from: String, to: String, reference: String? = null): ApiResult {
        val appid = getAppId()
        val key = getApiKey()
        if (appid == null || key == null) {
            Log.w(TAG, "appid or key is null")
            return ApiResult.Err("未配置百度翻译 APPID / API Key，请先在「百度翻译」或「百度大模型」中填写")
        }

        return try {
            val salt = System.currentTimeMillis().toString()
            val sign = md5("$appid$text$salt$key")
            val encodedText = URLEncoder.encode(text, "UTF-8")
            // 大模型文本翻译接口，model_type=llm 使用大模型翻译
            val base = "$API_URL" +
                "?q=$encodedText&from=$from&to=$to&appid=$appid&salt=$salt&sign=$sign&model_type=llm"
            val url = if (reference != null) {
                "$base&reference=${URLEncoder.encode(reference, "UTF-8")}"
            } else {
                base
            }

            val action = if (reference != null) "analysis" else "translation"
            Log.d(TAG, "Calling Baidu LLM $action API, from=$from, to=$to")
            val request = Request.Builder().url(url).get().build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return ApiResult.Err("空响应")

            parseBody(body)
        } catch (e: Exception) {
            Log.e(TAG, "API call failed: ${e.message}", e)
            ApiResult.Err(e.message ?: "请求失败")
        }
    }

    private fun parseBody(body: String): ApiResult {
        // 错误返回： {"error_code":"54001","error_msg":"Invalid Sign"}
        val errorCode = Regex(""""error_code"\s*:\s*"?(\d+)"?""").find(body)?.groupValues?.get(1)
        if (errorCode != null) {
            val errorMsg = Regex(""""error_msg"\s*:\s*"([^"]*)"""").find(body)?.groupValues?.get(1) ?: "unknown"
            Log.e(TAG, "API ERROR: code=$errorCode, msg=$errorMsg")
            return ApiResult.Err("百度大模型翻译失败(code=$errorCode): $errorMsg")
        }
        // 成功返回： {"from":...,"to":...,"trans_result":[{"src":"...","dst":"..."}]}
        val dst = Regex(""""dst"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(body)?.groupValues?.get(1)
        return if (dst != null) {
            ApiResult.Ok(decodeUnicode(dst))
        } else {
            Log.e(TAG, "no trans_result found: $body")
            ApiResult.Err("百度大模型翻译返回异常：${body.take(200)}")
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
            val c = input[i]
            if (c == '\\' && i + 1 < input.length) {
                when (input[i + 1]) {
                    'u' -> {
                        if (i + 5 < input.length) {
                            sb.appendCodePoint(input.substring(i + 2, i + 6).toInt(16))
                            i += 6
                            continue
                        }
                    }
                    'n' -> { sb.append('\n'); i += 2; continue }
                    't' -> { sb.append('\t'); i += 2; continue }
                    'r' -> { sb.append('\r'); i += 2; continue }
                    '"' -> { sb.append('"'); i += 2; continue }
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    '/' -> { sb.append('/'); i += 2; continue }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }
}
