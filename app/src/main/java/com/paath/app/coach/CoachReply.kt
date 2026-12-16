package com.paath.app.coach

/** Reads the model's three labelled lines (FEEDBACK / QUESTION / STORY) out of its reply. */
object CoachReply {

    private val THINKING = Regex("<think>.*?(</think>|$)", RegexOption.DOT_MATCHES_ALL)
    private val FIELD = Regex(
        "^\\s*[*#\\s]*(FEEDBACK|QUESTION|STORY)[*\\s]*[:：]\\s*(.*)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
    )

    /** Markdown and quote marks a model wraps around its lines. */
    private const val DECORATION = "*\"“”"

    /** The parsed plan, or null when any of the three parts is missing or empty. */
    fun parse(raw: String): CoachPlan? {
        val text = raw.replace(THINKING, "").trim()
        val matches = FIELD.findAll(text).toList()
        val fields = mutableMapOf<String, String>()
        matches.forEachIndexed { index, match ->
            val label = match.groupValues[1].uppercase()
            // A story may run over several lines, up to the next label.
            val end = matches.getOrNull(index + 1)?.range?.first ?: text.length
            val start = match.groups[2]?.range?.first ?: match.range.last + 1
            val body = text.substring(minOf(start, end), end)
            fields.putIfAbsent(label, clean(body))
        }
        val feedback = fields["FEEDBACK"].orEmpty()
        val question = fields["QUESTION"].orEmpty()
        val story = fields["STORY"].orEmpty()
        if (feedback.isEmpty() || question.isEmpty() || story.isEmpty()) return null
        return CoachPlan(feedback, question, story, CoachSource.AI)
    }

    private fun clean(body: String): String =
        body.lines()
            .map { line -> line.trim { it.isWhitespace() || it in DECORATION } }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .trim()
}
