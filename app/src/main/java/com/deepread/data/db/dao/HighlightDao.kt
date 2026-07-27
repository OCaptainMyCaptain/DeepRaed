package com.deepread.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.deepread.data.db.entity.Highlight
import kotlinx.coroutines.flow.Flow

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex, paragraphIndex")
    fun getHighlightsByBookId(bookId: Long): Flow<List<Highlight>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex ORDER BY paragraphIndex, startOffset")
    fun getHighlightsByChapter(bookId: Long, chapterIndex: Int): Flow<List<Highlight>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex AND selectedText = :selectedText AND noteId IS NULL LIMIT 1")
    suspend fun findHighlightWithoutNote(bookId: Long, chapterIndex: Int, selectedText: String): Highlight?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(highlight: Highlight): Long

    @Update
    suspend fun update(highlight: Highlight)

    @Delete
    suspend fun delete(highlight: Highlight)

    @Query("DELETE FROM highlights WHERE noteId = :noteId")
    suspend fun deleteByNoteId(noteId: Long)
}
