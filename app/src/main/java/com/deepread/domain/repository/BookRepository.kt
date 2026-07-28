package com.deepread.domain.repository

import android.net.Uri
import com.deepread.data.db.entity.Book
import com.deepread.data.db.entity.BookFormat
import com.deepread.data.db.entity.Chapter
import kotlinx.coroutines.flow.Flow

interface BookRepository {
    fun getAllBooks(): Flow<List<Book>>
    suspend fun getAllBooksList(): List<Book>
    suspend fun getBookById(id: Long): Book?
    suspend fun importBook(uri: Uri, context: android.content.Context): Result<Book>
    suspend fun deleteBook(book: Book)
    suspend fun updateBook(book: Book)
    suspend fun getChapters(bookId: Long): List<Chapter>
    suspend fun getChapter(bookId: Long, chapterIndex: Int): Chapter?
    suspend fun loadChapters(bookId: Long): List<Chapter>
}
