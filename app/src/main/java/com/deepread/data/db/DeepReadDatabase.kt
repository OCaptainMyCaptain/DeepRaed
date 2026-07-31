package com.deepread.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.deepread.data.db.dao.BookDao
import com.deepread.data.db.dao.BookmarkDao
import com.deepread.data.db.dao.ChapterDao
import com.deepread.data.db.dao.HighlightDao
import com.deepread.data.db.dao.NoteDao
import com.deepread.data.db.dao.ReadingDurationDao
import com.deepread.data.db.dao.ReadingProgressDao
import com.deepread.data.db.dao.TranslationCacheDao
import com.deepread.data.db.entity.Book
import com.deepread.data.db.entity.Bookmark
import com.deepread.data.db.entity.Chapter
import com.deepread.data.db.entity.Highlight
import com.deepread.data.db.entity.Note
import com.deepread.data.db.entity.ReadingDuration
import com.deepread.data.db.entity.ReadingProgress
import com.deepread.data.db.entity.TranslationCache

@Database(
    entities = [
        Book::class,
        Chapter::class,
        ReadingProgress::class,
        Bookmark::class,
        Note::class,
        Highlight::class,
        TranslationCache::class,
        ReadingDuration::class
    ],
    version = 3,
    exportSchema = false
)
abstract class DeepReadDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun noteDao(): NoteDao
    abstract fun highlightDao(): HighlightDao
    abstract fun translationCacheDao(): TranslationCacheDao
    abstract fun readingDurationDao(): ReadingDurationDao
}
