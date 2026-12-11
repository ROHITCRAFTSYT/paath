package com.paath.app.align

/**
 * Builds the Vosk runtime grammar: the recogniser may only output words printed on the page,
 * or "[unk]" for anything else. This turns open speech recognition into verification
 * ("did the child say the expected word?"), which is far more reliable for children's speech.
 */
object GrammarBuilder {

    fun build(pageWords: List<String>): String =
        (pageWords.distinct() + WordAligner.UNKNOWN)
            .joinToString(separator = ",", prefix = "[", postfix = "]") { "\"${escape(it)}\"" }

    private fun escape(word: String): String =
        word.replace("\\", "\\\\").replace("\"", "\\\"")
}
