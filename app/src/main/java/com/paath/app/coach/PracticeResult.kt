package com.paath.app.coach

import com.paath.app.align.WordStatus

/** Compares the practice reading with the page reading: which target words are now read right. */
object PracticeResult {

    /** Target words the child read correctly at least once in the practice story, in target order. */
    fun fixedWords(targets: List<String>, storyWords: List<String>, statuses: List<WordStatus>): List<String> {
        val readRight = storyWords.indices
            .filter { it < statuses.size && statuses[it] == WordStatus.CORRECT }
            .map { storyWords[it] }
            .toSet()
        return targets.filter { it in readRight }
    }
}
