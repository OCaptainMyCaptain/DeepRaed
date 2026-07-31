package com.deepread.parser

import android.content.Context
import android.net.Uri
import android.util.Log
import com.deepread.data.db.entity.Chapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.File

private const val TAG = "MobiParser"

data class MobiParseResult(
    val title: String,
    val author: String?,
    val coverPath: String?,
    val chapters: List<Chapter>
)

/**
 * MOBI 解析门面：底层走 libmobi（NDK/JNI），见 [MobiNative]。
 * 对外签名与旧版自研解析保持一致，便于 BookRepository 无缝切换。
 *
 * 切章优先级：
 *  1) NCX 导航（KF8 / 旧式 TOC）：位置精确、来自书本自带目录；
 *  2) 语义标题 h1~h6：带层级（h1=0, h2=1, ...）；
 *  3) <mbp:pagebreak/> 或 <hr> 分页符回退：扁平、无层级，但会合并过碎片段并给出可读标题提示。
 * 任一阶段成功即采用，后面的不再覆盖。
 */
object MobiParser {

    /** 解析受 DRM/加密/KFX/不支持格式时抛出 */
    class MobiUnsupportedException(message: String) : Exception(message)

    suspend fun parse(context: Context, uri: Uri, bookId: Long): MobiParseResult = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw Exception("无法读取文件")

