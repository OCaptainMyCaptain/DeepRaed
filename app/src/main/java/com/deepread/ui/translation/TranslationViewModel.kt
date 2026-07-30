package com.deepread.ui.translation

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import com.deepread.translation.ApiKeyManager
import com.deepread.translation.BaiduLlmService
import com.deepread.translation.BaiduTranslateService
import com.deepread.translation.DictResult
import com.deepread.translation.DictionaryService
import com.deepread.translation.LlmEngineService
import com.deepread.translation.LlmPresets
import com.deepread.translation.TranslationCache
import com.deepread.translation.TranslationOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

data class EngineTab(
    val id: String,
    val displayName: String,
    val alwaysAvailable: Boolean = false
)

data class TranslationUiState(
    val selectedText: String = "",
    val isWord: Boolean = false,
    val dictResult: DictResult? = null,
    val translationResult: String? = null,
    val selectedEngine: String = "dict",
    val isLoading: Boolean = false,
    val isTranslating: Boolean = false,
    val showCard: Boolean = false,
    val ttsReady: Boolean = false,
    val ttsErrorMessage: String? = null,
    // 引擎列表
    val engineTabs: List<EngineTab> = emptyList(),
    // AI 分析
    val grammarResult: String? = null,
    val isAnalyzing: Boolean = false
)

