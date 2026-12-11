package com.paath.app.align

import com.paath.app.align.WordStatus.CORRECT
import com.paath.app.align.WordStatus.MISREAD
import com.paath.app.align.WordStatus.PENDING
import com.paath.app.align.WordStatus.SKIPPED
import org.junit.Assert.assertEquals
import org.junit.Test

class WordAlignerTest {

    private val page = listOf("the", "cat", "sat", "on", "the", "mat")

    @Test
    fun `nothing heard leaves every word pending`() {
        val result = WordAligner.align(page, emptyList())

        assertEquals(List(6) { PENDING }, result.statuses)
        assertEquals(0, result.frontier)
    }

    @Test
    fun `partial correct reading marks read words correct and the rest pending`() {
        val result = WordAligner.align(page, listOf("the", "cat", "sat"))

        assertEquals(listOf(CORRECT, CORRECT, CORRECT, PENDING, PENDING, PENDING), result.statuses)
        assertEquals(3, result.frontier)
    }

    @Test
    fun `a wrong word is marked misread`() {
        val result = WordAligner.align(page, listOf("the", "cat", "sit", "on"))

        assertEquals(listOf(CORRECT, CORRECT, MISREAD, CORRECT, PENDING, PENDING), result.statuses)
    }

    @Test
    fun `an unrecognised word counts as misread`() {
        val result = WordAligner.align(page, listOf("the", WordAligner.UNKNOWN, "sat"))

        assertEquals(listOf(CORRECT, MISREAD, CORRECT, PENDING, PENDING, PENDING), result.statuses)
    }

    @Test
    fun `a skipped word is marked skipped once the reader moves past it`() {
        val result = WordAligner.align(page, listOf("the", "sat", "on"))

        assertEquals(listOf(CORRECT, SKIPPED, CORRECT, CORRECT, PENDING, PENDING), result.statuses)
        assertEquals(4, result.frontier)
    }

    @Test
    fun `repeating a word does not mark anything wrong`() {
        val result = WordAligner.align(page, listOf("the", "the", "cat", "sat"))

        assertEquals(listOf(CORRECT, CORRECT, CORRECT, PENDING, PENDING, PENDING), result.statuses)
        assertEquals(1, result.extraWords)
    }

    @Test
    fun `noise before reading is absorbed once real words arrive`() {
        val result = WordAligner.align(page, listOf(WordAligner.UNKNOWN, "the", "cat"))

        assertEquals(listOf(CORRECT, CORRECT, PENDING, PENDING, PENDING, PENDING), result.statuses)
    }

    @Test
    fun `full reading with one error`() {
        val result = WordAligner.align(page, listOf("the", "cat", "sat", "in", "the", "mat"))

        assertEquals(listOf(CORRECT, CORRECT, CORRECT, MISREAD, CORRECT, CORRECT), result.statuses)
        assertEquals(6, result.frontier)
    }

    @Test
    fun `repeated page words align to the right occurrence`() {
        // "the" appears twice on the page; reading up to the second one must not jump ahead.
        val result = WordAligner.align(page, listOf("the", "cat", "sat", "on", "the"))

        assertEquals(listOf(CORRECT, CORRECT, CORRECT, CORRECT, CORRECT, PENDING), result.statuses)
    }

    @Test
    fun `hindi words align the same way`() {
        val hindiPage = listOf("राम", "स्कूल", "जाता", "है")
        val result = WordAligner.align(hindiPage, listOf("राम", "स्कूल", "जाती"))

        assertEquals(listOf(CORRECT, CORRECT, MISREAD, PENDING), result.statuses)
    }

    @Test
    fun `empty page gives empty result`() {
        val result = WordAligner.align(emptyList(), listOf("hello"))

        assertEquals(emptyList<WordStatus>(), result.statuses)
        assertEquals(0, result.frontier)
    }
}
