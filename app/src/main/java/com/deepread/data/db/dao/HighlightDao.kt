package com.deepread.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.deepread.data.db.entity.Highlight
import kotlinx.coroutines.flow.Flow

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex, paragraphIndex")
    fun getHighlightsByBookId(bookId: Long): Flow<List<Highlight>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex ORDER BY paragraphIndex, startOffset")
    fun getHighlightsByChapter(bookId: Long, chapterIndex: Int): Flow<List<Highlight>>

    @Insert
    suspend fun insert(highlight: Highlight): Long

    @Delete
    suspend fun delete(highlight: Highlight)

    @Query("DELETE FROM highlights WHERE noteId = :noteId")
    suspend fun deleteByNoteId(noteId: Long)
}