@HiltViewModel
class TranslationViewModel @Inject constructor(
    application: Application,
    private val dictionaryService: DictionaryService,
    private val baiduTranslateService: BaiduTranslateService,
    private val baiduLlmService: BaiduLlmService,
    private val llmEngineService: LlmEngineService,
    private val apiKeyManager: ApiKeyManager,
    private val translationCache: TranslationCache
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(TranslationUiState())
    val uiState: StateFlow<TranslationUiState> = _uiState.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val retryCount = AtomicInteger(0)
    private val maxRetries = 3

    init {
        initializeTts()
    }

    private fun buildEngineTabs(): List<EngineTab> {
        val tabs = mutableListOf(EngineTab("dict", "词典", alwaysAvailable = true))
        if (baiduTranslateService.isConfigured()) {
            tabs.add(EngineTab("baidu", "百度翻译"))
        }
        if (baiduLlmService.isConfigured()) {
            tabs.add(EngineTab("baidu_llm", "百度大模型"))
        }
        // LLM 预设引擎
        for (preset in LlmPresets.ALL) {
            if (apiKeyManager.isLlmConfigured(preset.id)) {
                tabs.add(EngineTab(preset.id, preset.displayName))
            }
        }
        return tabs
    }

    private fun initializeTts() {
        val context = getApplication<Application>()
        tts?.shutdown()
        tts = null

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                retryCount.set(0)
                checkLanguageSupport()
            } else {
                val currentRetry = retryCount.incrementAndGet()
                if (currentRetry < maxRetries) {
                    Handler(Looper.getMainLooper()).postDelayed({ initializeTts() }, 1000)
                } else {
                    ttsReady = false
                    _uiState.value = _uiState.value.copy(ttsReady = false, ttsErrorMessage = "TTS初始化失败")
                }
            }
        }
    }

    private fun checkLanguageSupport() {
        tts?.let { tts ->
            val englishResult = tts.isLanguageAvailable(Locale.US)
            if (englishResult >= TextToSpeech.LANG_AVAILABLE) {
                ttsReady = true
                tts.language = Locale.US
                _uiState.value = _uiState.value.copy(ttsReady = true, ttsErrorMessage = null)
                return
            }
            val systemLocale = Locale.getDefault()
            val systemResult = tts.isLanguageAvailable(systemLocale)
            if (systemResult >= TextToSpeech.LANG_AVAILABLE) {
                ttsReady = true
                tts.language = systemLocale
                _uiState.value = _uiState.value.copy(ttsReady = true, ttsErrorMessage = null)
            } else {
                ttsReady = false
                _uiState.value = _uiState.value.copy(ttsReady = false, ttsErrorMessage = "当前引擎不支持所需语言")
            }
        }
    }

    fun showTranslation(text: String) {
        val trimmed = text.trim()
        val isWord = trimmed.length < 30 && trimmed.all { it.isLetter() || it == ' ' }

        _uiState.value = TranslationUiState(
            selectedText = trimmed,
            isWord = isWord,
            showCard = true,
            isLoading = true,
            selectedEngine = "dict",
            ttsReady = ttsReady,
            ttsErrorMessage = _uiState.value.ttsErrorMessage,
            engineTabs = buildEngineTabs()
        )

        viewModelScope.launch {
            if (isWord) {
                val dictResult = dictionaryService.lookup(trimmed)
                if (dictResult != null) {
                    _uiState.value = _uiState.value.copy(dictResult = dictResult, isLoading = false)
                    return@launch
                }
            }
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    fun switchEngine(engine: String) {
        val currentState = _uiState.value
        _uiState.value = currentState.copy(
            selectedEngine = engine,
            translationResult = null,
            grammarResult = null
        )

        val text = currentState.selectedText

        when (engine) {
            "dict" -> { /* 词典结果已在 showTranslation 中加载 */ }
            "baidu" -> {
                if (baiduTranslateService.isConfigured()) {
                    launchTranslation { baiduTranslateService.translateOutcome(text) }
                }
            }
            "baidu_llm" -> {
                if (baiduLlmService.isConfigured()) {
                    launchTranslation { baiduLlmService.translate(text) }
                }
            }
            else -> {
                // LLM 预设引擎
                val preset = LlmPresets.findById(engine)
                if (preset != null && apiKeyManager.isLlmConfigured(engine)) {
                    launchTranslation { llmEngineService.translate(preset, text) }
                }
            }
        }
    }

    private fun launchTranslation(translate: suspend () -> TranslationOutcome) {
        val text = _uiState.value.selectedText
        val engine = _uiState.value.selectedEngine

        // 先查缓存
        viewModelScope.launch {
            val cached = translationCache.getCached(text, engine)
            if (cached != null) {
                _uiState.value = _uiState.value.copy(translationResult = cached, isTranslating = false)
                return@launch
            }

            _uiState.value = _uiState.value.copy(isTranslating = true)
            when (val outcome = translate()) {
                is TranslationOutcome.Success -> {
                    translationCache.save(text, engine, outcome.translateResult.text)
                    _uiState.value = _uiState.value.copy(translationResult = outcome.translateResult.text, isTranslating = false)
                }
                is TranslationOutcome.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        translationResult = "翻译失败：${outcome.errorMessage}",
                        isTranslating = false
                    )
                }
            }
        }
    }

    fun analyzeGrammar() {
        val text = _uiState.value.selectedText
        val engine = _uiState.value.selectedEngine

        _uiState.value = _uiState.value.copy(isAnalyzing = true, grammarResult = null)

        viewModelScope.launch {
            // 词典、经典百度翻译不支持 AI 分析，直接返回提示
            if (engine == "dict" || engine == "baidu") {
                _uiState.value = _uiState.value.copy(
                    grammarResult = "该引擎不支持 AI 分析，请切换到「百度大模型」或其他大模型引擎",
                    isAnalyzing = false
                )
                return@launch
            }

            // #17：单词无需 AI 分析，省 token（直接看上方词典释义）
            if (_uiState.value.isWord) {
                _uiState.value = _uiState.value.copy(
                    grammarResult = "AI 分析仅针对短语或句子，单词请查看上方词典释义",
                    isAnalyzing = false
                )
                return@launch
            }

            // 确定实际使用的引擎（与下方调用保持一致），作为缓存 key
            val effectiveEngine = when {
                engine == "baidu_llm" && baiduLlmService.isConfigured() -> "baidu_llm"
                else -> {
                    val preset = LlmPresets.findById(engine)
                    if (preset != null && apiKeyManager.isLlmConfigured(engine)) {
                        engine
                    } else {
                        val available = LlmPresets.ALL.find { apiKeyManager.isLlmConfigured(it.id) }
                        available?.id ?: if (baiduLlmService.isConfigured()) "baidu_llm" else null
                    }
                }
            }

            if (effectiveEngine == null) {
                _uiState.value = _uiState.value.copy(
                    grammarResult = "AI 分析失败，请确保已配置至少一个大模型 API Key",
                    isAnalyzing = false
                )
                return@launch
            }

            // #15：先查分析缓存
            val cached = translationCache.getCachedAnalysis(text, effectiveEngine)
            if (cached != null) {
                _uiState.value = _uiState.value.copy(grammarResult = cached, isAnalyzing = false)
                return@launch
            }

            val result = when (effectiveEngine) {
                "baidu_llm" -> baiduLlmService.analyzeGrammar(text)
                else -> {
                    val preset = LlmPresets.findById(effectiveEngine)
                    if (preset != null) llmEngineService.analyzeGrammar(preset, text) else null
                }
            }

            if (result != null) {
                translationCache.saveAnalysis(text, effectiveEngine, result)
            }
            _uiState.value = _uiState.value.copy(
                grammarResult = result ?: "AI 分析失败，请稍后重试",
                isAnalyzing = false
            )
        }
    }

    fun speak(text: String) {
        if (!ttsReady) return
        val isBritish = text.contains("_en")
        val speakText = text.substringBefore("_")
        val locale = if (isBritish) Locale.UK else Locale.US
        tts?.language = locale
        tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    fun dismiss() {
        _uiState.value = TranslationUiState(
            ttsReady = ttsReady,
            ttsErrorMessage = _uiState.value.ttsErrorMessage
        )
        tts?.stop()
    }

    override fun onCleared() {
        super.onCleared()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
