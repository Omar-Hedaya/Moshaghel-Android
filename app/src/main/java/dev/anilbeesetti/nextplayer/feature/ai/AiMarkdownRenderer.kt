package dev.anilbeesetti.nextplayer.feature.ai

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.core.ui.R

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val marker: String, val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
}

/**
 * Lightweight, R8-safe Compose Markdown renderer tailored for RTL Arabic + Noto Sans Arabic.
 * Supports headings, bold/italic, inline code, bullet/numbered lists, and fenced code blocks
 * with a compact Copy Code button (never leaks raw ** or ### markers).
 */
@Composable
fun AiMarkdownText(
    markdown: String,
    textColor: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copiedToast = stringResource(R.string.ai_code_copied)

    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 18.sp
                            2 -> 16.sp
                            else -> 15.sp
                        }
                        Text(
                            text = parseInlineMarkdown(block.text),
                            color = textColor,
                            fontSize = size,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    is MdBlock.Bullet -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = block.marker,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = parseInlineMarkdown(block.text),
                                color = textColor,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    is MdBlock.Paragraph -> {
                        Text(
                            text = parseInlineMarkdown(block.text),
                            color = textColor,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    is MdBlock.CodeBlock -> {
                        Surface(
                            color = Color(0xFF0A0A0A),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = block.language.ifBlank { "code" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF9AA0A6),
                                    )
                                    TextButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(block.code))
                                            Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                                        },
                                    ) {
                                        Text(
                                            text = stringResource(R.string.ai_copy_code),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                                Text(
                                    text = block.code,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = Color(0xFFE8EAED),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF121212), RoundedCornerShape(6.dp))
                                        .horizontalScroll(rememberScrollState())
                                        .padding(8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    val lines = raw.replace("\r\n", "\n").lines()
    var i = 0
    val headingRegex = Regex("""^(#{1,6})\s+(.+)$""")
    val bulletRegex = Regex("""^[-*•]\s+(.+)$""")
    val numberedRegex = Regex("""^(\d+[.)])\s+(.+)$""")

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                result.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            }

            trimmed.isEmpty() -> {
                // Skip blank separator lines
            }

            headingRegex.matches(trimmed) -> {
                val m = headingRegex.matchEntire(trimmed)!!
                result.add(MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
            }

            bulletRegex.matches(trimmed) -> {
                val m = bulletRegex.matchEntire(trimmed)!!
                result.add(MdBlock.Bullet("•", m.groupValues[1].trim()))
            }

            numberedRegex.matches(trimmed) -> {
                val m = numberedRegex.matchEntire(trimmed)!!
                result.add(MdBlock.Bullet(m.groupValues[1], m.groupValues[2].trim()))
            }

            else -> {
                result.add(MdBlock.Paragraph(trimmed))
            }
        }
        i++
    }
    return result
}

private fun parseInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    i += 2
                }
            }

            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = Color(0xFF1F2429),
                        ),
                    )
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    i++
                }
            }

            text[i] == '*' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    i++
                }
            }

            else -> {
                append(text[i])
                i++
            }
        }
    }
}
