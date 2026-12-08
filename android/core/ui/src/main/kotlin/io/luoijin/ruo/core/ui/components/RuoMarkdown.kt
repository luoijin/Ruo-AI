package io.luoijin.ruo.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.luoijin.ruo.core.ui.theme.RuoColors
import io.luoijin.ruo.core.ui.theme.RuoTheme

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class Blockquote(val text: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class NumberedList(val items: List<Pair<Int, String>>) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

private val UNTRUSTED_TAG_RE = Regex(
    "&lt;\\s*/?\\s*untrusted_document_data[^&]*?&gt;|<\\s*/?\\s*untrusted_document_data[^>]*>",
    RegexOption.IGNORE_CASE,
)

internal fun stripUntrustedDocumentTags(text: String): String =
    UNTRUSTED_TAG_RE.replace(text, "")

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val lines = stripUntrustedDocumentTags(markdown).replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            continue
        }

        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            blocks.add(MarkdownBlock.Divider)
            i++
            continue
        }

        val headingMatch = Regex("^(#{1,3})\\s+(.+)$").matchEntire(trimmed)
        if (headingMatch != null) {
            blocks.add(
                MarkdownBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2],
                ),
            )
            i++
            continue
        }

        if (trimmed.startsWith(">")) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                i++
            }
            blocks.add(MarkdownBlock.Blockquote(quoteLines.joinToString("\n")))
            continue
        }

        if (trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows.add(splitTableRow(lines[i].trim()))
                i++
            }
            blocks.add(MarkdownBlock.Table(headers, rows))
            continue
        }

        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.startsWith("- ") || t.startsWith("* ")) {
                    items.add(t.drop(2))
                    i++
                } else {
                    break
                }
            }
            blocks.add(MarkdownBlock.BulletList(items))
            continue
        }

        val numMatch = Regex("^(\\d+)\\.\\s+(.+)$").matchEntire(trimmed)
        if (numMatch != null) {
            val items = mutableListOf<Pair<Int, String>>()
            while (i < lines.size) {
                val m = Regex("^(\\d+)\\.\\s+(.+)$").matchEntire(lines[i].trim()) ?: break
                items.add(m.groupValues[1].toInt() to m.groupValues[2])
                i++
            }
            blocks.add(MarkdownBlock.NumberedList(items))
            continue
        }

        val paraLines = mutableListOf<String>()
        while (i < lines.size) {
            val t = lines[i].trim()
            if (t.isEmpty() ||
                t.startsWith("```") ||
                t.startsWith("#") ||
                t.startsWith(">") ||
                t.startsWith("- ") ||
                t.startsWith("* ") ||
                Regex("^\\d+\\.\\s+").containsMatchIn(t)
            ) {
                break
            }
            paraLines.add(lines[i])
            i++
        }
        blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
    }
    return blocks
}

private fun isTableSeparator(line: String): Boolean {
    val t = line.trim()
    return t.startsWith("|") && t.replace("|", "").replace("-", "").replace(":", "").isBlank()
}

private fun splitTableRow(line: String): List<String> =
    line.trim().trim('|').split('|').map { it.trim() }

