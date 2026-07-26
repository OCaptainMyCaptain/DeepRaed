package com.deepread.tts

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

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
    val allItemsIndex: Int,      // 在 allItems 中的索引
    val startOffset: Int,        // 段落内起始偏移
    val endOffset: Int           // 段落内结束偏移
)

class TtsManager(context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var sentences: List<String> = emptyList()
    private var currentIndex = 0
    private var timerHandler: Handler? = null
    private var timerRunnable: Runnable? = null
    private var fallbackHandler: Handler? = null
    private var fallbackRunnable: Runnable? = null
    private var sentenceMappings: List<SentenceMapping> = emptyList()

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    var onSentenceChanged: ((Int) -> Unit)? = null
    var onChapterFinished: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            Log.d("TtsManager", "TTS init status: $status, ready: $ttsReady")
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onDone(utteranceId: String?) {
                        Log.d("TtsManager", "Utterance done: $utteranceId")
                        // Ensure main thread
                        Handler(Looper.getMainLooper()).post { playNext() }
                    }
                    override fun onError(utteranceId: String?) {
                        Log.e("TtsManager", "Utterance error: $utteranceId")
                        Handler(Looper.getMainLooper()).post { playNext() }
                    }
                    override fun onStart(utteranceId: String?) {
                        Log.d("TtsManager", "Utterance start: $utteranceId")
                    }
                })
            }
        }
    }

    /**
     * @param newSentences TTS 句子列表
     * @param startIndex 起始句子索引
     * @param paragraphs 段落文本列表（按 \n\n 分割），用于建立句子→段落映射
     * @param allItemsOffset allItems 中第一个段落的偏移量（跳过章节标题）
     */
    fun loadSentences(
        newSentences: List<String>,
        startIndex: Int = 0,
        paragraphs: List<String> = emptyList(),
        allItemsOffset: Int = 0
    ) {
        Log.d("TtsManager", "loadSentences: ${newSentences.size} sentences, startIndex=$startIndex, paragraphs=${paragraphs.size}")
        sentences = newSentences
        currentIndex = startIndex.coerceIn(0, maxOf(0, sentences.size - 1))
        sentenceMappings = buildSentenceMappings(newSentences, paragraphs, allItemsOffset)
        _state.value = TtsState(
            totalSentences = sentences.size,
            currentSentenceIndex = currentIndex,
            highlightParagraphIndex = sentenceMappings.getOrElse(currentIndex) { null }?.allItemsIndex ?: -1,
            highlightStartOffset = sentenceMappings.getOrElse(currentIndex) { null }?.startOffset ?: -1,
            highlightEndOffset = sentenceMappings.getOrElse(currentIndex) { null }?.endOffset ?: -1
        )
    }

    private fun buildSentenceMappings(
        sentences: List<String>,
        paragraphs: List<String>,
        allItemsOffset: Int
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
                        allItemsIndex = allItemsOffset + paraIdx,
                        startOffset = paraStart,
                        endOffset = paraStart + trimmedSentence.length
                    ))
                    found = true
                    break
                }
            }
            if (!found && sentenceIdx < 5) {
                Log.w("TtsManager", "Sentence $sentenceIdx not found in any paragraph: '${trimmedSentence.take(50)}...'")
            }
        }
        Log.d("TtsManager", "Built ${mappings.size}/${sentences.size} sentence mappings, offset=$allItemsOffset")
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
        tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "sentence_$currentIndex")
        updateState()

        // 兜底：如果 onDone 回调未触发，预估句子时长后自动下一局
        cancelFallback()
        val estimatedMs = ((sentence.length * 200L) / _state.value.speed.toDouble()).toLong().coerceIn(2000L, 30000L)
        fallbackHandler = Handler(Looper.getMainLooper())
        fallbackRunnable = Runnable {
            Log.d("TtsManager", "Fallback: onDone not received, forcing next sentence")
            playNext()
        }
        fallbackHandler?.postDelayed(fallbackRunnable!!, estimatedMs)
    }

    private fun cancelFallback() {
        fallbackRunnable?.let { fallbackHandler?.removeCallbacks(it) }
        fallbackHandler = null
        fallbackRunnable = null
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
            highlightParagraphIndex = mapping?.allItemsIndex ?: -1,
            highlightStartOffset = mapping?.startOffset ?: -1,
            highlightEndOffset = mapping?.endOffset ?: -1
        )
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
