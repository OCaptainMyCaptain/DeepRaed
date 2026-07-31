package com.deepread.parser

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.deepread.data.db.entity.Chapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Href
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

private const val TAG = "EpubParser"

data class EpubParseResult(
    val title: String,
    val author: String?,
    val coverPath: String?,
    val chapters: List<Chapter>
)

class EpubParser(private val context: Context) {

    private val httpClient = DefaultHttpClient()
    private val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
    private val publicationParser = DefaultPublicationParser(context, httpClient, assetRetriever, null)
    private val publicationOpener = PublicationOpener(publicationParser)

    suspend fun parse(epubUri: Uri, bookId: Long): EpubParseResult = withContext(Dispatchers.IO) {
        val epubFile = copyToEpubDir(epubUri, bookId)
        try {
            val asset = assetRetriever.retrieve(epubFile).getOrNull()
                ?: throw Exception("无法读取 EPUB 文件")

            val publication = publicationOpener.open(asset, allowUserInteraction = false).getOrNull()
                ?: throw Exception("EPUB 解析失败")

            val imageDir = File(context.filesDir, "images/$bookId").also { it.mkdirs() }
            val title = publication.metadata.title ?: "未知书名"
            val author = publication.metadata.authors.firstOrNull()?.name
            val coverPath = extractCover(publication, bookId)
            val chapters = extractChapters(publication, bookId, imageDir)

            Log.d(TAG, "Parsed: title=$title, chapters=${chapters.size}, images in ${imageDir.absolutePath}")
            val imageFiles = imageDir.listFiles()
            Log.d(TAG, "Saved ${imageFiles?.size ?: 0} images")

            EpubParseResult(title, author, coverPath, chapters)
        } catch (e: Exception) {
            Log.e(TAG, "Parse failed", e)
            epubFile.delete()
            throw e
        }
    }

    private suspend fun extractChapters(publication: Publication, bookId: Long, imageDir: File): List<Chapter> {
        val toc = publication.tableOfContents
        val readingOrder = publication.readingOrder

        Log.d(TAG, "ReadingOrder: ${readingOrder.size}, TOC: ${toc.size}, Resources: ${publication.resources.size}")

        // 从 EPUB 目录树（NCX navPoint / NAV ol 嵌套）构建「文件基 href -> 层级深度」映射，
        // 使目录抽屉能像 MOBI 一样按 level 缩进。
        val levelMap = buildTocLevelMap(toc)
        // 归一化：让最浅的匹配层级归 0（兼容「目录根节点包一层」导致整本书层级被压深的情况）
        val minMatched = readingOrder.map { levelMap[it.href.toString().substringBefore("#")] }
            .filterNotNull().minOrNull() ?: 0

        val spineChapters = readingOrder.mapIndexed { index, link ->
            val rawHtml = readRawHtml(publication, link)
            // 正文用 cleanHtml 后的纯文本；标题提取需原始 HTML（含 <title>/<h1> 标签）
            val content = rawHtml?.let { cleanHtml(it, publication, link, imageDir) } ?: ""
            val title = findTocTitle(toc, link)
                ?: rawHtml?.let { extractTitleFromContent(it) }
                ?: link.title
                ?: "(第 ${index + 1} 节)"   // 用"节"区分于真实章号，提示用户这是衍生标题
            // 层级：TOC 中整文件条目优先；无 TOC 匹配的续篇文件 level 归 0
            val rawLevel = levelMap[link.href.toString().substringBefore("#")] ?: 0
            val level = maxOf(0, rawLevel - minMatched)
            Chapter(
                bookId = bookId,
                index = index,
                title = title,
                content = content,
                readiumHref = link.href.toString(),
                level = level
            )
        }

        val merged = mergeImageTitlePages(spineChapters, bookId)
        return filterFrontmatter(merged)
    }

