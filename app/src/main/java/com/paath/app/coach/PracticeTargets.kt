package com.paath.app.coach

import com.paath.app.align.WordStatus

/** Picks the words a child should practise after reading a page. */
object PracticeTargets {

    const val MAX_TARGETS = 5

    private val DIGIT = Regex("\\p{Nd}")

    /**
     * The page words the child misread or skipped, once each, in page order.
     *
     * Words the speech model can't recognise ([isKnown] false) and words with digits are left
     * out: the child could never be marked right on them, so practising them would only fail.
     */
    fun pick(
        expected: List<String>,
        statuses: List<WordStatus>,
        isKnown: (String) -> Boolean,
        max: Int = MAX_TARGETS,
    ): List<String> =
        expected.indices
            .asSequence()
            .filter { it < statuses.size }
            .filter { statuses[it] == WordStatus.MISREAD || statuses[it] == WordStatus.SKIPPED }
            .map { expected[it] }
            .filter { it.isNotEmpty() && !DIGIT.containsMatchIn(it) }
            .distinct()
            .filter(isKnown)
            .take(max)
            .toList()
}
