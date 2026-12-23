package com.fortind.zenith.ui.mfm

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.mfm.MfmBlockCode
import com.fortind.zenith.mfm.MfmCenter
import com.fortind.zenith.mfm.MfmMathBlock
import com.fortind.zenith.mfm.MfmMention
import com.fortind.zenith.mfm.MfmNode
import com.fortind.zenith.mfm.MfmQuote
import com.fortind.zenith.mfm.MfmSearch
import com.fortind.zenith.mfm.isBlock
import com.fortind.zenith.mfm.mentionHost
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.horizontalScrollWithBar
import java.net.URLEncoder

class MfmEnvironment(
    val emojiUrl: (String) -> String,
    val animate: Boolean,
    val linkStyles: TextLinkStyles,
    val codeBackground: Color,
    val subtleColor: Color,
    val accentColor: Color,
    val spoilerColor: Color,
    val spoilerTextColor: Color,
    val hiddenTextLabel: String,
    val unixTimeLabel: (Long) -> String,
    val measurer: TextMeasurer,
    val authorHost: String? = null,
    val mentionHandles: List<String> = emptyList(),
) {
    fun mentionUrl(mention: MfmMention): String = mentionUrl(mention, authorHost, mentionHandles)

    fun hashtagUrl(tag: String): String = "https://${FortInstance.HOST}/tags/${URLEncoder.encode(tag, "UTF-8")}"

    fun searchUrl(query: String): String = "https://${FortInstance.HOST}/search?q=${URLEncoder.encode(query, "UTF-8")}"

    fun writtenIn(note: Note, emojiUrl: (String) -> String) = writtenBy(note.user, emojiUrl, note.mentionHandles)

    fun writtenBy(author: NoteUser, emojiUrl: (String) -> String, mentionHandles: List<String> = emptyList()) =
        MfmEnvironment(emojiUrl, animate, linkStyles, codeBackground, subtleColor, accentColor, spoilerColor, spoilerTextColor, hiddenTextLabel, unixTimeLabel, measurer, author.host, mentionHandles)

    fun onContainer(content: Color, container: Color): MfmEnvironment = MfmEnvironment(
        emojiUrl = emojiUrl,
        animate = animate,
        linkStyles = underlinedLinks(content),
        codeBackground = content.copy(alpha = 0.16f),
        subtleColor = content,
        accentColor = content,
        spoilerColor = content,
        spoilerTextColor = container,
        hiddenTextLabel = hiddenTextLabel,
        unixTimeLabel = unixTimeLabel,
        measurer = measurer,
        authorHost = authorHost,
        mentionHandles = mentionHandles,
    )
}

private fun underlinedLinks(color: Color): TextLinkStyles {
    val link = SpanStyle(color = color, textDecoration = TextDecoration.Underline)
    return TextLinkStyles(
        style = link,
        focusedStyle = link.copy(background = color.copy(alpha = 0.16f)),
        hoveredStyle = link.copy(background = color.copy(alpha = 0.08f)),
        pressedStyle = link.copy(background = color.copy(alpha = 0.24f)),
    )
}

internal fun mentionUrl(mention: MfmMention, authorHost: String?, mentionHandles: List<String> = emptyList()): String {
    val host = mentionHost(mention, authorHost, mentionHandles)
    return "https://${FortInstance.HOST}/@${mention.username}" + if (host == null) "" else "@$host"
}

@Composable
fun rememberMfmEnvironment(emojiUrl: (String) -> String, animate: Boolean): MfmEnvironment {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val measurer = rememberTextMeasurer()
    return remember(emojiUrl, animate, colors, resources, measurer) {
        MfmEnvironment(
            emojiUrl = emojiUrl,
            animate = animate,
            linkStyles = underlinedLinks(colors.primary),
            codeBackground = colors.surfaceContainerHighest,
            subtleColor = colors.onSurfaceVariant,
            accentColor = colors.primary,
            spoilerColor = colors.onSurfaceVariant,
            spoilerTextColor = colors.surface,
            hiddenTextLabel = resources.getString(R.string.mfm_hidden_text),
            unixTimeLabel = { seconds -> unixTimeLabel(resources, seconds, System.currentTimeMillis()) },
            measurer = measurer,
        )
    }
}