@Composable
fun RuoMarkdownText(
    markdown: String,
    copyCodeContentDescription: String,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RuoTheme.colors
    val typography = RuoTheme.typography
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> typography.sectionTitle
                            2 -> typography.rowTitle.copy(fontWeight = FontWeight.Bold)
                            else -> typography.rowTitle
                        }
                        MarkdownInlineText(
                            text = block.text,
                            style = style.copy(color = colors.ink),
                            colors = colors,
                            typography = typography,
                        )
                    }
                    is MarkdownBlock.Paragraph -> {
                        MarkdownInlineText(
                            text = block.text,
                            style = typography.bodyLarge.copy(color = colors.ink),
                            colors = colors,
                            typography = typography,
                        )
                    }
                    is MarkdownBlock.CodeBlock -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.codeBackground, RuoTheme.shapes.codeBlock)
                                .border(1.dp, colors.hairline, RuoTheme.shapes.codeBlock)
                                .padding(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = block.language.uppercase(),
                                    style = typography.overline,
                                    color = colors.inkSoft,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RuoTheme.shapes.pill)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = copyCodeContentDescription,
                                        ) { onCopyCode(block.code) }
                                        .padding(6.dp),
                                ) {
                                    RuoIcon(
                                        resId = RuoIcons.Copy,
                                        contentDescription = copyCodeContentDescription,
                                        size = 16.dp,
                                        tint = colors.inkSoft,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = block.code,
                                style = typography.code.copy(color = colors.ink),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                    is MarkdownBlock.Blockquote -> {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(24.dp)
                                    .background(colors.hairline),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            MarkdownInlineText(
                                text = block.text,
                                style = typography.body.copy(color = colors.inkSoft),
                                colors = colors,
                                typography = typography,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    is MarkdownBlock.BulletList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            block.items.forEach { item ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "•",
                                        style = typography.bodyLarge,
                                        color = colors.inkSoft,
                                        modifier = Modifier.width(18.dp),
                                    )
                                    MarkdownInlineText(
                                        text = item,
                                        style = typography.bodyLarge.copy(color = colors.ink),
                                        colors = colors,
                                        typography = typography,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    is MarkdownBlock.NumberedList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            block.items.forEach { (num, item) ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "$num.",
                                        style = typography.bodyLarge,
                                        color = colors.inkSoft,
                                        modifier = Modifier.width(24.dp),
                                    )
                                    MarkdownInlineText(
                                        text = item,
                                        style = typography.bodyLarge.copy(color = colors.ink),
                                        colors = colors,
                                        typography = typography,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    is MarkdownBlock.Table -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, colors.hairline, RuoTheme.shapes.codeBlock)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                block.headers.forEach { h ->
                                    Text(
                                        text = h,
                                        style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.ink,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = colors.hairline)
                            block.rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    row.forEach { cell ->
                                        Text(
                                            text = cell,
                                            style = typography.body,
                                            color = colors.inkSoft,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    MarkdownBlock.Divider -> {
                        HorizontalDivider(thickness = 1.dp, color = colors.hairline)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownInlineText(
    text: String,
    style: TextStyle,
    colors: RuoColors,
    typography: io.luoijin.ruo.core.ui.theme.RuoTypography,
    modifier: Modifier = Modifier,
) {
    val annotated = remember(text, colors, typography) {
        buildInlineMarkdown(text, colors, typography)
    }
    Text(
        text = annotated,
        style = style,
        modifier = modifier,
    )
}

internal fun buildInlineMarkdown(
    text: String,
    colors: RuoColors,
    typography: io.luoijin.ruo.core.ui.theme.RuoTypography,
): AnnotatedString = buildAnnotatedString {
    val pattern = Regex("(`[^`]+`|\\$\\$[^$]+\\$\\$|\\$[^$\\n]+\\$|\\*\\*[^*]+\\*\\*|\\*[^*]+\\*|\\[[^\\]]+\\]\\([^)]+\\))")
    var cursor = 0
    for (match in pattern.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("`") && token.endsWith("`") -> {
                withStyle(
                    SpanStyle(
                        fontFamily = typography.code.fontFamily,
                        background = colors.surfaceMuted,
                    ),
                ) {
                    append(token.substring(1, token.length - 1))
                }
            }
            token.startsWith("$$") && token.endsWith("$$") -> {
                withStyle(SpanStyle(fontFamily = typography.code.fontFamily)) {
                    append(token.substring(2, token.length - 2).trim())
                }
            }
            token.startsWith("$") && token.endsWith("$") -> {
                withStyle(SpanStyle(fontFamily = typography.code.fontFamily)) {
                    append(token.substring(1, token.length - 1).trim())
                }
            }
            token.startsWith("**") && token.endsWith("**") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("*") && token.endsWith("*") -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(token.substring(1, token.length - 1))
                }
            }
            token.startsWith("[") -> {
                val splitIdx = token.indexOf("](")
                if (splitIdx > 0 && token.endsWith(")")) {
                    val label = token.substring(1, splitIdx)
                    val url = token.substring(splitIdx + 2, token.length - 1)
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = colors.ink,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                ),
                            ),
                        ) {
                            append(label)
                        }
                    } else {
                        append(label)
                    }
                } else {
                    append(token)
                }
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}
