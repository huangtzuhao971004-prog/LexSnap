package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.AiContextCacheEntity
import com.example.data.local.DictionaryEntryEntity
import com.example.data.local.LexSnapLocalDao
import com.example.domain.WordLemmatizer
import com.example.domain.WordTokenizer
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class OfflineLookupResult(
    val queriedWord: String,
    val matchedLemma: String,
    val entry: DictionaryEntryEntity?
)

data class AiWordContext(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val contextualMeaningZh: String,
    val sentenceTranslationZh: String,
    val memoryTip: String,
    val fromCache: Boolean
)

sealed interface AiContextState {
    data object Idle : AiContextState
    data object Loading : AiContextState
    data object OfflineUnavailable : AiContextState
    data class Success(val data: AiWordContext) : AiContextState
    data class Error(val message: String) : AiContextState
}

class DictionaryAndAiRepository(
    private val context: Context,
    private val localDao: LexSnapLocalDao
) {
    val dictionaryCountFlow: Flow<Int> = localDao.observeDictionaryCount()
    val aiCacheCountFlow: Flow<Int> = localDao.observeAiCacheCount()

    private val wordContextSchema = Schema.obj(
        properties = mapOf(
            "lemma" to Schema.string(description = "Base dictionary form of the English word"),
            "phonetic" to Schema.string(description = "US IPA phonetic transcription enclosed in slashes, e.g. /ˈkɑːn.tekst/"),
            "partOfSpeech" to Schema.string(description = "Short part of speech in this sentence, e.g. n., v., adj., adv."),
            "contextualMeaningZh" to Schema.string(description = "Concise Traditional Chinese (繁體中文) meaning of this exact word in the given sentence"),
            "sentenceTranslationZh" to Schema.string(description = "Natural Traditional Chinese (繁體中文) translation of the full English sentence"),
            "memoryTip" to Schema.string(description = "One brief, practical Traditional Chinese tip or collocation note (under 40 Chinese characters) to remember the word")
        )
    )

    private fun createContextConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = wordContextSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createContextConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createContextConfig(ThinkingLevel.MINIMAL)
        )
    }

    suspend fun lookupOffline(rawWord: String): OfflineLookupResult {
        val candidates = WordLemmatizer.candidateLemmas(rawWord)
        if (candidates.isEmpty()) {
            return OfflineLookupResult(rawWord, rawWord.lowercase(), null)
        }
        val matches = localDao.findByWords(candidates)
        val byWord = matches.associateBy { it.word }
        for (candidate in candidates) {
            val found = byWord[candidate]
            if (found != null) {
                return OfflineLookupResult(
                    queriedWord = rawWord,
                    matchedLemma = found.word,
                    entry = found
                )
            }
        }
        return OfflineLookupResult(
            queriedWord = rawWord,
            matchedLemma = candidates.first(),
            entry = null
        )
    }

    suspend fun fetchContextualExplanation(
        word: String,
        sentence: String,
        forceRefresh: Boolean = false
    ): AiContextState {
        val normalized = WordTokenizer.normalizeWord(word)
        val trimmedSentence = sentence.trim().take(500)
        val cacheKey = "${normalized}::${trimmedSentence.lowercase().hashCode()}"

        if (!forceRefresh) {
            localDao.getAiContext(cacheKey)?.let { cached ->
                return AiContextState.Success(
                    AiWordContext(
                        word = cached.word,
                        phonetic = cached.phonetic,
                        partOfSpeech = cached.partOfSpeech,
                        contextualMeaningZh = cached.contextualMeaningZh,
                        sentenceTranslationZh = cached.sentenceTranslationZh,
                        memoryTip = cached.memoryTip,
                        fromCache = true
                    )
                )
            }
        }

        if (!isNetworkAvailable()) {
            return AiContextState.OfflineUnavailable
        }

        val prompt = buildString {
            appendLine("You are an English-to-Traditional-Chinese (繁體中文，台灣用語) vocabulary tutor.")
            appendLine("Target word: \"$word\"")
            appendLine("Sentence: \"$trimmedSentence\"")
            appendLine("Explain the exact meaning of the target word as used in this sentence, provide its US IPA phonetic, part of speech in this sentence, a natural Traditional Chinese translation of the full sentence, and a concise memory or usage tip in Traditional Chinese.")
        }

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (jsonString.isBlank()) {
                return AiContextState.Error("AI 未回傳語境解析內容，請稍後重試。")
            }

            val json = JSONObject(jsonString)
            val result = AiWordContext(
                word = json.optString("lemma", word).ifBlank { word },
                phonetic = json.optString("phonetic", ""),
                partOfSpeech = json.optString("partOfSpeech", ""),
                contextualMeaningZh = json.optString("contextualMeaningZh", ""),
                sentenceTranslationZh = json.optString("sentenceTranslationZh", ""),
                memoryTip = json.optString("memoryTip", ""),
                fromCache = false
            )

            if (result.contextualMeaningZh.isNotBlank()) {
                localDao.upsertAiContext(
                    AiContextCacheEntity(
                        cacheKey = cacheKey,
                        word = result.word,
                        phonetic = result.phonetic,
                        partOfSpeech = result.partOfSpeech,
                        contextualMeaningZh = result.contextualMeaningZh,
                        sentenceTranslationZh = result.sentenceTranslationZh,
                        memoryTip = result.memoryTip,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                AiContextState.Success(result)
            } else {
                AiContextState.Error("無法解析 AI 回應內容，請點擊重試。")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI context lookup timed out", e)
            AiContextState.Error("語境解析逾時，請檢查網路後重試。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI context lookup failed", e)
            AiContextState.Error(e.localizedMessage ?: "AI 語境解析失敗，請稍後再試。")
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private companion object {
        const val TAG = "DictAndAiRepo"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
