package com.fortind.zenith.ui.chat

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.viewModelScope
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.autocomplete.SuggestionsApi
import com.fortind.zenith.chat.BOB
import com.fortind.zenith.chat.ChatInbox
import com.fortind.zenith.chat.ChatInvitation
import com.fortind.zenith.chat.ChatUploader
import com.fortind.zenith.chat.FakeChatApi
import com.fortind.zenith.chat.FakeChatStream
import com.fortind.zenith.chat.HeldSearch
import com.fortind.zenith.chat.MemoryDraftStore
import com.fortind.zenith.chat.chatMessage
import com.fortind.zenith.chat.chatRoom
import com.fortind.zenith.chat.chatUser
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.drive.DriveFolder
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.LocalMediaCleaner
import com.fortind.zenith.media.MediaCompressor
import com.fortind.zenith.media.MediaReader
import com.fortind.zenith.media.MediaSanitizer
import com.fortind.zenith.notifications.FakeTokenStore
import com.fortind.zenith.notifications.FakeUserApi
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.ui.people.FakeUsersApi
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private val api = FakeChatApi()
    private var viewModel: ChatViewModel? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        runBlocking { viewModel?.viewModelScope?.coroutineContext?.get(Job)?.cancelAndJoin() }
        Dispatchers.resetMain()
    }

    private suspend fun TestScope.viewModel(): ChatViewModel {
        val session = UserSessionService(
            FakeTokenStore("token"),
            FakeUserApi(),
            InMemoryScopeStampStore(ScopeStamp(granted = FortInstance.SCOPES.toSet())),
        )
        session.restore()
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val stream = FakeChatStream()
        val services = ChatServices(
            session = session,
            api = api,
            stream = stream,
            inbox = ChatInbox(session, api, stream, scope),
            users = FakeUsersApi(),
            drafts = MemoryDraftStore(),
            uploader = ChatUploader(NoDrive, NoCompressor, NoSanitizer, NoCleaner),
            reader = NoReader,
            compressUploads = { false },
            maxFileSizeBytes = { Long.MAX_VALUE },
            background = scope,
        )
        return ChatViewModel(services, NoSuggestions, NoDrive).also { viewModel = it }
    }

    @Test
    fun theOwnerSeesPendingInvitationsBeforeTheRoomIsListed() = runTest {
        api.pending = listOf(ChatInvitation("i", 0L, chatUser("amy"), chatRoom("r1")))
        val chat = viewModel()

        chat.loadRoom("r1", owned = true)

        val detail = chat.uiState.first { it.rooms["r1"]?.loaded == true }.rooms.getValue("r1")
        assertEquals(listOf("i"), detail.invited.map { it.id })
    }

    @Test
    fun aRoomFormClosedWhileCreatingStaysClosed() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.holdCreate = gate
        val chat = viewModel()
        chat.addInvitee(chatUser(BOB))
        chat.createRoom("Plans", "", chat.uiState.value.invitees)

        chat.discardRoomDraft()
        gate.complete(Unit)
        val state = chat.uiState.first { ChatViewModel.CREATE_ROOM !in it.busy }

        assertEquals(RoomCreationState.Idle, state.roomCreation)
        assertTrue(state.invitees.isEmpty())
    }

    @Test
    fun onlyASavedRoomIsReportedSaved() = runTest {
        val chat = viewModel()
        api.updateFailure = IOException("offline")
        chat.saveRoom(chatRoom("r1"), "New name", "")
        assertTrue(chat.uiState.first { "r1" !in it.busy }.savedRooms.isEmpty())

        api.updateFailure = null
        chat.saveRoom(chatRoom("r1"), "New name", "")

        assertEquals(setOf("r1"), chat.uiState.first { "r1" in it.savedRooms }.savedRooms)
    }

    @Test
    fun aRetriedSearchNeverReplacesANewerQuery() = runTest {
        api.timeline = listOf(chatMessage("1", text = "apple"), chatMessage("2", text = "berry"))
        val chat = viewModel()
        chat.searchText.setTextAndPlaceCursorAtEnd("apple")
        Snapshot.sendApplyNotifications()
        chat.uiState.first { it.search.results != null }
        val held = HeldSearch("apple")
        api.holdSearch = held

        chat.retrySearch()
        held.reached.await()
        chat.searchText.setTextAndPlaceCursorAtEnd("berry")
        Snapshot.sendApplyNotifications()
        chat.uiState.first { it.search.query == "berry" && it.search.results?.map { found -> found.id } == listOf("2") }
        held.release.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals("berry", chat.uiState.value.search.query)
        assertEquals(listOf("2"), chat.uiState.value.search.results.orEmpty().map { it.id })
    }

    private object NoDrive : DriveApi {
        override suspend fun upload(token: String, media: LocalMedia, onProgress: (Float) -> Unit): NoteFile = throw IOException()
        override suspend fun files(token: String, folderId: String?, untilId: String?, limit: Int): List<NoteFile> = emptyList()
        override suspend fun folders(token: String, folderId: String?): List<DriveFolder> = emptyList()
        override suspend fun update(token: String, fileId: String, altText: String, isSensitive: Boolean) = Unit
        override suspend fun delete(token: String, fileId: String) = Unit
    }

    private object NoSuggestions : SuggestionsApi {
        override suspend fun users(token: String?, query: String, limit: Int): List<NoteUser> = emptyList()
        override suspend fun frequentUsers(token: String, userId: String, limit: Int): List<NoteUser> = emptyList()
        override suspend fun hashtags(token: String?, query: String, limit: Int): List<String> = emptyList()
    }

    private object NoReader : MediaReader {
        override fun describe(uri: String): LocalMedia? = null
        override fun open(uri: String): InputStream = throw IOException()
    }

    private object NoCompressor : MediaCompressor {
        override suspend fun compress(media: LocalMedia, onProgress: (Float) -> Unit): LocalMedia = media
    }

    private object NoSanitizer : MediaSanitizer {
        override suspend fun stripLocation(media: LocalMedia): LocalMedia = media
    }

    private object NoCleaner : LocalMediaCleaner {
        override suspend fun release(media: LocalMedia) = Unit
    }
}
