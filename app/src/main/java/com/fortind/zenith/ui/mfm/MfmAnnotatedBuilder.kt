package com.fortind.zenith.ui.mfm

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.fortind.zenith.mfm.MfmBold
import com.fortind.zenith.mfm.MfmContainer
import com.fortind.zenith.mfm.MfmEmojiCode
import com.fortind.zenith.mfm.MfmFn
import com.fortind.zenith.mfm.MfmHashtag
import com.fortind.zenith.mfm.MfmInlineCode
import com.fortind.zenith.mfm.MfmItalic
import com.fortind.zenith.mfm.MfmLink
import com.fortind.zenith.mfm.MfmMathInline
import com.fortind.zenith.mfm.MfmMention
import com.fortind.zenith.mfm.MfmNode
import com.fortind.zenith.mfm.MfmSmall
import com.fortind.zenith.mfm.MfmStrike
import com.fortind.zenith.mfm.MfmText
import com.fortind.zenith.mfm.MfmUrl
import com.fortind.zenith.mfm.parseUnixSeconds
import com.fortind.zenith.mfm.spoilerStandIn
import com.fortind.zenith.mfm.toPlainText
import com.fortind.zenith.ui.media.rememberAnimatedDrawableStopper
import com.fortind.zenith.ui.media.rememberImageRequest
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private const val EMOJI_SCALE = 1.25f
private const val TADA_FACTOR = 1.5f
private const val MAX_TEXT_SCALE = 8f
private const val BOX_PADDING_SP = 2f
private const val UNIX_TIME_SLACK_PX = 2f
private const val ASPECT_TOLERANCE = 0.05f
private const val MAX_TRACKED = 4_096

object EmojiAspects {
    private val ratios = ConcurrentHashMap<String, MutableFloatState>()

    private fun stateOf(url: String): MutableFloatState = ratios[url] ?: run {
        if (ratios.size >= MAX_TRACKED) ratios.values.removeAll { it.floatValue == 1f }
        ratios.getOrPut(url) { mutableFloatStateOf(1f) }
    }

    fun ratio(url: String): Float = stateOf(url).floatValue

    fun record(url: String, ratio: Float) {
        if (ratio <= 0f || ratio.isNaN()) return
        val state = stateOf(url)
        if (abs(state.floatValue - ratio) > ASPECT_TOLERANCE) state.floatValue = ratio
    }
}

internal class EmojiSlot(val key: String, val name: String, val url: String, val heightSp: Float)

internal class BuiltText(
    val text: AnnotatedString,
    private val inline: Map<String, InlineTextContent>,
    val emoji: List<EmojiSlot>,
    private val animate: Boolean,
) {
    fun inlineContent(ratios: List<Float>): Map<String, InlineTextContent> {
        if (emoji.isEmpty()) return inline
        val content = LinkedHashMap(inline)
        emoji.forEachIndexed { index, slot ->
            content[slot.key] = InlineTextContent(
                Placeholder((slot.heightSp * ratios[index]).sp, slot.heightSp.sp, PlaceholderVerticalAlign.TextCenter),
            ) { CustomEmojiImage(slot.name, slot.url, animate) }
        }
        return content
    }
}

internal val AnimatedFunctions = setOf("tada", "jelly", "jump", "bounce", "spin", "shake", "twitch", "rainbow", "sparkle")
private val BoxedFunctions = setOf("flip", "rotate", "scale", "position", "border", "ruby")

