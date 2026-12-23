package com.fortind.zenith.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fortind.zenith.chat.ChatMessage
import com.fortind.zenith.chat.ChatReaction
import com.fortind.zenith.chat.ChatRow
import com.fortind.zenith.chat.OutgoingMessage
import com.fortind.zenith.chat.SendFailure
import com.fortind.zenith.chat.chatRows
import com.fortind.zenith.mfm.MfmParser
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.feed.NoteEnvironment
import com.fortind.zenith.ui.media.FeedPlayback
import com.fortind.zenith.ui.mfm.rememberMfmEnvironment
import com.fortind.zenith.ui.social.LocalNoteEnvironment
import com.fortind.zenith.ui.theme.ZenithTheme

private const val ME = "me"
private const val START = 1_798_000_000_000L
private const val MINUTE = 60_000L

private fun user(id: String, name: String) =
    NoteUser(id, id, null, name, emptyList(), null, null, emptyMap(), isBot = false, isCat = false, instance = null)

private val Bob = user("bob", "Bob")
private val Amy = user("amy", "Amy")

private fun message(id: Int, from: NoteUser?, minute: Int, text: String, reactions: List<String> = emptyList()) = ChatMessage(
    id = "$id",
    createdAtMillis = START + minute * MINUTE,
    fromUserId = from?.id ?: ME,
    fromUser = from,
    toUserId = null,
    toUser = null,
    toRoomId = "r",
    toRoom = null,
    text = text,
    textMfm = MfmParser.parse(text),
    file = null,
    isRead = true,
    reactions = reactions.map { ChatReaction(it, Amy) },
)

private val Rows = chatRows(
    messages = listOf(
        message(1, Bob, 0, "Hey, are you around this weekend?"),
        message(2, Bob, 1, "We could finally play that game. There's a guide at https://example.com/guide and it looks **really** good.", listOf("👍", "❤")),
        message(3, null, 3, "Yes!"),
        message(4, null, 4, "Saturday works. Is `co-op` still broken? See https://example.com/issues"),
        message(5, null, 5, "```kt\nval ready = true\n```"),
        message(6, Amy, 12, "Count me in"),
        message(7, Amy, 13, "").copy(text = null),
    ),
    outgoing = listOf(
        OutgoingMessage("a", START + 14 * MINUTE, "Great, I'll book it", null),
        OutgoingMessage("b", START + 15 * MINUTE, "Hello?", null, SendFailure.Offline),
    ),
    myUserId = ME,
).reversed()

private val NoCallbacks = BubbleCallbacks({}, {}, {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {})

@Composable
private fun BubblesPreview(dark: Boolean) {
    ZenithTheme(darkTheme = dark, dynamicColor = false) {
        val context = LocalContext.current
        val mfm = rememberMfmEnvironment(emojiUrl = { it }, animate = false)
        val playback = remember { FeedPlayback(context) }
        val environment = NoteEnvironment(
            readNow = { START },
            myUserId = ME,
            signedIn = true,
            readRenoted = { emptySet() },
            readBookmarked = { emptySet() },
            readBookmarkChecks = { emptySet() },
            localEmojiNames = emptySet(),
            emojiUrl = { it },
            mfm = mfm,
            readSelectedNoteId = { null },
            playback = playback,
        )
        CompositionLocalProvider(LocalNoteEnvironment provides environment) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Rows.forEach { row ->
                        ChatRowFrame(840.dp) {
                            when (row) {
                                is ChatRow.Day -> DayDivider("Today")
                                is ChatRow.Bubble -> ChatBubbleRow(row, inRoom = true, ME, null, highlighted = false, canReact = true, emptyList(), NoCallbacks)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Bubbles light", widthDp = 412)
@Composable
private fun BubblesLight() = BubblesPreview(dark = false)

@Preview(name = "Bubbles dark", widthDp = 412)
@Composable
private fun BubblesDark() = BubblesPreview(dark = true)

@Preview(name = "Bubbles wide", widthDp = 1000)
@Composable
private fun BubblesWide() = BubblesPreview(dark = false)

@Preview(name = "Bubbles large text", widthDp = 360, fontScale = 2f)
@Composable
private fun BubblesLargeText() = BubblesPreview(dark = true)
