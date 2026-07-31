package com.deepread.di

import android.content.Context
import com.deepread.data.db.dao.BookDao
import com.deepread.data.db.dao.ChapterDao
import com.deepread.data.repository.BookRepositoryImpl
import com.deepread.domain.repository.BookRepository
import com.deepread.parser.EpubParser
import com.deepread.parser.MobiParser
import com.deepread.parser.TxtParser
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ParserModule {

    @Provides
    @Singleton
    fun provideTxtParser(): TxtParser = TxtParser

    @Provides
    @Singleton
    fun provideEpubParser(@ApplicationContext context: Context): EpubParser =
        EpubParser(context)

    @Provides
    @Singleton
    fun provideMobiParser(): MobiParser = MobiParser

    @Provides
    @Singleton
    fun provideBookRepository(
        @ApplicationContext context: Context,
        bookDao: BookDao,
        chapterDao: ChapterDao,
        txtParser: TxtParser,
        epubParser: EpubParser,
        mobiParser: MobiParser
    ): BookRepository = BookRepositoryImpl(context, bookDao, chapterDao, txtParser, epubParser, mobiParser)
}
