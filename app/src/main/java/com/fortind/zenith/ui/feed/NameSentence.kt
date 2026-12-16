package com.fortind.zenith.ui.feed

import androidx.annotation.StringRes
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.fortind.zenith.mfm.MfmNode
import com.fortind.zenith.mfm.MfmText
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.mfm.MfmContent

@Composable
fun PersonNameSentence(
    @StringRes template: Int,
    person: NoteUser,
    environment: NoteEnvironment?,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) {
    if (environment == null) {
        Text(stringResource(template, person.displayName), modifier, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    val sentence = stringResource(template, NAME_SLOT)
    val nameEnvironment = remember(person, environment.mfm) { environment.mfm.writtenBy(person, environment.userEmoji(person)) }
    val nodes = remember(sentence, person) { nameSentenceNodes(sentence, person.nameMfm.ifEmpty { listOf(MfmText(person.displayName)) }) }
    MfmContent(nodes = nodes, environment = nameEnvironment, modifier = modifier, style = style, color = color, maxLines = maxLines)
}

internal const val NAME_SLOT = "\uFFFC"

internal fun nameSentenceNodes(sentence: String, name: List<MfmNode>): List<MfmNode> =
    sentence.split(NAME_SLOT).flatMapIndexed { index, part ->
        buildList {
            if (index > 0) addAll(name)
            if (part.isNotEmpty()) add(MfmText(part))
        }
    }
