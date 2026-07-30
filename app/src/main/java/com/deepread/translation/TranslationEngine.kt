package com.deepread.translation

data class TranslateResult(
    val text: String,
    val engine: String = ""
)

/**
 * 翻译调用的统一结果，携带真实错误信息以便 UI 透传展示。
 */
sealed interface TranslationOutcome {
    val engine: String
    data class Success(val translateResult: TranslateResult) : TranslationOutcome {
        override val engine: String get() = translateResult.engine
    }
    data class Failure(override val engine: String, val errorMessage: String) : TranslationOutcome
}

interface TranslationEngine {
    val id: String
    val displayName: String
    suspend fun translate(text: String, from: String = "en", to: String = "zh"): TranslateResult?
    fun isConfigured(): Boolean
}
