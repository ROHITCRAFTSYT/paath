package com.paath.app.coach

import com.paath.app.ReadingLanguage
import com.paath.app.align.TextNormalizer
import com.paath.app.align.WordStatus
import com.paath.app.align.WordStatus.CORRECT
import com.paath.app.align.WordStatus.MISREAD
import com.paath.app.align.WordStatus.PENDING
import com.paath.app.align.WordStatus.SKIPPED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeTargetsTest {

    private val knowsAll: (String) -> Boolean = { true }

    @Test
    fun `picks misread and skipped words once each in page order`() {
        val page = listOf("the", "tiger", "ran", "near", "the", "river", "tiger")
        val statuses = listOf(CORRECT, MISREAD, CORRECT, SKIPPED, CORRECT, MISREAD, MISREAD)
        assertEquals(listOf("tiger", "near", "river"), PracticeTargets.pick(page, statuses, knowsAll))
    }

    @Test
    fun `leaves out small function words that are not worth practising`() {
        val page = listOf("the", "little", "tiger", "a", "big", "to", "river")
        val statuses = listOf(SKIPPED, SKIPPED, CORRECT, SKIPPED, MISREAD, SKIPPED, CORRECT)
        assertEquals(listOf("little", "big"), PracticeTargets.pick(page, statuses, knowsAll))
    }

    @Test
    fun `leaves out Hindi function words too`() {
        val page = listOf("बिल्ली", "का", "घर", "में", "है")
        val statuses = List(page.size) { MISREAD }
        assertEquals(listOf("बिल्ली", "घर"), PracticeTargets.pick(page, statuses, knowsAll))
    }

    @Test
    fun `leaves out pending words, digits and words the speech model cannot hear`() {
        val page = listOf("27lpa", "kaartech", "library", "lab")
        val statuses = listOf(MISREAD, MISREAD, SKIPPED, PENDING)
        val known = setOf("library", "lab")
        assertEquals(listOf("library"), PracticeTargets.pick(page, statuses, { it in known }))
    }

    @Test
    fun `caps the number of targets`() {
        val page = listOf("cat", "dog", "cow", "hen", "fox", "owl", "pig")
        val statuses = List(page.size) { MISREAD }
        assertEquals(PracticeTargets.MAX_TARGETS, PracticeTargets.pick(page, statuses, knowsAll).size)
    }

    @Test
    fun `survives statuses shorter than the page`() {
        assertEquals(listOf("cat"), PracticeTargets.pick(listOf("cat", "dog"), listOf(MISREAD), knowsAll))
    }
}

class CoachReplyTest {

    @Test
    fun `parses the three labelled lines`() {
        val plan = CoachReply.parse(
            """
            FEEDBACK: Well done! Let us practise river.
            QUESTION: Where did the tiger go?
            STORY: The tiger saw a river. The river was big. The tiger was happy.
            """.trimIndent(),
        )
        assertNotNull(plan)
        assertEquals("Well done! Let us practise river.", plan?.feedback)
        assertEquals("Where did the tiger go?", plan?.question)
        assertEquals("The tiger saw a river. The river was big. The tiger was happy.", plan?.story)
        assertEquals(CoachSource.AI, plan?.source)
    }

    @Test
    fun `drops a thinking block, markdown and quotes, and joins a story over several lines`() {
        val plan = CoachReply.parse(
            """
            <think>The child missed tiger.</think>
            **Feedback:** Nice reading!
            **Question:** "Who ran?"
            **Story:**
            The tiger ran.
            The tiger sat.
            """.trimIndent(),
        )
        assertEquals("Nice reading!", plan?.feedback)
        assertEquals("Who ran?", plan?.question)
        assertEquals("The tiger ran. The tiger sat.", plan?.story)
    }

    @Test
    fun `accepts Hindi text and a full-width colon`() {
        val plan = CoachReply.parse("FEEDBACK：शाबाश!\nQUESTION: बाघ कहाँ गया?\nSTORY: बाघ नदी पर गया।")
        assertEquals("बाघ नदी पर गया।", plan?.story)
    }

    @Test
    fun `returns null when a part is missing or the reply is cut off mid-thought`() {
        assertNull(CoachReply.parse("FEEDBACK: Good.\nQUESTION: Why?"))
        assertNull(CoachReply.parse("<think>I should write a story about"))
        assertNull(CoachReply.parse(""))
    }
}