internal class MfmAnnotatedBuilder(
    private val environment: MfmEnvironment,
    private val baseStyle: TextStyle,
    private val measurer: TextMeasurer,
    private val revealed: Set<Int>,
    private val onReveal: (Int) -> Unit,
    private val boxDepth: Int,
    private val onDeceptiveLink: ((DeceptiveLink) -> Unit)? = null,
) {
    private val builder = AnnotatedString.Builder()
    private val inline = LinkedHashMap<String, InlineTextContent>()
    private val emoji = LinkedHashMap<String, EmojiSlot>()
    private var boxCount = 0
    private var blurCount = 0
    private var unixTimeCount = 0
    private val baseSize: Float = baseStyle.fontSize.takeIf { it != TextUnit.Unspecified }?.value ?: 16f

    private fun guardedLink(node: MfmLink): LinkAnnotation {
        val handler = onDeceptiveLink ?: return linkAnnotation(node.url, environment)
        val deceptive = deceptiveLink(node.children.toPlainText(), node.url) ?: return linkAnnotation(node.url, environment)
        return LinkAnnotation.Clickable(node.url, environment.linkStyles) { handler(deceptive) }
    }

    fun build(nodes: List<MfmNode>): BuiltText {
        append(nodes, 1f)
        return BuiltText(builder.toAnnotatedString(), inline, emoji.values.toList(), environment.animate)
    }

    private fun append(nodes: List<MfmNode>, scale: Float) {
        nodes.forEach { append(it, scale) }
    }

    private fun append(node: MfmNode, scale: Float) {
        when (node) {
            is MfmText -> builder.append(node.text)
            is MfmBold -> builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(node.children, scale) }
            is MfmItalic -> builder.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(node.children, scale) }
            is MfmStrike -> builder.withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(node.children, scale) }
            is MfmSmall -> builder.withStyle(SpanStyle(fontSize = (baseSize * scale * 0.8f).sp, color = environment.subtleColor)) {
                append(node.children, scale * 0.8f)
            }
            is MfmInlineCode -> builder.withStyle(codeStyle()) { append(node.code) }
            is MfmMathInline -> builder.withStyle(codeStyle()) { append(node.formula) }
            is MfmEmojiCode -> appendEmoji(node.name, scale)
            is MfmMention -> builder.withLink(linkAnnotation(environment.mentionUrl(node), environment)) { append(node.acct) }
            is MfmHashtag -> builder.withLink(linkAnnotation(environment.hashtagUrl(node.tag), environment)) { append("#${node.tag}") }
            is MfmUrl -> builder.withLink(linkAnnotation(node.url, environment)) { append(displayUrl(node.url)) }
            is MfmLink -> builder.withLink(guardedLink(node)) { append(node.children, scale) }
            is MfmFn -> appendFunction(node, scale)
            is MfmContainer -> append(node.children, scale)
            else -> builder.append(listOf(node).toPlainText())
        }
    }

    private fun codeStyle() = SpanStyle(fontFamily = FontFamily.Monospace, background = environment.codeBackground)

    private fun displayUrl(url: String): String = url.removePrefix("https://").removePrefix("http://").let {
        if (it.length > 48) it.take(45) + "…" else it
    }

    private fun appendEmoji(name: String, scale: Float) {
        val key = "e:$name:$scale"
        if (key !in emoji) emoji[key] = EmojiSlot(key, name, environment.emojiUrl(name), baseSize * scale * EMOJI_SCALE)
        builder.appendInlineContent(key, ":$name:")
    }

    private fun appendFunction(fn: MfmFn, scale: Float) {
        when (fn.name) {
            "x2", "x3", "x4" -> {
                val enlarged = enlarge(scale, fn.name.substring(1).toFloat())
                builder.withStyle(SpanStyle(fontSize = (baseSize * enlarged).sp)) { append(fn.children, enlarged) }
            }
            "fg" -> builder.withStyle(SpanStyle(color = parseColor(fn.args["color"]) ?: Color.Unspecified)) { append(fn.children, scale) }
            "bg" -> builder.withStyle(SpanStyle(background = parseColor(fn.args["color"]) ?: Color.Unspecified)) { append(fn.children, scale) }
            "font" -> builder.withStyle(SpanStyle(fontFamily = fontFamily(fn.args.keys))) { append(fn.children, scale) }
            "blur" -> appendSpoiler(fn, scale)
            "unixtime" -> appendUnixTime(fn, scale)
            else -> when {
                fn.name in AnimatedFunctions && environment.animate && boxDepth == 0 -> appendBox(fn, scale)
                fn.name == "tada" -> {
                    val enlarged = enlarge(scale, TADA_FACTOR)
                    builder.withStyle(SpanStyle(fontSize = (baseSize * enlarged).sp)) { append(fn.children, enlarged) }
                }
                fn.name in BoxedFunctions && boxDepth == 0 -> appendBox(fn, scale)
                fn.name == "ruby" -> appendRubyInline(fn, scale)
                else -> append(fn.children, scale)
            }
        }
    }

    private fun enlarge(scale: Float, factor: Float): Float = maxOf(scale, (scale * factor).coerceAtMost(MAX_TEXT_SCALE))

    private fun appendUnixTime(fn: MfmFn, scale: Float) {
        val inner = fn.children.toPlainText()
        val seconds = parseUnixSeconds(inner)
        if (seconds == null) {
            builder.append(inner)
            return
        }
        val label = environment.unixTimeLabel(seconds)
        val key = "u:${unixTimeCount++}"
        val style = baseStyle.copy(fontSize = (baseSize * scale * UNIX_TIME_FONT_SCALE).sp)
        val layout = measurer.measure(AnnotatedString(label), style, softWrap = false, maxLines = 1)
        val density = layout.layoutInput.density
        val toSp = { px: Float -> px / (density.density * density.fontScale) }
        val widthSp = toSp(layout.size.width + UnixTimeFixedWidth.value * density.density + UNIX_TIME_SLACK_PX)
        val contentPx = maxOf(layout.size.height.toFloat(), UnixTimeIcon.value * density.density)
        val heightSp = toSp(contentPx + (UnixTimeVertical.value + UnixTimeBorder.value) * 2 * density.density)
        inline[key] = InlineTextContent(
            Placeholder(widthSp.sp, heightSp.sp, PlaceholderVerticalAlign.TextCenter),
        ) { UnixTimeChip(label, style) }
        builder.appendInlineContent(key, label)
    }

    private fun appendSpoiler(fn: MfmFn, scale: Float) {
        val index = blurCount++
        if (index in revealed) {
            append(fn.children, scale)
            return
        }
        val hidden = SpanStyle(color = environment.spoilerTextColor, background = environment.spoilerColor)
        builder.withLink(LinkAnnotation.Clickable("blur:$index") { onReveal(index) }) {
            builder.withStyle(hidden) { append(spoilerStandIn(fn.children.toPlainText(), environment.hiddenTextLabel)) }
        }
    }

    private fun appendRubyInline(fn: MfmFn, scale: Float) {
        val text = fn.children.toPlainText()
        val base = text.substringBefore(' ')
        val reading = text.substringAfter(' ', "")
        builder.append(base)
        if (reading.isNotEmpty()) {
            builder.withStyle(SpanStyle(fontSize = (baseSize * scale * 0.6f).sp, color = environment.subtleColor)) { append("($reading)") }
        }
    }

    private fun appendBox(fn: MfmFn, scale: Float) {
        val key = "b:${boxCount++}"
        val sizeSp = baseSize * scale
        val measureText = measuringText(fn.children)
        val style = baseStyle.copy(fontSize = sizeSp.sp)
        val layout = measurer.measure(AnnotatedString(measureText), style, softWrap = false, maxLines = 1)
        val density = layout.layoutInput.density
        val toSp = { px: Int -> px / (density.density * density.fontScale) }
        var widthSp = toSp(layout.size.width) + BOX_PADDING_SP * 2
        var heightSp = maxOf(toSp(layout.size.height), sizeSp * EMOJI_SCALE) + BOX_PADDING_SP * 2
        if (fn.name == "ruby") {
            val reading = measureText.substringAfter(' ', "")
            val base = measureText.substringBefore(' ')
            val baseWidth = toSp(measurer.measure(AnnotatedString(base), style, softWrap = false).size.width)
            val readingWidth = toSp(measurer.measure(AnnotatedString(reading), style.copy(fontSize = (sizeSp * 0.5f).sp), softWrap = false).size.width)
            widthSp = maxOf(baseWidth, readingWidth) + BOX_PADDING_SP * 2
            heightSp += sizeSp * 0.6f
        }
        inline[key] = InlineTextContent(
            Placeholder(widthSp.sp, heightSp.sp, PlaceholderVerticalAlign.TextCenter),
        ) {
            MfmEffectBox(fn, environment, style)
        }
        builder.appendInlineContent(key, fn.children.toPlainText())
    }

    private fun measuringText(nodes: List<MfmNode>): String = buildString {
        fun walk(list: List<MfmNode>) {
            list.forEach { node ->
                when (node) {
                    is MfmEmojiCode -> append("　")
                    is MfmContainer -> walk(node.children)
                    else -> append(listOf(node).toPlainText())
                }
            }
        }
        walk(nodes)
    }

    private fun fontFamily(keys: Set<String>): FontFamily? = when {
        "serif" in keys -> FontFamily.Serif
        "monospace" in keys -> FontFamily.Monospace
        "cursive" in keys -> FontFamily.Cursive
        "fantasy" in keys -> FontFamily.SansSerif
        else -> null
    }
}

internal fun parseColor(value: String?): Color? {
    val hex = value?.trim()?.removePrefix("#") ?: return null
    if (hex.isEmpty() || hex.any { it !in "0123456789abcdefABCDEF" }) return null
    val expanded = when (hex.length) {
        3, 4 -> hex.map { "$it$it" }.joinToString("")
        6, 8 -> hex
        else -> return null
    }
    val rgb = expanded.substring(0, 6).toLong(16)
    val alpha = if (expanded.length == 8) expanded.substring(6, 8).toLong(16) else 0xFF
    return Color((alpha shl 24 or rgb).toInt())
}

@Composable
fun CustomEmojiImage(name: String, url: String, animate: Boolean, modifier: Modifier = Modifier) {
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(":$name:", maxLines = 1) }
        return
    }
    val animation = rememberAnimatedDrawableStopper(animate)
    AsyncImage(
        model = rememberImageRequest(url, animate),
        contentDescription = ":$name:",
        contentScale = ContentScale.Fit,
        onSuccess = { state ->
            animation?.track(state.result.image)
            val size = state.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) EmojiAspects.record(url, size.width / size.height)
        },
        onError = { failed = true },
        modifier = modifier.fillMaxSize(),
    )
}
