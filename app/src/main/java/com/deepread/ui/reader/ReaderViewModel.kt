package com.deepread.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.deepread.data.DisplaySettings
import com.deepread.data.DisplaySettingsRepository
import com.deepread.data.FontFamily
import com.deepread.data.ThemeMode
import com.deepread.data.db.dao.ChapterDao
import com.deepread.data.db.dao.ReadingProgressDao
import com.deepread.data.db.entity.Book
import com.deepread.data.db.entity.Chapter
import com.deepread.data.db.entity.ReadingProgress
import com.deepread.domain.repository.BookRepository
import com.deepread.tts.TtsManager
import com.deepread.tts.TtsState
import com.deepread.util.SentenceSplitter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReaderViewModel @Inject constructor(
    application: Application,
    savedStateHandle: SavedStateHandle,
    private val bookRepository: BookRepository,
    private val chapterDao: ChapterDao,
    private val readingProgressDao: ReadingProgressDao,
    private val displaySettingsRepository: DisplaySettingsRepository,
    private val ttsManager: TtsManager
) : AndroidViewModel(application) {

    private val bookId: Long = savedStateHandle["bookId"] ?: 0L

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val ttsState: StateFlow<TtsState> = ttsManager.state

    // 自动滚动目标
    private val _scrollToItem = MutableStateFlow<Int?>(null)
    val scrollToItem: StateFlow<Int?> = _scrollToItem.asStateFlow()

    private var isNavigating = false

    init {
        loadBook()
        collectDisplaySettings()
        ttsManager.onChapterFinished = { loadNextChapterForTts() }
        // 监听句子变化，触发自动滚动（只在句子索引真正变化时）
        var lastSentenceIndex = -1
        viewModelScope.launch {
            ttsManager.state.collect { state ->
                if (state.isPlaying && state.highlightParagraphIndex >= 0 && state.currentSentenceIndex != lastSentenceIndex) {
                    lastSentenceIndex = state.currentSentenceIndex
                    _scrollToItem.value = state.highlightParagraphIndex
                }
            }
        }
    }

    private fun loadBook() {
        viewModelScope.launch {
            val book = bookRepository.getBookById(bookId) ?: return@launch
            val chapters = bookRepository.loadChapters(bookId)
            val progress = readingProgressDao.getProgress(bookId)

            val chapterIdx = progress?.chapterIndex ?: 0
            val paraIdx = progress?.paragraphIndex ?: 0
            val offset = progress?.charOffset ?: 0

            _uiState.value = _uiState.value.copy(
                book = book,
                chapters = chapters,
                currentChapterIndex = chapterIdx,
                currentChapter = chapters.getOrNull(chapterIdx),
                restoreChapterIndex = chapterIdx,
                restoreParagraphIndex = paraIdx,
                restoreScrollOffset = offset,
                isLoading = false
            )

            bookRepository.updateBook(book.copy(lastReadTime = System.currentTimeMillis()))
        }
    }

    private fun collectDisplaySettings() {
        viewModelScope.launch {
            displaySettingsRepository.settings.collect { settings ->
                _uiState.value = _uiState.value.copy(displaySettings = settings)
            }
        }
    }

    fun updateFontSize(size: Int) {
        viewModelScope.launch { displaySettingsRepository.updateFontSize(size) }
    }

    fun updateLineSpacing(spacing: Float) {
        viewModelScope.launch { displaySettingsRepository.updateLineSpacing(spacing) }
    }

    fun updateFontFamily(family: FontFamily) {
        viewModelScope.launch { displaySettingsRepository.updateFontFamily(family) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { displaySettingsRepository.updateThemeMode(mode) }
    }

    fun updateBrightness(value: Float) {
        viewModelScope.launch { displaySettingsRepository.updateBrightness(value) }
    }

    fun toggleDisplaySettings() {
        _uiState.value = _uiState.value.copy(showDisplaySettings = !_uiState.value.showDisplaySettings)
    }

    fun loadChapter(index: Int) {
        if (isNavigating) return
        val chapters = _uiState.value.chapters
        val chapter = chapters.getOrNull(index) ?: return
        isNavigating = true
        _uiState.value = _uiState.value.copy(
            currentChapterIndex = index,
            currentChapter = chapter,
            restoreChapterIndex = index,
            restoreParagraphIndex = 0,
            restoreScrollOffset = 0
        )
        saveProgress(index, 0, 0)
        isNavigating = false
    }

    fun updateCurrentChapter(index: Int) {
        if (index != _uiState.value.currentChapterIndex) {
            _uiState.value = _uiState.value.copy(currentChapterIndex = index)
        }
    }

    fun saveProgress(chapterIndex: Int, paragraphIndex: Int, scrollOffset: Int) {
        viewModelScope.launch {
            readingProgressDao.upsert(
                ReadingProgress(
                    bookId = bookId,
                    chapterIndex = chapterIndex,
                    paragraphIndex = paragraphIndex,
                    charOffset = scrollOffset
                )
            )
        }
    }

    fun loadNextChapter() {
        if (isNavigating) return
        val state = _uiState.value
        val nextIndex = state.currentChapterIndex + 1
        if (nextIndex < state.chapters.size) {
            isNavigating = true
            _uiState.value = state.copy(currentChapterIndex = nextIndex)
            saveProgress(nextIndex, 0, 0)
            isNavigating = false
        }
    }

    fun loadPreviousChapter() {
        if (isNavigating) return
        val state = _uiState.value
        val prevIndex = state.currentChapterIndex - 1
        if (prevIndex >= 0) {
            isNavigating = true
            _uiState.value = state.copy(currentChapterIndex = prevIndex)
            saveProgress(prevIndex, 0, 0)
            isNavigating = false
        }
    }

    fun openDrawer() {
        _uiState.value = _uiState.value.copy(isDrawerOpen = true)
    }

    fun closeDrawer() {
        _uiState.value = _uiState.value.copy(isDrawerOpen = false)
    }

    fun toggleTts() {
        val state = ttsManager.state.value
        if (state.isPlaying) {
            ttsManager.pause()
        } else {
            // 如果没有加载句子，先加载当前章节（从当前屏幕位置开始）
            if (state.totalSentences == 0) {
                val startPara = uiState.value.restoreParagraphIndex
                loadTtsForCurrentChapter(startPara)
            }
            // 检查是否成功加载了句子
            val newState = ttsManager.state.value
            if (newState.totalSentences > 0) {
                ttsManager.play()
            }
        }
    }

    fun stopTts() {
        ttsManager.stop()
    }

    fun ttsNext() {
        ttsManager.nextSentence()
    }

    fun ttsPrevious() {
        ttsManager.previousSentence()
    }

    fun setTtsSpeed(speed: Float) {
        ttsManager.setSpeed(speed)
    }

    fun setTtsTimer(minutes: Int) {
        ttsManager.startTimer(minutes)
    }

    private fun loadTtsForCurrentChapter(startFromParagraph: Int = 0) {
        val chapter = _uiState.value.currentChapter
        if (chapter == null) {
            android.util.Log.w("ReaderVM", "loadTts: currentChapter is null")
            return
        }
        val content = chapter.content
        if (content == null) {
            android.util.Log.w("ReaderVM", "loadTts: chapter content is null")
            return
        }
        val sentences = SentenceSplitter.split(content)
        // 按 \n\n 分割段落，用于建立句子→段落映射
        val paragraphs = content.split(Regex("\n{2,}")).filter { it.isNotBlank() }
        // 计算 allItems 中当前章节内容的起始偏移量
        // 遍历之前的章节，累加 header(1) + contentItems 数量
        var allItemsOffset = 0
        for (i in 0 until _uiState.value.currentChapterIndex) {
            val prevChapter = _uiState.value.chapters.getOrNull(i)
            if (prevChapter?.content != null) {
                val prevParagraphs = prevChapter.content.split(Regex("\n{2,}")).filter { it.isNotBlank() }
                allItemsOffset += 1 + prevParagraphs.size  // header + paragraphs
            } else {
                allItemsOffset += 1  // just header
            }
        }
        allItemsOffset += 1  // 当前章节的 header
        // 估算从当前段落对应的句子开始
        val totalParagraphs = paragraphs.size
        val startIndex = if (totalParagraphs > 0) {
            ((startFromParagraph.toFloat() / totalParagraphs) * sentences.size).toInt()
                .coerceIn(0, maxOf(0, sentences.size - 1))
        } else 0
        android.util.Log.d("ReaderVM", "loadTts: ${sentences.size} sentences, startFrom=$startIndex, paragraphs=$totalParagraphs, allItemsOffset=$allItemsOffset")
        ttsManager.loadSentences(sentences, startIndex, paragraphs, allItemsOffset)
    }

    private fun loadNextChapterForTts() {
        val nextIndex = _uiState.value.currentChapterIndex + 1
        if (nextIndex < _uiState.value.chapters.size) {
            loadChapter(nextIndex)
            viewModelScope.launch {
                delay(500)
                loadTtsForCurrentChapter()
                ttsManager.play()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.shutdown()
    }
}

data class ReaderUiState(
    val book: Book? = null,
    val chapters: List<Chapter> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentChapter: Chapter? = null,
    val restoreChapterIndex: Int = 0,
    val restoreParagraphIndex: Int = 0,
    val restoreScrollOffset: Int = 0,
    val isLoading: Boolean = true,
    val isDrawerOpen: Boolean = false,
    val displaySettings: DisplaySettings = DisplaySettings(),
    val showDisplaySettings: Boolean = false
)