class StoryCheckTest {

    private val vocabulary = TextNormalizer.tokenize("the tiger saw a river it was big and happy")
        .toSet()

    @Test
    fun `accepts a short story that uses every target and only known words`() {
        assertTrue(StoryCheck.accept("The tiger saw a river. It was big!", listOf("tiger", "river")) { it in vocabulary })
    }

    @Test
    fun `rejects a story that misses a target`() {
        assertFalse(StoryCheck.accept("The tiger was happy.", listOf("tiger", "river")) { it in vocabulary })
    }

    @Test
    fun `rejects a story with a word the speech model cannot hear`() {
        assertFalse(StoryCheck.accept("The tiger saw a crocodile.", listOf("tiger")) { it in vocabulary })
    }

    @Test
    fun `rejects an empty or overlong story`() {
        assertFalse(StoryCheck.accept("", listOf("tiger")) { true })
        val long = List(StoryCheck.MAX_WORDS + 1) { "tiger" }.joinToString(" ")
        assertFalse(StoryCheck.accept(long, listOf("tiger")) { true })
    }
}

class BuiltInCoachTest {

    @Test
    fun `English story uses every target and passes the story check`() {
        val targets = listOf("tiger", "river")
        val plan = BuiltInCoach.plan(ReadingLanguage.ENGLISH, targets)
        assertEquals(CoachSource.BUILT_IN, plan.source)
        assertTrue(StoryCheck.accept(plan.story, targets) { true })
        assertTrue(plan.feedback.contains("tiger"))
    }

    @Test
    fun `Hindi story uses every target`() {
        val targets = listOf("बाघ", "नदी")
        val plan = BuiltInCoach.plan(ReadingLanguage.HINDI, targets)
        val words = TextNormalizer.tokenize(plan.story)
        assertTrue(targets.all { it in words })
    }
}

class CoachPromptTest {

    @Test
    fun `names the targets, the language and the three labels, and trims a long page`() {
        val page = List(200) { "word$it" }
        val prompt = CoachPrompt.build(ReadingLanguage.HINDI, page, listOf("बाघ"))
        assertTrue(prompt.contains("बाघ"))
        assertTrue(prompt.contains("Devanagari"))
        listOf("FEEDBACK:", "QUESTION:", "STORY:").forEach { assertTrue(prompt.contains(it)) }
        assertTrue(prompt.contains("word79"))
        assertFalse(prompt.contains("word80"))
    }
}

class PracticeResultTest {

    @Test
    fun `a target counts as fixed when any of its story occurrences is read correctly`() {
        val story = listOf("i", "can", "read", "tiger", "i", "can", "read", "river", "tiger")
        val statuses: List<WordStatus> = listOf(CORRECT, CORRECT, CORRECT, MISREAD, CORRECT, CORRECT, CORRECT, SKIPPED, CORRECT)
        assertEquals(listOf("tiger"), PracticeResult.fixedWords(listOf("tiger", "river"), story, statuses))
    }

    @Test
    fun `nothing is fixed before the child reaches the words`() {
        val story = listOf("tiger", "river")
        assertEquals(emptyList<String>(), PracticeResult.fixedWords(story, story, listOf(PENDING, PENDING)))
    }
}

class CoachPlannerTest {

    private val targets = listOf("tiger", "river")
    private val page = listOf("the", "tiger", "swam", "in", "the", "river")
    private val good = "FEEDBACK: Well done! Let's practise tiger.\nQUESTION: Where was the tiger?\nSTORY: The tiger saw a river. The river was big."

