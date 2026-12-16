package com.paath.app.coach

import com.paath.app.ReadingLanguage
import com.paath.app.align.TextNormalizer
import kotlin.coroutines.cancellation.CancellationException

/** Something that answers a prompt: the on-device model, or a fake in tests. */
fun interface CoachWriter {
    fun reply(system: String, prompt: String): String
}

/**
 * Makes the coach's plan for one reading: asks the model (when there is one) and keeps its
 * answer only if the story passes [StoryCheck]. Otherwise the built-in story is used, with
 * the model's feedback and question if those came back. The child always gets a plan.
 */
object CoachPlanner {

    const val ATTEMPTS = 2

    fun plan(
        language: ReadingLanguage,
        pageWords: List<String>,
        targets: List<String>,
        isKnown: (String) -> Boolean,
        writer: CoachWriter?,
        keepGoing: () -> Boolean = { true },
    ): CoachPlan {
        require(targets.isNotEmpty()) { "The coach needs at least one word to practise" }
        val builtIn = BuiltInCoach.plan(language, targets)
        if (writer == null) return builtIn
        val prompt = CoachPrompt.build(language, pageWords, targets)
        var talk: CoachPlan? = null
        repeat(ATTEMPTS) {
            if (!keepGoing()) return builtIn
            val reply = ask(writer, prompt) ?: return@repeat
            val parsed = CoachReply.parse(reply) ?: return@repeat
            if (StoryCheck.accept(parsed.story, targets, isKnown)) return withSafeFeedback(parsed, builtIn, language, pageWords, targets)
            if (talk == null) talk = parsed
        }
        return talk?.let {
            withSafeFeedback(builtIn.copy(feedback = it.feedback, question = it.question), builtIn, language, pageWords, targets)
        }
            ?: builtIn
    }

    /**
     * Keeps the model's praise only when it can be trusted; otherwise the child hears the
     * built-in line. A 1.7B model's Hindi praise is often garbled (its stories and questions
     * hold up), and in English it sometimes names the wrong word ("practise the word
     * sleeping" when sleeping was read right, or "see" for "saw"), so English praise is kept
     * only when it names a practice word and no other word from the page.
     */
    private fun withSafeFeedback(
        plan: CoachPlan,
        builtIn: CoachPlan,
        language: ReadingLanguage,
        pageWords: List<String>,
        targets: List<String>,
    ): CoachPlan {
        val offTarget = pageWords.toSet() - targets.toSet() - PracticeTargets.FUNCTION_WORDS
        val said = TextNormalizer.tokenize(plan.feedback)
        val trusted = said.any { it in targets } && said.none { it in offTarget }
        return when {
            language == ReadingLanguage.HINDI || !trusted -> plan.copy(feedback = builtIn.feedback)
            else -> plan
        }
    }

    private fun ask(writer: CoachWriter, prompt: String): String? = try {
        writer.reply(CoachPrompt.SYSTEM, prompt)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
