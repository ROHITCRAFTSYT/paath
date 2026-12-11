package com.paath.app.align

enum class WordStatus { PENDING, CORRECT, MISREAD, SKIPPED }

/**
 * @property statuses one entry per expected page word.
 * @property frontier how many page words the reader has reached (read, misread or skipped).
 * @property extraWords heard words that matched nothing on the page (repeats, noise).
 */
data class Alignment(
    val statuses: List<WordStatus>,
    val frontier: Int,
    val extraWords: Int,
)

/**
 * Aligns what was heard against what is printed on the page.
 *
 * The reader is usually part-way through the page, so this is a semi-global alignment:
 * the heard words must all be explained, but the page may end early (unreached words stay
 * PENDING instead of counting as skipped). Classic edit-distance costs: match 0,
 * substitution / skip / extra word 1. The whole alignment is recomputed on every speech
 * update, so an early guess (noise read as a misread) is corrected as more words arrive.
 */
object WordAligner {

    const val UNKNOWN = "[unk]"

    private enum class Step { MATCH, SUBSTITUTE, SKIP, EXTRA }

    fun align(expected: List<String>, heard: List<String>): Alignment {
        val n = expected.size
        val m = heard.size
        if (n == 0) return Alignment(emptyList(), frontier = 0, extraWords = m)

        val cost = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) cost[i][0] = i
        for (j in 0..m) cost[0][j] = j
        for (i in 1..n) {
            for (j in 1..m) {
                val diagonal = cost[i - 1][j - 1] + if (same(expected[i - 1], heard[j - 1])) 0 else 1
                val skip = cost[i - 1][j] + 1
                val extra = cost[i][j - 1] + 1
                cost[i][j] = minOf(diagonal, skip, extra)
            }
        }

        // Where in the page did the reader stop? Ties go to the furthest point.
        var end = 0
        for (i in 1..n) if (cost[i][m] <= cost[end][m]) end = i

        val statuses = MutableList(n) { WordStatus.PENDING }
        var extraWords = 0
        var i = end
        var j = m
        while (i > 0 || j > 0) {
            when (backStep(cost, expected, heard, i, j)) {
                Step.MATCH -> { statuses[i - 1] = WordStatus.CORRECT; i--; j-- }
                Step.SUBSTITUTE -> { statuses[i - 1] = WordStatus.MISREAD; i--; j-- }
                Step.SKIP -> { statuses[i - 1] = WordStatus.SKIPPED; i-- }
                Step.EXTRA -> { extraWords++; j-- }
            }
        }
        return Alignment(statuses.toList(), frontier = end, extraWords = extraWords)
    }

    /** Picks the step that produced cost[i][j], preferring match, then extra word, then the rest. */
    private fun backStep(
        cost: Array<IntArray>,
        expected: List<String>,
        heard: List<String>,
        i: Int,
        j: Int,
    ): Step {
        if (i > 0 && j > 0) {
            val isMatch = same(expected[i - 1], heard[j - 1])
            if (isMatch && cost[i][j] == cost[i - 1][j - 1]) return Step.MATCH
        }
        if (j > 0 && cost[i][j] == cost[i][j - 1] + 1) return Step.EXTRA
        if (i > 0 && j > 0 && cost[i][j] == cost[i - 1][j - 1] + 1) return Step.SUBSTITUTE
        return Step.SKIP
    }

    private fun same(expectedWord: String, heardWord: String): Boolean =
        heardWord != UNKNOWN && expectedWord == heardWord
}
