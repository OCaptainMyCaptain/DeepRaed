package com.deepread.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.deepread.data.db.entity.TranslationCache

@Dao
interface TranslationCacheDao {
    @Query("SELECT * FROM translation_cache WHERE text = :text AND engine = :engine AND expireTime > :now LIMIT 1")
    suspend fun getCache(text: String, engine: String, now: Long = System.currentTimeMillis()): TranslationCache?

    @Query("SELECT * FROM translation_cache WHERE text = :text AND expireTime > :now LIMIT 1")
    suspend fun getWordCache(text: String, now: Long = System.currentTimeMillis()): TranslationCache?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(cache: TranslationCache)

    @Query("DELETE FROM translation_cache WHERE expireTime < :now")
    suspend fun deleteExpired(now: Long = System.currentTimeMillis())

    @Query("DELETE FROM translation_cache WHERE text = :text AND isWord = 1")
    suspend fun deleteWordCache(text: String)
}
