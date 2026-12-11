package com.paath.app.align

import org.junit.Assert.assertEquals
import org.junit.Test

class GrammarBuilderTest {

    @Test
    fun `builds a json list of distinct page words plus the unknown token`() {
        val grammar = GrammarBuilder.build(listOf("the", "cat", "the", "mat"))

        assertEquals("""["the","cat","mat","[unk]"]""", grammar)
    }

    @Test
    fun `escapes quotes and backslashes`() {
        val grammar = GrammarBuilder.build(listOf("a\"b", "c\\d"))

        assertEquals("""["a\"b","c\\d","[unk]"]""", grammar)
    }

    @Test
    fun `empty page still allows the unknown token`() {
        assertEquals("""["[unk]"]""", GrammarBuilder.build(emptyList()))
    }
}