private val QuoteBarWidth = 4.dp
private val QuoteBarRadius = 2.dp
private val QuoteInset = 16.dp

private fun Modifier.quoteBar(color: Color): Modifier = drawBehind {
    val width = QuoteBarWidth.toPx()
    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
    drawRoundRect(color, Offset(left, 0f), Size(width, size.height), CornerRadius(QuoteBarRadius.toPx()))
}

private sealed interface MfmBlock {
    data class Paragraph(val nodes: List<MfmNode>) : MfmBlock

    data class Block(val node: MfmNode) : MfmBlock
}

private fun groupBlocks(nodes: List<MfmNode>): List<MfmBlock> {
    val blocks = mutableListOf<MfmBlock>()
    val paragraph = mutableListOf<MfmNode>()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            blocks += MfmBlock.Paragraph(paragraph.toList())
            paragraph.clear()
        }
    }
    nodes.forEach { node ->
        if (node.isBlock) {
            flush()
            blocks += MfmBlock.Block(node)
        } else {
            paragraph += node
        }
    }
    flush()
    return blocks
}

@Composable
fun MfmContent(
    nodes: List<MfmNode>,
    environment: MfmEnvironment,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) {
    val blocks = remember(nodes) { groupBlocks(nodes) }
    val single = blocks.singleOrNull()
    if (single is MfmBlock.Paragraph) {
        MfmParagraph(single.nodes, environment, style, modifier.clipToBounds(), color, maxLines)
        return
    }
    Column(modifier = modifier.clipToBounds(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MfmBlock.Paragraph -> MfmParagraph(block.nodes, environment, style, color = color)
                is MfmBlock.Block -> MfmBlockView(block.node, environment, style, color)
            }
        }
    }
}

@Composable
private fun MfmBlockView(node: MfmNode, environment: MfmEnvironment, style: TextStyle, color: Color) {
    when (node) {
        is MfmQuote -> MfmContent(
            nodes = node.children,
            environment = environment,
            style = style,
            color = environment.subtleColor,
            modifier = Modifier
                .quoteBar(environment.accentColor.copy(alpha = 0.6f))
                .padding(start = QuoteInset),
        )
        is MfmCenter -> Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            MfmParagraph(node.children, environment, style.copy(textAlign = TextAlign.Center), color = color)
        }
        is MfmBlockCode -> CodeBlock(node.code, node.lang)
        is MfmMathBlock -> CodeSurface(node.formula)
        is MfmSearch -> SearchRow(node.query, environment)
        else -> Unit
    }
}

@Composable
private fun CodeSurface(code: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = code,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            softWrap = false,
            modifier = Modifier
                .horizontalScrollWithBar(rememberScrollState())
                .padding(12.dp),
        )
    }
}

@Composable
private fun SearchRow(query: String, environment: MfmEnvironment) {
    val uriHandler = LocalUriHandler.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = query,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = { uriHandler.openUri(environment.searchUrl(query)) }) {
                Icon(Icons.Default.Search, contentDescription = null)
                Text(stringResource(R.string.mfm_search), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
fun MfmParagraph(
    nodes: List<MfmNode>,
    environment: MfmEnvironment,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    boxDepth: Int = 0,
) {
    var revealed by remember(nodes) { mutableStateOf(emptySet<Int>()) }
    val onDeceptiveLink = LocalDeceptiveLinks.current
    val built = remember(nodes, environment, style, revealed, boxDepth, onDeceptiveLink) {
        MfmAnnotatedBuilder(
            environment = environment,
            baseStyle = style,
            measurer = environment.measurer,
            revealed = revealed,
            onReveal = { revealed = revealed + it },
            boxDepth = boxDepth,
            onDeceptiveLink = onDeceptiveLink,
        ).build(nodes)
    }
    val ratios = if (built.emoji.isEmpty()) emptyList() else built.emoji.map { EmojiAspects.ratio(it.url) }
    val inline = remember(built, ratios) { built.inlineContent(ratios) }
    Text(
        text = built.text,
        inlineContent = inline,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        softWrap = boxDepth == 0,
        modifier = modifier,
    )
}

internal fun linkAnnotation(url: String, environment: MfmEnvironment) = LinkAnnotation.Url(url, environment.linkStyles)
