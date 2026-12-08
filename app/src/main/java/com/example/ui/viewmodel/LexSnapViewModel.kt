package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LocalReminderSettings
import com.example.data.local.LocalReminderStore
import com.example.data.model.UserPreferences
import com.example.data.model.VocabCard
import com.example.data.repository.AiContextState
import com.example.data.repository.DictionaryAndAiRepository
import com.example.data.repository.OfflineLookupResult
import com.example.data.repository.VocabRepository
import com.example.domain.MasteryLevel
import com.example.domain.PronunciationSpeaker
import com.example.domain.ReviewGrade
import com.example.domain.SentenceToken
import com.example.domain.TextRecognitionService
import com.example.domain.WordTokenizer
import com.example.notifications.DailyReminderScheduler
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface VocabListUiState {
    data object Loading : VocabListUiState
    data class Success(val cards: List<VocabCard>) : VocabListUiState
    data class Error(val message: String) : VocabListUiState
}

enum class LibraryFilter {
    ALL, DUE, LEARNING, MASTERED
}

data class WordLookupSheetState(
    val tappedWord: String,
    val normalizedWord: String,
    val sourceSentence: String,
    val offlineResult: OfflineLookupResult?,
    val aiContextState: AiContextState = AiContextState.Idle,
    val editableMeaning: String = "",
    val editableNote: String = "",
    val isSaving: Boolean = false
)

data class ScanUiState(
    val rawText: String = "",
    val tokens: List<SentenceToken> = emptyList(),
    val isRecognizing: Boolean = false,
    val showCamera: Boolean = false,
    val showManualInputDialog: Boolean = false,
    val scanError: String? = null,
    val lookupSheet: WordLookupSheetState? = null
)

data class ReviewUiState(
    val practiceAllMode: Boolean = false,
    val isFlipped: Boolean = false,
    val reviewedCountThisSession: Int = 0,
    val reviewedCardIdsThisSession: Set<String> = emptySet(),
    val isGrading: Boolean = false
)

