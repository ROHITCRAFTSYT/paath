package com.paath.app.align

import com.paath.app.align.WordStatus.CORRECT
import com.paath.app.align.WordStatus.MISREAD
import com.paath.app.align.WordStatus.PENDING
import com.paath.app.align.WordStatus.SKIPPED
import org.junit.Assert.assertEquals
import org.junit.Test

class ScorerTest {

    private val page = listOf("the", "cat", "sat", "on", "the", "mat")

    @Test
    fun `counts correct words, accuracy and words correct per minute`() {
        val alignment = Alignment(
            statuses = listOf(CORRECT, CORRECT, MISREAD, CORRECT, SKIPPED, PENDING),
            frontier = 5,
            extraWords = 0,
        )

        val score = Scorer.score(page, alignment, elapsedMillis = 6_000)

        assertEquals(3, score.wordsCorrect)
        assertEquals(5, score.wordsAttempted)
        assertEquals(60, score.accuracyPercent)
        assertEquals(30, score.wcpm)          // 3 words in 6 s = 30 per minute
        assertEquals(listOf("sat", "the"), score.errorWords)
    }

    @Test
    fun `nothing read scores zero without dividing by zero`() {
        val alignment = Alignment(List(6) { PENDING }, frontier = 0, extraWords = 0)

        val score = Scorer.score(page, alignment, elapsedMillis = 0)

        assertEquals(0, score.wordsCorrect)
        assertEquals(0, score.accuracyPercent)
        assertEquals(0, score.wcpm)
        assertEquals(emptyList<String>(), score.errorWords)
    }

    @Test
    fun `wcpm rounds to nearest whole word`() {
        val alignment = Alignment(listOf(CORRECT, CORRECT, PENDING, PENDING, PENDING, PENDING), 2, 0)

        val score = Scorer.score(page, alignment, elapsedMillis = 7_000)   // 2 / (7/60) = 17.14

        assertEquals(17, score.wcpm)
    }
}
