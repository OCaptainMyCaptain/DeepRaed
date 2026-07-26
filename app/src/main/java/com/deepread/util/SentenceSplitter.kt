package com.deepread.util

import java.text.BreakIterator
import java.util.Locale

object SentenceSplitter {
    // 图片标记正则：[图片:path]
    private val imagePattern = Regex("\\[图片:[^\\]]*\\]")
    // 表格标记正则：[表格]
    private val tablePattern = Regex("\\[表格].*")

    fun split(text: String, locale: Locale = Locale.getDefault()): List<String> {
        // 先移除图片和表格标记，避免 TTS 朗读这些内容
        val cleanText = text.replace(imagePattern, "").replace(tablePattern, "")

        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(cleanText)
        val sentences = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val sentence = cleanText.substring(start, end).trim()
            if (sentence.isNotBlank()) {
                sentences.add(sentence)
            }
            start = end
            end = iterator.next()
        }
        return sentences
    }
}