class LexSnapViewModel(
    private val currentUserId: String,
    private val vocabRepository: VocabRepository,
    private val dictAiRepository: DictionaryAndAiRepository,
    private val localReminderStore: LocalReminderStore,
    private val textRecognitionService: TextRecognitionService,
    private val speaker: PronunciationSpeaker,
    private val reminderScheduler: DailyReminderScheduler
) : ViewModel() {

    val vocabUiState: StateFlow<VocabListUiState> = vocabRepository.observeVocabCards(currentUserId)
        .map<List<VocabCard>, VocabListUiState> { cards ->
            VocabListUiState.Success(cards)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing vocabulary library", rootError)
            emit(VocabListUiState.Error(rootError.localizedMessage ?: "無法讀取雲端單字庫"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = VocabListUiState.Loading
        )

    val cloudPreferences: StateFlow<UserPreferences?> =
        vocabRepository.observeUserPreferences(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing user preferences", firestoreError ?: error)
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = null
            )

    val localReminderSettings: StateFlow<LocalReminderSettings> = localReminderStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LocalReminderSettings()
        )

    val dictionaryStats: StateFlow<Pair<Int, Int>> = combine(
        dictAiRepository.dictionaryCountFlow,
        dictAiRepository.aiCacheCountFlow
    ) { dictCount, aiCount -> dictCount to aiCount }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = 0 to 0
        )

    private val _scanState = MutableStateFlow(ScanUiState())
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _reviewState = MutableStateFlow(ReviewUiState())
    val reviewState: StateFlow<ReviewUiState> = _reviewState.asStateFlow()

    private val _librarySearchQuery = MutableStateFlow("")
    val librarySearchQuery: StateFlow<String> = _librarySearchQuery.asStateFlow()

    private val _libraryFilter = MutableStateFlow(LibraryFilter.ALL)
    val libraryFilter: StateFlow<LibraryFilter> = _libraryFilter.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var aiLookupJob: Job? = null

    init {
        // Keep local cached due count & reminder schedule aligned with cloud data
        viewModelScope.launch {
            vocabUiState.collect { state ->
                if (state is VocabListUiState.Success) {
                    val now = System.currentTimeMillis()
                    val dueCount = state.cards.count { it.isDue(now) }
                    localReminderStore.updateCachedDueCount(dueCount)
                }
            }
        }
        viewModelScope.launch {
            cloudPreferences.collect { prefs ->
                if (prefs != null) {
                    localReminderStore.saveReminder(
                        enabled = prefs.reminderEnabled,
                        hour = prefs.reminderHour.toInt(),
                        minute = prefs.reminderMinute.toInt(),
                        dailyGoal = prefs.dailyGoal.toInt()
                    )
                    if (prefs.reminderEnabled) {
                        reminderScheduler.scheduleDaily(
                            hour = prefs.reminderHour.toInt(),
                            minute = prefs.reminderMinute.toInt()
                        )
                    } else {
                        reminderScheduler.cancelDaily()
                    }
                }
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun pronounce(text: String) {
        speaker.speak(text)
    }

    // --- Scan & OCR ---

    fun openCamera() {
        _scanState.update { it.copy(showCamera = true, scanError = null) }
    }

    fun closeCamera() {
        _scanState.update { it.copy(showCamera = false) }
    }

    fun openManualInputDialog() {
        _scanState.update { it.copy(showManualInputDialog = true, scanError = null) }
    }

    fun closeManualInputDialog() {
        _scanState.update { it.copy(showManualInputDialog = false) }
    }

    fun applyManualText(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val tokens = WordTokenizer.tokenize(cleaned)
        _scanState.update {
            it.copy(
                rawText = cleaned,
                tokens = tokens,
                showManualInputDialog = false,
                showCamera = false,
                scanError = null
            )
        }
    }

    fun loadSampleSentence() {
        val samples = listOf(
            "Consistent daily reading helps you acquire nuanced vocabulary naturally, while spaced repetition strengthens long-term retention.",
            "Minimalist design eliminates unnecessary friction so readers can concentrate deeply on every compelling passage.",
            "Whenever you encounter an unfamiliar expression in print, capture the sentence immediately to preserve its authentic context."
        )
        val current = _scanState.value.rawText
        val next = samples.firstOrNull { it != current } ?: samples.first()
        applyManualText(next)
    }

    fun clearScannedText() {
        _scanState.update {
            it.copy(rawText = "", tokens = emptyList(), scanError = null, lookupSheet = null)
        }
    }

    fun recognizeImageUri(uri: Uri) {
        viewModelScope.launch {
            _scanState.update { it.copy(isRecognizing = true, scanError = null, showCamera = false) }
            val result = textRecognitionService.recognizeFromUri(uri)
            handleOcrResult(result)
        }
    }

    fun recognizeCapturedBitmap(bitmap: Bitmap, rotationDegrees: Int) {
        viewModelScope.launch {
            _scanState.update { it.copy(isRecognizing = true, scanError = null, showCamera = false) }
            val result = textRecognitionService.recognizeFromBitmap(bitmap, rotationDegrees)
            handleOcrResult(result)
        }
    }

    private fun handleOcrResult(result: Result<String>) {
        result.fold(
            onSuccess = { text ->
                if (text.isBlank()) {
                    _scanState.update {
                        it.copy(
                            isRecognizing = false,
                            scanError = "圖片中未偵測到清晰英文文字，請對焦後重拍或改用手動輸入。"
                        )
                    }
                } else {
                    _scanState.update {
                        it.copy(
                            rawText = text,
                            tokens = WordTokenizer.tokenize(text),
                            isRecognizing = false,
                            scanError = null
                        )
                    }
                }
            },
            onFailure = { error ->
                _scanState.update {
                    it.copy(
                        isRecognizing = false,
                        scanError = error.localizedMessage ?: "文字辨識失敗，請再試一次。"
                    )
                }
            }
        )
    }

    // --- Word Lookup Sheet ---

    fun onWordTapped(token: SentenceToken) {
        if (!token.isWord || token.normalizedWord.isBlank()) return
        aiLookupJob?.cancel()

        viewModelScope.launch {
            val offlineResult = dictAiRepository.lookupOffline(token.text)
            val savedCards = (vocabUiState.value as? VocabListUiState.Success)?.cards.orEmpty()
            val lemmaNorm = WordTokenizer.normalizeWord(offlineResult.matchedLemma)
            val existing = savedCards.firstOrNull {
                it.normalizedWord == token.normalizedWord || it.normalizedWord == lemmaNorm
            }

            val initialMeaning = existing?.meaningZh
                ?: offlineResult.entry?.meaningZh
                ?: ""
            val initialNote = existing?.contextNote ?: ""

            _scanState.update {
                it.copy(
                    lookupSheet = WordLookupSheetState(
                        tappedWord = token.text,
                        normalizedWord = lemmaNorm.ifBlank { token.normalizedWord },
                        sourceSentence = token.sentence,
                        offlineResult = offlineResult,
                        aiContextState = AiContextState.Loading,
                        editableMeaning = initialMeaning,
                        editableNote = initialNote
                    )
                )
            }

            triggerAiContextLookup(
                word = token.text,
                sentence = token.sentence,
                forceRefresh = false
            )
        }
    }

    fun retryAiContextLookup() {
        val sheet = _scanState.value.lookupSheet ?: return
        triggerAiContextLookup(sheet.tappedWord, sheet.sourceSentence, forceRefresh = true)
    }

    private fun triggerAiContextLookup(word: String, sentence: String, forceRefresh: Boolean) {
        aiLookupJob?.cancel()
        aiLookupJob = viewModelScope.launch {
            _scanState.update { state ->
                state.copy(
                    lookupSheet = state.lookupSheet?.copy(aiContextState = AiContextState.Loading)
                )
            }
            val aiState = dictAiRepository.fetchContextualExplanation(
                word = word,
                sentence = sentence,
                forceRefresh = forceRefresh
            )
            _scanState.update { state ->
                val currentSheet = state.lookupSheet ?: return@update state
                val updatedMeaning = if (
                    currentSheet.editableMeaning.isBlank() && aiState is AiContextState.Success
                ) {
                    aiState.data.contextualMeaningZh
                } else {
                    currentSheet.editableMeaning
                }
                val updatedNote = if (
                    currentSheet.editableNote.isBlank() && aiState is AiContextState.Success
                ) {
                    aiState.data.memoryTip
                } else {
                    currentSheet.editableNote
                }
                state.copy(
                    lookupSheet = currentSheet.copy(
                        aiContextState = aiState,
                        editableMeaning = updatedMeaning,
                        editableNote = updatedNote
                    )
                )
            }
        }
    }

    fun updateLookupMeaning(newMeaning: String) {
        _scanState.update { state ->
            state.copy(lookupSheet = state.lookupSheet?.copy(editableMeaning = newMeaning))
        }
    }

    fun dismissLookupSheet() {
        aiLookupJob?.cancel()
        _scanState.update { it.copy(lookupSheet = null) }
    }

    fun saveWordFromLookupSheet(existingCard: VocabCard?) {
        val sheet = _scanState.value.lookupSheet ?: return
        val aiSuccess = (sheet.aiContextState as? AiContextState.Success)?.data
        val offlineEntry = sheet.offlineResult?.entry

        val displayWord = offlineEntry?.word
            ?: aiSuccess?.word?.takeIf { it.isNotBlank() }
            ?: sheet.tappedWord
        val meaning = sheet.editableMeaning.trim()
            .ifBlank { aiSuccess?.contextualMeaningZh.orEmpty() }
            .ifBlank { offlineEntry?.meaningZh.orEmpty() }

        if (meaning.isBlank()) {
            showMessage("請先輸入中文釋義，或等待 AI 語境解析完成後再收藏。")
            return
        }

        val phonetic = aiSuccess?.phonetic?.takeIf { it.isNotBlank() } ?: offlineEntry?.phonetic
        val pos = aiSuccess?.partOfSpeech?.takeIf { it.isNotBlank() } ?: offlineEntry?.partOfSpeech
        val sentenceTranslation = aiSuccess?.sentenceTranslationZh?.takeIf { it.isNotBlank() }
        val note = sheet.editableNote.trim()
            .ifBlank { aiSuccess?.memoryTip.orEmpty() }
            .takeIf { it.isNotBlank() }

        viewModelScope.launch {
            _scanState.update { it.copy(lookupSheet = it.lookupSheet?.copy(isSaving = true)) }
            val result = vocabRepository.saveWord(
                word = displayWord,
                meaningZh = meaning,
                phonetic = phonetic,
                partOfSpeech = pos,
                sourceSentence = sheet.sourceSentence,
                sentenceTranslationZh = sentenceTranslation,
                contextNote = note,
                existingCard = existingCard
            )
            _scanState.update { it.copy(lookupSheet = it.lookupSheet?.copy(isSaving = false)) }
            result.fold(
                onSuccess = {
                    showMessage(if (existingCard != null) "已更新「$displayWord」並同步至雲端" else "已將「$displayWord」加入單字庫並同步備份")
                },
                onFailure = { err ->
                    showMessage(err.localizedMessage ?: "儲存單字失敗，請稍後再試。")
                }
            )
        }
    }

    // --- Spaced Repetition Review ---

    fun toggleCardFlip() {
        _reviewState.update { it.copy(isFlipped = !it.isFlipped) }
    }

    fun startPracticeAllSession() {
        _reviewState.update {
            ReviewUiState(
                practiceAllMode = true,
                isFlipped = false,
                reviewedCountThisSession = 0,
                reviewedCardIdsThisSession = emptySet()
            )
        }
    }

    fun resetReviewSessionMode() {
        _reviewState.update {
            ReviewUiState(
                practiceAllMode = false,
                isFlipped = false,
                reviewedCountThisSession = 0,
                reviewedCardIdsThisSession = emptySet()
            )
        }
    }

    fun submitReviewGrade(card: VocabCard, grade: ReviewGrade) {
        if (_reviewState.value.isGrading) return
        viewModelScope.launch {
            _reviewState.update { it.copy(isGrading = true) }
            val result = vocabRepository.recordReviewGrade(card, grade)
            result.fold(
                onSuccess = {
                    _reviewState.update { state ->
                        state.copy(
                            isFlipped = false,
                            isGrading = false,
                            reviewedCountThisSession = state.reviewedCountThisSession + 1,
                            reviewedCardIdsThisSession = state.reviewedCardIdsThisSession + card.id
                        )
                    }
                    vocabRepository.recordStudyActivity(cloudPreferences.value)
                },
                onFailure = { err ->
                    _reviewState.update { it.copy(isGrading = false) }
                    showMessage(err.localizedMessage ?: "更新複習進度失敗，請再試一次。")
                }
            )
        }
    }

    // --- Library Management ---

    fun updateSearchQuery(query: String) {
        _librarySearchQuery.value = query
    }

    fun updateLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    fun updateVocabDetails(
        cardId: String,
        meaningZh: String,
        contextNote: String?,
        sourceSentence: String?
    ) {
        viewModelScope.launch {
            val result = vocabRepository.updateWordDetails(
                cardId = cardId,
                meaningZh = meaningZh,
                contextNote = contextNote,
                sourceSentence = sourceSentence
            )
            result.fold(
                onSuccess = { showMessage("單字筆記已更新並同步至雲端") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "更新失敗") }
            )
        }
    }

    fun deleteVocabCard(card: VocabCard) {
        viewModelScope.launch {
            val result = vocabRepository.deleteWord(card.id)
            result.fold(
                onSuccess = { showMessage("已從單字庫移除「${card.word}」") },
                onFailure = { err -> showMessage(err.localizedMessage ?: "刪除失敗") }
            )
        }
    }

    // --- Settings & Daily Reminder ---

    fun updateReminderSettings(
        enabled: Boolean,
        hour: Int,
        minute: Int,
        dailyGoal: Int
    ) {
        viewModelScope.launch {
            localReminderStore.saveReminder(enabled, hour, minute, dailyGoal)
            if (enabled) {
                reminderScheduler.scheduleDaily(hour, minute)
            } else {
                reminderScheduler.cancelDaily()
            }
            val result = vocabRepository.saveReminderPreferences(
                reminderEnabled = enabled,
                reminderHour = hour,
                reminderMinute = minute,
                dailyGoal = dailyGoal
            )
            result.fold(
                onSuccess = {
                    val formatted = String.format("%02d:%02d", hour, minute)
                    showMessage(
                        if (enabled) "已開啟每日 $formatted 背誦提醒並同步設定"
                        else "已關閉每日背誦提醒"
                    )
                },
                onFailure = { err ->
                    showMessage(err.localizedMessage ?: "提醒設定已存於本機，雲端同步稍後重試")
                }
            )
        }
    }

    fun sendTestReminderNotification() {
        val cards = (vocabUiState.value as? VocabListUiState.Success)?.cards.orEmpty()
        val dueCount = cards.count { it.isDue() }
        val sent = reminderScheduler.sendTestNotification(dueCount)
        if (sent) {
            showMessage("已發送測試複習提醒通知")
        } else {
            showMessage("請先授予通知權限以接收每日背誦提醒")
        }
    }

    override fun onCleared() {
        super.onCleared()
        textRecognitionService.close()
        speaker.shutdown()
    }

    private companion object {
        const val TAG = "LexSnapVM"
    }
}
