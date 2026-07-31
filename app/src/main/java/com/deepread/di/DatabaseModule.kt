package com.deepread.di

import android.content.Context
import androidx.room.Room
import com.deepread.data.db.DeepReadDatabase
import com.deepread.data.db.dao.BookDao
import com.deepread.data.db.dao.BookmarkDao
import com.deepread.data.db.dao.ChapterDao
import com.deepread.data.db.dao.HighlightDao
import com.deepread.data.db.dao.NoteDao
import com.deepread.data.db.dao.ReadingDurationDao
import com.deepread.data.db.dao.ReadingProgressDao
import com.deepread.data.db.dao.TranslationCacheDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 章节层级：用于目录缩进（MOBI/KF8 的 NCX 导航层级、EPUB 的 h 标签层级）
        db.execSQL("ALTER TABLE chapters ADD COLUMN level INTEGER NOT NULL DEFAULT 0")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DeepReadDatabase {
        return Room.databaseBuilder(
            context,
            DeepReadDatabase::class.java,
            "deepread.db"
        ).addMigrations(MIGRATION_2_3)
         .fallbackToDestructiveMigration().build()
    }

    @Provides fun provideBookDao(db: DeepReadDatabase): BookDao = db.bookDao()
    @Provides fun provideChapterDao(db: DeepReadDatabase): ChapterDao = db.chapterDao()
    @Provides fun provideReadingProgressDao(db: DeepReadDatabase): ReadingProgressDao = db.readingProgressDao()
    @Provides fun provideBookmarkDao(db: DeepReadDatabase): BookmarkDao = db.bookmarkDao()
    @Provides fun provideNoteDao(db: DeepReadDatabase): NoteDao = db.noteDao()
    @Provides fun provideHighlightDao(db: DeepReadDatabase): HighlightDao = db.highlightDao()
    @Provides fun provideTranslationCacheDao(db: DeepReadDatabase): TranslationCacheDao = db.translationCacheDao()
    @Provides fun provideReadingDurationDao(db: DeepReadDatabase): ReadingDurationDao = db.readingDurationDao()
}
