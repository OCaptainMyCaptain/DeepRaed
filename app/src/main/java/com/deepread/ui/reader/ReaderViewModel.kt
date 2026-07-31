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
import com.deepread.data.db.dao.BookmarkDao
import com.deepread.data.db.dao.HighlightDao
import com.deepread.data.db.dao.NoteDao
import com.deepread.data.db.dao.ReadingProgressDao
import com.deepread.data.db.entity.Book
import com.deepread.data.db.entity.Bookmark
import com.deepread.data.db.entity.Chapter
import com.deepread.data.db.entity.Highlight
import com.deepread.data.db.entity.Note
import com.deepread.data.db.entity.ReadingProgress
import com.deepread.domain.repository.BookRepository
import com.deepread.data.repository.ReadingDurationRepository
import com.deepread.tts.TtsManager
import com.deepread.tts.TtsState
import com.deepread.util.IdleDetector
import com.deepread.util.ReadingTimer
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
    private val bookmarkDao: BookmarkDao,
    private val noteDao: NoteDao,
    private val highlightDao: HighlightDao,
    private val readingProgressDao: ReadingProgressDao,
    private val displaySettingsRepository: DisplaySettingsRepository,
    private val ttsManager: TtsManager,
    private val readingTimer: ReadingTimer,
    private val idleDetector: IdleDetector,
    private val readingDurationRepository: ReadingDurationRepository
) : AndroidViewModel(application) {

    private val bookId: Long = savedStateHandle["bookId"] ?: 0L

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val ttsState: StateFlow<TtsState> = ttsManager.state

    // 自动滚动目标
    private val _scrollToItem = MutableStateFlow<Int?>(null)
    val scrollToItem: StateFlow<Int?> = _scrollToItem.asStateFlow()

    // 当前滚动位置（供 TTS 使用，独立于 restoreParagraphIndex）
    private var _currentScrollParagraphIndex: Int = 0

    private var isNavigating = false
    private var _lastTtsChapterIndex: Int = -1

    init {
        loadBook()
        collectDisplaySettings()
        ttsManager.onChapterFinished = { loadNextChapterForTts() }

        // 监听TTS初始化状态
        ttsManager.setOnInitStatusListener { status, engineName ->
            val errorMessage = when (status) {
                com.deepread.tts.TtsInitStatus.SUCCESS -> null
                com.deepread.tts.TtsInitStatus.NO_ENGINE -> "没有可用的TTS引擎，请安装Google TTS"
                com.deepread.tts.TtsInitStatus.NO_ENGLISH_SUPPORT -> "当前TTS引擎缺少语音数据，请在系统设置中安装中/英文语音包"
                com.deepread.tts.TtsInitStatus.INIT_ERROR -> "TTS初始化失败"
            }
            _uiState.value = _uiState.value.copy(ttsErrorMessage = errorMessage)
        }

        // 监听句子变化，触发自动滚动（只在句子索引真正变化时）
        var lastSentenceIndex = -1
        viewModelScope.launch {
            ttsManager.state.collect { state ->
                if (state.isPlaying && state.highlightParagraphIndex >= 0 && state.currentSentenceIndex != lastSentenceIndex) {
                    lastSentenceIndex = state.currentSentenceIndex
                    _scrollToItem.value = state.highlightParagraphIndex
                }
                if (!state.isPlaying) {
                    lastSentenceIndex = -1
                    _scrollToItem.value = null
                }
                // TTS播放时暂停闲置检测，TTS停止时恢复
                if (state.isPlaying) {
                    idleDetector.pause()
                    readingTimer.start() // 确保TTS播放时时长计时器运行
                } else {
                    idleDetector.resume()
                }
            }
        }

        // 初始化计时器，暂停时自动保存时长
        readingTimer.setOnPauseSaveListener { elapsedSeconds ->
            if (elapsedSeconds > 0) {
                viewModelScope.launch {
                    readingDurationRepository.addDuration(bookId, elapsedSeconds)
                }
            }
        }

        // 初始化闲置检测
        idleDetector.setOnIdleListener {
            readingTimer.pause()
        }

        // 启动计时器和闲置检测
        readingTimer.start()
        idleDetector.start()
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
            loadHighlights()
            loadNotes()  // 预加载笔记，保证点击划线编辑时能命中已关联笔记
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
        _scrollToItem.value = null
        isNavigating = false
    }

    fun updateCurrentChapter(index: Int) {
        if (index != _uiState.value.currentChapterIndex) {
            val chapter = _uiState.value.chapters.getOrNull(index)
            _uiState.value = _uiState.value.copy(
                currentChapterIndex = index,
                currentChapter = chapter
            )
        }
    }

    fun saveProgress(chapterIndex: Int, paragraphIndex: Int, scrollOffset: Int) {
        // 更新当前滚动位置（供 TTS 使用）
        _currentScrollParagraphIndex = paragraphIndex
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

    // 书签功能
    fun toggleBookmarkList() {
        val show = !_uiState.value.showBookmarkList
        _uiState.value = _uiState.value.copy(showBookmarkList = show)
        if (show) loadBookmarks()
    }

    fun closeBookmarkList() {
        _uiState.value = _uiState.value.copy(showBookmarkList = false)
    }

    private var bookmarksJob: kotlinx.coroutines.Job? = null
    private fun loadBookmarks() {
        bookmarksJob?.cancel()
        bookmarksJob = viewModelScope.launch {
            bookmarkDao.getBookmarksByBookId(bookId).collect { bookmarks ->
                _uiState.value = _uiState.value.copy(bookmarks = bookmarks)
            }
        }
    }

    fun addBookmark() {
        val state = _uiState.value
        val chapterIndex = state.currentChapterIndex
        val paragraphIndex = _currentScrollParagraphIndex
        val charOffset = 0
        viewModelScope.launch {
            bookmarkDao.insert(
                Bookmark(
                    bookId = bookId,
                    chapterIndex = chapterIndex,
                    paragraphIndex = paragraphIndex,
                    charOffset = charOffset
                )
            )
            // 如果书签列表已打开，刷新
            if (state.showBookmarkList) loadBookmarks()
        }
    }

    fun deleteBookmark(bookmark: Bookmark) {
        viewModelScope.launch {
            bookmarkDao.delete(bookmark)
        }
    }

    fun jumpToBookmark(bookmark: Bookmark) {
        val chapter = _uiState.value.chapters.getOrNull(bookmark.chapterIndex) ?: return
        _uiState.value = _uiState.value.copy(
            currentChapterIndex = bookmark.chapterIndex,
            currentChapter = chapter,
            restoreChapterIndex = bookmark.chapterIndex,
            restoreParagraphIndex = bookmark.paragraphIndex,
            restoreScrollOffset = bookmark.charOffset,
            showBookmarkList = false
        )
        saveProgress(bookmark.chapterIndex, bookmark.paragraphIndex, bookmark.charOffset)
    }

    fun toggleTts() {
        val state = ttsManager.state.value
        if (state.isPlaying) {
            ttsManager.pause()
        } else {
            // 检查TTS是否就绪
            if (!ttsManager.isReady()) {
                showTtsError()
                return
            }
            // 每次开始朗读都重新加载，从当前滚动位置开始
            val currentChapterIdx = uiState.value.currentChapterIndex
            _lastTtsChapterIndex = currentChapterIdx
            loadTtsForCurrentChapter(_currentScrollParagraphIndex)
            // 检查是否成功加载了句子
            val newState = ttsManager.state.value
            if (newState.totalSentences > 0) {
                ttsManager.play()
            }
        }
    }

    fun stopTts() {
        ttsManager.stop()
        _scrollToItem.value = null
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

    fun clearTtsError() {
        _uiState.value = _uiState.value.copy(ttsErrorMessage = null)
    }

    fun showTtsError() {
        val errorMessage = _uiState.value.ttsErrorMessage ?: "TTS引擎未就绪，请在设置中配置TTS"
        _uiState.value = _uiState.value.copy(ttsErrorMessage = errorMessage)
    }

    fun onTouchEvent(event: android.view.MotionEvent) {
        idleDetector.onTouchEvent(event)
    }

    fun onResume() {
        readingTimer.start()
        idleDetector.resume()
    }

    fun onPause() {
        readingTimer.pause()  // pause 时会自动保存时长
        idleDetector.pause()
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
        
        android.util.Log.d("ReaderVM", "loadTts: content length=${content.length}, first 100 chars=${content.take(100)}")

        val localeOk = ttsManager.setLocaleForLanguage(content)
        if (!localeOk) {
            android.util.Log.w("ReaderVM", "loadTts: locale switch failed, TTS reinitializing in background")
            // 引擎正在后台重建，句子的加载仍然完成以便重建后立即可用
        }
        val sentences = SentenceSplitter.split(content)
        // 按 \n\n 分割段落，用于建立句子→段落映射
        val paragraphs = content.split(Regex("\n{2,}")).filter { it.isNotBlank() }

        android.util.Log.d("ReaderVM", "loadTts: sentences=${sentences.size}, paragraphs=${paragraphs.size}")

        // 通过映射找到当前段落对应的句子起始索引
        val startIndex = if (startFromParagraph > 0) {
            // 找到第一个属于 startFromParagraph 或之后段落的句子
            val tempMappings = buildSentenceMappings(sentences, paragraphs)
            val firstMatching = tempMappings.indexOfFirst { it.paragraphIndex >= startFromParagraph }
            if (firstMatching >= 0) firstMatching else 0
        } else 0

        android.util.Log.d("ReaderVM", "loadTts: startIndex=$startIndex (paragraph $startFromParagraph)")
        ttsManager.loadSentences(sentences, startIndex, paragraphs)
    }
    
    private fun buildSentenceMappings(sentences: List<String>, paragraphs: List<String>): List<com.deepread.tts.SentenceMapping> {
        val mappings = mutableListOf<com.deepread.tts.SentenceMapping>()
        for ((sentenceIdx, sentence) in sentences.withIndex()) {
            val trimmedSentence = sentence.trim()
            if (trimmedSentence.isBlank()) continue
            for ((paraIdx, paragraph) in paragraphs.withIndex()) {
                val paraStart = paragraph.indexOf(trimmedSentence)
                if (paraStart >= 0) {
                    mappings.add(com.deepread.tts.SentenceMapping(
                        sentenceIndex = sentenceIdx,
                        paragraphIndex = paraIdx,
                        startOffset = paraStart,
                        endOffset = paraStart + trimmedSentence.length
                    ))
                    break
                }
            }
        }
        return mappings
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

    // 笔记功能
    fun showNoteDialog(selectedText: String) {
        _uiState.value = _uiState.value.copy(
            showNoteDialog = true,
            noteSelectedText = selectedText
        )
    }

    fun closeNoteDialog() {
        _uiState.value = _uiState.value.copy(
            showNoteDialog = false,
            noteSelectedText = "",
            editingNote = null
        )
    }

    fun saveNote(noteContent: String) {
        val state = _uiState.value
        if (state.noteSelectedText.isBlank()) return
        viewModelScope.launch {
            val noteId = noteDao.insert(
                Note(
                    bookId = bookId,
                    chapterIndex = state.currentChapterIndex,
                    paragraphIndex = _currentScrollParagraphIndex,
                    charOffset = 0,
                    selectedText = state.noteSelectedText,
                    noteContent = noteContent
                )
            )
            // 笔记保存后自动添加绿色划线
            addHighlightForNote(state.noteSelectedText, noteId)
            closeNoteDialog()
        }
    }

    fun toggleNoteList() {
        val show = !_uiState.value.showNoteList
        _uiState.value = _uiState.value.copy(showNoteList = show)
        if (show) loadNotes()
    }

    fun closeNoteList() {
        _uiState.value = _uiState.value.copy(showNoteList = false)
    }

    private var notesJob: kotlinx.coroutines.Job? = null
    private fun loadNotes() {
        notesJob?.cancel()
        notesJob = viewModelScope.launch {
            noteDao.getNotesByBookId(bookId).collect { notes ->
                _uiState.value = _uiState.value.copy(notes = notes)
            }
        }
    }

    fun deleteNote(note: Note) {
        viewModelScope.launch {
            noteDao.delete(note)
            // 删除关联的划线
            highlightDao.deleteByNoteId(note.id)
            loadHighlights()
        }
    }

    fun editNote(note: Note) {
        _uiState.value = _uiState.value.copy(
            showNoteDialog = true,
            noteSelectedText = note.selectedText,
            editingNote = note
        )
    }

    fun updateNote(noteContent: String) {
        val note = _uiState.value.editingNote ?: return
        viewModelScope.launch {
            noteDao.update(note.copy(noteContent = noteContent, updateTime = System.currentTimeMillis()))
            closeNoteDialog()
        }
    }

    fun jumpToNote(note: Note) {
        val chapter = _uiState.value.chapters.getOrNull(note.chapterIndex) ?: return
        _uiState.value = _uiState.value.copy(
            currentChapterIndex = note.chapterIndex,
            currentChapter = chapter,
            restoreChapterIndex = note.chapterIndex,
            restoreParagraphIndex = note.paragraphIndex,
            restoreScrollOffset = note.charOffset,
            showNoteList = false
        )
        saveProgress(note.chapterIndex, note.paragraphIndex, note.charOffset)
    }

    // 划线功能
    fun addHighlight(selectedText: String, color: String = "red") {
        val state = _uiState.value
        val chapterContent = state.currentChapter?.content ?: return
        // 空白归一化后再匹配：MOBI 经 cleanHtml 后换行/空格与选中文本可能不一致
        val normSel = selectedText.replace(Regex("\\s+"), " ").trim()
        if (normSel.isEmpty()) return
        val paragraphs = chapterContent.split(Regex("\n{2,}")).filter { it.isNotBlank() }
        val paragraphIndex = paragraphs.indexOfFirst { it.replace(Regex("\\s+"), " ").contains(normSel) }
        if (paragraphIndex < 0) {
            android.util.Log.w("ReaderVM", "addHighlight: text not found in any paragraph: '${selectedText.take(30)}'")
            return
        }

        val paragraph = paragraphs[paragraphIndex]
        val startOffset = paragraph.indexOf(selectedText).takeIf { it >= 0 }
            ?: paragraph.replace(Regex("\\s+"), " ").indexOf(normSel)
        if (startOffset < 0) return

        android.util.Log.d("ReaderVM", "addHighlight: text='$selectedText', para=$paragraphIndex, start=$startOffset, end=${startOffset + selectedText.length}")
        viewModelScope.launch {
            highlightDao.insert(
                Highlight(
                    bookId = bookId,
                    chapterIndex = state.currentChapterIndex,
                    paragraphIndex = paragraphIndex,
                    startOffset = startOffset,
                    endOffset = startOffset + selectedText.length,
                    selectedText = selectedText,
                    color = color
                )
            )
            loadHighlights()
        }
    }

    fun addHighlightForNote(selectedText: String, noteId: Long) {
        val state = _uiState.value
        val chapterContent = state.currentChapter?.content ?: return
        val normSel = selectedText.replace(Regex("\\s+"), " ").trim()
        if (normSel.isEmpty()) return
        val paragraphs = chapterContent.split(Regex("\n{2,}")).filter { it.isNotBlank() }
        val paragraphIndex = paragraphs.indexOfFirst { it.replace(Regex("\\s+"), " ").contains(normSel) }
        if (paragraphIndex < 0) return

        val paragraph = paragraphs[paragraphIndex]
        val startOffset = paragraph.indexOf(selectedText).takeIf { it >= 0 }
            ?: paragraph.replace(Regex("\\s+"), " ").indexOf(normSel)
        if (startOffset < 0) return

        viewModelScope.launch {
            // 先查找已有的无关联笔记的划线
            val existingHighlight = highlightDao.findHighlightWithoutNote(
                bookId, state.currentChapterIndex, selectedText
            )
            if (existingHighlight != null) {
                // 更新已有划线的 noteId
                highlightDao.update(existingHighlight.copy(
                    noteId = noteId,
                    color = "green"
                ))
            } else {
                // 创建新划线
                highlightDao.insert(
                    Highlight(
                        bookId = bookId,
                        chapterIndex = state.currentChapterIndex,
                        paragraphIndex = paragraphIndex,
                        startOffset = startOffset,
                        endOffset = startOffset + selectedText.length,
                        selectedText = selectedText,
                        color = "green",
                        noteId = noteId
                    )
                )
            }
            loadHighlights()
        }
    }

    fun deleteHighlight(highlight: Highlight) {
        viewModelScope.launch {
            highlightDao.delete(highlight)
            loadHighlights()
        }
    }

    fun jumpToHighlight(highlight: Highlight) {
        val chapter = _uiState.value.chapters.getOrNull(highlight.chapterIndex) ?: return
        _uiState.value = _uiState.value.copy(
            currentChapterIndex = highlight.chapterIndex,
            currentChapter = chapter,
            restoreChapterIndex = highlight.chapterIndex,
            restoreParagraphIndex = highlight.paragraphIndex,
            restoreScrollOffset = 0,
            showNoteList = false
        )
        saveProgress(highlight.chapterIndex, highlight.paragraphIndex, 0)
    }

    private var highlightsJob: kotlinx.coroutines.Job? = null
    fun loadHighlights() {
        highlightsJob?.cancel()
        highlightsJob = viewModelScope.launch {
            highlightDao.getHighlightsByBookId(bookId).collect { highlights ->
                _uiState.value = _uiState.value.copy(highlights = highlights)
            }
        }
    }

    fun getHighlightsForParagraph(chapterIndex: Int, paragraphIndex: Int): List<Highlight> {
        return _uiState.value.highlights.filter {
            it.chapterIndex == chapterIndex && it.paragraphIndex == paragraphIndex
        }
    }

    override fun onCleared() {
        super.onCleared()
        readingTimer.pause()  // pause时会自动保存时长
        idleDetector.stop()
        // 不销毁TTS引擎，只停止播放并清理回调，避免切书后引擎无法恢复
        ttsManager.stop()
        ttsManager.onChapterFinished = null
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
    val shouldRestoreScroll: Boolean = false,  // 是否需要恢复滚动位置
    val isLoading: Boolean = true,
    val isDrawerOpen: Boolean = false,
    val displaySettings: DisplaySettings = DisplaySettings(),
    val showDisplaySettings: Boolean = false,
    val showBookmarkList: Boolean = false,
    val bookmarks: List<Bookmark> = emptyList(),
    val showNoteDialog: Boolean = false,
    val noteSelectedText: String = "",
    val editingNote: Note? = null,  // 非null表示编辑模式
    val notes: List<Note> = emptyList(),
    val showNoteList: Boolean = false,
    val highlights: List<Highlight> = emptyList(),
    val ttsErrorMessage: String? = null
)
