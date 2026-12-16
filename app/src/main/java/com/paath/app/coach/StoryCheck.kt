package com.paath.app.coach

import com.paath.app.align.TextNormalizer

/**
 * Decides whether a practice story is fit to read: short, built only from words the speech
 * model can hear, and using every word the child needs to practise. A story that fails is
 * replaced by the built-in one, so a weak model reply never reaches the child.
 */
object StoryCheck {

    const val MAX_WORDS = 45

    fun accept(story: String, targets: List<String>, isKnown: (String) -> Boolean): Boolean {
        val words = TextNormalizer.tokenize(story)
        if (words.isEmpty() || words.size > MAX_WORDS) return false
        if (!targets.all { it in words }) return false
        return words.all(isKnown)
    }
}
