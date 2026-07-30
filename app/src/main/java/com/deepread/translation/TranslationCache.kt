package com.deepread.translation

import com.deepread.data.db.dao.TranslationCacheDao
import com.deepread.data.db.entity.TranslationCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TranslationCache @Inject constructor(
    private val cacheDao: TranslationCacheDao
) {
    private val ttlMs = 7 * 24 * 60 * 60 * 1000L // 7 days

    suspend fun getCached(text: String, engine: String): String? = withContext(Dispatchers.IO) {
        if (isWord(text)) {
            // 单词：只取最新的缓存
            cacheDao.getWordCache(text)?.result
        } else {
            // 句子：按引擎分别缓存
            cacheDao.getCache(text, engine)?.result
        }
    }

    suspend fun save(text: String, engine: String, result: String) = withContext(Dispatchers.IO) {
        val isWord = isWord(text)
        if (isWord) {
            // 单词：先删除旧缓存，再保存新的
            cacheDao.deleteWordCache(text)
        }
        cacheDao.insert(
            TranslationCache(
                text = text,
                engine = engine,
                result = result,
                isWord = isWord,
                expireTime = System.currentTimeMillis() + ttlMs
            )
        )
    }

    /** AI 分析结果缓存：以 analysis::<engine> 为 key，避免与翻译缓存冲突。 */
    suspend fun getCachedAnalysis(text: String, engine: String): String? = withContext(Dispatchers.IO) {
        cacheDao.getCache(text, "analysis::$engine")?.result
    }

    suspend fun saveAnalysis(text: String, engine: String, result: String) = withContext(Dispatchers.IO) {
        cacheDao.insert(
            TranslationCache(
                text = text,
                engine = "analysis::$engine",
                result = result,
                isWord = false,
                expireTime = System.currentTimeMillis() + ttlMs
            )
        )
    }

    private fun isWord(text: String): Boolean {
        val trimmed = text.trim()
        // 单词判定：只包含字母和空格，且长度 < 30
        return trimmed.length < 30 && trimmed.all { it.isLetter() || it == ' ' }
    }
}
