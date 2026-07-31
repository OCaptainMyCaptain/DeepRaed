package com.deepread.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class BookFormat { TXT, EPUB, MOBI }

@Entity(tableName = "books")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String? = null,
    val coverPath: String? = null,
    val filePath: String,
    val format: BookFormat,
    val importTime: Long = System.currentTimeMillis(),
    val lastReadTime: Long? = null
)
