package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.configureAppCheck
import com.example.data.firebase.signOutUser
import com.example.data.local.LexSnapDatabase
import com.example.data.local.LocalReminderStore
import com.example.data.local.OfflineDictionarySeeder
import com.example.data.repository.DictionaryAndAiRepository
import com.example.data.repository.VocabRepository
import com.example.domain.PronunciationSpeaker
import com.example.domain.TextRecognitionService
import com.example.domain.WordLemmatizer
import com.example.notifications.DailyReminderScheduler
import com.example.notifications.EXTRA_OPEN_TAB
import com.example.notifications.TAB_REVIEW
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CameraCaptureOverlay
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.ScanScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WordLookupBottomSheet
import com.example.ui.theme.LexSnapTheme
import com.example.ui.viewmodel.LexSnapViewModel
import com.example.ui.viewmodel.VocabListUiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

enum class LexSnapTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    SCAN(R.string.nav_scan, Icons.Rounded.DocumentScanner, Icons.Outlined.DocumentScanner, "nav_scan"),
    REVIEW(R.string.nav_review, Icons.Rounded.Style, Icons.Outlined.Style, "nav_review"),
    LIBRARY(R.string.nav_library, Icons.Rounded.Book, Icons.Outlined.Book, "nav_library"),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        val initialTab = if (intent?.getStringExtra(EXTRA_OPEN_TAB) == TAB_REVIEW) {
            LexSnapTab.REVIEW
        } else {
            LexSnapTab.SCAN
        }

        setContent {
            LexSnapTheme {
                LexSnapRoot(initialTab = initialTab)
            }
        }
    }
}

@Composable
private fun LexSnapRoot(initialTab: LexSnapTab) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { /* AuthStateListener emits authenticated user automatically */ })
    } else {
        key(user.uid) {
            LexSnapAuthenticatedShell(
                currentUser = user,
                initialTab = initialTab
            )
        }
    }
}

