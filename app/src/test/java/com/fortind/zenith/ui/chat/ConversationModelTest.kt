package com.fortind.zenith.ui.chat

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.chat.BOB
import com.fortind.zenith.chat.ChatInbox
import com.fortind.zenith.chat.ChatReaction
import com.fortind.zenith.chat.ChatShare
import com.fortind.zenith.chat.ChatStreamEvent
import com.fortind.zenith.chat.ChatUploader
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.chat.FakeChatApi
import com.fortind.zenith.chat.FakeChatStream
import com.fortind.zenith.chat.ME
import com.fortind.zenith.chat.MemoryDraftStore
import com.fortind.zenith.chat.PendingChatShares
import com.fortind.zenith.chat.SendBlock
import com.fortind.zenith.chat.SendFailure
import com.fortind.zenith.chat.ChatScope
import com.fortind.zenith.chat.chatMessage
import com.fortind.zenith.chat.chatRoom
import com.fortind.zenith.chat.chatUser
import com.fortind.zenith.composer.AttachmentPhase
import com.fortind.zenith.composer.ComposerDraft
import com.fortind.zenith.composer.DraftAttachment
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.drive.DriveFolder
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.MediaReader
import com.fortind.zenith.media.NoCompression
import com.fortind.zenith.media.NoMediaCleanup
import com.fortind.zenith.media.NoSanitizing
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.notifications.FakeTokenStore
import com.fortind.zenith.notifications.FakeUserApi
import com.fortind.zenith.people.UserDetail
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.ui.people.FakeUsersApi
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val api = FakeChatApi()
    private val stream = FakeChatStream()
    private val users = FakeUsersApi().apply { shown[BOB] = UserDetail(chatUser(BOB)) }
    private val drafts = MemoryDraftStore()
    private val shares = PendingChatShares()
    private val reported = mutableListOf<ConversationKey>()
    private val file = NoteFile("f1", "a.png", "image/png", "https://e.x/a.png", null, null, false, null, null, null)
    private lateinit var inbox: ChatInbox
    private lateinit var live: Job

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val drive = object : DriveApi {
        override suspend fun upload(token: String, media: LocalMedia, onProgress: (Float) -> Unit): NoteFile = file

        override suspend fun update(token: String, fileId: String, altText: String, isSensitive: Boolean) = Unit

        override suspend fun delete(token: String, fileId: String) = Unit

        override suspend fun files(token: String, folderId: String?, untilId: String?, limit: Int): List<NoteFile> = emptyList()

        override suspend fun folders(token: String, folderId: String?): List<DriveFolder> = emptyList()
    }

    private val reader = object : MediaReader {
        override fun describe(uri: String): LocalMedia = LocalMedia(uri, "a.png", "image/png", 10L)

        override fun open(uri: String): InputStream = throw IOException()
    }

    private suspend fun TestScope.model(key: ConversationKey = ConversationKey.Person(BOB), start: Boolean = true): ConversationModel {
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi(), InMemoryScopeStampStore(ScopeStamp(granted = FortInstance.SCOPES.toSet())))
        session.restore()
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        inbox = ChatInbox(session, api, stream, scope)
        scope.launch { inbox.watch() }
        val services = ChatServices(
            session, api, stream, inbox, users, drafts,
            ChatUploader(drive, NoCompression, NoSanitizing, NoMediaCleanup),
            reader, { false }, { 1_000L }, scope, clock = { 0L },
            io = UnconfinedTestDispatcher(testScheduler), shares = shares,
            onSent = { key, _, _ -> reported += key },
        )
        val model = ConversationModel(key, services, scope)
        if (start) live = scope.launch { model.live() }
        return model
    }

    private fun ConversationModel.type(value: String) = text.setTextAndPlaceCursorAtEnd(value)

    @Test
    fun opensOnTheNewestPageAndLoadsOlderOnes() = runTest {
        api.timeline = (1..45).map { chatMessage("$it") }
        val model = model()
        assertEquals(ConversationStatus.Ready, model.state.value.status)
        assertEquals((16..45).map { "$it" }, model.state.value.messages.map { it.id })

        model.loadOlder()
        assertEquals(45, model.state.value.messages.size)
        model.loadOlder()
        assertTrue(model.state.value.olderEnded)
    }

    @Test
    fun aSentMessageShowsAtOnceAndIsReplacedInPlace() = runTest {
        val model = model()
        api.holdSend = CompletableDeferred()
        model.type("  hello ")
        model.send()

        val waiting = model.state.value.outgoing.single()
        assertEquals("hello", waiting.text)
        assertTrue(model.text.text.isEmpty())

        api.holdSend!!.complete(Unit)
        val state = model.state.value
        assertTrue(state.outgoing.isEmpty())
        assertEquals(waiting.localId, state.localKeys[state.messages.single().id])
    }

    @Test
    fun theEchoArrivingBeforeTheAnswerDoesNotDoubleTheMessage() = runTest {
        val model = model()
        api.holdSend = CompletableDeferred()
        model.type("hello")
        model.send()
        stream.conversation.emit(ChatStreamEvent.Posted(chatMessage("900", from = ME, text = "hello")))
        assertTrue(model.state.value.outgoing.isEmpty())

        api.holdSend!!.complete(Unit)

        assertEquals(listOf("900"), model.state.value.messages.map { it.id })
    }

    @Test
    fun aFailedMessageStaysWithItsReasonAndCanBeRetried() = runTest {
        val model = model()
        api.sendFailure = HttpStatusException(500, ApiErrorCodes.INTERNAL_ERROR)
        model.type("hello")
        model.send()
        val failed = model.state.value.outgoing.single()
        assertEquals(SendFailure.Refused, failed.failure)

        api.sendFailure = null
        model.retry(failed.localId)

        assertTrue(model.state.value.outgoing.isEmpty())
        assertEquals("hello", model.state.value.messages.single().text)
    }

    @Test
    fun aFailedMessageGoesBackToTheDraftWhenTheChatCloses() = runTest {
        val model = model()
        api.sendFailure = IOException()
        model.type("hello")
        model.send()

        model.close()

        assertEquals("hello", drafts.drafts.values.single().text)
    }

    @Test
    fun theFirstMessageRejoinsTheLiveChannel() = runTest {
        val model = model()
        assertEquals(1, stream.joins.size)
        model.type("hello")
        model.send()
        assertEquals(2, stream.joins.size)

        model.type("again")
        model.send()
        assertEquals(2, stream.joins.size)
    }

    @Test
    fun aReconnectReadsEverythingSinceTheLastUnbrokenMessage() = runTest {
        api.timeline = (1..5).map { chatMessage("$it") }
        val model = model()
        api.timeline = (1..80).map { chatMessage("$it") }
        inbox.offer(chatMessage("80"))

        stream.conversation.emit(ChatStreamEvent.Connected)

        assertEquals("5", api.newerCalls.first())
        assertEquals(80, model.state.value.messages.size)
    }

    @Test
    fun aFailedFirstLoadIsRepeatedWhenTheConnectionReturns() = runTest {
        api.timelineFailure = IOException("offline")
        val model = model()
        assertEquals(ConversationStatus.Failed, model.state.value.status)

        api.timelineFailure = null
        api.timeline = listOf(chatMessage("1"))
        stream.conversation.emit(ChatStreamEvent.Connected)

        assertEquals(ConversationStatus.Ready, model.state.value.status)
        assertEquals(1, model.state.value.messages.size)
    }

    @Test
    fun aMessageReadOnScreenIsMarkedReadOnceAfterAPause() = runTest {
        api.timeline = listOf(chatMessage("1"))
        model()
        api.olderCalls.clear()
        stream.conversation.emit(ChatStreamEvent.Posted(chatMessage("2")))
        stream.conversation.emit(ChatStreamEvent.Posted(chatMessage("3")))
        advanceTimeBy(ConversationModel.READ_DELAY_MS + 1)

        assertEquals(listOf<Pair<String?, Int>>(null to 1), api.olderCalls.toList())
        assertEquals(0, inbox.state.value.unreadCount)
    }

    @Test
    fun aMessageForAChatOffScreenIsLeftUnread() = runTest {
        val model = model()
        live.cancel()
        api.olderCalls.clear()
        inbox.offer(chatMessage("2"))
        advanceTimeBy(ConversationModel.READ_DELAY_MS + 1)

        assertTrue(api.olderCalls.isEmpty())
        assertEquals(1, inbox.state.value.unreadCount)
        assertEquals(1, model.state.value.messages.size)
    }

    @Test
    fun reactionsApplyAtOnceAndGoBackWhenRefused() = runTest {
        api.timeline = listOf(chatMessage("1"), chatMessage("2", from = ME))
        val model = model()
        val theirs = model.state.value.messages.first()
        model.addReaction(theirs, "👍")
        assertEquals("react:1:👍", api.calls.last())
        model.toggleReaction(model.state.value.messages.first(), "👍")
        assertEquals("unreact:1:👍", api.calls.last())

        api.reactFailure = IOException()
        model.addReaction(theirs, "👍")
        assertTrue(model.state.value.messages.first().reactions.isEmpty())

        model.addReaction(model.state.value.messages.last(), "👍")
        assertTrue(model.state.value.messages.last().reactions.isEmpty())
    }

    @Test
    fun localEmojiAreSentByNameAlone() = runTest {
        api.timeline = listOf(chatMessage("1"))
        val model = model()
        model.addReaction(model.state.value.messages.first(), ":blob@.:")
        assertEquals("react:1::blob:", api.calls.last())
    }

    @Test
    fun theirScopeStopsWritingUntilTheyWrite() = runTest {
        users.shown[BOB] = UserDetail(chatUser(BOB), chatScope = ChatScope.None)
        val model = model()
        assertEquals(SendBlock.NoOne, model.state.value.block)
        model.type("hello")
        model.send()
        assertTrue(api.sent.isEmpty())

        inbox.offer(chatMessage("2"))
        assertNull(model.state.value.block)
    }

    @Test
    fun aPickedFileUploadsAndGoesWithTheMessage() = runTest {
        val model = model()
        model.attach("content://x/1")
        assertEquals(AttachmentPhase.Ready, model.state.value.attachment?.phase)
        model.send()

        assertEquals(null to "f1", api.sent.single())
        assertNull(model.state.value.attachment)
        assertEquals("f1", model.state.value.messages.single().file?.id)
    }

    @Test
    fun aShareJoinsTheDraftWithItsFileAndIsTakenOnce() = runTest {
        drafts.drafts["me/chat:$BOB"] = ComposerDraft(text = "look")
        val key = ConversationKey.Person(BOB)
        shares.offer(ConversationKey.Person("amy"), ChatShare("not yours", null, leftOut = false))
        shares.offer(key, ChatShare("https://e.x", "file:///staged/1", leftOut = true))
        val model = model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.takeShares() }

        assertEquals("look\nhttps://e.x", model.text.text.toString())
        assertEquals(AttachmentPhase.Ready, model.state.value.attachment?.phase)
        assertEquals(ConversationEvent.ShareTrimmed, model.events.first())
        assertNull(shares.take(key))
        assertTrue(api.sent.isEmpty())
    }

    @Test
    fun onlyADeliveredMessageCountsForDirectShare() = runTest {
        val model = model()
        api.sendFailure = IOException("offline")
        model.type("one")
        model.send()
        assertTrue(reported.isEmpty())

        api.sendFailure = null
        model.type("two")
        model.send()
        assertEquals(listOf<ConversationKey>(ConversationKey.Person(BOB)), reported)
    }

    @Test
    fun theDraftComesBackWithItsFile() = runTest {
        drafts.drafts["me/chat:$BOB"] = ComposerDraft(text = "later", attachments = listOf(DraftAttachment(file, "", false)))
        val model = model()
        assertEquals("later", model.text.text.toString())
        assertEquals("f1", model.state.value.attachment?.remote?.id)
    }

    @Test
    fun openingAtAnOldMessageLoadsBackToItAndHighlightsIt() = runTest {
        api.timeline = (1..90).map { chatMessage("$it") }
        val model = model()
        model.openAt("3")
        assertEquals("3", model.state.value.highlightedId)
        assertEquals(90, model.state.value.messages.size)
        advanceTimeBy(ConversationModel.HIGHLIGHT_MS + 1)
        assertNull(model.state.value.highlightedId)
    }

    @Test
    fun aRoomThatIsGoneSaysSo() = runTest {
        api.joined = listOf(chatRoom("r1"))
        val model = model(ConversationKey.Room("r1"))
        assertEquals("Room r1", model.state.value.room?.name)
        inbox.leaveRoom("r1")
        assertEquals(ConversationStatus.Gone, model.state.value.status)
    }

    @Test
    fun roomReactionsBelongToWhoeverSentThem() = runTest {
        api.joined = listOf(chatRoom("r1"))
        api.timeline = listOf(chatMessage("1", room = "r1"))
        val model = model(ConversationKey.Room("r1"))
        stream.conversation.emit(ChatStreamEvent.Reacted("1", ChatReaction("👍", chatUser(BOB)), added = true))
        model.addReaction(model.state.value.messages.first(), "👍")
        stream.conversation.emit(ChatStreamEvent.Reacted("1", ChatReaction("👍", chatUser(ME)), added = true))

        assertEquals(listOf(BOB, ME), model.state.value.messages.first().reactions.map { it.user?.id })
    }
}
