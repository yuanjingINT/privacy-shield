package org.tuxai.shield.markdown

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Bullets(val items: List<String>) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
    data object Rule : MarkdownBlock
}

/**
 * 极简 Markdown 解析：标题、段落、列表、代码块、分隔线。
 * 行内粗体/行内代码/链接由渲染层处理。刻意不引第三方库。
 */
object MarkdownParser {
    fun parse(source: String): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraph = StringBuilder()
        val bullets = mutableListOf<String>()
        var code: StringBuilder? = null

        fun flushParagraph() {
            if (paragraph.isNotBlank()) blocks += MarkdownBlock.Paragraph(paragraph.toString().trim())
            paragraph.clear()
        }

        fun flushBullets() {
            if (bullets.isNotEmpty()) {
                blocks += MarkdownBlock.Bullets(bullets.toList())
                bullets.clear()
            }
        }

        source.lineSequence().forEach { raw ->
            val line = raw.trimEnd()
            val activeCode = code
            if (activeCode != null) {
                if (line.trimStart().startsWith("```")) {
                    blocks += MarkdownBlock.Code(activeCode.toString().trimEnd())
                    code = null
                } else {
                    activeCode.appendLine(line)
                }
                return@forEach
            }
            when {
                line.trimStart().startsWith("```") -> {
                    flushParagraph(); flushBullets(); code = StringBuilder()
                }

                line.isBlank() -> {
                    flushParagraph(); flushBullets()
                }

                line.startsWith("#") -> {
                    flushParagraph(); flushBullets()
                    val level = line.takeWhile { it == '#' }.length.coerceIn(1, 3)
                    blocks += MarkdownBlock.Heading(level, line.drop(level).trim())
                }

                line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") -> {
                    flushParagraph()
                    bullets += line.trimStart().drop(2).trim()
                }

                line.trim() == "---" -> {
                    flushParagraph(); flushBullets(); blocks += MarkdownBlock.Rule
                }

                else -> {
                    flushBullets()
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(line.trim())
                }
            }
        }
        flushParagraph()
        flushBullets()
        return blocks
    }
}
