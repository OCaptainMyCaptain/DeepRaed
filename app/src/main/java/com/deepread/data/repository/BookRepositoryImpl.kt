package com.deepread.data.repository

import android.content.Context
import android.net.Uri
import com.deepread.data.db.dao.BookDao
import com.deepread.data.db.dao.ChapterDao
import com.deepread.data.db.entity.Book
import com.deepread.data.db.entity.BookFormat
import com.deepread.data.db.entity.Chapter
import com.deepread.domain.repository.BookRepository
import com.deepread.parser.EpubParser
import com.deepread.parser.MobiParser
import com.deepread.parser.TxtParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 各解析器统一返回的结构：章节 + 元信息（作者/封面可能为 null） */
private data class ParsedBook(
    val chapters: List<Chapter>,
    val title: String,
    val author: String?,
    val coverPath: String?
)

@Singleton
class BookRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val txtParser: TxtParser,
    private val epubParser: EpubParser,
    private val mobiParser: MobiParser
) : BookRepository {

    override fun getAllBooks(): Flow<List<Book>> = bookDao.getAllBooks()

    override suspend fun getAllBooksList(): List<Book> = bookDao.getAllBooksList()

    override suspend fun getBookById(id: Long): Book? = bookDao.getBookById(id)

    override suspend fun importBook(uri: Uri, context: Context): Result<Book> = withContext(Dispatchers.IO) {
        try {
            // 检查是否重复导入
            val existingBook = findExistingBook(uri, context)
            if (existingBook != null) {
                return@withContext Result.failure(Exception("ALREADY_EXISTS"))
            }

            // 根据文件类型解析
            val fileName = getFileName(uri, context)
            val format = when {
                fileName.endsWith(".epub", true) -> BookFormat.EPUB
                fileName.endsWith(".txt", true) -> BookFormat.TXT
                fileName.endsWith(".mobi", true) ||
                fileName.endsWith(".azw", true) ||
                fileName.endsWith(".azw3", true) ||
                fileName.endsWith(".prc", true) -> BookFormat.MOBI
                else -> return@withContext Result.failure(Exception("不支持的文件格式"))
            }

            // 复制文件到私有目录
            val bookDir = File(context.filesDir, "books")
            bookDir.mkdirs()

            val bookId = System.currentTimeMillis() // 临时 ID
            val destFile = File(bookDir, "${bookId}_${fileName}")
            copyFile(uri, destFile)

            // 插入书籍记录
            val book = Book(
                title = stripExtension(fileName),
                filePath = destFile.absolutePath,
                format = format,
                importTime = System.currentTimeMillis()
            )
            val insertedId = bookDao.insert(book)

            // 解析章节与元信息
            val parsed = when (format) {
                BookFormat.TXT -> {
                    val r = txtParser.parse(context, uri, insertedId)
                    ParsedBook(r.chapters, r.title, null, null)
                }
                BookFormat.EPUB -> {
                    val r = epubParser.parse(uri, insertedId)
                    ParsedBook(r.chapters, r.title, r.author, r.coverPath)
                }
                BookFormat.MOBI -> {
                    val r = mobiParser.parse(context, uri, insertedId)
                    ParsedBook(r.chapters, r.title, r.author, r.coverPath)
                }
            }

            val chapters = parsed.chapters
            val metaTitle = parsed.title
            val metaAuthor = parsed.author
            val metaCover = parsed.coverPath

            // 保存章节
            chapterDao.insertAll(chapters)

            // 回写解析得到的元信息（标题/作者/封面），修复此前 EPUB/TXT 元数据不落库的问题
            val insertedBook = bookDao.getBookById(insertedId)
            if (insertedBook != null) {
                val updated = insertedBook.copy(
                    title = if (metaTitle.isNotBlank()) metaTitle else insertedBook.title,
                    author = metaAuthor ?: insertedBook.author,
                    coverPath = metaCover ?: insertedBook.coverPath
                )
                bookDao.update(updated)
            }

            val finalBook = bookDao.getBookById(insertedId)
            if (finalBook != null) {
                Result.success(finalBook)
            } else {
                Result.failure(Exception("导入失败"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteBook(book: Book) {
        withContext(Dispatchers.IO) {
            chapterDao.deleteByBookId(book.id)
            bookDao.delete(book)
            File(book.filePath).delete()
        }
    }

    override suspend fun updateBook(book: Book) = bookDao.update(book)

    override suspend fun getChapters(bookId: Long): List<Chapter> =
        chapterDao.getChaptersByBookIdOnce(bookId)

    override suspend fun getChapter(bookId: Long, chapterIndex: Int): Chapter? =
        chapterDao.getChapter(bookId, chapterIndex)

    override suspend fun loadChapters(bookId: Long): List<Chapter> =
        chapterDao.getChaptersByBookIdOnce(bookId)

    private suspend fun findExistingBook(uri: Uri, context: Context): Book? {
        val fileName = getFileName(uri, context)
        val bookDir = File(context.filesDir, "books")
        val existingFiles = bookDir.listFiles()?.filter { it.name.contains(fileName) }
        if (existingFiles.isNullOrEmpty()) return null

        val existingBook = bookDao.getBookByFilePath(existingFiles.first().absolutePath)
        return existingBook
    }

    private fun getFileName(uri: Uri, context: Context): String {
        var name = "unknown"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(nameIndex) ?: name
            }
        }
        return name
    }

    private fun copyFile(uri: Uri, destFile: File) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun stripExtension(name: String): String {
        val exts = listOf(".txt", ".epub", ".mobi", ".azw3", ".azw", ".prc")
        var base = name
        for (e in exts) {
            if (base.length > e.length &&
                base.substring(base.length - e.length).equals(e, ignoreCase = true)
            ) {
                base = base.substring(0, base.length - e.length)
            }
        }
        return base
    }
}
