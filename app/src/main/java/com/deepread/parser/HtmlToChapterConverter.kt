package com.deepread.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 共享的 HTML → 章节纯文本 转换器。
 * 被 [EpubParser] 与 [MobiParser] 复用，保证不同来源的正文映射规则一致。
 *
 * 映射规则（与既有 EPUB 管线保持一致）：
 * - p / h1~h6 / blockquote / pre / code → 文本段落，段间以空行(\n\n)分隔
 * - img → 经 [imageResolver] 落盘为本地路径，输出 [图片:本地路径]；
 *         角标/注解类小图标同样走图片路径，由阅读器按实际尺寸判定为 32dp 小图（独占一行）
 * - table → [表格] + 单元格文本
 * - br → 换行
 *
 * @param imageResolver 图片解析回调：传入 img 的 src，返回落盘后的本地路径；
 *                      返回 null 时保留 [图片:src] 占位（MOBI v1 即采用此行为）。
 */
object HtmlToChapterConverter {

    suspend fun cleanHtml(html: String, imageResolver: suspend (String) -> String?): String {
        val doc = Jsoup.parse(html)
        val body = doc.body() ?: return ""
        val elements = body.select("p, h1, h2, h3, h4, h5, h6, blockquote, img, table, pre, code, br")

        if (elements.isEmpty()) return body.text().trim()

        return buildString {
            for (el in elements) {
                when (el.tagName()) {
                    "img" -> {
                        val src = el.attr("src").ifEmpty { el.attr("data-src") }
                        if (src.isNotEmpty()) {
                            val localPath = imageResolver(src)
                            append("[图片:${localPath ?: src}]\n")
                        }
                    }
                    "table" -> append("[表格]\n${extractTableText(el)}\n")
                    "br" -> append("\n")
                    else -> {
                        val text = el.text().trim()
                        if (text.isNotEmpty()) {
                            append(text)
                            append("\n\n")
                        }
                    }
                }
            }
        }.trim()
    }

    fun extractTableText(table: Element): String =
        table.select("tr").joinToString("\n") { row ->
            row.select("td, th").joinToString(" | ") { it.text().trim() }
        }
}
