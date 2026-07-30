package com.deepread.translation

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Singleton
class LlmEngineService(
    private val apiKeyManager: ApiKeyManager
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val TAG = "LlmEngine"
        private const val TRANSLATE_SYSTEM = """You are a translator. Translate the user's text from English to Chinese. Output ONLY the translation, no explanation."""
        private const val GRAMMAR_SYSTEM = """分析以下英文句子的语法结构，用中文回答：
1. 句子成分（主谓宾定状补）
2. 重点词汇和短语
3. 翻译建议"""
    }

    suspend fun translate(preset: LlmPreset, text: String): TranslationOutcome =
        withContext(Dispatchers.IO) {
            when (val r = callApi(preset, text, TRANSLATE_SYSTEM)) {
                is ApiResult.Ok -> TranslationOutcome.Success(TranslateResult(text = r.content, engine = preset.id))
                is ApiResult.Err -> TranslationOutcome.Failure(preset.id, r.message)
            }
        }

    suspend fun analyzeGrammar(preset: LlmPreset, text: String): String? =
        withContext(Dispatchers.IO) {
            when (val r = callApi(preset, text, GRAMMAR_SYSTEM)) {
                is ApiResult.Ok -> r.content
                is ApiResult.Err -> "❌ 语法分析失败：${r.message}"
            }
        }

    private sealed class ApiResult {
        data class Ok(val content: String) : ApiResult()
        data class Err(val message: String) : ApiResult()
    }

    private fun callApi(preset: LlmPreset, userContent: String, systemPrompt: String): ApiResult {
        val apiKey = apiKeyManager.getLlmApiKey(preset.id)
        if (apiKey == null) {
            Log.w(TAG, "No API key for ${preset.id}")
            return ApiResult.Err("未配置 API Key")
        }
        val model = apiKeyManager.getLlmModel(preset.id) ?: preset.defaultModel
        val baseUrl = apiKeyManager.getLlmBaseUrl(preset.id) ?: preset.apiUrl

        val body = JSONObject().apply {
            put("model", model)
            put("stream", false)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userContent))
            })
        }

        // OpenAI 兼容协议：若 base URL 未包含 /chat/completions 则追加，避免重复拼接
        val fullUrl = if (baseUrl.trimEnd('/').endsWith("/chat/completions")) {
            baseUrl.trimEnd('/')
        } else {
            baseUrl.trimEnd('/') + "/chat/completions"
        }

        val request = Request.Builder()
            .url(fullUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        Log.d(TAG, "Calling ${preset.id} API, model=$model, url=$fullUrl")

        return try {
            val response = client.newCall(request).execute()
            val responseBody = response.body?.string()

            if (!response.isSuccessful || responseBody == null) {
                val detail = parseErrorBody(responseBody)
                Log.e(TAG, "${preset.id} API error: code=${response.code}, $detail")
                return ApiResult.Err("HTTP ${response.code}: $detail")
            }

            val json = JSONObject(responseBody)
            val content = json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            Log.d(TAG, "${preset.id} result: ${content.take(100)}...")
            ApiResult.Ok(content)
        } catch (e: Exception) {
            Log.e(TAG, "${preset.id} API call failed: ${e.message}", e)
            ApiResult.Err(e.message ?: "请求失败")
        }
    }

    /**
     * 解析 OpenAI 兼容 / 百度千帆的错误体，提取可读信息用于透传。
     */
    private fun parseErrorBody(body: String?): String {
        if (body.isNullOrBlank()) return "空响应"
        return try {
            val json = JSONObject(body)
            val error = json.optJSONObject("error")
            if (error != null) {
                val msg = error.optString("message", "")
                val code = error.optString("code", "")
                val parts = listOfNotNull(
                    code.takeIf { it.isNotBlank() }?.let { "code=$it" },
                    msg.takeIf { it.isNotBlank() }?.let { "msg=$it" }
                )
                if (parts.isNotEmpty()) parts.joinToString(" ") else body.take(200)
            } else if (json.has("error_code")) {
                "code=${json.optString("error_code")} msg=${json.optString("error_msg")}"
            } else {
                body.take(200)
            }
        } catch (e: Exception) {
            body.take(200)
        }
    }
}
