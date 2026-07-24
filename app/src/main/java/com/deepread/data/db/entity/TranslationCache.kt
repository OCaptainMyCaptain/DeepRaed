package com.deepread.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "translation_cache")
data class TranslationCache(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val engine: String,
    val result: String,
    val isWord: Boolean,
    val expireTime: Long
)
