package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.core.ui.MdAlertKind
import com.inyogeshwar.agentmt.core.ui.MdAlign
import com.inyogeshwar.agentmt.core.ui.MdBlock
import com.inyogeshwar.agentmt.core.ui.parseMarkdown
import com.inyogeshwar.agentmt.core.ui.splitTableRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    @Test
    fun parsesHeadingsAndRules() {
        val md = """
            # Title ##
            ## Subtitle
            ###### Small
            ---
            * * *
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(
            listOf(
                MdBlock.Heading(1, "Title"),
                MdBlock.Heading(2, "Subtitle"),
                MdBlock.Heading(6, "Small"),
                MdBlock.Rule,
                MdBlock.Rule,
            ),
            blocks,
        )
    }

    @Test
    fun parsesTaskListsAndNestedLists() {
        val md = """
            - [x] Done task
            - [X] Also done
            - [ ] Todo task
              - [ ] Nested todo
            - Top bullet
              - Sub bullet
                - Deep bullet
            1. First
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(MdBlock.TaskItem(true, "Done task", 0), blocks[0])
        assertEquals(MdBlock.TaskItem(true, "Also done", 0), blocks[1])
        assertEquals(MdBlock.TaskItem(false, "Todo task", 0), blocks[2])
        assertEquals(MdBlock.TaskItem(false, "Nested todo", 1), blocks[3])
        assertEquals(MdBlock.ListItem("•", "Top bullet", 0), blocks[4])
        assertEquals(MdBlock.ListItem("◦", "Sub bullet", 1), blocks[5])
        assertEquals(MdBlock.ListItem("▪", "Deep bullet", 2), blocks[6])
        assertEquals(MdBlock.ListItem("1.", "First", 0), blocks[7])
    }

    @Test
    fun parsesMultiLineQuotesAndGitHubAlerts() {
        val md = """
            > Line one
            > Line two

            > [!TIP]
            > Helpful advice
            > More advice

            > [!WARNING]
            > Be careful
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(3, blocks.size)
        val q1 = blocks[0] as MdBlock.Quote
        assertNull(q1.alert)
        assertEquals("Line one\nLine two", q1.text)

        val q2 = blocks[1] as MdBlock.Quote
        assertEquals(MdAlertKind.TIP, q2.alert)
        assertEquals("Helpful advice\nMore advice", q2.text)

        val q3 = blocks[2] as MdBlock.Quote
        assertEquals(MdAlertKind.WARNING, q3.alert)
        assertEquals("Be careful", q3.text)
    }

    @Test
    fun parsesAlignedTablesWithEscapedAndCodePipes() {
        val md = """
            | Left | Center | Right |
            | :--- | :---: | ---: |
            | a \| b | `x | y` | 42 |
            | short | row |
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(1, blocks.size)
        val table = blocks[0] as MdBlock.Table
        assertEquals(listOf("Left", "Center", "Right"), table.headers)
        assertEquals(listOf(MdAlign.LEFT, MdAlign.CENTER, MdAlign.RIGHT), table.aligns)
        assertEquals(listOf("a | b", "`x | y`", "42"), table.rows[0])
        assertEquals(listOf("short", "row", ""), table.rows[1])
    }

    @Test
    fun splitTableRowHandlesPipes() {
        assertEquals(listOf("col1", "a | b", "`c | d`"), splitTableRow("| col1 | a \\| b | `c | d` |"))
    }

    @Test
    fun parsesFencedCodeWithFourBackticks() {
        val md = """
            ````markdown
            ```kotlin
            fun hi() = println("hello")
            ```
            ````
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(1, blocks.size)
        val code = blocks[0] as MdBlock.Code
        assertEquals("markdown", code.lang)
        assertTrue(code.code.contains("```kotlin"))
        assertTrue(code.code.contains("fun hi()"))
    }

    @Test
    fun parsesDetailsAndImageBlocks() {
        val md = """
            <details>
            <summary>Click me</summary>
            Hidden content
            </details>

            <details open>
            <summary>Already open</summary>
            Visible content
            </details>

            ![Screenshot](https://example.com/pic.png)
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(3, blocks.size)
        val d1 = blocks[0] as MdBlock.Details
        assertEquals("Click me", d1.summary)
        assertEquals("Hidden content", d1.body)
        assertFalse(d1.openByDefault)

        val d2 = blocks[1] as MdBlock.Details
        assertEquals("Already open", d2.summary)
        assertEquals("Visible content", d2.body)
        assertTrue(d2.openByDefault)

        val img = blocks[2] as MdBlock.Image
        assertEquals("Screenshot", img.alt)
        assertEquals("https://example.com/pic.png", img.url)
    }

    @Test
    fun parsesMathFootnotesAndStripsHtmlComments() {
        val md = """
            Intro <!-- hidden comment --> text[^1]

            $$
            a^2 + b^2 = c^2
            $$

            ```mermaid
            graph TD
              A --> B
            ```

            ```kotlin
            // <!-- kept inside code -->
            ```

            [^1]: Footnote detail
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertEquals(MdBlock.Para("Intro  text[^1]"), blocks[0])
        assertEquals(MdBlock.MathBlock("a^2 + b^2 = c^2"), blocks[1])
        assertEquals(MdBlock.Code("mermaid", "graph TD\n  A --> B"), blocks[2])
        assertEquals(MdBlock.Code("kotlin", "// <!-- kept inside code -->"), blocks[3])
        assertEquals(MdBlock.FootnoteList(listOf("1" to "Footnote detail")), blocks[4])
    }
}
