package com.paath.app.align

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun `lowercases and strips surrounding punctuation`() {
        assertEquals("cat", TextNormalizer.normalize("\"Cat,\""))
        assertEquals("dog", TextNormalizer.normalize("(Dog!)"))
    }

    @Test
    fun `keeps inner apostrophes and turns curly ones straight`() {
        assertEquals("don't", TextNormalizer.normalize("Don’t"))
    }

    @Test
    fun `strips devanagari danda`() {
        assertEquals("है", TextNormalizer.normalize("है।"))
        assertEquals("था", TextNormalizer.normalize("था॥"))
    }

    @Test
    fun `tokenize splits on whitespace and drops empty and punctuation-only tokens`() {
        val tokens = TextNormalizer.tokenize("  The cat — sat.\nOn the   mat!  ")
        assertEquals(listOf("the", "cat", "sat", "on", "the", "mat"), tokens)
    }

    @Test
    fun `tokenize handles hindi sentence`() {
        val tokens = TextNormalizer.tokenize("राम स्कूल जाता है।")
        assertEquals(listOf("राम", "स्कूल", "जाता", "है"), tokens)
    }

    @Test
    fun `normalize composes unicode to NFC so equal words compare equal`() {
        val decomposed = "é"   // e + combining acute
        val composed = "é"
        assertEquals(TextNormalizer.normalize(composed), TextNormalizer.normalize(decomposed))
    }
}
