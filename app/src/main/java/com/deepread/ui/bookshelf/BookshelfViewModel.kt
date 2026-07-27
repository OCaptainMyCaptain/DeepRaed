package com.deepread.ui.bookshelf

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deepread.data.db.entity.Book
import com.deepread.data.repository.ReadingDurationRepository
import com.deepread.domain.repository.BookRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BookshelfViewModel @Inject constructor(
    application: Application,
    private val bookRepository: BookRepository,
    private val readingDurationRepository: ReadingDurationRepository
) : AndroidViewModel(application) {

    val books: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    private val _todayDuration = MutableStateFlow(0)
    val todayDuration: StateFlow<Int> = _todayDuration.asStateFlow()

    init {
        loadTodayDuration()
    }

    private fun loadTodayDuration() {
        viewModelScope.launch {
            _todayDuration.value = readingDurationRepository.getTodayTotalDuration()
        }
    }

    fun refreshTodayDuration() {
        loadTodayDuration()
    }

    fun importBook(uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportState.Loading
            val result = bookRepository.importBook(uri, getApplication())
            result.fold(
                onSuccess = { book ->
                    _importState.value = ImportState.Success(book)
                },
                onFailure = { error ->
                    _importState.value = ImportState.Error(error.message ?: "导入失败")
                }
            )
        }
    }

    fun deleteBook(book: Book) {
        viewModelScope.launch {
            bookRepository.deleteBook(book)
        }
    }

    fun resetImportState() {
        _importState.value = ImportState.Idle
    }
}

sealed class ImportState {
    data object Idle : ImportState()
    data object Loading : ImportState()
    data class Success(val book: Book) : ImportState()
    data class Error(val message: String) : ImportState()
}
