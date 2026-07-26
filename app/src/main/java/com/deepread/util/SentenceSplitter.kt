package com.deepread.util

import java.text.BreakIterator
import java.util.Locale

object SentenceSplitter {
    // 图片标记正则：[图片:path]
    private val imagePattern = Regex("\\[图片:[^\\]]*\\]")
    // 表格标记正则：[表格]
    private val tablePattern = Regex("\\[表格].*")
    // 常见缩写/人名中的句号模式：如 J.K. Dr. Mr. Mrs. Ms. etc. Inc. Ltd. Jr. Sr.
    private val abbreviationPattern = Regex("\\b[A-Z]\\.[A-Z]?\\.|\\b(Dr|Mr|Mrs|Ms|Prof|Sr|Jr|Inc|Ltd|Corp|vs|etc|approx|dept|est|vol)\\.")

    fun split(text: String, locale: Locale = Locale.getDefault()): List<String> {
        // 先移除图片和表格标记
        val cleanText = text.replace(imagePattern, "").replace(tablePattern, "")

        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(cleanText)
        val rawSentences = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val sentence = cleanText.substring(start, end).trim()
            if (sentence.isNotBlank()) {
                rawSentences.add(sentence)
            }
            start = end
            end = iterator.next()
        }

        // 后处理：合并因缩写/人名中的句号而错误分割的片段
        return mergeAbbreviations(rawSentences)
    }

    private fun mergeAbbreviations(sentences: List<String>): List<String> {
        if (sentences.size <= 1) return sentences

        val merged = mutableListOf<String>()
        var current = sentences[0]

        for (i in 1 until sentences.size) {
            val next = sentences[i]
            // 如果当前片段很短（< 5个单词）且以缩写模式结尾，合并到下一句
            val currentWordCount = current.split("\\s+".toRegex()).size
            val endsWithAbbreviation = abbreviationPattern.containsMatchIn(current.takeLast(10))

            if (currentWordCount <= 3 && endsWithAbbreviation) {
                // 合并：当前片段 + 下一句
                current = "$current $next"
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }
}
