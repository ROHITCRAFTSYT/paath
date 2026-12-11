package com.paath.app.align

import org.junit.Assert.assertEquals
import org.junit.Test

class HeardWordsTest {

    @Test
    fun `keeps the unknown token intact and normalizes the rest`() {
        assertEquals(listOf("the", "[unk]", "cat"), HeardWords.parse("the [unk] Cat"))
    }

    @Test
    fun `blank text gives no words`() {
        assertEquals(emptyList<String>(), HeardWords.parse("   "))
    }
}
