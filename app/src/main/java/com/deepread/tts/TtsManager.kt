package com.deepread.tts

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class TtsState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val currentSentenceIndex: Int = 0,
    val totalSentences: Int = 0,
    val speed: Float = 1.0f,
    val currentSentence: String = "",
    // 高亮信息
    val highlightParagraphIndex: Int = -1,  // allItems 中的段落索引
    val highlightStartOffset: Int = -1,     // 段落内起始偏移
    val highlightEndOffset: Int = -1        // 段落内结束偏移
)

data class SentenceMapping(
    val sentenceIndex: Int,
    val paragraphIndex: Int,  // 在 paragraphs 列表中的索引（非 allItems 索引）
    val startOffset: Int,     // 段落内起始偏移
    val endOffset: Int        // 段落内结束偏移
)

enum class TtsInitStatus {
    SUCCESS,           // 初始化成功，支持英语
    NO_ENGINE,         // 没有可用的TTS引擎
    NO_ENGLISH_SUPPORT,// 引擎不支持英语
    INIT_ERROR         // 初始化错误
}

class TtsManager(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var sentences: List<String> = emptyList()
    private var currentIndex = 0
    private var timerHandler: Handler? = null
    private var timerRunnable: Runnable? = null
    private var fallbackHandler: Handler? = null
    private var fallbackRunnable: Runnable? = null
    private var sentenceMappings: List<SentenceMapping> = emptyList()
    private val retryCount = AtomicInteger(0)
    private val maxRetries = 3
    private val consecutiveErrors = AtomicInteger(0)
    private val maxConsecutiveErrors = 5
    // 目标 locale，供 checkLanguageSupport() 按需初始化
    private var pendingLocale: Locale = Locale.US

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    // TTS初始化状态回调
    private var onInitStatus: ((TtsInitStatus, String?) -> Unit)? = null
    // 保存当前初始化状态
    private var currentInitStatus: TtsInitStatus? = null
    private var currentEngineName: String? = null

    var onSentenceChanged: ((Int) -> Unit)? = null
    var onChapterFinished: (() -> Unit)? = null

    init {
        initializeTts()
    }

    fun setOnInitStatusListener(listener: (TtsInitStatus, String?) -> Unit) {
        onInitStatus = listener
        // 如果已经初始化完成，立即回调当前状态
        currentInitStatus?.let { status ->
            Log.d("TtsManager", "setOnInitStatusListener: already initialized, status=$status, engine=$currentEngineName")
            listener(status, currentEngineName)
        } ?: Log.d("TtsManager", "setOnInitStatusListener: not initialized yet")
    }

    private fun initializeTts() {
        Log.d("TtsManager", "Initializing TTS, attempt ${retryCount.get() + 1}")
        
        // 清理旧实例
        tts?.shutdown()
        tts = null
        
        // 使用默认引擎初始化TTS
        tts = TextToSpeech(context) { status ->
            Log.d("TtsManager", "TTS init status: $status")
            if (status == TextToSpeech.SUCCESS) {
                retryCount.set(0)
                checkLanguageSupport()
            } else {
                // 初始化失败，尝试重试
                val currentRetry = retryCount.incrementAndGet()
                if (currentRetry < maxRetries) {
                    Log.w("TtsManager", "TTS init failed, retrying in 1 second... ($currentRetry/$maxRetries)")
                    Handler(Looper.getMainLooper()).postDelayed({
                        initializeTts()
                    }, 1000)
                } else {
                    Log.e("TtsManager", "TTS init failed after $maxRetries attempts")
                    ttsReady = false
                    currentInitStatus = TtsInitStatus.INIT_ERROR
                    onInitStatus?.invoke(TtsInitStatus.INIT_ERROR, "初始化失败，请检查TTS设置")
                }
            }
        }
    }

    private fun checkLanguageSupport() {
        tts?.let { tts ->
            val engineName = try { tts.defaultEngine } catch (e: Exception) { "unknown" }
            Log.d("TtsManager", "Current TTS engine: $engineName, pendingLocale=$pendingLocale")

            // 优先尝试 pendingLocale（由 setLocaleForLanguage 设置，默认 Locale.US）
            val targetResult = tts.isLanguageAvailable(pendingLocale)
            Log.d("TtsManager", "Target locale ($pendingLocale) support: $targetResult")

            if (targetResult >= TextToSpeech.LANG_AVAILABLE) {
                tts.language = pendingLocale
                ttsReady = true
                setupUtteranceListener()
                currentInitStatus = TtsInitStatus.SUCCESS
                currentEngineName = engineName
                onInitStatus?.invoke(TtsInitStatus.SUCCESS, engineName)
                return
            }

            // pendingLocale 不可用，尝试另一个主要语言作为 fallback
            val fallbackLocale = if (pendingLocale.language == "zh") Locale.US else Locale.SIMPLIFIED_CHINESE
            val fallbackResult = tts.isLanguageAvailable(fallbackLocale)
            Log.d("TtsManager", "Fallback locale ($fallbackLocale) support: $fallbackResult")

            if (fallbackResult >= TextToSpeech.LANG_AVAILABLE) {
                tts.language = fallbackLocale
                pendingLocale = fallbackLocale
                ttsReady = true
                setupUtteranceListener()
                currentInitStatus = TtsInitStatus.SUCCESS
                currentEngineName = engineName
                Log.w("TtsManager", "$pendingLocale not supported, using fallback: $fallbackLocale")
                onInitStatus?.invoke(TtsInitStatus.SUCCESS, engineName)
                return
            }

            // fallback 也不支持，尝试系统默认语言
            val systemLocale = Locale.getDefault()
            val systemResult = tts.isLanguageAvailable(systemLocale)
            Log.d("TtsManager", "System language ($systemLocale) support: $systemResult")

            if (systemResult >= TextToSpeech.LANG_AVAILABLE) {
                tts.language = systemLocale
                pendingLocale = systemLocale
                ttsReady = true
                setupUtteranceListener()
                currentInitStatus = TtsInitStatus.SUCCESS
                currentEngineName = engineName
                Log.w("TtsManager", "Using system language fallback: $systemLocale")
                onInitStatus?.invoke(TtsInitStatus.SUCCESS, engineName)
            } else {
                ttsReady = false
                currentInitStatus = TtsInitStatus.NO_ENGLISH_SUPPORT
                currentEngineName = engineName
                onInitStatus?.invoke(TtsInitStatus.NO_ENGLISH_SUPPORT, "当前引擎不支持所需语言，请安装语音包")
            }
        }
    }

    private fun setupUtteranceListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onDone(utteranceId: String?) {
                Log.d("TtsManager", "Utterance done: $utteranceId")
                consecutiveErrors.set(0)
                Handler(Looper.getMainLooper()).post { playNext() }
            }
            override fun onError(utteranceId: String?) {
                Log.e("TtsManager", "Utterance error: $utteranceId")
                val errors = consecutiveErrors.incrementAndGet()
                if (errors >= maxConsecutiveErrors) {
                    Log.e("TtsManager", "Too many consecutive errors ($errors), stopping TTS")
                    Handler(Looper.getMainLooper()).post {
                        _state.value = _state.value.copy(isPlaying = false)
                    }
                    return
                }
                Handler(Looper.getMainLooper()).post { playNext() }
            }
            override fun onStart(utteranceId: String?) {
                Log.d("TtsManager", "Utterance start: $utteranceId")
            }
        })
    }

    fun isReady(): Boolean {
        Log.d("TtsManager", "isReady: ttsReady=$ttsReady, tts=$tts")
        return ttsReady
    }

    fun getCurrentEngine(): String? = try { tts?.defaultEngine } catch (e: Exception) { null }

    /**
     * @param newSentences TTS 句子列表
     * @param startIndex 起始句子索引
     * @param paragraphs 段落文本列表（按 \n\n 分割），用于建立句子→段落映射
     */
    fun loadSentences(
        newSentences: List<String>,
        startIndex: Int = 0,
        paragraphs: List<String> = emptyList()
    ) {
        Log.d("TtsManager", "loadSentences: ${newSentences.size} sentences, startIndex=$startIndex, paragraphs=${paragraphs.size}")
        sentences = newSentences
        currentIndex = startIndex.coerceIn(0, maxOf(0, sentences.size - 1))
        sentenceMappings = buildSentenceMappings(newSentences, paragraphs)
        _state.value = TtsState(
            totalSentences = sentences.size,
            currentSentenceIndex = currentIndex,
            highlightParagraphIndex = sentenceMappings.getOrElse(currentIndex) { null }?.paragraphIndex ?: -1,
            highlightStartOffset = sentenceMappings.getOrElse(currentIndex) { null }?.startOffset ?: -1,
            highlightEndOffset = sentenceMappings.getOrElse(currentIndex) { null }?.endOffset ?: -1
        )
    }

    fun getSentenceMappings(): List<SentenceMapping> = sentenceMappings

    private fun buildSentenceMappings(
        sentences: List<String>,
        paragraphs: List<String>
    ): List<SentenceMapping> {
        if (paragraphs.isEmpty()) {
            Log.w("TtsManager", "buildSentenceMappings: no paragraphs, returning empty")
            return emptyList()
        }

        val mappings = mutableListOf<SentenceMapping>()
        for ((sentenceIdx, sentence) in sentences.withIndex()) {
            val trimmedSentence = sentence.trim()
            if (trimmedSentence.isBlank()) continue

            // 在段落中查找该句子
            var found = false
            for ((paraIdx, paragraph) in paragraphs.withIndex()) {
                val paraStart = paragraph.indexOf(trimmedSentence)
                if (paraStart >= 0) {
                    mappings.add(SentenceMapping(
                        sentenceIndex = sentenceIdx,
                        paragraphIndex = paraIdx,
                        startOffset = paraStart,
                        endOffset = paraStart + trimmedSentence.length
                    ))
                    found = true
                    break
                }
            }
            if (!found && sentenceIdx < 5) {
                Log.w("TtsManager", "Sentence $sentenceIdx not found: '${trimmedSentence.take(50)}...'")
            }
        }
        Log.d("TtsManager", "Built ${mappings.size}/${sentences.size} sentence mappings")
        return mappings
    }

    fun play() {
        Log.d("TtsManager", "play() called, ttsReady=$ttsReady, sentences=${sentences.size}, currentIndex=$currentIndex")
        if (!ttsReady || sentences.isEmpty()) {
            Log.w("TtsManager", "play() aborted: ttsReady=$ttsReady, sentences=${sentences.size}")
            return
        }
        _state.value = _state.value.copy(isPlaying = true, isPaused = false)
        speakCurrent()
    }

    fun pause() {
        tts?.stop()
        _state.value = _state.value.copy(isPlaying = false, isPaused = true)
    }

    fun stop() {
        tts?.stop()
        stopTimer()
        cancelFallback()
        currentIndex = 0
        _state.value = TtsState(totalSentences = sentences.size)
    }

    fun nextSentence() {
        if (currentIndex < sentences.size - 1) {
            tts?.stop()
            currentIndex++
            onSentenceChanged?.invoke(currentIndex)
            updateState()
            if (_state.value.isPlaying) speakCurrent()
        }
    }

    fun previousSentence() {
        if (currentIndex > 0) {
            tts?.stop()
            currentIndex--
            onSentenceChanged?.invoke(currentIndex)
            updateState()
            if (_state.value.isPlaying) speakCurrent()
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speed = clamped)
    }

    /**
     * 根据文本内容切换到合适的 TTS locale
     * 如果 TTS 实例已被销毁，会自动触发重新初始化
     * @return true 表示 locale 已就绪，可以立即朗读
     */
    fun setLocaleForLanguage(text: String): Boolean {
        // 如果 TTS 被销毁了（如App进程重启），重新初始化
        if (tts == null) {
            val isChinese = text.any { it in '\u4e00'..'\u9fff' }
            pendingLocale = if (isChinese) Locale.SIMPLIFIED_CHINESE else Locale.US
            Log.w("TtsManager", "TTS is null, auto-reinitializing with pendingLocale=$pendingLocale")
            initializeTts()
            return false
        }

        val isChinese = text.any { it in '\u4e00'..'\u9fff' }
        val targetLocale = if (isChinese) Locale.SIMPLIFIED_CHINESE else Locale.US

        // 已经是目标 locale，无需切换
        val currentLocale = try { tts?.language } catch (e: Exception) { null }
        if (currentLocale != null && currentLocale.language == targetLocale.language) {
            pendingLocale = targetLocale
            return true
        }

        pendingLocale = targetLocale

        // 检查目标语言是否可用，直接用 setLanguage 切换（不销毁引擎）
        val result = tts?.isLanguageAvailable(targetLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (result >= TextToSpeech.LANG_AVAILABLE) {
            val setResult = tts?.setLanguage(targetLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
            if (setResult >= TextToSpeech.LANG_AVAILABLE) {
                consecutiveErrors.set(0)
                Log.d("TtsManager", "Locale switched to $targetLocale, setLanguage result=$setResult")
                return true
            }
            Log.w("TtsManager", "setLanguage returned $setResult for $targetLocale, engine may need reinit")
        }

        // 引擎不支持目标语言 → 记录错误，但保留当前引擎（用户可手动切书）
        Log.w("TtsManager", "Locale $targetLocale not available, keeping current engine")
        return false
    }

    private fun cancelFallback() {
        fallbackRunnable?.let { fallbackHandler?.removeCallbacks(it) }
        fallbackHandler = null
        fallbackRunnable = null
    }

    fun startTimer(minutes: Int) {
        stopTimer()
        timerHandler = Handler(Looper.getMainLooper())
        timerRunnable = Runnable {
            pause()
        }
        timerHandler?.postDelayed(timerRunnable!!, minutes * 60 * 1000L)
    }

    fun stopTimer() {
        timerRunnable?.let { timerHandler?.removeCallbacks(it) }
        timerHandler = null
        timerRunnable = null
    }

    private fun speakCurrent() {
        if (currentIndex >= sentences.size) {
            onChapterFinished?.invoke()
            _state.value = _state.value.copy(isPlaying = false)
            return
        }
        val sentence = sentences[currentIndex]
        Log.d("TtsManager", "speakCurrent: [$currentIndex/${sentences.size}] ${sentence.take(50)}...")
        tts?.setSpeechRate(_state.value.speed)
        val result = tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "sentence_$currentIndex")
        if (result != TextToSpeech.SUCCESS) {
            val errors = consecutiveErrors.incrementAndGet()
            Log.e("TtsManager", "speak returned $result for sentence $currentIndex, errors=$errors")
            if (errors >= maxConsecutiveErrors) {
                Log.e("TtsManager", "Too many speak failures ($errors), stopping TTS")
                _state.value = _state.value.copy(isPlaying = false)
                return
            }
            Handler(Looper.getMainLooper()).post { playNext() }
            return
        }
        updateState()

        // 兜底：如果 onDone 回调未触发，预估句子时长后自动下一句
        cancelFallback()
        val estimatedMs = ((sentence.length * 200L) / _state.value.speed.toDouble()).toLong().coerceIn(2000L, 30000L)
        fallbackHandler = Handler(Looper.getMainLooper())
        fallbackRunnable = Runnable {
            val errors = consecutiveErrors.incrementAndGet()
            Log.w("TtsManager", "Fallback: onDone not received for sentence $currentIndex, consecutiveErrors=$errors")
            if (errors >= maxConsecutiveErrors) {
                Log.e("TtsManager", "Too many fallback triggers ($errors), stopping TTS")
                _state.value = _state.value.copy(isPlaying = false)
            } else {
                playNext()
            }
        }
        fallbackHandler?.postDelayed(fallbackRunnable!!, estimatedMs)
    }

    private fun playNext() {
        cancelFallback()
        if (!_state.value.isPlaying) return
        currentIndex++
        if (currentIndex < sentences.size) {
            onSentenceChanged?.invoke(currentIndex)
            speakCurrent()
        } else {
            onChapterFinished?.invoke()
            _state.value = _state.value.copy(isPlaying = false)
        }
    }

    private fun updateState() {
        val mapping = sentenceMappings.find { it.sentenceIndex == currentIndex }
        _state.value = _state.value.copy(
            currentSentenceIndex = currentIndex,
            totalSentences = sentences.size,
            currentSentence = sentences.getOrElse(currentIndex) { "" },
            highlightParagraphIndex = mapping?.paragraphIndex ?: -1,
            highlightStartOffset = mapping?.startOffset ?: -1,
            highlightEndOffset = mapping?.endOffset ?: -1
        )
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        currentInitStatus = null
        currentEngineName = null
    }

    companion object {
        /**
         * 获取TTS设置页面的Intent
         */
        fun getTtsSettingsIntent(): Intent {
            return Intent("com.android.settings.TTS_SETTINGS").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        }
    }
}
