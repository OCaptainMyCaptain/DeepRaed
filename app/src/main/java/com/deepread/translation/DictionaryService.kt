package com.deepread.translation

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class DictResult(
    val word: String,
    val phonetic: String,
    val translation: String,
    val pos: String
)

class DictionaryService(private val context: Context) {

    private var db: SQLiteDatabase? = null

    private fun getDatabase(): SQLiteDatabase {
        if (db == null || !db!!.isOpen) {
            val dbPath = File(context.filesDir, "dictionary.db")
            if (!dbPath.exists()) {
                context.assets.open("dictionary.db").use { input ->
                    FileOutputStream(dbPath).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            db = SQLiteDatabase.openDatabase(dbPath.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        }
        return db!!
    }

    suspend fun lookup(word: String): DictResult? = withContext(Dispatchers.IO) {
        try {
            val database = getDatabase()
            val normalized = word.lowercase().trim()

            // 1. 精确匹配
            val exactResult = queryWord(database, normalized)
            if (exactResult != null) return@withContext exactResult

            // 2. 词形还原：尝试常见后缀移除
            val baseForms = getBaseForms(normalized)
            for (base in baseForms) {
                val result = queryWord(database, base)
                if (result != null) return@withContext result
            }

            null
        } catch (e: Exception) {
            Log.e("DictionaryService", "Lookup failed: ${e.message}")
            null
        }
    }

    private fun queryWord(database: SQLiteDatabase, word: String): DictResult? {
        val cursor = database.rawQuery(
            "SELECT word, phonetic, translation, pos FROM ecdict WHERE word = ? LIMIT 1",
            arrayOf(word)
        )
        return cursor.use {
            if (it.moveToFirst()) {
                DictResult(
                    word = it.getString(0),
                    phonetic = it.getString(1) ?: "",
                    translation = it.getString(2) ?: "",
                    pos = it.getString(3) ?: ""
                )
            } else null
        }
    }

    private fun getBaseForms(word: String): List<String> {
        val bases = mutableListOf<String>()

        // 规则变化
        if (word.endsWith("ied")) bases.add(word.removeSuffix("ied") + "y")
        if (word.endsWith("ied")) bases.add(word.removeSuffix("ied"))
        if (word.endsWith("ies")) bases.add(word.removeSuffix("ies") + "y")
        if (word.endsWith("es") && !word.endsWith("ses") && !word.endsWith("xes") && !word.endsWith("zes") && !word.endsWith("ches") && !word.endsWith("shes")) {
            bases.add(word.removeSuffix("es"))
        }
        if (word.endsWith("ed")) {
            bases.add(word.removeSuffix("ed"))
            bases.add(word.removeSuffix("ed") + "e")
            // 双写辅音+ed: stopped -> stop
            if (word.length > 4 && word[word.length - 3] == word[word.length - 4]) {
                bases.add(word.removeSuffix("ed").removeSuffix(word[word.length - 3].toString()))
            }
        }
        if (word.endsWith("ing")) {
            bases.add(word.removeSuffix("ing"))
            bases.add(word.removeSuffix("ing") + "e")
            bases.add(word.removeSuffix("ing") + "y")
            // 双写辅音+ing: running -> run
            if (word.length > 5 && word[word.length - 4] == word[word.length - 5]) {
                bases.add(word.removeSuffix("ing").removeSuffix(word[word.length - 4].toString()))
            }
        }
        if (word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us") && !word.endsWith("is")) {
            bases.add(word.removeSuffix("s"))
        }
        if (word.endsWith("er")) {
            bases.add(word.removeSuffix("er"))
            bases.add(word.removeSuffix("er") + "e")
        }
        if (word.endsWith("est")) bases.add(word.removeSuffix("est"))
        if (word.endsWith("ly")) {
            bases.add(word.removeSuffix("ly"))
            bases.add(word.removeSuffix("ly") + "le")
        }
        if (word.endsWith("ment")) bases.add(word.removeSuffix("ment"))
        if (word.endsWith("tion")) bases.add(word.removeSuffix("tion"))
        if (word.endsWith("ness")) bases.add(word.removeSuffix("ness"))
        if (word.endsWith("able")) bases.add(word.removeSuffix("able"))
        if (word.endsWith("ible")) bases.add(word.removeSuffix("ible"))

        return bases.distinct()
    }

    fun close() {
        db?.close()
        db = null
    }
}
