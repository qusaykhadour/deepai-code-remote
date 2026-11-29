package com.deepai.remote.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed interface MarkdownBlock {
    data class Prose(val text: String) : MarkdownBlock
    data class Code(val code: String, val language: String?) : MarkdownBlock
}

/**
 * Small, dependency-free Markdown splitter. It intentionally supports only
 * fenced code blocks and inline emphasis, which is what the bridge emits.
 */
object MarkdownParser {
    fun parse(markdown: String): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val prose = StringBuilder()
        val code = StringBuilder()
        var language: String? = null
        var inCode = false

        fun flushProse() {
            val text = prose.toString().trimEnd()
            if (text.isNotBlank()) blocks += MarkdownBlock.Prose(text)
            prose.setLength(0)
        }

        for (line in markdown.lines()) {
            val trimmed = line.trimStart()
            when {
                !inCode && trimmed.startsWith("```") -> {
                    flushProse()
                    inCode = true
                    language = trimmed.removePrefix("```").trim().ifBlank { null }
                }

                inCode && trimmed.startsWith("```") -> {
                    blocks += MarkdownBlock.Code(code.toString().trimEnd(), language)
                    code.setLength(0)
                    language = null
                    inCode = false
                }

                inCode -> code.appendLine(line)
                else -> prose.appendLine(line)
            }
        }

        if (inCode) {
            blocks += MarkdownBlock.Code(code.toString().trimEnd(), language)
        }
        flushProse()
        return blocks.ifEmpty { listOf(MarkdownBlock.Prose(markdown)) }
    }
}

@Composable
fun MarkdownContent(
    text: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Prose -> {
                    val codeColor = MaterialTheme.colorScheme.primary
                    val annotated = remember(block.text, codeColor) {
                        annotateInline(block.text, codeColor)
                    }
                    SelectionContainer {
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 21.sp,
                        )
                    }
                }

                is MarkdownBlock.Code -> CodeBlock(block)
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MarkdownBlock.Code) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = block.language?.uppercase()?.take(20) ?: "CODE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { copyCode(context, block.code) },
                    modifier = Modifier.padding(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy code",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = block.code,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private fun copyCode(context: Context, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Code", code))
    Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
}

/**
 * Styles **bold** and `inline code` spans. Unmatched markers are left alone so
 * streaming text never disappears.
 */
private fun annotateInline(text: String, codeColor: androidx.compose.ui.graphics.Color): AnnotatedString =
    buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            when {
                text.startsWith("**", index) -> {
                    val end = text.indexOf("**", index + 2)
                    if (end == -1) {
                        append(text.substring(index))
                        index = text.length
                    } else {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append(text.substring(index + 2, end))
                        }
                        index = end + 2
                    }
                }

                text[index] == '`' -> {
                    val end = text.indexOf('`', index + 1)
                    if (end == -1) {
                        append(text.substring(index))
                        index = text.length
                    } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = codeColor,
                                fontWeight = FontWeight.Medium,
                            ),
                        ) {
                            append(text.substring(index + 1, end))
                        }
                        index = end + 1
                    }
                }

                else -> {
                    append(text[index])
                    index += 1
                }
            }
        }
    }
