package com.paath.app.coach

import com.paath.app.ReadingLanguage

/**
 * The coach that always works: fixed, friendly sentences around the child's own target words.
 * Used before the AI coach is downloaded, and whenever the model's story fails [StoryCheck].
 */
object BuiltInCoach {

    fun plan(language: ReadingLanguage, targets: List<String>): CoachPlan = when (language) {
        ReadingLanguage.ENGLISH -> CoachPlan(
            feedback = "Good try! Let us practise the word ${targets.first()}.",
            question = "What was the page about?",
            story = targets.joinToString(" ") { "I can read $it." } + " I read well.",
            source = CoachSource.BUILT_IN,
        )
        ReadingLanguage.HINDI -> CoachPlan(
            feedback = "शाबाश! चलो ${targets.first()} शब्द का अभ्यास करें।",
            question = "यह पन्ना किस बारे में था?",
            story = targets.joinToString(" ") { "हम $it पढ़ते हैं।" } + " हम अच्छा पढ़ते हैं।",
            source = CoachSource.BUILT_IN,
        )
    }
}
