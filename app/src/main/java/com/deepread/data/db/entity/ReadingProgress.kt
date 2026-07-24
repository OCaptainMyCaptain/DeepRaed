package com.deepread.data.db.entity

import androidx.room.Entity

@Entity(
    tableName = "reading_progress",
    primaryKeys = ["bookId"]
)
data class ReadingProgress(
    val bookId: Long,
    val chapterIndex: Int = 0,
    val paragraphIndex: Int = 0,
    val charOffset: Int = 0,
    val locatorJson: String? = null
)
