package com.deepread.parser

import android.content.Context
import android.net.Uri
import com.deepread.data.db.entity.Chapter
import java.io.BufferedReader
import java.io.InputStreamReader

data class TxtParseResult(
    val title: String,
    val chapters: List<Chapter>
)

object TxtParser {

    private val CHAPTER_PATTERNS = listOf(
        Regex("""^第[一二三四五六七八九十百千\d]+[章节回]"""),
        Regex("""^Chapter\s+\d+""", RegexOption.IGNORE_CASE),
        Regex("""^CHAPTER\s+\d+"""),
        Regex("""^SECTION\s+\d+""", RegexOption.IGNORE_CASE),
        Regex("""^\d+\.\s+[A-Z\u4e00-\u9fff]"""),
        Regex("""^[一二三四五六七八九十]+[、.]"""),
    )

    fun parse(context: Context, uri: Uri, bookId: Long): TxtParseResult {
        val title = extractFileName(context, uri)
        val content = readContent(context, uri)
        val chapters = splitChapters(content, bookId)

        return TxtParseResult(title = title, chapters = chapters)
    }

    private fun readContent(context: Context, uri: Uri): String {
        val inputStream = context.contentResolver.openInputStream(uri) ?: throw Exception("无法打开文件")
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
        return reader.use { it.readText() }
    }

    private fun splitChapters(content: String, bookId: Long): List<Chapter> {
        val lines = content.lines()
        val chapterIndices = mutableListOf<Int>()

        for ((index, line) in lines.withIndex()) {
            val trimmed = line.trim()
            if (trimmed.length in 2..100 && CHAPTER_PATTERNS.any { it.containsMatchIn(trimmed) }) {
                chapterIndices.add(index)
            }
        }

        if (chapterIndices.isEmpty()) {
            // 按连续空行分章
            return splitByBlankLines(content, bookId)
        }

        val chapters = mutableListOf<Chapter>()
        for (i in chapterIndices.indices) {
            val start = chapterIndices[i]
            val end = if (i + 1 < chapterIndices.size) chapterIndices[i + 1] else lines.size
            val chapterContent = lines.subList(start, end).joinToString("\n").trim()
            if (chapterContent.isNotBlank()) {
                val chapterTitle = lines[start].trim()
                chapters.add(
                    Chapter(
                        bookId = bookId,
                        index = i,
                        title = chapterTitle,
                        content = chapterContent
                    )
                )
            }
        }

        // 如果第一个章节从中间开始，添加前面的内容作为序章
        if (chapterIndices.first() > 0) {
            val preamble = lines.subList(0, chapterIndices.first()).joinToString("\n").trim()
            if (preamble.isNotBlank()) {
                chapters.add(
                    Chapter(
                        bookId = bookId,
                        index = 0,
                        title = "序章",
                        content = preamble
                    )
                )
                // 重新编号
                return chapters.mapIndexed { idx, ch -> ch.copy(index = idx) }
            }
        }

        return chapters
    }

    private fun splitByBlankLines(content: String, bookId: Long): List<Chapter> {
        val paragraphs = content.split(Regex("""\n\s*\n"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        if (paragraphs.size <= 1) {
            return listOf(
                Chapter(bookId = bookId, index = 0, title = null, content = content)
            )
        }

        // 每 50 个段落分一章
        val chunkSize = 50
        return paragraphs.chunked(chunkSize).mapIndexed { index, chunk ->
            Chapter(
                bookId = bookId,
                index = index,
                title = "第 ${index + 1} 部分",
                content = chunk.joinToString("\n\n")
            )
        }
    }

    private fun extractFileName(context: Context, uri: Uri): String {
        var name = "未知书名"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(nameIndex) ?: name
            }
        }
        return name.removeSuffix(".txt")
    }
}
