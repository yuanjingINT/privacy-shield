package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.markdown.MarkdownBlock
import org.tuxai.shield.markdown.MarkdownParser

class MarkdownParserTest {
    @Test
    fun parsesHeadingsParagraphsAndBullets() {
        val blocks = MarkdownParser.parse(
            """
            # 标题

            第一段

            - 列表一
            - 列表二

            ## 二级
            """.trimIndent(),
        )
        assertEquals(MarkdownBlock.Heading(1, "标题"), blocks[0])
        assertEquals(MarkdownBlock.Paragraph("第一段"), blocks[1])
        assertEquals(MarkdownBlock.Bullets(listOf("列表一", "列表二")), blocks[2])
        assertEquals(MarkdownBlock.Heading(2, "二级"), blocks[3])
    }

    @Test
    fun parsesCodeBlockAndRule() {
        val blocks = MarkdownParser.parse("---\n\n```\n{\n  \"a\": 1\n}\n```\n")
        assertEquals(MarkdownBlock.Rule, blocks[0])
        val code = blocks[1] as MarkdownBlock.Code
        assertTrue(code.text.contains("\"a\": 1"))
    }

    @Test
    fun joinsWrappedLinesIntoOneParagraph() {
        val blocks = MarkdownParser.parse("第一行\n第二行\n\n下一段")
        assertEquals(MarkdownBlock.Paragraph("第一行 第二行"), blocks[0])
        assertEquals(MarkdownBlock.Paragraph("下一段"), blocks[1])
    }
}
