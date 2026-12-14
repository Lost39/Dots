package dev.example.dots.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parseMarkdownBlocks_extractsTextAndFencedCode() {
        val input = """
            Here is an example:
            ```kotlin
            fun greet() = println("hi")
            ```
            Done!
        """.trimIndent()

        val blocks = parseMarkdownBlocks(input)

        assertEquals(
            listOf(
                MarkdownBlock.Text("Here is an example:"),
                MarkdownBlock.Code("kotlin", "fun greet() = println(\"hi\")"),
                MarkdownBlock.Text("Done!"),
            ),
            blocks,
        )
    }

    @Test
    fun parseMarkdownBlocks_handlesUnclosedStreamingCodeBlock() {
        val input = "Code:\n```python\nprint(1)"
        val blocks = parseMarkdownBlocks(input)

        assertEquals(
            listOf(
                MarkdownBlock.Text("Code:"),
                MarkdownBlock.Code("python", "print(1)"),
            ),
            blocks,
        )
    }
}
