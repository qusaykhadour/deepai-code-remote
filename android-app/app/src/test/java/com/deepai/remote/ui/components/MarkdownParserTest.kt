package com.deepai.remote.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun splitsProseAndFencedCode() {
        val blocks = MarkdownParser.parse(
            """
            Here is the plan:

            ```kotlin
            fun main() {
                println("hello")
            }
            ```

            That should do it.
            """.trimIndent(),
        )

        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Prose)
        val code = blocks[1] as MarkdownBlock.Code
        assertEquals("kotlin", code.language)
        assertTrue(code.code.contains("println"))
        assertTrue(blocks[2] is MarkdownBlock.Prose)
    }

    @Test
    fun unclosedFenceIsStillRenderedAsCode() {
        val blocks = MarkdownParser.parse(
            """
            Before
            ```bash
            echo hi
            """.trimIndent(),
        )

        assertEquals(2, blocks.size)
        val code = blocks[1] as MarkdownBlock.Code
        assertEquals("bash", code.language)
        assertEquals("echo hi", code.code)
    }

    @Test
    fun plainTextIsOneProseBlock() {
        val blocks = MarkdownParser.parse("Just a plain answer with `inline code`.")
        assertEquals(1, blocks.size)
        assertTrue(blocks.single() is MarkdownBlock.Prose)
    }

    @Test
    fun emptyInputStillProducesSomethingRenderable() {
        val blocks = MarkdownParser.parse("")
        assertEquals(1, blocks.size)
        assertEquals("", (blocks.single() as MarkdownBlock.Prose).text)
    }
}
