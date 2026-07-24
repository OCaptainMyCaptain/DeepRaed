package com.deepread.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.deepread.data.db.dao.ChapterDao
import com.deepread.data.db.dao.ReadingProgressDao
import com.deepread.data.db.entity.Book
import com.deepread.data.db.entity.Chapter
import com.deepread.data.db.entity.ReadingProgress
import com.deepread.domain.repository.BookRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
    private val readingProgressDao: ReadingProgressDao
) : AndroidViewModel(application) {

    private val bookId: Long = savedStateHandle["bookId"] ?: 0L

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var isNavigating = false

    init {
        loadBook()
    }

    private fun loadBook() {
        viewModelScope.launch {
            val book = bookRepository.getBookById(bookId) ?: return@launch
            val chapters = bookRepository.loadChapters(bookId)
            val progress = readingProgressDao.getProgress(bookId)

            val chapterIdx = progress?.chapterIndex ?: 0
            val paraIdx = progress?.paragraphIndex ?: 0
            val offset = progress?.charOffset ?: 0

            _uiState.value = ReaderUiState(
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

    // 只更新当前可见章节，不改变恢复目标
    fun updateCurrentChapter(index: Int) {
        if (index != _uiState.value.currentChapterIndex) {
            _uiState.value = _uiState.value.copy(currentChapterIndex = index)
            // 注意：不修改 restoreChapterIndex / restoreParagraphIndex / restoreScrollOffset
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
        _uiState.value = _uiState.value.copy(isTtsPlaying = !_uiState.value.isTtsPlaying)
    }
}

data class ReaderUiState(
    val book: Book? = null,
    val chapters: List<Chapter> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentChapter: Chapter? = null,
    val restoreChapterIndex: Int = 0,   // 恢复目标章节（只在 loadBook/loadChapter 时设置）
    val restoreParagraphIndex: Int = 0,
    val restoreScrollOffset: Int = 0,
    val isLoading: Boolean = true,
    val isDrawerOpen: Boolean = false,
    val isTtsPlaying: Boolean = false
)
