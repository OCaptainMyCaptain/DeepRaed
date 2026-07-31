package com.deepread.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * 共享的 HTML → 章节纯文本 转换器。
 * 被 [EpubParser] 与 [MobiParser] 复用，保证不同来源的正文映射规则一致。
 *
 * 映射规则（与既有 EPUB 管线保持一致）：
 * - p / h1~h6 / blockquote / pre / code → 文本段落，段间以空行(\n\n)分隔
 * - 真实图片（figure/插画）→ 经 [imageResolver] 落盘为本地路径，输出 [图片:本地路径]，独占一行
 * - 角标/注解类小图标（注/译）→ 输出内联标记 ^注^ / ^译^，由 RichParagraph 渲染为上标
 *   蓝色小字、不独占一行，点击可弹注释
 * - table → [表格] + 单元格文本
 * - br → 换行
 *
 * @param imageResolver 图片解析回调：传入 img 的 src，返回落盘后的本地路径；
 *                      返回 null 时保留 [图片:src] 占位（MOBI v1 即采用此行为）。
 */
object HtmlToChapterConverter {

    // 角标识别关键词（alt/title/class 命中其一即视为角标）
    private val ANNOTATION_KEYWORDS = listOf("注", "译", "note", "footnote", "annotation", "annot", "ref")

    suspend fun cleanHtml(html: String, imageResolver: suspend (String) -> String?): String {
        val doc = Jsoup.parse(html)
        val body = doc.body() ?: return ""
        val elements = body.select("p, h1, h2, h3, h4, h5, h6, blockquote, img, table, pre, code, br")

        if (elements.isEmpty()) return body.text().trim()

        // 文本容器标签：若 img/br 的祖先是这些标签，说明它已由父级 walkInline 处理，顶层循环应跳过
        val TEXT_CONTAINER_TAGS = setOf("p", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre", "code")

        val sb = StringBuilder()
        for (el in elements) {
            when (el.tagName()) {
                "img" -> {
                    // 跳过已被父级文本容器（p/h1~h6/blockquote 等）通过 walkInline 处理过的 img，
                    // 否则内联角标/图片会被处理两次：一次在父 p 的 walkInline，一次作为独立 img 元素。
                    // 后者会被 append 到下一个段落之前，导致"下一段开头重复出现角标"的 bug。
                    val handledByAncestor = el.parents().any { it.tagName() in TEXT_CONTAINER_TAGS }
                    if (!handledByAncestor) {
                        if (isAnnotationIcon(el)) {
                            val (label, content) = resolveAnnotation(el)
                            sb.append("^$label|$content^")
                        } else {
                            val src = el.attr("src").ifEmpty { el.attr("data-src") }
                            if (src.isNotEmpty()) {
                                val localPath = imageResolver(src)
                                sb.append("[图片:${localPath ?: src}]\n")
                            }
                        }
                    }
                }
                "table" -> sb.append("[表格]\n${extractTableText(el)}\n")
                "br" -> {
                    // 同理：祖先为文本容器时，br 已由 walkInline 处理，跳过避免重复换行
                    val handledByAncestor = el.parents().any { it.tagName() in TEXT_CONTAINER_TAGS }
                    if (!handledByAncestor) {
                        sb.append("\n")
                    }
                }
                else -> {
                    // 文本块：遍历子节点，保留内联角标位置，避免其独占一行
                    val innerSb = StringBuilder()
                    for (child in el.childNodes()) {
                        walkInline(child, imageResolver, innerSb)
                    }
                    val inner = innerSb.toString().trim()
                    if (inner.isNotEmpty()) {
                        sb.append(inner).append("\n\n")
                    }
                }
            }
        }
        return sb.toString().trim()
    }

    /** 递归遍历节点，文本直接追加，角标 img 输出内联标记，普通 img 输出图片占位 */
    private suspend fun walkInline(node: Node, imageResolver: suspend (String) -> String?, sb: StringBuilder) {
        when (node) {
            is TextNode -> sb.append(node.text())
            is Element -> {
                when (node.tagName()) {
                    "img" -> {
                        if (isAnnotationIcon(node)) {
                            val (label, content) = resolveAnnotation(node)
                            sb.append("^$label|$content^")
                        } else {
                            val src = node.attr("src").ifEmpty { node.attr("data-src") }
                            if (src.isNotEmpty()) {
                                val localPath = imageResolver(src)
                                sb.append("[图片:${localPath ?: src}]\n")
                            }
                        }
                    }
                    "br" -> sb.append("\n")
                    else -> for (child in node.childNodes()) {
                        walkInline(child, imageResolver, sb)
                    }
                }
            }
        }
    }

    /** 判断是否为角标/注解类小图标 */
    private fun isAnnotationIcon(el: Element): Boolean {
        val labelText = "${el.attr("alt")} ${el.attr("title")}".lowercase()
        if (ANNOTATION_KEYWORDS.any { it in labelText }) return true
        val cls = el.attr("class").lowercase()
        if (cls.contains("note") || cls.contains("footnote") || cls.contains("annot") ||
            cls.contains("icon") || cls.contains("ref")
        ) return true
        // 尺寸启发式：明确给定宽高且很小，视为角标
        val w = el.attr("width").toIntOrNull()
        val h = el.attr("height").toIntOrNull()
        if ((w != null && w <= 60) || (h != null && h <= 60)) return true
        return false
    }

    /** 解析角标标签与内容：返回 (显示标签, 完整注释内容) */
    private fun resolveAnnotation(el: Element): Pair<String, String> {
        val alt = el.attr("alt").trim()
        val title = el.attr("title").trim()
        val raw = alt.ifBlank { title }.ifBlank { el.attr("aria-label").trim() }
        val label = when {
            "译" in raw -> "译"
            "注" in raw -> "注"
            raw.isNotEmpty() -> raw.take(2)
            else -> "注"
        }
        // 内容：取原始完整文本（去掉标签关键词后剩余的部分），若无额外内容则用原始全文
        val content = raw.takeIf { it.isNotEmpty() && it != label } ?: raw
        return Pair(label, content.ifBlank { "「$label」" })
    }

    fun extractTableText(table: Element): String =
        table.select("tr").joinToString("\n") { row ->
            row.select("td, th").joinToString(" | ") { it.text().trim() }
        }
}
