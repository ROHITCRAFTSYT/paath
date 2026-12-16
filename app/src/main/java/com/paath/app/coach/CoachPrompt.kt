package com.paath.app.coach

import com.paath.app.ReadingLanguage

/**
 * The instructions sent to the on-device model. The model answers in three labelled lines
 * (see [CoachReply]) because a 1.7B model keeps to that more reliably than to JSON.
 */
object CoachPrompt {

    /** Enough of the page for a question about it, without a long prefill. */
    private const val MAX_PAGE_WORDS = 80

    const val SYSTEM =
        "You are Paath, a kind reading tutor for children aged 6 to 9 in Indian schools. " +
            "You use very simple, common words. You never use numbers or digits."

    fun build(language: ReadingLanguage, pageWords: List<String>, targets: List<String>): String {
        val page = pageWords.take(MAX_PAGE_WORDS).joinToString(" ")
        val words = targets.joinToString(", ")
        val writeIn = when (language) {
            ReadingLanguage.ENGLISH -> "Write in simple English."
            ReadingLanguage.HINDI ->
                "Write the sentences in simple Hindi, in Devanagari script. " +
                    "Keep the labels FEEDBACK, QUESTION and STORY in English."
        }
        // Without an example the model drops the labels in Hindi (checked with Qwen3-1.7B).
        return """
            |A child read this page aloud:
            |"$page"
            |The child had trouble with these words: $words.
            |$writeIn
            |Reply in exactly this format: three lines, each starting with its English label, and nothing else.
            |FEEDBACK: one short, warm sentence to the child that names one word to practise.
            |QUESTION: one simple question about the page.
            |STORY: three short sentences for the child to read, using every one of these words: $words.
            |Example of the format:
            |${example(language)}
        """.trimMargin()
    }

    private fun example(language: ReadingLanguage): String = when (language) {
        ReadingLanguage.ENGLISH ->
            "FEEDBACK: Good reading! Let us practise the word cat.\n" +
                "QUESTION: Who did the dog see?\n" +
                "STORY: The cat sat. The dog ran to the cat. The cat and the dog played."
        ReadingLanguage.HINDI ->
            "FEEDBACK: शाबाश! चलो बिल्ली शब्द का अभ्यास करें।\n" +
                "QUESTION: कुत्ते ने किसे देखा?\n" +
                "STORY: बिल्ली बैठी थी। कुत्ता बिल्ली के पास गया। बिल्ली और कुत्ता खेले।"
    }
}