    @Test
    fun `uses the model's plan when its story passes the check`() {
        val plan = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> good })
        assertEquals(CoachSource.AI, plan.source)
        assertEquals("Well done! Let's practise tiger.", plan.feedback)
    }

    @Test
    fun `replaces praise that names none of the practice words`() {
        val offWord = "FEEDBACK: Let's practise the word see.\nQUESTION: Where was the tiger?\nSTORY: The tiger saw a river. The river was big."
        val plan = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> offWord })
        assertEquals(BuiltInCoach.plan(ReadingLanguage.ENGLISH, targets).feedback, plan.feedback)
    }

    @Test
    fun `replaces praise that names a page word the child is not practising`() {
        val wrongWord = "FEEDBACK: Let's practise the word swam.\nQUESTION: Where was the tiger?\nSTORY: The tiger saw a river. The river was big."
        val plan = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> wrongWord })
        assertEquals(CoachSource.AI, plan.source)
        assertEquals(BuiltInCoach.plan(ReadingLanguage.ENGLISH, targets).feedback, plan.feedback)
        assertEquals("Where was the tiger?", plan.question)
    }

    @Test
    fun `keeps praise that names only the practice words`() {
        val onTarget = "FEEDBACK: Great try with tiger and river!\nQUESTION: Where was the tiger?\nSTORY: The tiger saw a river. The river was big."
        val plan = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> onTarget })
        assertEquals("Great try with tiger and river!", plan.feedback)
    }

    @Test
    fun `retries once, then keeps the model's words around the built-in story`() {
        var calls = 0
        val badStory = "FEEDBACK: Nice try with river!\nQUESTION: Who swam?\nSTORY: A cat sat."
        val plan = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> calls++; badStory })
        assertEquals(CoachPlanner.ATTEMPTS, calls)
        assertEquals(CoachSource.BUILT_IN, plan.source)
        assertEquals("Nice try with river!", plan.feedback)
        assertEquals("Who swam?", plan.question)
        assertEquals(BuiltInCoach.plan(ReadingLanguage.ENGLISH, targets).story, plan.story)
    }

    @Test
    fun `falls back to the built-in plan when the model fails or there is no model`() {
        val builtIn = BuiltInCoach.plan(ReadingLanguage.ENGLISH, targets)
        assertEquals(builtIn, CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, null))
        val failing = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> error("GPU lost") })
        assertEquals(builtIn, failing)
    }

    @Test
    fun `a second good attempt is used after a bad first one`() {
        val replies = ArrayDeque(listOf("nonsense", good))
        val plan = CoachPlanner.plan(ReadingLanguage.ENGLISH, page, targets, { true }, CoachWriter { _, _ -> replies.removeFirst() })
        assertEquals(CoachSource.AI, plan.source)
    }

    @Test
    fun `stops asking the model once the coach is closed`() {
        var calls = 0
        val plan = CoachPlanner.plan(
            ReadingLanguage.ENGLISH, page, targets, { true },
            CoachWriter { _, _ -> calls++; "nonsense" },
        ) { calls == 0 }
        assertEquals(1, calls)
        assertEquals(BuiltInCoach.plan(ReadingLanguage.ENGLISH, targets), plan)
    }
}

class StoryTextTest {

    @Test
    fun `keeps punctuation for display, compares normalised words, and drops lone punctuation`() {
        val words = StoryText.split("The tiger ran — fast! \"Run,\" said Mia.")
        assertEquals(listOf("The", "tiger", "ran", "fast!", "\"Run,\"", "said", "Mia."), words.map { it.display })
        assertEquals(listOf("the", "tiger", "ran", "fast", "run", "said", "mia"), words.map { it.normalized })
    }

    @Test
    fun `its words match the story check's tokens`() {
        val story = "हम बाघ पढ़ते हैं। I can read river."
        assertEquals(TextNormalizer.tokenize(story), StoryText.split(story).map { it.normalized })
    }
}

class HindiCoachTest {

    @Test
    fun `in Hindi the model's story and question are kept but the praise is the built-in line`() {
        val targets = listOf("नदी", "कछुआ")
        val reply = "FEEDBACK: नदी बहती है। आप इसे बनाने वाला।\nQUESTION: बाघ ने किसे देखा?\nSTORY: नदी के पास कछुआ था। कछुआ सोया।"
        val plan = CoachPlanner.plan(ReadingLanguage.HINDI, targets, targets, { true }, CoachWriter { _, _ -> reply })
        assertEquals(CoachSource.AI, plan.source)
        assertEquals("बाघ ने किसे देखा?", plan.question)
        assertEquals("नदी के पास कछुआ था। कछुआ सोया।", plan.story)
        assertEquals(BuiltInCoach.plan(ReadingLanguage.HINDI, targets).feedback, plan.feedback)
    }

    @Test
    fun `the Hindi prompt carries a format example with English labels`() {
        val prompt = CoachPrompt.build(ReadingLanguage.HINDI, listOf("नदी"), listOf("नदी"))
        assertTrue(prompt.contains("STORY: बिल्ली"))
        assertTrue(prompt.lines().none { it.startsWith(" ") })
    }
}
