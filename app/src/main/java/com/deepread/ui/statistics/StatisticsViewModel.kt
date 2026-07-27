package com.deepread.ui.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepread.data.repository.BookDuration
import com.deepread.data.repository.DailyStat
import com.deepread.data.repository.MonthlyStat
import com.deepread.data.repository.ReadingDurationRepository
import com.deepread.data.repository.YearlyStat
import com.deepread.data.db.dao.NoteDao
import com.deepread.domain.repository.BookRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val readingDurationRepository: ReadingDurationRepository,
    private val bookRepository: BookRepository,
    private val noteDao: NoteDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatisticsUiState())
    val uiState: StateFlow<StatisticsUiState> = _uiState.asStateFlow()

    init {
        loadStatistics()
    }

    fun loadStatistics() {
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isLoading = true)

                val todayDuration = readingDurationRepository.getTodayTotalDuration()
                val consecutiveDays = readingDurationRepository.getConsecutiveDays()
                val weeklyStats = readingDurationRepository.getWeeklyStats()
                val monthlyStats = readingDurationRepository.getMonthlyStats()
                val yearlyStats = readingDurationRepository.getYearlyStats()
                val totalYearlyStats = readingDurationRepository.getTotalYearlyStats()
                val bookDurations = readingDurationRepository.getAllBookDurations()

                // 统计信息
                val readBookCount = readingDurationRepository.getReadBookCount()
                val readDayCount = readingDurationRepository.getReadDayCount()
                val totalDuration = readingDurationRepository.getTotalDuration()
                val noteCount = noteDao.getNoteCount()

                // 获取书籍信息
                val books = bookRepository.getAllBooksList()
                val bookMap = books.associateBy { it.id }

                val bookStats = bookDurations.map { bookDuration ->
                    BookStat(
                        bookId = bookDuration.bookId,
                        bookTitle = bookMap[bookDuration.bookId]?.title ?: "未知书籍",
                        durationSeconds = bookDuration.durationSeconds
                    )
                }.sortedByDescending { it.durationSeconds }

                _uiState.value = StatisticsUiState(
                    isLoading = false,
                    todayDurationSeconds = todayDuration,
                    consecutiveDays = consecutiveDays,
                    weeklyStats = weeklyStats,
                    monthlyStats = monthlyStats,
                    yearlyStats = yearlyStats,
                    totalYearlyStats = totalYearlyStats,
                    bookStats = bookStats,
                    readBookCount = readBookCount,
                    readDayCount = readDayCount,
                    totalDurationSeconds = totalDuration,
                    noteCount = noteCount
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message
                )
            }
        }
    }

    fun selectTimeRange(range: TimeRange) {
        _uiState.value = _uiState.value.copy(selectedTimeRange = range)
    }

    fun selectYear(year: String) {
        _uiState.value = _uiState.value.copy(selectedYear = year, selectedTimeRange = TimeRange.YEAR)
    }

    fun selectMonth(month: String) {
        _uiState.value = _uiState.value.copy(selectedMonth = month, selectedTimeRange = TimeRange.MONTH)
    }
}

data class StatisticsUiState(
    val isLoading: Boolean = true,
    val todayDurationSeconds: Int = 0,
    val consecutiveDays: Int = 0,
    val weeklyStats: List<DailyStat> = emptyList(),
    val monthlyStats: List<DailyStat> = emptyList(),
    val yearlyStats: List<MonthlyStat> = emptyList(),
    val totalYearlyStats: List<YearlyStat> = emptyList(),
    val bookStats: List<BookStat> = emptyList(),
    val selectedTimeRange: TimeRange = TimeRange.WEEK,
    val selectedYear: String? = null,
    val selectedMonth: String? = null,
    val readBookCount: Int = 0,
    val readDayCount: Int = 0,
    val totalDurationSeconds: Int = 0,
    val noteCount: Int = 0,
    val error: String? = null
)

data class BookStat(
    val bookId: Long,
    val bookTitle: String,
    val durationSeconds: Int
)

enum class TimeRange {
    WEEK, MONTH, YEAR, TOTAL
}
