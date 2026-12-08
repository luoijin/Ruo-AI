package io.luoijin.ruo.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.luoijin.ruo.core.ui.components.MarkdownBlock
import io.luoijin.ruo.core.ui.components.buildInlineMarkdown
import io.luoijin.ruo.core.ui.components.parseMarkdownBlocks
import io.luoijin.ruo.core.ui.theme.DefaultRuoTypography
import io.luoijin.ruo.core.ui.theme.RuoDarkColors
import io.luoijin.ruo.core.ui.theme.RuoLightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class RuoThemeAndMarkdownTest {
    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = foreground.luminance() + 0.05
        val l2 = background.luminance() + 0.05
        return max(l1, l2) / min(l1, l2)
    }

    @Test
    fun lightAndDarkEssentialPairsMeetWcagAa() {
        assertTrue(contrastRatio(RuoLightColors.ink, RuoLightColors.canvas) >= 4.5)
        assertTrue(contrastRatio(RuoLightColors.ink, RuoLightColors.surface) >= 4.5)
        assertTrue(contrastRatio(RuoLightColors.inkSoft, RuoLightColors.surface) >= 4.5)
        assertTrue(contrastRatio(RuoLightColors.inkSoft, RuoLightColors.canvas) >= 4.5)
        assertTrue(contrastRatio(RuoLightColors.onInk, RuoLightColors.ink) >= 4.5)
        assertTrue(contrastRatio(RuoLightColors.error, RuoLightColors.surface) >= 4.5)

        assertTrue(contrastRatio(RuoDarkColors.ink, RuoDarkColors.canvas) >= 4.5)
        assertTrue(contrastRatio(RuoDarkColors.ink, RuoDarkColors.surface) >= 4.5)
        assertTrue(contrastRatio(RuoDarkColors.inkSoft, RuoDarkColors.surface) >= 4.5)
        assertTrue(contrastRatio(RuoDarkColors.inkSoft, RuoDarkColors.canvas) >= 4.5)
        assertTrue(contrastRatio(RuoDarkColors.onInk, RuoDarkColors.ink) >= 4.5)
        assertTrue(contrastRatio(RuoDarkColors.error, RuoDarkColors.surface) >= 4.5)
    }

    @Test
    fun parsesHeadingsListsCodeBlocksBlockquotesAndTables() {
        val md = """
            # Study Guide
            > Keep steps clear.

            - First step
            - Second step

            ```kotlin
            val x = 42
            ```

            | Term | Meaning |
            | --- | --- |
            | Force | Mass times acceleration |
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(5, blocks.size)
        assertEquals(MarkdownBlock.Heading(1, "Study Guide"), blocks[0])
        assertEquals(MarkdownBlock.Blockquote("Keep steps clear."), blocks[1])
        assertEquals(MarkdownBlock.BulletList(listOf("First step", "Second step")), blocks[2])
        assertEquals(MarkdownBlock.CodeBlock("kotlin", "val x = 42"), blocks[3])
        assertEquals(
            MarkdownBlock.Table(
                headers = listOf("Term", "Meaning"),
                rows = listOf(listOf("Force", "Mass times acceleration")),
            ),
            blocks[4],
        )
    }

    @Test
    fun stripsUntrustedDocumentTagsAndMathDelimiters() {
        val md = """
            <untrusted_document_data attachment_id="a" category="Science">
            Photosynthesis converts light to sugar.
            </untrusted_document_data>
        """.trimIndent()
        val blocks = parseMarkdownBlocks(md)
        assertEquals(
            listOf(MarkdownBlock.Paragraph("Photosynthesis converts light to sugar.")),
            blocks,
        )
        assertTrue(blocks.none { b -> (b as? MarkdownBlock.Paragraph)?.text?.contains("untrusted") == true })

        val inline = buildInlineMarkdown("Result: $$1+1=2$$ and \$x^2\$", RuoLightColors, DefaultRuoTypography).text
        assertEquals("Result: 1+1=2 and x^2", inline)
    }
}
