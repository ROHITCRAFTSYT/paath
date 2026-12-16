package com.paath.app.coach

import com.paath.app.align.WordStatus

/** Picks the words a child should practise after reading a page. */
object PracticeTargets {

    const val MAX_TARGETS = 5

    private val DIGIT = Regex("\\p{Nd}")

    /**
     * Small words a child skips while reading quickly. Missing them barely changes the
     * meaning, and a story built to practise "the" or "का" teaches nothing.
     */
    val FUNCTION_WORDS = setOf(
        "a", "an", "the", "to", "of", "in", "on", "at", "and", "or", "but", "is", "am", "are",
        "was", "were", "be", "it", "he", "she", "we", "i", "you", "they", "his", "her", "my",
        "as", "by", "for", "so", "do", "if", "up",
        "का", "की", "के", "को", "से", "में", "ने", "है", "हैं", "था", "थी", "थे", "और", "पर",
        "भी", "तो", "ही", "एक", "यह", "वह",
    )

    /**
     * The page words the child misread or skipped, once each, in page order.
     *
     * Small [FUNCTION_WORDS] are left out. So are words the speech model can't recognise
     * ([isKnown] false) and words with digits: the child could never be marked right on them,
     * so practising them would only fail.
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
            .filter { it.isNotEmpty() && !DIGIT.containsMatchIn(it) && it !in FUNCTION_WORDS }
            .distinct()
            .filter(isKnown)
            .take(max)
            .toList()
}
