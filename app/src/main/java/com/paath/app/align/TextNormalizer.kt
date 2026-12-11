package com.paath.app.align

import java.text.Normalizer
import java.util.Locale

/**
 * Turns raw page text (from OCR) and recognised speech into comparable word tokens.
 * Both sides go through the same function, so "Cat," on the page matches "cat" heard.
 */
object TextNormalizer {

    private val WHITESPACE = Regex("\\s+")

    // Punctuation trimmed from the edges of a word. Inner apostrophes stay ("don't").
    private val EDGE_PUNCTUATION = Regex(
        "^[\\p{Punct}\\p{Pd}\\p{Ps}\\p{Pe}\\p{Pi}\\p{Pf}।॥…]+|[\\p{Punct}\\p{Pd}\\p{Ps}\\p{Pe}\\p{Pi}\\p{Pf}।॥…]+$",
    )

    fun normalize(raw: String): String {
        val composed = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val straightQuotes = composed.replace('’', '\'').replace('‘', '\'')
        return straightQuotes.replace(EDGE_PUNCTUATION, "").lowercase(Locale.ROOT)
    }

    fun tokenize(text: String): List<String> =
        text.split(WHITESPACE)
            .map(::normalize)
            .filter { it.isNotEmpty() }
}
