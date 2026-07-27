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
}

data class BookDurationSummary(
    val bookId: Long,
    val durationSeconds: Int
)
