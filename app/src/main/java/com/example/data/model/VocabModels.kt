package com.example.data.model

import androidx.annotation.Keep
import com.example.domain.MasteryLevel
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class VocabCard(
    @DocumentId val id: String = "",
    val userId: String = "",
    val word: String = "",
    val normalizedWord: String = "",
    val phonetic: String? = null,
    val partOfSpeech: String? = null,
    val meaningZh: String = "",
    val sourceSentence: String? = null,
    val sentenceTranslationZh: String? = null,
    val contextNote: String? = null,
    val repetitions: Long = 0L,
    val intervalDays: Long = 0L,
    val easeFactor: Double = 2.5,
    val nextReviewAtMillis: Long = 0L,
    val masteryLevel: String = MasteryLevel.NEW.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun masteryEnum(): MasteryLevel = MasteryLevel.fromRaw(masteryLevel)

    fun isDue(nowMillis: Long = System.currentTimeMillis()): Boolean {
        return nextReviewAtMillis <= nowMillis
    }
}

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val reminderEnabled: Boolean = false,
    val reminderHour: Long = 20L,
    val reminderMinute: Long = 0L,
    val dailyGoal: Long = 10L,
    val streakDays: Long = 0L,
    val lastReviewedDate: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
