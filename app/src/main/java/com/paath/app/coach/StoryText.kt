package com.paath.app.coach

import com.paath.app.StoryWord
import com.paath.app.align.TextNormalizer

/** Splits a practice story into the words shown on screen and the forms compared with speech. */
object StoryText {

    private val WHITESPACE = Regex("\\s+")

    /** Pieces that are only punctuation (a lone dash, say) are dropped: nobody reads them aloud. */
    fun split(story: String): List<StoryWord> =
        story.trim()
            .split(WHITESPACE)
            .map { StoryWord(display = it, normalized = TextNormalizer.normalize(it)) }
            .filter { it.normalized.isNotEmpty() }
}
