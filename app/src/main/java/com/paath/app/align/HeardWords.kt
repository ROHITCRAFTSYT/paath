package com.paath.app.align

/** Splits recogniser output into tokens comparable with page words, keeping "[unk]" as-is. */
object HeardWords {

    private val WHITESPACE = Regex("\\s+")

    fun parse(text: String): List<String> =
        text.trim()
            .split(WHITESPACE)
            .map { if (it == WordAligner.UNKNOWN) it else TextNormalizer.normalize(it) }
            .filter { it.isNotEmpty() }
}
