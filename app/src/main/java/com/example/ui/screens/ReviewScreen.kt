package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.VocabCard
import com.example.domain.MasteryLevel
import com.example.domain.ReviewGrade
import com.example.domain.Sm2Scheduler
import com.example.ui.theme.GradeAgainRose
import com.example.ui.theme.GradeAgainSoft
import com.example.ui.theme.GradeEasySoft
import com.example.ui.theme.GradeEasyTeal
import com.example.ui.theme.GradeGoodBlue
import com.example.ui.theme.GradeGoodSoft
import com.example.ui.theme.GradeHardAmber
import com.example.ui.theme.GradeHardSoft
import com.example.ui.viewmodel.ReviewUiState
import com.example.ui.viewmodel.VocabListUiState

@Composable
fun ReviewScreen(
    vocabState: VocabListUiState,
    reviewState: ReviewUiState,
    streakDays: Int,
    onFlipCard: () -> Unit,
    onGradeCard: (VocabCard, ReviewGrade) -> Unit,
    onPronounce: (String) -> Unit,
    onStartPracticeAll: () -> Unit,
    onExitPracticeAll: () -> Unit,
    onGoToScan: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header + Streak badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.review_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (reviewState.practiceAllMode) "自由提前練習模式" else "SM-2 記憶曲線自動排程",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = if (streakDays > 0) GradeHardAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${streakDays} 天",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            when (vocabState) {
                is VocabListUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }

                is VocabListUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = vocabState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }

                is VocabListUiState.Success -> {
                    val allCards = vocabState.cards
                    if (allCards.isEmpty()) {
                        EmptyReviewLibraryCard(onGoToScan = onGoToScan)
                    } else {
                        val now = System.currentTimeMillis()
                        val queue = remember(allCards, reviewState.practiceAllMode, reviewState.reviewedCardIdsThisSession) {
                            if (reviewState.practiceAllMode) {
                                allCards
                                    .filter { it.id !in reviewState.reviewedCardIdsThisSession }
                                    .sortedBy { it.nextReviewAtMillis }
                            } else {
                                allCards
                                    .filter { it.isDue(now) }
                                    .sortedBy { it.nextReviewAtMillis }
                            }
                        }

                        if (queue.isEmpty()) {
                            AllCaughtUpCard(
                                reviewedThisSession = reviewState.reviewedCountThisSession,
                                totalCards = allCards.size,
                                wasPracticeAll = reviewState.practiceAllMode,
                                onStartPracticeAll = onStartPracticeAll,
                                onResetMode = onExitPracticeAll
                            )
                        } else {
                            val currentCard = queue.first()
                            val totalInRun = queue.size + reviewState.reviewedCountThisSession
                            val progress = if (totalInRun > 0) {
                                reviewState.reviewedCountThisSession.toFloat() / totalInRun.toFloat()
                            } else 0f

                            // Progress bar
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (reviewState.practiceAllMode) {
                                            "剩餘 ${queue.size} 張卡片"
                                        } else {
                                            stringResource(R.string.review_due_count, queue.size)
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${reviewState.reviewedCountThisSession} / $totalInRun",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { progress.coerceIn(0f, 1f) },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                            }

                            // 3D Flip Flashcard
                            FlippableFlashcard(
                                card = currentCard,
                                isFlipped = reviewState.isFlipped,
                                onFlip = onFlipCard,
                                onPronounce = { onPronounce(currentCard.word) }
                            )

                            // Grading Controls (revealed after flipping)
                            AnimatedVisibility(
                                visible = reviewState.isFlipped,
                                enter = fadeIn() + slideInVertically { it / 4 }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "你對這個單字的熟悉程度？",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Sm2GradeButton(
                                            label = stringResource(R.string.review_grade_again),
                                            intervalLabel = Sm2Scheduler.previewIntervalLabel(
                                                currentCard.repetitions.toInt(),
                                                currentCard.intervalDays.toInt(),
                                                currentCard.easeFactor,
                                                ReviewGrade.AGAIN
                                            ),
                                            containerColor = GradeAgainSoft,
                                            contentColor = GradeAgainRose,
                                            enabled = !reviewState.isGrading,
                                            onClick = { onGradeCard(currentCard, ReviewGrade.AGAIN) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("review_grade_again")
                                        )
                                        Sm2GradeButton(
                                            label = stringResource(R.string.review_grade_hard),
                                            intervalLabel = Sm2Scheduler.previewIntervalLabel(
                                                currentCard.repetitions.toInt(),
                                                currentCard.intervalDays.toInt(),
                                                currentCard.easeFactor,
                                                ReviewGrade.HARD
                                            ),
                                            containerColor = GradeHardSoft,
                                            contentColor = GradeHardAmber,
                                            enabled = !reviewState.isGrading,
                                            onClick = { onGradeCard(currentCard, ReviewGrade.HARD) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("review_grade_hard")
                                        )
                                        Sm2GradeButton(
                                            label = stringResource(R.string.review_grade_good),
                                            intervalLabel = Sm2Scheduler.previewIntervalLabel(
                                                currentCard.repetitions.toInt(),
                                                currentCard.intervalDays.toInt(),
                                                currentCard.easeFactor,
                                                ReviewGrade.GOOD
                                            ),
                                            containerColor = GradeGoodSoft,
                                            contentColor = GradeGoodBlue,
                                            enabled = !reviewState.isGrading,
                                            onClick = { onGradeCard(currentCard, ReviewGrade.GOOD) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("review_grade_good")
                                        )
                                        Sm2GradeButton(
                                            label = stringResource(R.string.review_grade_easy),
                                            intervalLabel = Sm2Scheduler.previewIntervalLabel(
                                                currentCard.repetitions.toInt(),
                                                currentCard.intervalDays.toInt(),
                                                currentCard.easeFactor,
                                                ReviewGrade.EASY
                                            ),
                                            containerColor = GradeEasySoft,
                                            contentColor = GradeEasyTeal,
                                            enabled = !reviewState.isGrading,
                                            onClick = { onGradeCard(currentCard, ReviewGrade.EASY) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("review_grade_easy")
                                        )
                                    }
                                }
                            }

                            if (!reviewState.isFlipped) {
                                OutlinedButton(
                                    onClick = onFlipCard,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("review_reveal_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Flip,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "顯示釋義與例句",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlippableFlashcard(
    card: VocabCard,
    isFlipped: Boolean,
    onFlip: () -> Unit,
    onPronounce: () -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "flashcard_flip"
    )
    val density = LocalDensity.current.density

    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isFlipped) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            }
            .clip(RoundedCornerShape(26.dp))
            .clickable { onFlip() }
            .testTag("review_flashcard")
    ) {
        if (rotation <= 90f) {
            // Front Face: English Word + Phonetic + Audio
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MasteryPill(card.masteryEnum())
                    FilledTonalIconButton(
                        onClick = onPronounce,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("review_pronounce_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.word_sheet_pronounce)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = card.word,
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    if (!card.phonetic.isNullOrBlank()) {
                        Text(
                            text = card.phonetic,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.review_tap_to_flip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            // Back Face (counter-rotated 180deg so text reads normally)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = 180f }
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = card.word,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!card.partOfSpeech.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = card.partOfSpeech,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    FilledTonalIconButton(
                        onClick = onPronounce,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.word_sheet_pronounce)
                        )
                    }
                }

                Text(
                    text = card.meaningZh,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (!card.sourceSentence.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = highlightWordInSentence(
                                    sentence = card.sourceSentence,
                                    word = card.word,
                                    highlightColor = MaterialTheme.colorScheme.primary
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (!card.sentenceTranslationZh.isNullOrBlank()) {
                                Text(
                                    text = card.sentenceTranslationZh,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (!card.contextNote.isNullOrBlank()) {
                    Text(
                        text = "筆記：${card.contextNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3
                    )
                }
            }
        }
    }
}

@Composable
private fun Sm2GradeButton(
    label: String,
    intervalLabel: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f)),
        modifier = modifier.height(60.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor
            )
            Text(
                text = intervalLabel,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun AllCaughtUpCard(
    reviewedThisSession: Int,
    totalCards: Int,
    wasPracticeAll: Boolean,
    onStartPracticeAll: () -> Unit,
    onResetMode: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = GradeEasyTeal,
                modifier = Modifier.size(52.dp)
            )
            Text(
                text = stringResource(R.string.review_all_done_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (reviewedThisSession > 0) {
                    "本次已完成 $reviewedThisSession 張單字卡複習，所有進度已自動同步備份。"
                } else {
                    stringResource(R.string.review_all_done_subtitle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (wasPracticeAll) {
                Button(
                    onClick = onResetMode,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("返回到期排程")
                }
            } else {
                OutlinedButton(
                    onClick = onStartPracticeAll,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("review_practice_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${stringResource(R.string.review_practice_all)}（$totalCards）")
                }
            }
        }
    }
}

@Composable
private fun EmptyReviewLibraryCard(onGoToScan: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_vocab_1796728258733),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Text(
                text = stringResource(R.string.review_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.review_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onGoToScan,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("review_empty_go_scan")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DocumentScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("前往掃描英文句子")
            }
        }
    }
}

@Composable
fun MasteryPill(level: MasteryLevel) {
    val (label, bg, fg) = when (level) {
        MasteryLevel.NEW -> Triple("新單字", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)
        MasteryLevel.LEARNING -> Triple("學習中", GradeHardSoft, GradeHardAmber)
        MasteryLevel.MASTERED -> Triple("已掌握", GradeEasySoft, GradeEasyTeal)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

private fun highlightWordInSentence(
    sentence: String,
    word: String,
    highlightColor: Color
) = buildAnnotatedString {
    val target = word.trim()
    if (target.isEmpty()) {
        append(sentence)
        return@buildAnnotatedString
    }
    val regex = Regex("\\b${Regex.escape(target)}[a-zA-Z]*\\b", RegexOption.IGNORE_CASE)
    var lastIndex = 0
    regex.findAll(sentence).forEach { match ->
        append(sentence.substring(lastIndex, match.range.first))
        withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
            append(match.value)
        }
        lastIndex = match.range.last + 1
    }
    if (lastIndex < sentence.length) {
        append(sentence.substring(lastIndex))
    }
}
