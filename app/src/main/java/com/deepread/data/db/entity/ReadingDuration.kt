package com.deepread.data.db.entity

import androidx.room.Entity

@Entity(
    tableName = "reading_duration",
    primaryKeys = ["bookId", "date"]
)
data class ReadingDuration(
    val bookId: Long,
    val date: String,
    val durationSeconds: Int
)
