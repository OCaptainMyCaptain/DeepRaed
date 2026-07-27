package com.deepread.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.deepread.data.db.entity.ReadingDuration

@Dao
interface ReadingDurationDao {
    @Query("SELECT * FROM reading_duration WHERE bookId = :bookId AND date = :date LIMIT 1")
    suspend fun getDuration(bookId: Long, date: String): ReadingDuration?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(duration: ReadingDuration)

    @Query("SELECT SUM(durationSeconds) FROM reading_duration WHERE date = :date")
    suspend fun getTotalDurationForDate(date: String): Int?

    @Query("SELECT * FROM reading_duration WHERE bookId = :bookId ORDER BY date DESC")
    suspend fun getDurationsByBookId(bookId: Long): List<ReadingDuration>

    @Query("SELECT DISTINCT date FROM reading_duration ORDER BY date DESC")
    suspend fun getAllDates(): List<String>

    @Query("SELECT bookId, SUM(durationSeconds) as durationSeconds FROM reading_duration GROUP BY bookId")
    suspend fun getAllBookDurations(): List<BookDurationSummary>

    @Query("SELECT COUNT(DISTINCT bookId) FROM reading_duration")
    suspend fun getReadBookCount(): Int

    @Query("SELECT COUNT(DISTINCT date) FROM reading_duration")
    suspend fun getReadDayCount(): Int

    @Query("SELECT year, SUM(durationSeconds) as durationSeconds FROM (SELECT SUBSTR(date, 1, 4) as year, durationSeconds FROM reading_duration) GROUP BY year ORDER BY year")
    suspend fun getYearlyStatsAll(): List<YearlyStatSummary>

    @Query("SELECT SUM(durationSeconds) FROM reading_duration")
    suspend fun getTotalDuration(): Int?
}

data class BookDurationSummary(
    val bookId: Long,
    val durationSeconds: Int
)

data class YearlyStatSummary(
    val year: String,
    val durationSeconds: Int
)
