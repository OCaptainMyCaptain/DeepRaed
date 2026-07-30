package com.deepread.translation

data class LlmPreset(
    val id: String,
    val displayName: String,
    val apiUrl: String,
    val defaultModel: String
)

object LlmPresets {
    val ALL = listOf(
        LlmPreset(
            id = "mimo",
            displayName = "MiMo",
            apiUrl = "https://token-plan-cn.xiaomimimo.com/v1",
            defaultModel = "mimo-v2.5-pro"
        ),
        LlmPreset(
            id = "deepseek",
            displayName = "DeepSeek",
            apiUrl = "https://api.deepseek.com/v1/chat/completions",
            defaultModel = "deepseek-chat"
        ),
        LlmPreset(
            id = "doubao",
            displayName = "豆包",
            apiUrl = "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
            defaultModel = "doubao-1.5-pro-256k"
        ),
        LlmPreset(
            id = "kimi",
            displayName = "Kimi",
            apiUrl = "https://api.moonshot.cn/v1/chat/completions",
            defaultModel = "moonshot-v1-8k"
        ),
        LlmPreset(
            id = "qwen",
            displayName = "通义千问",
            apiUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            defaultModel = "qwen-plus"
        ),
        LlmPreset(
            id = "chatgpt",
            displayName = "ChatGPT",
            apiUrl = "https://api.openai.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini"
        )
    )

    fun findById(id: String): LlmPreset? = ALL.find { it.id == id }
}
