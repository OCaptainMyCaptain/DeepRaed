package com.deepread.ui.translation

import android.app.Application
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import com.deepread.translation.BaiduTranslateService
import com.deepread.translation.DictResult
import com.deepread.translation.DictionaryService
import com.deepread.translation.TranslationCache
import com.deepread.tts.TtsInitStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import java.util.Locale
import javax.inject.Inject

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
    val ttsErrorMessage: String? = null
)

@HiltViewModel
class TranslationViewModel @Inject constructor(
    application: Application,
    private val dictionaryService: DictionaryService,
    private val baiduTranslateService: BaiduTranslateService,
    private val translationCache: TranslationCache
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(TranslationUiState())
    val uiState: StateFlow<TranslationUiState> = _uiState.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var currentEngine: String? = null

    init {
        initializeTts()
    }

    private fun initializeTts() {
        val context = getApplication<Application>()

        // 枚举所有可用的TTS引擎
        val tempTts = TextToSpeech(context) { /* 临时实例 */ }
        val engines = tempTts.engines
        tempTts.shutdown()

        android.util.Log.d("TranslationVM", "Available TTS engines: ${engines.map { it.name }}")

        // 尝试找到支持英语的引擎
        val bestEngine = engines.find { engine ->
            engine.name.contains("google", ignoreCase = true)
        } ?: engines.firstOrNull()

        if (bestEngine == null) {
            android.util.Log.e("TranslationVM", "No TTS engine available")
            _uiState.value = _uiState.value.copy(ttsErrorMessage = "没有可用的TTS引擎")
            return
        }

        android.util.Log.d("TranslationVM", "Selected engine: ${bestEngine.name}")
        currentEngine = bestEngine.name

        // 使用选定的引擎初始化TTS
        tts = TextToSpeech(context, { status ->
            android.util.Log.d("TranslationVM", "TTS init status: $status")
            if (status == TextToSpeech.SUCCESS) {
                checkLanguageSupport()
            } else {
                ttsReady = false
                _uiState.value = _uiState.value.copy(
                    ttsReady = false,
                    ttsErrorMessage = "TTS初始化失败"
                )
            }
        }, bestEngine.name)
    }

    private fun checkLanguageSupport() {
        tts?.let { tts ->
            val langResult = tts.isLanguageAvailable(Locale.US)
            android.util.Log.d("TranslationVM", "English language support: $langResult")

            when {
                langResult >= TextToSpeech.LANG_AVAILABLE -> {
                    // 支持英语
                    ttsReady = true
                    tts.language = Locale.US
                    _uiState.value = _uiState.value.copy(
                        ttsReady = true,
                        ttsErrorMessage = null
                    )
                }
                langResult == TextToSpeech.LANG_MISSING_DATA -> {
                    // 缺少语言数据
                    ttsReady = false
                    _uiState.value = _uiState.value.copy(
                        ttsReady = false,
                        ttsErrorMessage = "缺少英语语音数据，请在TTS设置中下载"
                    )
                }
                else -> {
                    // 不支持英语
                    ttsReady = false
                    _uiState.value = _uiState.value.copy(
                        ttsReady = false,
                        ttsErrorMessage = "当前TTS引擎不支持英语，请安装Google TTS"
                    )
                }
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
            selectedEngine = "dict", // 默认用词典
            ttsReady = ttsReady,
            ttsErrorMessage = _uiState.value.ttsErrorMessage
        )

        viewModelScope.launch {
            // 先查词典
            if (isWord) {
                val dictResult = dictionaryService.lookup(trimmed)
                if (dictResult != null) {
                    _uiState.value = _uiState.value.copy(dictResult = dictResult, isLoading = false)
                    return@launch
                }
            }

            // 词典无结果，查缓存
            val cached = translationCache.getCached(trimmed, "baidu")
            if (cached != null) {
                _uiState.value = _uiState.value.copy(translationResult = cached, isLoading = false)
                return@launch
            }

            // 无缓存，标记加载完成（用户需手动切换到百度tab才触发翻译）
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    fun switchEngine(engine: String) {
        _uiState.value = _uiState.value.copy(selectedEngine = engine)

        // 如果切换到百度且没有缓存，触发翻译
        if (engine == "baidu" && _uiState.value.translationResult == null) {
            val text = _uiState.value.selectedText
            if (baiduTranslateService.isConfigured()) {
                viewModelScope.launch {
                    _uiState.value = _uiState.value.copy(isTranslating = true)
                    val result = baiduTranslateService.translate(text)
                    if (result != null) {
                        translationCache.save(text, "baidu", result.text)
                        _uiState.value = _uiState.value.copy(
                            translationResult = result.text,
                            isTranslating = false
                        )
                    } else {
                        _uiState.value = _uiState.value.copy(isTranslating = false)
                    }
                }
            }
        }
    }

    fun speak(text: String) {
        android.util.Log.d("TranslationVM", "speak() called, ttsReady=$ttsReady, text=$text")
        if (!ttsReady) {
            android.util.Log.w("TranslationVM", "speak() aborted: TTS not ready")
            return
        }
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