@Composable
private fun LexSnapAuthenticatedShell(
    currentUser: FirebaseUser,
    initialTab: LexSnapTab
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: LexSnapViewModel = viewModel(
        key = currentUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId)
                val localDb = LexSnapDatabase.getInstance(app)
                LexSnapViewModel(
                    currentUserId = currentUser.uid,
                    vocabRepository = VocabRepository(firestore),
                    dictAiRepository = DictionaryAndAiRepository(app, localDb.localDao()),
                    localReminderStore = LocalReminderStore(app),
                    textRecognitionService = TextRecognitionService(app),
                    speaker = PronunciationSpeaker(app),
                    reminderScheduler = DailyReminderScheduler(app)
                )
            }
        }
    )

    // Seed offline dictionary into Room once asynchronously
    LaunchedEffect(Unit) {
        val localDb = LexSnapDatabase.getInstance(context)
        OfflineDictionarySeeder.ensureSeeded(context, localDb.localDao())
    }

    val vocabState by viewModel.vocabUiState.collectAsStateWithLifecycle()
    val cloudPrefs by viewModel.cloudPreferences.collectAsStateWithLifecycle()
    val reminderSettings by viewModel.localReminderSettings.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val reviewState by viewModel.reviewState.collectAsStateWithLifecycle()
    val libraryQuery by viewModel.librarySearchQuery.collectAsStateWithLifecycle()
    val libraryFilter by viewModel.libraryFilter.collectAsStateWithLifecycle()
    val dictStats by viewModel.dictionaryStats.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }

    BackHandler(enabled = selectedTab != LexSnapTab.SCAN && !scanState.showCamera) {
        selectedTab = LexSnapTab.SCAN
    }

    val savedCards = (vocabState as? VocabListUiState.Success)?.cards.orEmpty()
    val dueCount = remember(savedCards) {
        val now = System.currentTimeMillis()
        savedCards.count { it.isDue(now) }
    }
    val streakDays = cloudPrefs?.streakDays?.toInt() ?: 0

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.background,
                            tonalElevation = 0.dp
                        ) {
                            LexSnapTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            selected = selected,
                                            dueCount = dueCount
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            LexSnapTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            selected = selected,
                                            dueCount = dueCount
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.tag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (selectedTab) {
                            LexSnapTab.SCAN -> ScanScreen(
                                scanState = scanState,
                                savedCards = savedCards,
                                dueCount = dueCount,
                                onOpenCamera = viewModel::openCamera,
                                onImageSelected = viewModel::recognizeImageUri,
                                onOpenManualInput = viewModel::openManualInputDialog,
                                onCloseManualInput = viewModel::closeManualInputDialog,
                                onSubmitManualText = viewModel::applyManualText,
                                onLoadSampleSentence = viewModel::loadSampleSentence,
                                onClearText = viewModel::clearScannedText,
                                onWordTapped = viewModel::onWordTapped,
                                onGoToReview = { selectedTab = LexSnapTab.REVIEW },
                                onShowMessage = viewModel::showMessage
                            )

                            LexSnapTab.REVIEW -> ReviewScreen(
                                vocabState = vocabState,
                                reviewState = reviewState,
                                streakDays = streakDays,
                                onFlipCard = viewModel::toggleCardFlip,
                                onGradeCard = viewModel::submitReviewGrade,
                                onPronounce = viewModel::pronounce,
                                onStartPracticeAll = viewModel::startPracticeAllSession,
                                onExitPracticeAll = viewModel::resetReviewSessionMode,
                                onGoToScan = { selectedTab = LexSnapTab.SCAN }
                            )

                            LexSnapTab.LIBRARY -> LibraryScreen(
                                vocabState = vocabState,
                                searchQuery = libraryQuery,
                                activeFilter = libraryFilter,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onFilterChange = viewModel::updateLibraryFilter,
                                onPronounce = viewModel::pronounce,
                                onUpdateWord = viewModel::updateVocabDetails,
                                onDeleteWord = viewModel::deleteVocabCard,
                                onGoToScan = { selectedTab = LexSnapTab.SCAN }
                            )

                            LexSnapTab.SETTINGS -> SettingsScreen(
                                currentUser = currentUser,
                                totalSyncedWords = savedCards.size,
                                streakDays = streakDays,
                                reminderSettings = reminderSettings,
                                dictionaryCount = dictStats.first,
                                aiCacheCount = dictStats.second,
                                onUpdateReminder = viewModel::updateReminderSettings,
                                onSendTestNotification = viewModel::sendTestReminderNotification,
                                onSignOut = {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Fullscreen CameraX Capture Overlay
        if (scanState.showCamera) {
            CameraCaptureOverlay(
                onCaptured = { bitmap, rotation ->
                    viewModel.recognizeCapturedBitmap(bitmap, rotation)
                },
                onError = { err ->
                    viewModel.showMessage(err)
                },
                onClose = viewModel::closeCamera
            )
        }

        // Tapped Word Lookup Bottom Sheet
        scanState.lookupSheet?.let { lookup ->
            val candidateSet = remember(lookup.tappedWord, lookup.normalizedWord) {
                (WordLemmatizer.candidateLemmas(lookup.tappedWord) + lookup.normalizedWord).toSet()
            }
            val existingCard = remember(savedCards, candidateSet) {
                savedCards.firstOrNull { it.normalizedWord in candidateSet }
            }
            WordLookupBottomSheet(
                state = lookup,
                existingCard = existingCard,
                onDismiss = viewModel::dismissLookupSheet,
                onPronounce = viewModel::pronounce,
                onMeaningChange = viewModel::updateLookupMeaning,
                onRetryAi = viewModel::retryAiContextLookup,
                onSaveWord = { viewModel.saveWordFromLookupSheet(existingCard) },
                onRemoveWord = viewModel::deleteVocabCard
            )
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: LexSnapTab,
    selected: Boolean,
    dueCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == LexSnapTab.REVIEW && dueCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(if (dueCount > 99) "99+" else dueCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
    }
}
