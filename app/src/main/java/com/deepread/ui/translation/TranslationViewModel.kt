package com.deepread.ui.translation

import android.app.Application
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import com.deepread.translation.BaiduTranslateService
import com.deepread.translation.DictResult
import com.deepread.translation.DictionaryService
import com.deepread.translation.TranslationCache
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
    val showCard: Boolean = false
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

    init {
        tts = TextToSpeech(application) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            android.util.Log.d("TranslationVM", "TTS init status: $status, ready: $ttsReady")
            if (ttsReady) {
                tts?.language = Locale.US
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
            selectedEngine = "dict" // 默认用词典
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
        _uiState.value = TranslationUiState()
        tts?.stop()
    }

    override fun onCleared() {
        super.onCleared()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
