package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Entity(tableName = "dictionary_entries")
data class DictionaryEntryEntity(
    @PrimaryKey val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val meaningZh: String,
    val exampleEn: String
)

@Entity(tableName = "ai_context_cache")
data class AiContextCacheEntity(
    @PrimaryKey val cacheKey: String,
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val contextualMeaningZh: String,
    val sentenceTranslationZh: String,
    val memoryTip: String,
    val updatedAtMillis: Long
)

@Dao
interface LexSnapLocalDao {
    @Query("SELECT * FROM dictionary_entries WHERE word IN (:candidates)")
    suspend fun findByWords(candidates: List<String>): List<DictionaryEntryEntity>

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    suspend fun getDictionaryCount(): Int

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    fun observeDictionaryCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDictionaryEntries(entries: List<DictionaryEntryEntity>)

    @Query("SELECT * FROM ai_context_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getAiContext(cacheKey: String): AiContextCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAiContext(entry: AiContextCacheEntity)

    @Query("SELECT COUNT(*) FROM ai_context_cache")
    fun observeAiCacheCount(): Flow<Int>
}

@Database(
    entities = [DictionaryEntryEntity::class, AiContextCacheEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LexSnapDatabase : RoomDatabase() {
    abstract fun localDao(): LexSnapLocalDao

    companion object {
        @Volatile
        private var INSTANCE: LexSnapDatabase? = null

        fun getInstance(context: Context): LexSnapDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LexSnapDatabase::class.java,
                    "lexsnap_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object OfflineDictionarySeeder {
    private const val TAG = "DictSeeder"
    private const val ASSET_FILE = "offline_dictionary.tsv"

    suspend fun ensureSeeded(context: Context, dao: LexSnapLocalDao) {
        withContext(Dispatchers.IO) {
            try {
                if (dao.getDictionaryCount() >= 400) return@withContext
                val entries = mutableListOf<DictionaryEntryEntity>()
                context.assets.open(ASSET_FILE).bufferedReader().useLines { lines ->
                    lines.forEach { rawLine ->
                        val line = rawLine.trim()
                        if (line.isEmpty()) return@forEach
                        val cols = line.split('\t')
                        if (cols.size >= 5) {
                            val word = cols[0].trim().lowercase()
                            if (word.isNotEmpty()) {
                                entries.add(
                                    DictionaryEntryEntity(
                                        word = word,
                                        phonetic = cols[1].trim(),
                                        partOfSpeech = cols[2].trim(),
                                        meaningZh = cols[3].trim(),
                                        exampleEn = cols[4].trim()
                                    )
                                )
                            }
                        }
                    }
                }
                if (entries.isNotEmpty()) {
                    dao.insertDictionaryEntries(entries)
                    Log.d(TAG, "Seeded ${entries.size} offline dictionary entries into Room.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to seed offline dictionary", e)
            }
        }
    }
}