        // libmobi 需要文件路径，先落一个临时文件
        val tmp = File(context.cacheDir, "mobi_${System.currentTimeMillis()}.mobi")
        tmp.writeBytes(bytes)
        try {
            val res = MobiNative.parseFromFile(tmp.absolutePath)
                ?: throw MobiUnsupportedException(
                    "libmobi 解析失败：该文件可能被加密/DRM 保护，或为 KFX 等暂不支持的格式"
                )

            val title = ((res[0] as? String) ?: "").takeIf { it.isNotBlank() } ?: "未知书名"
            val author = res[1] as? String
            val rawmlBytes = (res[2] as? ByteArray) ?: ByteArray(0)
            val imageDir = res[3] as? String
            // NCX 导航（KF8/旧式 TOC）：每条 "label\tbytePos"；无则为空
            val nav = (res[4] as? Array<*>)
                ?.mapNotNull { entry ->
                    val s = entry as? String ?: return@mapNotNull null
                    val p = s.split('\t')
                    if (p.size == 2) {
                        val label = p[0]
                        val pos = p[1].toLongOrNull()
                        if (label.isNotBlank() && pos != null && pos >= 0) label to pos else null
                    } else null
                }
                ?: emptyList()

            // 整本做图片改写，供 fallback 的 Jsoup 路径使用
            val processed = if (imageDir != null) rewriteImageRefs(String(rawmlBytes, charset("UTF-8")), imageDir)
            else String(rawmlBytes, charset("UTF-8"))

            val resolver: suspend (String) -> String? = { src ->
                if (src.startsWith("file://")) src.removePrefix("file://") else null
            }
            val chapters = splitChapters(rawmlBytes, processed, nav, imageDir, bookId, resolver)
            MobiParseResult(title, author, null, chapters)
        } finally {
            tmp.delete()
        }
    }

    /**
     * 把 rawml 里的 `<img recindex="N">` 替换为 `src="file://<imageDir>/N.ext"`。
     * 图片文件由 native 端按 uid 命名提取到 imageDir，这里建立 uid→ext 映射。
     */
    private fun rewriteImageRefs(rawml: String, imageDir: String): String {
        val map = buildImageMap(imageDir)
        return Regex("""recindex="(\d+)"""").replace(rawml) { m ->
            val uid = m.groupValues[1]
            val ext = map[uid]
            if (ext != null) """src="file://$imageDir/$uid.$ext"""" else m.value
        }
    }

    private fun buildImageMap(imageDir: String): Map<String, String> {
        val dir = File(imageDir)
        if (!dir.isDirectory) return emptyMap()
        val map = mutableMapOf<String, String>()
        dir.listFiles()?.forEach { f ->
            val dot = f.name.lastIndexOf('.')
            if (dot > 0) map[f.name.substring(0, dot)] = f.name.substring(dot + 1)
        }
        return map
    }

    private suspend fun splitChapters(
        rawmlBytes: ByteArray,
        processedHtml: String,
        nav: List<Pair<String, Long>>,
        imageDir: String?,
        bookId: Long,
        imageResolver: suspend (String) -> String?
    ): List<Chapter> {
        // 1) NCX 优先（位置精确、来自书本目录）
        val byNav = buildChaptersFromNav(rawmlBytes, nav, imageDir, bookId, imageResolver)
        if (byNav != null) {
            Log.d(TAG, "splitChapters: 采用 NCX 导航切章, chapters=${byNav.size}")
            return byNav
        }

        val doc = Jsoup.parse(processedHtml)
        val body = doc.body() ?: return emptyList()

        // 诊断日志
        val cH1 = doc.select("h1").size
        val cH2 = doc.select("h2").size
        val cH3 = doc.select("h3").size
        val cH4 = doc.select("h4,h5,h6").size
        val cPb = doc.select("mbp|pagebreak").size
        val cHr = doc.select("hr").size
        Log.d(
            TAG,
            "splitChapters: rawmlLen=${processedHtml.length} h1=$cH1 h2=$cH2 h3=$cH3 h4-6=$cH4 mbp:pagebreak=$cPb hr=$cHr ncx=${nav.size}"
        )

        val headingTags = setOf("h1", "h2", "h3", "h4", "h5", "h6")
        val contentBlockTags = setOf(
            "p", "blockquote", "pre", "code", "table", "ul", "ol", "li",
            "img", "br", "dl", "dt", "dd"
        )
        val fallbackBreakTags = setOf("mbp:pagebreak", "hr")

        fun collect(useHeadings: Boolean): List<SegHolder> {
            val segments = mutableListOf<SegHolder>()
            var curTitle: String? = null
            var curLevel = 0
            val curBuf = StringBuilder()

            fun flush() {
                val html = curBuf.toString()
                if (html.isNotBlank()) {
                    segments.add(SegHolder(curTitle, html, curLevel))
                    curBuf.clear()
                    curTitle = null
                    curLevel = 0
                }
            }

            fun walk(node: Node) {
                if (node is Element) {
                    val tag = node.tagName().lowercase()
                    if (useHeadings && tag in headingTags) {
                        flush()
                        curTitle = node.text().trim().ifEmpty { null }
                        val depth = if (tag.length >= 2) tag[1].digitToIntOrNull() else null
                        curLevel = (depth ?: 1) - 1   // h1->0, h2->1, ...
                        return // 标题自身不计入内容，也不下钻
                    }
                    if (!useHeadings && tag in fallbackBreakTags) {
                        flush()
                        return // 分页符本身无内容
                    }
                    if (tag in contentBlockTags) {
                        curBuf.append(node.outerHtml())
                        return // outerHtml 已含子节点，无需再递归
                    }
                    // 结构型容器（div/section/span/td…）：只下钻，不输出自身包裹标签
                    for (child in node.childNodes()) walk(child)
                    return
                }
                if (node is TextNode) {
                    if (node.text().trim().isNotEmpty()) curBuf.append(node.outerHtml())
                }
            }

            for (child in body.childNodes()) walk(child)
            flush()
            return segments
        }

        // 先按语义标题切；若结果不足（≤1 章），回退按 pagebreak/hr 切分
        var segs = collect(useHeadings = true)
        if (segs.size <= 1) {
            val fb = collect(useHeadings = false)
            if (fb.size > segs.size) segs = fb
        }

        // 仍无任何可切分内容：整本作为一个章节
        if (segs.isEmpty()) {
            val content = HtmlToChapterConverter.cleanHtml(body.html(), imageResolver)
            return if (content.isBlank()) emptyList() else listOf(
                Chapter(bookId = bookId, index = 0, title = "全书", content = content, level = 0)
            )
        }

        // 回退路径（pagebreak）下合并过碎片段，避免上百个微章
        val merged = if (segs.any { it.title == null }) mergeTinySegments(segs) else segs

        val chapters = mutableListOf<Chapter>()
        var n = 0
        for (seg in merged) {
            val content = HtmlToChapterConverter.cleanHtml(seg.html, imageResolver)
            if (content.isBlank()) continue
            n++
            val title = seg.title ?: run {
                val firstLine = content.lines().firstOrNull { it.isNotBlank() }?.trim()?.take(18) ?: "第 $n 章"
                "第 $n 章 · $firstLine"
            }
            chapters.add(
                Chapter(bookId = bookId, index = chapters.size, title = title, content = content, level = seg.level)
            )
        }
        return chapters
    }

    /** 合并“无标题且文本极短”的相邻片段到前一个片段，减少分页符造成的微章。 */
    private fun mergeTinySegments(segs: List<SegHolder>): List<SegHolder> {
        val minTextLen = 120
        val out = mutableListOf<SegHolder>()
        for (seg in segs) {
            val textLen = seg.html.replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), "").length
            if (out.isNotEmpty() && seg.title == null && textLen < minTextLen) {
                val last = out.last()
                out[out.lastIndex] = last.copy(html = last.html + seg.html)
            } else {
                out.add(seg)
            }
        }
        return out
    }

    /**
     * 用 NCX 导航切章：按字节偏移将 rawml 拆成章节。
     * 先做健壮性校验（偏移单调递增、在范围内、过半条目 label 出现在对应位置附近），
     * 任一不过则整体回退到标题/分页符切章，避免产生错乱章节。
     */
    private suspend fun buildChaptersFromNav(
        rawmlBytes: ByteArray,
        nav: List<Pair<String, Long>>,
        imageDir: String?,
        bookId: Long,
        imageResolver: suspend (String) -> String?
    ): List<Chapter>? {
        if (nav.size < 2) return null
        val positions = nav.map { it.second }
        if (positions != positions.sorted()) return null
        if (positions.any { it < 0 || it > rawmlBytes.size }) return null

        // 交叉校验：过半条目的 label 文本出现在对应字节位置附近
        var ok = 0
        for ((label, pos) in nav) {
            val end = pos.toInt().coerceAtMost(rawmlBytes.size)
            val pre = String(rawmlBytes.copyOfRange(0, end), charset("UTF-8"))
            val near = if (pre.length > 400) pre.substring(pre.length - 400) else pre
            val norm = label.replace(Regex("\\s+"), " ").trim().take(10)
            if (norm.isNotEmpty() && near.contains(norm)) ok++
        }
        if (ok < nav.size / 2) return null

        val out = mutableListOf<Chapter>()
        for (i in nav.indices) {
            val start = nav[i].second.toInt().coerceIn(0, rawmlBytes.size)
            val end = if (i + 1 < nav.size) nav[i + 1].second.toInt().coerceIn(0, rawmlBytes.size) else rawmlBytes.size
            if (end <= start) continue
            val chunk = String(rawmlBytes.copyOfRange(start, end), charset("UTF-8"))
            val rewritten = if (imageDir != null) rewriteImageRefs(chunk, imageDir) else chunk
            val content = HtmlToChapterConverter.cleanHtml(rewritten, imageResolver)
            if (content.isBlank()) continue
            out.add(
                Chapter(bookId = bookId, index = out.size, title = nav[i].first.trim(), content = content, level = 0)
            )
        }
        return if (out.isNotEmpty()) out else null
    }

    /** Seg 的文件级别名（collect 内部与 mergeTinySegments 共用） */
    private data class SegHolder(val title: String?, val html: String, val level: Int)
}
