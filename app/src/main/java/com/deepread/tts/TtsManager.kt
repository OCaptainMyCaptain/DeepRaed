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
    val currentSentence: String = ""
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

    fun loadSentences(newSentences: List<String>, startIndex: Int = 0) {
        Log.d("TtsManager", "loadSentences: ${newSentences.size} sentences, startIndex=$startIndex")
        sentences = newSentences
        currentIndex = startIndex.coerceIn(0, maxOf(0, sentences.size - 1))
        _state.value = TtsState(totalSentences = sentences.size, currentSentenceIndex = currentIndex)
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
        _state.value = _state.value.copy(
            currentSentenceIndex = currentIndex,
            totalSentences = sentences.size,
            currentSentence = sentences.getOrElse(currentIndex) { "" }
        )
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
