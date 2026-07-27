package com.deepread.data.repository

import com.deepread.data.db.dao.ReadingDurationDao
import com.deepread.data.db.dao.BookDurationSummary
import com.deepread.data.db.dao.YearlyStatSummary
import com.deepread.data.db.entity.ReadingDuration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReadingDurationRepository @Inject constructor(
    private val readingDurationDao: ReadingDurationDao
) {
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    suspend fun addDuration(bookId: Long, seconds: Int) {
        if (seconds <= 0) return

        val today = dateFormat.format(Date())
        val existing = readingDurationDao.getDuration(bookId, today)

        if (existing != null) {
            readingDurationDao.upsert(
                existing.copy(durationSeconds = existing.durationSeconds + seconds)
            )
        } else {
            readingDurationDao.upsert(
                ReadingDuration(
                    bookId = bookId,
                    date = today,
                    durationSeconds = seconds
                )
            )
        }
    }

    suspend fun getTodayTotalDuration(): Int {
        val today = dateFormat.format(Date())
        return readingDurationDao.getTotalDurationForDate(today) ?: 0
    }

    suspend fun getBookDuration(bookId: Long): Int {
        val today = dateFormat.format(Date())
        return readingDurationDao.getDuration(bookId, today)?.durationSeconds ?: 0
    }

    suspend fun getWeeklyStats(): List<DailyStat> {
        val calendar = Calendar.getInstance()
        val stats = mutableListOf<DailyStat>()

        for (i in 6 downTo 0) {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            val date = dateFormat.format(cal.time)
            val duration = readingDurationDao.getTotalDurationForDate(date) ?: 0
            stats.add(DailyStat(date, duration))
        }

        return stats
    }

    suspend fun getMonthlyStats(): List<DailyStat> {
        val stats = mutableListOf<DailyStat>()
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)

        for (day in 1..daysInMonth) {
            val date = String.format("%04d-%02d-%02d", year, month, day)
            val duration = readingDurationDao.getTotalDurationForDate(date) ?: 0
            stats.add(DailyStat(date, duration))
        }

        return stats
    }

    suspend fun getYearlyStats(): List<MonthlyStat> {
        val stats = mutableListOf<MonthlyStat>()
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)

        for (month in 1..12) {
            val monthStr = String.format("%04d-%02d", year, month)

            // 获取该月所有日期的时长
            val allDates = readingDurationDao.getAllDates()
            val monthDates = allDates.filter { it.startsWith(monthStr) }
            val totalDuration = monthDates.sumOf { date ->
                readingDurationDao.getTotalDurationForDate(date) ?: 0
            }

            stats.add(MonthlyStat(monthStr, totalDuration))
        }

        return stats
    }

    suspend fun getConsecutiveDays(): Int {
        val allDates = readingDurationDao.getAllDates()
        if (allDates.isEmpty()) return 0

        val calendar = Calendar.getInstance()
        var consecutiveDays = 0

        for (i in 0 until allDates.size) {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            val expectedDate = dateFormat.format(cal.time)

            if (i < allDates.size && allDates[i] == expectedDate) {
                consecutiveDays++
            } else {
                break
            }
        }

        return consecutiveDays
    }

    suspend fun getAllBookDurations(): List<BookDuration> {
        return readingDurationDao.getAllBookDurations().map { summary ->
            BookDuration(summary.bookId, summary.durationSeconds)
        }
    }

    suspend fun getReadBookCount(): Int {
        return readingDurationDao.getReadBookCount()
    }

    suspend fun getReadDayCount(): Int {
        return readingDurationDao.getReadDayCount()
    }

    suspend fun getTotalYearlyStats(): List<YearlyStat> {
        return readingDurationDao.getYearlyStatsAll().map { summary ->
            YearlyStat(summary.year, summary.durationSeconds)
        }
    }

    suspend fun getTotalDuration(): Int {
        return readingDurationDao.getTotalDuration() ?: 0
    }
}

data class DailyStat(
    val date: String,
    val durationSeconds: Int
)

data class MonthlyStat(
    val month: String,
    val durationSeconds: Int
)

data class YearlyStat(
    val year: String,
    val durationSeconds: Int
)

data class BookDuration(
    val bookId: Long,
    val durationSeconds: Int
)