    /**
     * 从 EPUB 目录树（NCX navPoint / NAV ol 嵌套；Readium 统一为 Link.children）构建
     * 「文件基 href -> 层级深度」映射。
     *
     * 规则：
     * - DFS 遍历，根级 navPoint 深度 0，逐层 +1。
     * - 同一基 href 若既有整文件条目（无 #fragment）又有碎片条目，整文件条目优先，
     *   避免 EPUB 把子节碎片链接算进文件层级导致整本书被压深。
     * - 与 MOBI 的 level 语义一致：主章节 level=0，子章节 level=1+，目录按 level*12.dp 缩进。
     */
    private fun buildTocLevelMap(toc: List<Link>): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        fun walk(links: List<Link>, depth: Int) {
            for (link in links) {
                val href = link.href?.toString() ?: ""
                if (href.isNotEmpty()) {
                    val base = href.substringBefore("#")
                    val hasFragment = href.contains("#")
                    if (hasFragment) {
                        if (!map.containsKey(base)) map[base] = depth
                    } else {
                        map[base] = depth // 整文件条目优先覆盖
                    }
                }
                walk(link.children, depth + 1)
            }
        }
        walk(toc, 0)
        return map
    }

    private fun findTocTitle(toc: List<Link>, spineLink: Link): String? {
        val spineHref = spineLink.href.toString()
        val exact = toc.find { it.href.toString() == spineHref }
        if (exact != null) return exact.title
        val spineBase = spineHref.substringBefore("#")
        return toc.find { it.href.toString().substringBefore("#") == spineBase }?.title
    }

    /**
     * 当 TOC 中找不到匹配时，从 HTML 内容自身提取标题。
     * 优先级：<title> 标签 → 第一个 <h1>~<h6> → 首段有意义的正文（<p>/<span>）
     *
     * 适用场景：某些 EPUB 的 spine 包含 NCX/TOC 未收录的内容文件
     * （如 chapter001_0001.xhtml），这些文件有实际内容但无目录条目。
     */
    private fun extractTitleFromContent(htmlContent: String): String? {
        // 1. <title> 标签，排除无意义默认值
        val titleTag = Regex("<title>([^<]{1,80})</title>", RegexOption.IGNORE_CASE).find(htmlContent)
        if (titleTag != null) {
            val t = titleTag.groupValues[1].trim()
            if (t.isNotEmpty() && t !in listOf("未知", "Untitled", "Untitled Document", "Chapter")) {
                return t
            }
        }
        // 2. 第一个 h1~h6 的纯文本
        val heading = Regex("<h([1-6])[^>]*>([^<]{1,80})</h\\1>", RegexOption.IGNORE_CASE).find(htmlContent)
        if (heading != null) {
            return heading.groupValues[2].trim().takeIf { it.isNotEmpty() }
        }
        // 3. 去除所有 HTML 标签后，取第一个非空且非纯符号的文本行（最多 30 字）
        val bodyMatch = Regex("<body[^>]*>(.*)</body>", RegexOption.DOT_MATCHES_ALL).find(htmlContent)
        if (bodyMatch != null) {
            // 先去掉脚注块
            val withoutFootnotes = bodyMatch.groupValues[1]
                .replace(Regex("<aside[^>]*epub:type=[\"']footnote[\"'][^>]*>.*?</aside>", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("<[^>]+>"), " ")  // 去剩余标签，替换为空格保持文字连贯
            for (line in withoutFootnotes.split("\n")) {
                val trimmed = line.trim().replace(Regex("\\s+"), " ")
                // 至少 4 个字符、包含至少一个汉字/字母/数字（排除纯标点行）
                if (trimmed.length >= 4 && Regex("[\\u4e00-\\u9fffA-Za-z0-9]").containsMatchIn(trimmed)) {
                    return trimmed.take(30)
                }
            }
        }
        return null
    }

    private suspend fun readRawHtml(publication: Publication, link: Link): String? {
        val resource = publication.get(link) ?: return null
        val bytes = resource.read().getOrNull() ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    private suspend fun cleanHtml(html: String, publication: Publication?, chapterLink: Link?, imageDir: File): String {
        return HtmlToChapterConverter.cleanHtml(html) { src ->
            resolveAndSaveImage(src, publication, chapterLink, imageDir)
        }
    }

    // Bug1 修复：简化图片提取，直接尝试多种方式获取资源
    private suspend fun resolveAndSaveImage(src: String, publication: Publication?, chapterLink: Link?, imageDir: File): String? {
        if (publication == null) return null

        return try {
            val chapterHref = chapterLink?.href?.toString() ?: ""
            val resolvedSrc = resolveRelativePath(chapterHref, src)

            // 生成所有可能的路径
            val candidates = mutableSetOf<String>()
            candidates.add(src)
            candidates.add(resolvedSrc)
            if (src.startsWith("../")) candidates.add(src.removePrefix("../"))
            if (resolvedSrc.startsWith("../")) candidates.add(resolvedSrc.removePrefix("../"))
            val fileName = src.substringAfterLast("/")
            if (fileName.isNotEmpty()) candidates.add(fileName)

            Log.d(TAG, "Image src=$src, chapterHref=$chapterHref, resolved=$resolvedSrc")
            Log.d(TAG, "Candidates: $candidates")
            Log.d(TAG, "Resources count: ${publication.resources.size}")

            // 方式1：遍历所有 link 匹配
            val allLinks = publication.readingOrder + publication.resources
            for (candidate in candidates) {
                val match = allLinks.find { link ->
                    val linkHref = link.href.toString()
                    linkHref == candidate ||
                    linkHref.endsWith("/$candidate") ||
                    linkHref.endsWith(candidate) ||
                    candidate.endsWith("/$linkHref") ||
                    candidate.endsWith(linkHref)
                }
                if (match != null) {
                    Log.d(TAG, "Found match: ${match.href}")
                    val resource = publication.get(match)
                    val bytes = resource?.read()?.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) {
                        Log.d(TAG, "Image loaded via link match: ${bytes.size} bytes")
                        return saveImage(src, bytes, imageDir)
                    } else {
                        Log.w(TAG, "Resource read failed for match: ${match.href}")
                    }
                }
            }

            // 方式2：遍历 resources 用文件名匹配
            for (link in publication.resources) {
                val linkFile = link.href.toString().substringAfterLast("/")
                if (linkFile.equals(fileName, ignoreCase = true)) {
                    Log.d(TAG, "Filename match: ${link.href}")
                    val resource = publication.get(link)
                    val bytes = resource?.read()?.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) {
                        return saveImage(src, bytes, imageDir)
                    }
                }
            }

            Log.w(TAG, "All candidates failed for image: $src")
            null
        } catch (e: Exception) {
            Log.e(TAG, "Image extraction failed for: $src", e)
            null
        }
    }

    private fun saveImage(src: String, bytes: ByteArray, imageDir: File): String {
        val safeName = src.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val imageFile = File(imageDir, safeName)
        if (!imageFile.exists()) {
            imageFile.writeBytes(bytes)
            Log.d(TAG, "Saved image: ${imageFile.absolutePath} (${bytes.size} bytes)")
        }
        return imageFile.absolutePath
    }

    private fun resolveRelativePath(baseHref: String, relativePath: String): String {
        if (relativePath.startsWith("/") || relativePath.startsWith("http")) return relativePath
        val baseDir = baseHref.substringBeforeLast("/", "")
        if (baseDir.isEmpty()) return relativePath
        var result = "$baseDir/$relativePath"
        while (result.contains("../")) {
            val idx = result.indexOf("../")
            val before = result.substring(0, idx).substringBeforeLast("/", "")
            val after = result.substring(idx + 3)
            result = "$before/$after"
        }
        return result
    }

    private fun mergeImageTitlePages(chapters: List<Chapter>, bookId: Long): List<Chapter> {
        if (chapters.size < 2) return chapters
        val merged = mutableListOf<Chapter>()
        var i = 0
        while (i < chapters.size) {
            val cur = chapters[i]
            val isImageOnly = cur.content.isNotBlank() &&
                cur.content.lines().all { line ->
                    val trimmed = line.trim()
                    trimmed.isEmpty() || trimmed.startsWith("[图片:") || trimmed.startsWith("[表格]")
                } &&
                !cur.content.lines().any { it.trim().isNotEmpty() && !it.trim().startsWith("[") }

            if (isImageOnly && i + 1 < chapters.size) {
                val next = chapters[i + 1]
                merged.add(Chapter(
                    bookId = bookId,
                    index = merged.size,
                    title = cur.title,
                    content = cur.content + "\n\n" + next.content,
                    readiumHref = cur.readiumHref,
                    level = next.level
                ))
                i += 2
            } else {
                merged.add(cur.copy(bookId = bookId, index = merged.size))
                i++
            }
        }
        return merged
    }

    // Bug4 修复：更精确的前言过滤，不误杀正文章节
    private fun filterFrontmatter(chapters: List<Chapter>): List<Chapter> {
        val filtered = chapters.filterIndexed { index, chapter ->
            val title = chapter.title?.trim() ?: ""
            val titleLower = title.lowercase()
            val content = chapter.content
            val contentLen = content.length

            // 精确匹配：标题完全等于前言关键词
            val exactFrontmatter = listOf("序", "前言", "目录", "contents", "preface", "foreword", "版权", "扉页", "cover", "title page", "acknowledgments", "acknowledgements", "dedication", "epigraph", "about the author", "关于作者", "后记", "跋", "附录")
            val isExactFrontmatter = exactFrontmatter.any { keyword ->
                titleLower == keyword || titleLower == "【$keyword】" || titleLower == "《$keyword》"
            }

            // 模糊匹配：标题包含关键词且内容极短（<100字）
            val fuzzyFrontmatter = listOf("序言", "前言", "目录", "contents", "preface", "foreword", "版权页", "扉页", "title page", "acknowledgment", "dedication", "epigraph", "关于作者", "后记", "跋", "附录")
            val isFuzzyFrontmatter = fuzzyFrontmatter.any { keyword -> titleLower.contains(keyword) } && contentLen < 100

            // 章节标题页模式：标题包含"chapter"且内容只有图片（<200字无实际文字）
            val isChapterTitlePage = titleLower.contains("chapter") && contentLen < 200 &&
                content.lines().none { it.trim().length > 20 }

            // 排除第一个章节（不删除第一章）
            val isFirstChapter = index == 0

            val shouldFilter = (isExactFrontmatter || isFuzzyFrontmatter || isChapterTitlePage) && !isFirstChapter
            !shouldFilter
        }
        return filtered.mapIndexed { index, chapter -> chapter.copy(index = index) }
    }

    private suspend fun extractCover(publication: Publication, bookId: Long): String? {
        return try {
            val bitmap: Bitmap? = publication.cover()
            if (bitmap != null) {
                val coverDir = File(context.filesDir, "covers").also { it.mkdirs() }
                val coverFile = File(coverDir, "cover_$bookId.jpg")
                coverFile.outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                coverFile.absolutePath
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun copyToEpubDir(uri: Uri, bookId: Long): File {
        val epubDir = File(context.filesDir, "epubs").also { it.mkdirs() }
        val epubFile = File(epubDir, "$bookId.epub")
        if (!epubFile.exists()) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                epubFile.outputStream().use { output -> input.copyTo(output) }
            } ?: throw Exception("无法读取文件")
        }
        return epubFile
    }
}
