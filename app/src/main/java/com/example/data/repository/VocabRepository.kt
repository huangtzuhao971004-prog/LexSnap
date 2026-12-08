package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.UserPreferences
import com.example.data.model.VocabCard
import com.example.domain.MasteryLevel
import com.example.domain.ReviewGrade
import com.example.domain.Sm2Scheduler
import com.example.domain.WordTokenizer
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class VocabRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun vocabDocId(normalizedWord: String): String {
        val sanitized = normalizedWord.lowercase(Locale.US)
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .trim('_')
            .take(100)
        return if (sanitized.isNotEmpty()) sanitized else "word_${normalizedWord.hashCode().toUInt()}"
    }

    fun observeVocabCards(userId: String): Flow<List<VocabCard>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/vocab"
        emitAll(
            db.collection("users").document(uid).collection("vocab")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VocabCard::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserPreferences(userId: String): Flow<UserPreferences?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/settings/$PREFERENCES_DOC_ID"
        emitAll(
            db.collection("users").document(uid).collection("settings").document(PREFERENCES_DOC_ID)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveWord(
        word: String,
        meaningZh: String,
        phonetic: String?,
        partOfSpeech: String?,
        sourceSentence: String?,
        sentenceTranslationZh: String?,
        contextNote: String?,
        existingCard: VocabCard? = null
    ): Result<String> {
        val normalized = WordTokenizer.normalizeWord(word).take(80)
        val cleanWord = word.trim().take(80)
        val cleanMeaning = meaningZh.trim().take(400)
        if (normalized.isEmpty() || cleanWord.isEmpty() || cleanMeaning.isEmpty()) {
            return Result.failure(IllegalArgumentException("單字與中文釋義不可為空。"))
        }

        val docId = existingCard?.id?.takeIf { it.isNotBlank() } ?: vocabDocId(normalized)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/vocab/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("vocab").document(docId)
            docPath = docRef.path

            val cleanPhonetic = phonetic?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
            val cleanPos = partOfSpeech?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
            val cleanSentence = sourceSentence?.trim()?.takeIf { it.isNotEmpty() }?.take(600)
            val cleanTrans = sentenceTranslationZh?.trim()?.takeIf { it.isNotEmpty() }?.take(600)
            val cleanNote = contextNote?.trim()?.takeIf { it.isNotEmpty() }?.take(800)

            val docExists = existingCard != null || docRef.get().await().exists()
            if (docExists) {
                val updatePayload = mutableMapOf<String, Any>(
                    "meaningZh" to cleanMeaning,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                cleanPhonetic?.let { updatePayload["phonetic"] = it }
                cleanPos?.let { updatePayload["partOfSpeech"] = it }
                cleanSentence?.let { updatePayload["sourceSentence"] = it }
                cleanTrans?.let { updatePayload["sentenceTranslationZh"] = it }
                cleanNote?.let { updatePayload["contextNote"] = it }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf<String, Any?>(
                    "userId" to uid,
                    "word" to cleanWord,
                    "normalizedWord" to normalized,
                    "phonetic" to cleanPhonetic,
                    "partOfSpeech" to cleanPos,
                    "meaningZh" to cleanMeaning,
                    "sourceSentence" to cleanSentence,
                    "sentenceTranslationZh" to cleanTrans,
                    "contextNote" to cleanNote,
                    "repetitions" to 0L,
                    "intervalDays" to 0L,
                    "easeFactor" to 2.5,
                    "nextReviewAtMillis" to System.currentTimeMillis(),
                    "masteryLevel" to MasteryLevel.NEW.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordReviewGrade(card: VocabCard, grade: ReviewGrade): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/vocab/${card.id}"
        return try {
            val uid = requireUserId()
            require(card.id.isNotBlank()) { "Vocab card ID must not be blank." }
            val result = Sm2Scheduler.schedule(
                currentRepetitions = card.repetitions.toInt(),
                currentIntervalDays = card.intervalDays.toInt(),
                currentEaseFactor = card.easeFactor,
                grade = grade
            )
            val docRef = db.collection("users").document(uid).collection("vocab").document(card.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "repetitions" to result.repetitions.toLong(),
                    "intervalDays" to result.intervalDays.toLong(),
                    "easeFactor" to result.easeFactor,
                    "nextReviewAtMillis" to result.nextReviewAtMillis,
                    "masteryLevel" to result.masteryLevel.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateWordDetails(
        cardId: String,
        meaningZh: String,
        contextNote: String?,
        sourceSentence: String?
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/vocab/$cardId"
        return try {
            val uid = requireUserId()
            require(cardId.isNotBlank()) { "Vocab card ID must not be blank." }
            val cleanMeaning = meaningZh.trim().take(400)
            require(cleanMeaning.isNotEmpty()) { "中文釋義不可為空。" }

            val docRef = db.collection("users").document(uid).collection("vocab").document(cardId)
            docPath = docRef.path
            val payload = mutableMapOf<String, Any>(
                "meaningZh" to cleanMeaning,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val cleanNote = contextNote?.trim()?.take(800)
            if (cleanNote != null) {
                payload["contextNote"] = cleanNote
            }
            val cleanSentence = sourceSentence?.trim()?.take(600)
            if (cleanSentence != null) {
                payload["sourceSentence"] = cleanSentence
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteWord(cardId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/vocab/$cardId"
        return try {
            val uid = requireUserId()
            require(cardId.isNotBlank()) { "Vocab card ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("vocab").document(cardId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveReminderPreferences(
        reminderEnabled: Boolean,
        reminderHour: Int,
        reminderMinute: Int,
        dailyGoal: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/$PREFERENCES_DOC_ID"
        return try {
            val uid = requireUserId()
            val safeHour = reminderHour.coerceIn(0, 23).toLong()
            val safeMinute = reminderMinute.coerceIn(0, 59).toLong()
            val safeGoal = dailyGoal.coerceIn(1, 200).toLong()

            val docRef = db.collection("users").document(uid)
                .collection("settings").document(PREFERENCES_DOC_ID)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "reminderEnabled" to reminderEnabled,
                        "reminderHour" to safeHour,
                        "reminderMinute" to safeMinute,
                        "dailyGoal" to safeGoal,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "reminderEnabled" to reminderEnabled,
                        "reminderHour" to safeHour,
                        "reminderMinute" to safeMinute,
                        "dailyGoal" to safeGoal,
                        "streakDays" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordStudyActivity(currentPrefs: UserPreferences?): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/$PREFERENCES_DOC_ID"
        return try {
            val uid = requireUserId()
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val today = fmt.format(Date())
            val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
            val yesterday = fmt.format(yesterdayCal.time)

            val prevDate = currentPrefs?.lastReviewedDate
            val prevStreak = currentPrefs?.streakDays ?: 0L
            val newStreak = when (prevDate) {
                today -> maxOf(1L, prevStreak)
                yesterday -> prevStreak + 1L
                else -> 1L
            }.coerceIn(0L, 100000L)

            val docRef = db.collection("users").document(uid)
                .collection("settings").document(PREFERENCES_DOC_ID)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "streakDays" to newStreak,
                        "lastReviewedDate" to today,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "reminderEnabled" to false,
                        "reminderHour" to 20L,
                        "reminderMinute" to 0L,
                        "dailyGoal" to 10L,
                        "streakDays" to newStreak,
                        "lastReviewedDate" to today,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val PREFERENCES_DOC_ID = "preferences"
    }
}
