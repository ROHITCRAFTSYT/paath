package com.paath.app.align

import kotlin.math.roundToInt

data class ReadingScore(
    val wordsCorrect: Int,
    val wordsAttempted: Int,
    val accuracyPercent: Int,
    /** Words correct per minute: the oral-reading-fluency number NIPUN Bharat benchmarks use. */
    val wcpm: Int,
    val errorWords: List<String>,
)

object Scorer {

    private const val MILLIS_PER_MINUTE = 60_000.0

    fun score(expected: List<String>, alignment: Alignment, elapsedMillis: Long): ReadingScore {
        val correct = alignment.statuses.count { it == WordStatus.CORRECT }
        val attempted = alignment.frontier
        val accuracy = if (attempted == 0) 0 else (correct * 100.0 / attempted).roundToInt()
        val wcpm = if (elapsedMillis <= 0) 0 else (correct * MILLIS_PER_MINUTE / elapsedMillis).roundToInt()
        val errors = alignment.statuses.indices
            .filter { alignment.statuses[it] == WordStatus.MISREAD || alignment.statuses[it] == WordStatus.SKIPPED }
            .map { expected[it] }
        return ReadingScore(correct, attempted, accuracy, wcpm, errors)
    }
}
