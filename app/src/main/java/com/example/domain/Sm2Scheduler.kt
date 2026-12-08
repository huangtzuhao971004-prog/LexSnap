package com.example.domain

import kotlin.math.max
import kotlin.math.roundToInt

enum class MasteryLevel {
    NEW,
    LEARNING,
    MASTERED;

    companion object {
        fun fromRaw(raw: String?): MasteryLevel {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEW
        }
    }
}

enum class ReviewGrade(val quality: Int) {
    AGAIN(1),
    HARD(3),
    GOOD(4),
    EASY(5)
}

data class Sm2Result(
    val repetitions: Int,
    val intervalDays: Int,
    val easeFactor: Double,
    val nextReviewAtMillis: Long,
    val masteryLevel: MasteryLevel
)

object Sm2Scheduler {
    private const val ONE_MINUTE_MS = 60_000L
    private const val ONE_DAY_MS = 86_400_000L

    fun schedule(
        currentRepetitions: Int,
        currentIntervalDays: Int,
        currentEaseFactor: Double,
        grade: ReviewGrade,
        nowMillis: Long = System.currentTimeMillis()
    ): Sm2Result {
        val q = grade.quality
        val clampedEase = currentEaseFactor.coerceIn(1.3, 5.0)
        val rawEase = clampedEase + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02))
        val newEase = rawEase.coerceIn(1.3, 5.0)

        val newReps: Int
        val newIntervalDays: Int
        val nextReviewMillis: Long

        when (grade) {
            ReviewGrade.AGAIN -> {
                newReps = 0
                newIntervalDays = 0
                nextReviewMillis = nowMillis + 10 * ONE_MINUTE_MS
            }
            ReviewGrade.HARD -> {
                newReps = max(1, currentRepetitions)
                newIntervalDays = max(1, if (currentIntervalDays <= 1) 1 else (currentIntervalDays * 1.2).roundToInt())
                nextReviewMillis = nowMillis + newIntervalDays * ONE_DAY_MS
            }
            ReviewGrade.GOOD -> {
                newReps = currentRepetitions + 1
                newIntervalDays = when (newReps) {
                    1 -> 1
                    2 -> 6
                    else -> max(1, (max(1, currentIntervalDays) * newEase).roundToInt())
                }
                nextReviewMillis = nowMillis + newIntervalDays * ONE_DAY_MS
            }
            ReviewGrade.EASY -> {
                newReps = currentRepetitions + 1
                val baseInterval = when (newReps) {
                    1 -> 4
                    2 -> 8
                    else -> max(1, (max(1, currentIntervalDays) * newEase * 1.3).roundToInt())
                }
                newIntervalDays = baseInterval.coerceAtMost(36500)
                nextReviewMillis = nowMillis + newIntervalDays * ONE_DAY_MS
            }
        }

        val mastery = when {
            newReps == 0 -> MasteryLevel.NEW
            newIntervalDays >= 14 && newReps >= 3 -> MasteryLevel.MASTERED
            else -> MasteryLevel.LEARNING
        }

        return Sm2Result(
            repetitions = newReps.coerceIn(0, 10000),
            intervalDays = newIntervalDays.coerceIn(0, 36500),
            easeFactor = ((newEase * 100.0).roundToInt() / 100.0).coerceIn(1.3, 5.0),
            nextReviewAtMillis = max(0L, nextReviewMillis),
            masteryLevel = mastery
        )
    }

    fun previewIntervalLabel(
        currentRepetitions: Int,
        currentIntervalDays: Int,
        currentEaseFactor: Double,
        grade: ReviewGrade
    ): String {
        val result = schedule(currentRepetitions, currentIntervalDays, currentEaseFactor, grade, 0L)
        return when {
            grade == ReviewGrade.AGAIN -> "10 分鐘"
            result.intervalDays == 1 -> "1 天"
            result.intervalDays < 30 -> "${result.intervalDays} 天"
            else -> "${result.intervalDays / 30} 個月"
        }
    }
}
