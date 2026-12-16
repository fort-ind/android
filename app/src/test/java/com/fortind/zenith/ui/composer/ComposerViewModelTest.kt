package com.fortind.zenith.ui.composer

import com.fortind.zenith.composer.MAX_POLL_CHOICES
import com.fortind.zenith.composer.MIN_POLL_CHOICES
import com.fortind.zenith.composer.SharedContent
import com.fortind.zenith.composer.failedReplySlot
import com.fortind.zenith.composer.replyText
import com.fortind.zenith.drive.DriveFolder
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import com.fortind.zenith.account.AccountSettings
import com.fortind.zenith.account.CW_PRIORITY_DEFAULT
import com.fortind.zenith.account.CW_PRIORITY_PARENT
import com.fortind.zenith.account.CW_PRIORITY_PARENT_DEFAULT
import com.fortind.zenith.auth.CurrentUser
import com.fortind.zenith.auth.FortInstance
import com.fortind.zenith.auth.InMemoryScopeStampStore
import com.fortind.zenith.auth.ScopeStamp
import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.schedule.FakeScheduleApi
import com.fortind.zenith.schedule.testScheduled
import com.fortind.zenith.autocomplete.SuggestionEngine
import com.fortind.zenith.autocomplete.SuggestionsApi
import com.fortind.zenith.autocomplete.Trigger
import com.fortind.zenith.autocomplete.TriggerKind
import com.fortind.zenith.composer.AttachmentFailure
import com.fortind.zenith.composer.AttachmentPhase
import com.fortind.zenith.auth.InMemoryAccountIdStore
import com.fortind.zenith.composer.ComposerDraft
import com.fortind.zenith.composer.DraftAttachment
import com.fortind.zenith.composer.DraftStore
import com.fortind.zenith.composer.MAX_ATTACHMENTS
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.emoji.EmojiIndex
import com.fortind.zenith.emoji.InstanceInfo
import com.fortind.zenith.emoji.InstanceMeta
import com.fortind.zenith.media.CaptureMode
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.LocalMediaCleaner
import com.fortind.zenith.media.MediaCompressor
import com.fortind.zenith.media.MediaReader
import com.fortind.zenith.media.MediaSanitizer
import com.fortind.zenith.media.VideoOptions
import com.fortind.zenith.mfm.MfmParser
import com.fortind.zenith.net.HttpStatusException
import com.fortind.zenith.net.MissingPermissionException
import com.fortind.zenith.notifications.FakeTokenStore
import com.fortind.zenith.notifications.FakeUserApi
import com.fortind.zenith.settings.AppSettings
import com.fortind.zenith.settings.FakeSettingsStore
import com.fortind.zenith.timeline.FakeNotesApi
import com.fortind.zenith.timeline.Note
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.timeline.NoteUser
import com.fortind.zenith.timeline.Poll
import com.fortind.zenith.timeline.PollBody
import com.fortind.zenith.timeline.PollChoice
import com.fortind.zenith.timeline.ReactionAcceptance
import com.fortind.zenith.timeline.Visibility
import com.fortind.zenith.timeline.testNote
import com.fortind.zenith.timeline.testUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComposerViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()
    private val viewModels = mutableListOf<ComposerViewModel>()

    @Before
    fun setUp() = Dispatchers.setMain(mainDispatcher)

    @After
    fun tearDown() {
        runBlocking { viewModels.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        mainDispatcher.scheduler.advanceUntilIdle()
        Dispatchers.resetMain()
    }

    private class FakeInstance(maxText: Int) : InstanceInfo {
        override val emojis = MutableStateFlow<EmojiIndex?>(EmojiIndex(emptyList()))
        override val meta: StateFlow<InstanceMeta?> =
            MutableStateFlow(InstanceMeta("❤️", ltlAvailable = true, gtlAvailable = true, maxNoteTextLength = maxText))

        override fun ensureFresh() = Unit

        override fun emojiUrl(name: String) = "https://x/$name"
    }

    private class FakeDraftStore : DraftStore {
        val drafts = mutableMapOf<String, ComposerDraft>()

        override suspend fun load(key: String): ComposerDraft? = drafts[key]

        override suspend fun save(key: String, draft: ComposerDraft) {
            if (draft.isBlank) drafts.remove(key) else drafts[key] = draft
        }

        override suspend fun clear(key: String) {
            drafts.remove(key)
        }

        override suspend fun adopt(userId: String) {
            drafts.keys.filter { '/' !in it }.forEach { key -> drafts["$userId/$key"] = drafts.getValue(key).also { drafts.remove(key) } }
        }

        override suspend fun forget(userId: String) {
            drafts.keys.removeAll { it.startsWith("$userId/") }
        }
    }

    private class FakeDriveApi : DriveApi {
        val uploads = CopyOnWriteArrayList<LocalMedia>()
        val updates = CopyOnWriteArrayList<Triple<String, String, Boolean>>()
        val deleted = CopyOnWriteArrayList<String>()
        val failures = CopyOnWriteArrayList<IOException>()
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun upload(token: String, media: LocalMedia, onProgress: (Float) -> Unit): NoteFile {
            uploads += media
            gate?.await()
            if (failures.isNotEmpty()) throw failures.removeAt(0)
            onProgress(0.5f)
            return NoteFile(
                id = "file${uploads.size}",
                name = media.name,
                mimeType = media.mimeType,
                url = "https://files/${media.name}",
                thumbnailUrl = null,
                blurhash = null,
                isSensitive = false,
                altText = null,
                width = null,
                height = null,
            )
        }

        var driveFiles: List<NoteFile> = emptyList()
        var driveFolders: List<DriveFolder> = emptyList()
        val folderCalls = CopyOnWriteArrayList<String?>()

        override suspend fun files(token: String, folderId: String?, untilId: String?, limit: Int): List<NoteFile> =
            if (untilId == null) driveFiles else emptyList()

        override suspend fun folders(token: String, folderId: String?): List<DriveFolder> {
            folderCalls += folderId
            return driveFolders
        }

        override suspend fun update(token: String, fileId: String, altText: String, isSensitive: Boolean) {
            updates += Triple(fileId, altText, isSensitive)
        }

        override suspend fun delete(token: String, fileId: String) {
            deleted += fileId
        }
    }

    private class FakeReader : MediaReader {
        override fun describe(uri: String): LocalMedia? =
            when {
                uri.contains("unreadable") -> null
                uri.endsWith(".pdf") -> LocalMedia(uri, uri.substringAfterLast('/'), "application/pdf", 1024L)
                uri.contains("hostile") -> throw IllegalStateException("provider threw")
                else -> LocalMedia(uri, uri.substringAfterLast('/'), "image/jpeg", 1024L)
            }

        override fun open(uri: String): InputStream = throw UnsupportedOperationException()
    }

    private class FakeCompressor : MediaCompressor {
        val inputs = CopyOnWriteArrayList<LocalMedia>()

        override suspend fun compress(media: LocalMedia, onProgress: (Float) -> Unit): LocalMedia {
            inputs += media
            return media.copy(uri = "file:///compressed/${media.name}", sizeBytes = media.sizeBytes / 10)
        }
    }

    private class FakeSanitizer : MediaSanitizer {
        val inputs = CopyOnWriteArrayList<LocalMedia>()

        override suspend fun stripLocation(media: LocalMedia): LocalMedia {
            inputs += media
            return media.copy(uri = media.uri + "#clean")
        }
    }

    private class FakeMediaCleaner : LocalMediaCleaner {
        val released = CopyOnWriteArrayList<String>()

        override suspend fun release(media: LocalMedia) {
            released += media.uri
        }
    }

    private class FakeSuggestionsApi : SuggestionsApi {
        var users = emptyList<NoteUser>()

        override suspend fun users(token: String?, query: String, limit: Int): List<NoteUser> = users

        override suspend fun frequentUsers(token: String, userId: String, limit: Int): List<NoteUser> = emptyList()

        override suspend fun hashtags(token: String?, query: String, limit: Int): List<String> = emptyList()
    }

    private class Fixture(
        maxText: Int,
        compress: Boolean,
        nowMillis: Long,
        remindAltText: Boolean,
        scopesGranted: Boolean = true,
        val session: UserSessionService = UserSessionService(
            FakeTokenStore("token"),
            FakeUserApi(),
            InMemoryScopeStampStore(ScopeStamp(granted = if (scopesGranted) FortInstance.SCOPES.toSet() else null)),
        ),
        cleanupScope: CoroutineScope? = null,
    ) {
        val unattended = CopyOnWriteArrayList<ComposerEvent>()
        val schedule = FakeScheduleApi()
        val handles = HashMap<String, NoteUser>()
        val users = HashMap<String, NoteUser>()
        val suggestionsApi = FakeSuggestionsApi()
        val engine = SuggestionEngine(suggestionsApi, { null }, { emptyList() })
        val api = FakeNotesApi()
        val drafts = FakeDraftStore()
        val drive = FakeDriveApi()
        val compressor = FakeCompressor()
        val sanitizer = FakeSanitizer()
        val cleaner = FakeMediaCleaner()
        val settings = FakeSettingsStore(AppSettings(compressUploads = compress))
        var now = nowMillis
        val viewModel = ComposerViewModel(
            session, api, drafts, FakeInstance(maxText), drive, FakeReader(), settings, compressor, sanitizer, engine,
            draftDebounceMs = DEBOUNCE_MS,
            clock = { now },
            people = suggestionsApi,
            resolveHandle = { _, username, _ -> handles[username] },
            remindAltText = remindAltText,
            mentionDebounceMs = 0,
            resolveUsers = { _, ids -> ids.mapNotNull { users[it] } },
            scheduleApi = schedule,
            mediaCleaner = cleaner,
            cleanupScope = cleanupScope,
            unattended = { unattended += it },
        )
    }

    private suspend fun Fixture.startSendingAPhotoPost(target: ComposerTarget = ComposerTarget.NewPost): CompletableDeferred<Unit> {
        viewModel.open(target, null)
        viewModel.addMedia(listOf(photo()))
        viewModel.awaitUploads()
        viewModel.type("hello")
        val gate = CompletableDeferred<Unit>()
        api.sendGate = gate
        viewModel.submit()
        while (!api.sendEntered) yield()
        return gate
    }

    @Test
    fun closingWhileAPostIsSendingKeepsItsFilesAndStillPostsIt() = runTest {
        val f = fixture()
        val event = async { f.viewModel.events.first() }
        val gate = f.startSendingAPhotoPost()

        f.viewModel.close(keepDraft = false)

        assertNull(f.viewModel.uiState.value)
        assertEquals("hello", f.drafts.drafts["me/new"]?.text)
        gate.complete(Unit)
        assertTrue(event.await() is ComposerEvent.Posted)
        assertEquals(listOf("file1"), f.api.createCalls.single().fileIds)
        assertTrue(f.drive.deleted.isEmpty())
        assertNull(f.drafts.drafts["me/new"])
    }

    @Test
    fun aPostThatFailsAfterCloseKeepsTheDraftAndCanBeReopened() = runTest {
        val f = fixture()
        f.api.createFailure = IOException("offline")
        val event = async { f.viewModel.events.first() }
        val gate = f.startSendingAPhotoPost()
        f.viewModel.close(keepDraft = false)

        gate.complete(Unit)

        assertEquals(ComposerEvent.SendFailed(keptAsDraft = true), event.await())
        assertEquals("hello", f.drafts.drafts["me/new"]?.text)
        f.viewModel.reopenUnsent()
        val reopened = f.viewModel.uiState.value!!
        assertEquals(ComposerTarget.NewPost, reopened.target)
        assertEquals("hello", f.viewModel.text.text.toString())
        assertEquals(listOf("file1"), reopened.attachments.mapNotNull { it.remote?.id })
        assertEquals(ComposerFailure.Generic, reopened.failure)
        assertFalse(reopened.posting)
        assertTrue(f.drive.deleted.isEmpty())
    }

    @Test
    fun aPostThatFailsWithTheComposerStillOpenStaysThere() = runTest {
        val f = fixture()
        f.api.createFailure = IOException("offline")
        val gate = f.startSendingAPhotoPost()

        gate.complete(Unit)
        f.viewModel.awaitSettled()

        assertEquals(ComposerFailure.Generic, f.viewModel.uiState.value?.failure)
        assertFalse(f.viewModel.uiState.value!!.posting)
    }

    @Test
    fun attachmentsCannotChangeWhileAPostIsSending() = runTest {
        val f = fixture()
        val gate = f.startSendingAPhotoPost()
        val attachment = f.viewModel.uiState.value!!.attachments.single()

        f.viewModel.removeAttachment(attachment.localId)
        f.viewModel.replaceAttachment(attachment.localId, photo("other.jpg"))
        f.viewModel.addMedia(listOf(photo("more.jpg")))

        assertEquals(listOf(attachment.localId), f.viewModel.uiState.value!!.attachments.map { it.localId })
        assertTrue(f.drive.deleted.isEmpty())
        gate.complete(Unit)
    }

    @Test
    fun theSameDraftCannotBeOpenedWhileItIsStillSending() = runTest {
        val f = fixture()
        val gate = f.startSendingAPhotoPost()
        f.viewModel.close(keepDraft = true)
        val event = async { f.viewModel.events.first() }

        f.viewModel.open(ComposerTarget.NewPost, null)

        assertEquals(ComposerEvent.StillSending, event.await())
        assertNull(f.viewModel.uiState.value)
        gate.complete(Unit)
    }

    @Test
    fun anEarlierPostFinishingLeavesANewerComposerOpen() = runTest {
        val f = fixture()
        val gate = f.startSendingAPhotoPost()
        f.viewModel.close(keepDraft = true)
        f.viewModel.open(ComposerTarget.Reply("p1"), parent())
        f.viewModel.uiState.first { it != null }
        f.viewModel.type("a second thing")
        val event = async { f.viewModel.events.first() }

        gate.complete(Unit)

        assertTrue(event.await() is ComposerEvent.Posted)
        assertEquals(ComposerTarget.Reply("p1"), f.viewModel.uiState.value?.target)
        assertEquals("a second thing", f.viewModel.text.text.toString())
    }

    @Test
    fun anEditThatFailsAfterCloseComesBackWhenThatPostIsEditedAgain() = runTest {
        val f = fixture()
        val note = parent(id = "n1", authorId = "me")
        f.api.editFailure = IOException("offline")
        f.viewModel.open(ComposerTarget.Edit("n1"), note)
        f.viewModel.uiState.first { it != null }
        f.viewModel.type("fixed typo")
        val gate = CompletableDeferred<Unit>()
        f.api.sendGate = gate
        f.viewModel.submit()
        while (!f.api.sendEntered) yield()
        f.viewModel.close(keepDraft = false)
        val event = async { f.viewModel.events.first() }

        gate.complete(Unit)
        assertEquals(ComposerEvent.SendFailed(keptAsDraft = false), event.await())
        f.viewModel.open(ComposerTarget.Edit("n1"), note)
        f.viewModel.uiState.first { it != null }

        assertEquals("fixed typo", f.viewModel.text.text.toString())
        assertTrue(f.viewModel.hasUnsavedChanges())
    }

    @Test
    fun aPostOutlivingItsComposerReportsItsFailureOnItsOwn() = runTest {
        val outliving = CoroutineScope(SupervisorJob())
        val f = Fixture(3000, false, 1_000L, false, cleanupScope = outliving).also { viewModels += it.viewModel }
        f.session.restore()
        f.api.createFailure = IOException("offline")
        val gate = f.startSendingAPhotoPost()
        val store = ViewModelStore()
        ViewModelProvider(store, viewModelFactory { initializer { f.viewModel } })[ComposerViewModel::class.java]

        store.clear()
        gate.complete(Unit)
        while (f.unattended.isEmpty()) yield()

        assertEquals(listOf<ComposerEvent>(ComposerEvent.SendFailed(keptAsDraft = true)), f.unattended.toList())
        assertEquals("hello", f.drafts.drafts["me/new"]?.text)
        outliving.coroutineContext.job.cancelAndJoin()
    }

    private suspend fun fixture(
        maxText: Int = 3000,
        compress: Boolean = false,
        nowMillis: Long = 1_000L,
        remindAltText: Boolean = false,
        scopesGranted: Boolean = true,
    ): Fixture {
        val f = Fixture(maxText, compress, nowMillis, remindAltText, scopesGranted).also { viewModels += it.viewModel }
        f.session.restore()
        return f
    }

    private fun ComposerViewModel.type(value: String) {
        text.setTextAndPlaceCursorAtEnd(value)
        Snapshot.sendApplyNotifications()
    }

    private suspend fun ComposerViewModel.awaitSettled() {
        uiState.first { it == null || it.failure != null }
    }

    private fun photo(name: String = "photo.jpg", size: Long = 2L * 1024 * 1024) =
        LocalMedia(uri = "content://media/$name", name = name, mimeType = "image/jpeg", sizeBytes = size)

    private suspend fun ComposerViewModel.awaitUploads() {
        uiState.first { state ->
            state != null && state.attachments.none { it.phase == AttachmentPhase.Uploading || it.phase == AttachmentPhase.Compressing }
        }
    }

    private suspend fun FakeDriveApi.awaitDeletion() {
        while (deleted.isEmpty()) yield()
    }

    private suspend fun FakeMediaCleaner.awaitReleased(count: Int) {
        while (released.size < count) yield()
    }

    private fun parent(
        id: String = "p1",
        authorId: String = "u1",
        visibility: Visibility = Visibility.Public,
        cw: String? = null,
        localOnly: Boolean = false,
        visibleUserIds: List<String> = emptyList(),
    ): Note = testNote(id, user = testUser(authorId), visibility = visibility).copy(
        cw = cw,
        cwMfm = cw?.let(MfmParser::parse),
        localOnly = localOnly,
        visibleUserIds = visibleUserIds,
    )

    private fun Fixture.useDefaultWarning(cw: String, priority: String) {
        session.applyUpdatedUser(
            CurrentUser("me", "me", null, null, null, settings = AccountSettings(defaultCw = cw, defaultCwPriority = priority)),
        )
    }

    private fun ComposerViewModel.fillPoll(vararg choices: String) {
        setPollEnabled(true)
        while (pollChoices.size < choices.size) addPollChoice()
        choices.forEachIndexed { index, choice -> pollChoices[index].text.setTextAndPlaceCursorAtEnd(choice) }
        Snapshot.sendApplyNotifications()
    }

    private fun driveFile(id: String) = NoteFile(id, "$id.png", "image/png", "https://f/$id", null, null, false, null, null, null)

    @Test
    fun aPollIsEnoughToPostAndSendsItsEnd() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.fillPoll("a", "b")
        f.viewModel.setPollEndsAfter(3_600_000)

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        val poll = f.api.createCalls.single().poll!!
        assertEquals(listOf("a", "b"), poll.choices)
        assertEquals(3_600_000L, poll.expiredAfterMillis)
    }

    @Test
    fun anInvalidPollBlocksPosting() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("text")
        f.viewModel.fillPoll("same", "same")

        f.viewModel.submit()

        assertTrue(f.api.createCalls.isEmpty())
    }

    @Test
    fun pollChoicesStayWithinTheirLimits() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.setPollEnabled(true)
        repeat(20) { f.viewModel.addPollChoice() }
        assertEquals(MAX_POLL_CHOICES, f.viewModel.pollChoices.size)

        while (f.viewModel.pollChoices.size > MIN_POLL_CHOICES) f.viewModel.removePollChoice(f.viewModel.pollChoices.last().id)
        f.viewModel.removePollChoice(f.viewModel.pollChoices.last().id)
        assertEquals(MIN_POLL_CHOICES, f.viewModel.pollChoices.size)
    }

    @Test
    fun editingAPollWithVotesAsksFirst() = runTest {
        val f = fixture()
        val poll = Poll(listOf(PollChoice("a", 2, false), PollChoice("b", 0, false)), false, null)
        val note = testNote("n1", user = testUser("me"), poll = poll)
        f.viewModel.open(ComposerTarget.Edit("n1"), note)

        f.viewModel.pollChoices[1].text.setTextAndPlaceCursorAtEnd("changed")
        Snapshot.sendApplyNotifications()
        f.viewModel.submit()

        assertEquals(ComposerPrompt.PollResetsVotes, f.viewModel.uiState.value?.prompt)
        assertTrue(f.api.editCalls.isEmpty())

        f.viewModel.confirmPrompt()
        f.viewModel.awaitSettled()
        assertEquals(listOf("a", "changed"), f.api.editCalls.single().second.poll?.choices)
    }

    @Test
    fun anUnchangedPollEditsWithoutAsking() = runTest {
        val f = fixture()
        val poll = Poll(listOf(PollChoice("a", 2, false), PollChoice("b", 0, false)), false, 500_000L)
        f.viewModel.open(ComposerTarget.Edit("n1"), testNote("n1", user = testUser("me"), poll = poll))

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals(500_000L, f.api.editCalls.single().second.poll?.expiresAtMillis)
    }

    @Test
    fun theReactionLimitIsSentAndAnEditKeepsIt() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("text")
        f.viewModel.setReactionAcceptance(ReactionAcceptance.LikeOnly)
        f.viewModel.submit()
        f.viewModel.awaitSettled()
        assertEquals(ReactionAcceptance.LikeOnly, f.api.createCalls.single().reactionAcceptance)

        f.viewModel.open(ComposerTarget.Edit("n1"), testNote("n1", user = testUser("me"), reactionAcceptance = ReactionAcceptance.NonSensitiveOnly))
        f.viewModel.submit()
        f.viewModel.awaitSettled()
        assertEquals(ReactionAcceptance.NonSensitiveOnly, f.api.editCalls.single().second.reactionAcceptance)
    }

    @Test
    fun directTurnsOffDontFederateAndSendsRecipients() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.setLocalOnly(true)
        f.viewModel.type("psst")

        f.viewModel.setVisibility(Visibility.Specified)
        assertFalse(f.viewModel.uiState.value!!.localOnly)
        f.viewModel.setLocalOnly(true)
        assertFalse(f.viewModel.uiState.value!!.localOnly)

        f.viewModel.addRecipient(testUser("u2", "sam"))
        f.viewModel.addRecipient(testUser("u2", "sam"))
        f.viewModel.addRecipient(testUser("me", "me"))
        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals(listOf("u2"), f.api.createCalls.single().visibleUserIds)
    }

    @Test
    fun mentionedPeopleBecomeRecipientsUnlessRemoved() = runTest {
        val f = fixture()
        f.handles["sam"] = testUser("u2", "sam")
        f.handles["lee"] = testUser("u3", "lee")
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.setVisibility(Visibility.Specified)
        f.viewModel.type("hi @sam and @lee")

        f.viewModel.uiState.first { it?.recipients?.size == 2 }
        f.viewModel.removeRecipient("u3")
        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals(listOf("u2"), f.api.createCalls.single().visibleUserIds)
    }

    @Test
    fun aPublicNoteDoesNotLookUpMentions() = runTest {
        val f = fixture()
        f.handles["sam"] = testUser("u2", "sam")
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("hi @sam")
        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertTrue(f.api.createCalls.single().visibleUserIds.isEmpty())
    }

    @Test
    fun aReplyAddressesEveryoneMentionedInTheParent() = runTest {
        val f = fixture()
        val parent = testNote("p1", user = testUser("u1")).copy(textMfm = MfmParser.parse("hi @sam"))

        f.viewModel.open(ComposerTarget.Reply("p1"), parent)

        assertEquals("@u1 @sam ", f.viewModel.text.text.toString())
    }

    @Test
    fun aQuoteCanPostWithNoText() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Quote("p1"), parent())

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals("p1", f.api.createCalls.single().renoteId)
    }

    @Test
    fun drivePicksCarryAcrossFoldersAndAreNotOwned() = runTest {
        val f = fixture()
        f.drive.driveFolders = listOf(DriveFolder("d1", "Art"))
        f.drive.driveFiles = listOf(driveFile("f1"), driveFile("f2"))
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.openDrive()
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready }
        f.viewModel.toggleDriveFile(driveFile("f1"), slots = 16)
        f.viewModel.openDriveFolder(DriveFolder("d1", "Art"))
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready && it.drive.path.size == 1 }
        f.viewModel.toggleDriveFile(driveFile("f2"), slots = 16)
        assertEquals(listOf(null, "d1"), f.drive.folderCalls.toList())
        assertEquals(2, f.viewModel.uiState.value?.drive?.selected?.size)

        f.viewModel.attachDriveSelection()

        val state = f.viewModel.uiState.value!!
        assertNull(state.drive)
        assertEquals(listOf("f1", "f2"), state.attachments.map { it.remote?.id })

        f.viewModel.removeAttachment(state.attachments.first().localId)
        f.viewModel.close(keepDraft = false)
        yield()
        assertTrue(f.drive.deleted.isEmpty())
    }

    @Test
    fun aDriveTileMenuOpensAndClosesWithoutClosingThePicker() = runTest {
        val f = fixture()
        f.drive.driveFiles = listOf(driveFile("f1"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.openDrive()
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready }

        f.viewModel.openDriveMenu("f1")
        assertEquals("f1", f.viewModel.uiState.value?.drive?.menuFileId)
        f.viewModel.closeDriveMenu()

        assertEquals(null, f.viewModel.uiState.value?.drive?.menuFileId)
        assertEquals(DriveStatus.Ready, f.viewModel.uiState.value?.drive?.status)
    }

    @Test
    fun theDrivePickerStopsAtTheFreeSlots() = runTest {
        val f = fixture()
        f.drive.driveFiles = listOf(driveFile("f1"), driveFile("f2"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.openDrive()
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready }

        f.viewModel.toggleDriveFile(driveFile("f1"), slots = 1)
        f.viewModel.toggleDriveFile(driveFile("f2"), slots = 1)

        assertEquals(listOf("f1"), f.viewModel.uiState.value?.drive?.selected?.map { it.id })
    }

    @Test
    fun missingAltTextAsksOnceThenPosts() = runTest {
        val f = fixture(remindAltText = true)
        f.drive.driveFiles = listOf(driveFile("f1"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.openDrive()
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready }
        f.viewModel.toggleDriveFile(driveFile("f1"), slots = 16)
        f.viewModel.attachDriveSelection()

        f.viewModel.submit()
        assertEquals(ComposerPrompt.MissingAltText, f.viewModel.uiState.value?.prompt)
        assertTrue(f.api.createCalls.isEmpty())

        f.viewModel.dismissPrompt()
        assertNull(f.viewModel.uiState.value?.prompt)

        f.viewModel.submit()
        f.viewModel.confirmPrompt()
        f.viewModel.awaitSettled()
        assertEquals(1, f.api.createCalls.size)
    }

    @Test
    fun aNewNoteStartsWithTheDefaultWarning() = runTest {
        val f = fixture()
        f.useDefaultWarning("mine", CW_PRIORITY_PARENT)

        f.viewModel.open(ComposerTarget.NewPost, null)

        assertEquals("mine", f.viewModel.cw.text.toString())
        assertTrue(f.viewModel.uiState.value!!.cwEnabled)
    }

    @Test
    fun aReplyFollowsTheWarningPriority() = runTest {
        val f = fixture()
        f.useDefaultWarning("mine", CW_PRIORITY_PARENT_DEFAULT)

        f.viewModel.open(ComposerTarget.Reply("p1"), parent(cw = "spoilers"))

        assertEquals("spoilers, mine", f.viewModel.cw.text.toString())
    }

    @Test
    fun anEditKeepsTheNotesOwnWarning() = runTest {
        val f = fixture()
        f.useDefaultWarning("mine", CW_PRIORITY_DEFAULT)

        f.viewModel.open(ComposerTarget.Edit("p1"), parent(authorId = "me"))

        assertEquals("", f.viewModel.cw.text.toString())
        assertFalse(f.viewModel.uiState.value!!.cwEnabled)
    }

    @Test
    fun replyingPrefillsAMentionAndInheritsTheParentsSettings() = runTest {
        val f = fixture()

        f.viewModel.open(ComposerTarget.Reply("p1"), parent(visibility = Visibility.Home, cw = "spoilers", localOnly = true))

        val state = f.viewModel.uiState.value!!
        assertEquals("@u1 ", f.viewModel.text.text.toString())
        assertEquals("spoilers", f.viewModel.cw.text.toString())
        assertTrue(state.cwEnabled)
        assertEquals(Visibility.Home, state.visibility)
        assertTrue(state.localOnly)
    }

    @Test
    fun replyingToYourselfAddsNoMention() = runTest {
        val f = fixture()

        f.viewModel.open(ComposerTarget.Reply("p1"), parent(authorId = "me"))

        assertEquals("", f.viewModel.text.text.toString())
    }

    @Test
    fun replyingToADirectNoteStaysDirectAndKeepsEveryoneInTheLoop() = runTest {
        val f = fixture()

        f.viewModel.open(ComposerTarget.Reply("p1"), parent(visibility = Visibility.Specified, visibleUserIds = listOf("me", "u2")))

        val state = f.viewModel.uiState.value!!
        assertEquals(listOf(Visibility.Specified), state.visibilityOptions)
        assertEquals(listOf("u2", "u1"), state.visibleUserIds)
        f.viewModel.setVisibility(Visibility.Public)
        assertEquals(Visibility.Specified, f.viewModel.uiState.value!!.visibility)
    }

    @Test
    fun postingAReplySendsItsTargetAndEmitsTheCreatedNote() = runTest {
        val f = fixture()
        val event = async { f.viewModel.events.first() }
        f.viewModel.open(ComposerTarget.Reply("p1"), parent())
        f.viewModel.type("@u1 thanks!")

        f.viewModel.submit()
        val posted = event.await() as ComposerEvent.Posted
        f.viewModel.awaitSettled()

        val sent = f.api.createCalls.single()
        assertEquals("p1", sent.replyId)
        assertEquals("@u1 thanks!", sent.text)
        assertNull(sent.cw)
        assertNull(f.viewModel.uiState.value)
        assertEquals(ComposerTarget.Reply("p1"), posted.target)
    }

    @Test
    fun quotingSendsTheRenoteTarget() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Quote("p1"), parent())
        f.viewModel.type("look at this")

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals("p1", f.api.createCalls.single().renoteId)
    }

    @Test
    fun aDisabledContentWarningIsNotSent() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.cw.setTextAndPlaceCursorAtEnd("leftover")
        f.viewModel.setCwEnabled(false)
        f.viewModel.type("hello")

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertNull(f.api.createCalls.single().cw)
    }

    @Test
    fun editingGoesThroughTheEditEndpoint() = runTest {
        val f = fixture()
        f.api.notes["n1"] = parent(id = "n1", authorId = "me")
        f.viewModel.open(ComposerTarget.Edit("n1"), f.api.notes.getValue("n1"))
        f.viewModel.type("fixed typo")

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals("n1", f.api.editCalls.single().first)
        assertTrue(f.api.createCalls.isEmpty())
    }

    private fun Fixture.openEdit(note: Note) {
        api.notes[note.id] = note
        viewModel.open(ComposerTarget.Edit(note.id), note)
    }

    private fun openPoll(expiresAt: Long?) = Poll(
        choices = listOf(PollChoice("a", 3, false), PollChoice("b", 1, true)),
        multiple = true,
        expiresAtMillis = expiresAt,
    )

    @Test
    fun editingKeepsTheQuoteThePollAndTheReactionLimit() = runTest {
        val f = fixture()
        val note = parent(id = "n1", authorId = "me").copy(
            renote = testNote("q1"),
            poll = openPoll(expiresAt = 5_000L),
            reactionAcceptance = ReactionAcceptance.LikeOnly,
        )
        f.openEdit(note)
        f.viewModel.type("fixed")

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        val sent = f.api.editCalls.single().second
        assertEquals("q1", sent.renoteId)
        assertEquals(PollBody(listOf("a", "b"), true, 5_000L), sent.poll)
        assertEquals(ReactionAcceptance.LikeOnly, sent.reactionAcceptance)
    }

    @Test
    fun editingANoteWithAnEndedPollWarnsAndRemovesIt() = runTest {
        val f = fixture(nowMillis = 9_000L)
        f.openEdit(parent(id = "n1", authorId = "me").copy(poll = openPoll(expiresAt = 5_000L)))

        assertTrue(f.viewModel.uiState.value!!.dropsEndedPoll)
        f.viewModel.type("fixed")
        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertNull(f.api.editCalls.single().second.poll)
    }

    @Test
    fun aPollEndingWhileEditingStopsTheFirstSaveToShowTheWarning() = runTest {
        val f = fixture(nowMillis = 1_000L)
        f.openEdit(parent(id = "n1", authorId = "me").copy(poll = openPoll(expiresAt = 5_000L)))
        assertFalse(f.viewModel.uiState.value!!.dropsEndedPoll)
        f.viewModel.type("fixed")

        f.now = 9_000L
        f.viewModel.submit()

        assertTrue(f.api.editCalls.isEmpty())
        assertTrue(f.viewModel.uiState.value!!.dropsEndedPoll)

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertNull(f.api.editCalls.single().second.poll)
    }

    @Test
    fun aPollWithNoEndIsKeptWhenEditing() = runTest {
        val f = fixture(nowMillis = 9_000L)
        f.openEdit(parent(id = "n1", authorId = "me").copy(poll = openPoll(expiresAt = null)))
        f.viewModel.type("fixed")

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals(PollBody(listOf("a", "b"), true, null), f.api.editCalls.single().second.poll)
    }

    @Test
    fun visibilityAndLocalOnlyCannotChangeOnEdit() = runTest {
        val f = fixture()
        f.openEdit(parent(id = "n1", authorId = "me", visibility = Visibility.Home, localOnly = true))

        f.viewModel.setVisibility(Visibility.Public)
        f.viewModel.setLocalOnly(false)

        val state = f.viewModel.uiState.value!!
        assertEquals(listOf(Visibility.Home), state.visibilityOptions)
        assertEquals(Visibility.Home, state.visibility)
        assertTrue(state.localOnly)
    }

    @Test
    fun blankTextIsNeverSubmitted() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("   \n ")

        f.viewModel.submit()

        assertTrue(f.api.createCalls.isEmpty())
        assertFalse(f.viewModel.uiState.value!!.posting)
    }

    @Test
    fun textOverTheServerLimitIsNeverSubmitted() = runTest {
        val f = fixture(maxText = 5)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("123456")

        f.viewModel.submit()

        assertTrue(f.api.createCalls.isEmpty())
    }

    @Test
    fun emojiCountAsTwoTowardsTheNoteLimitLikeTheServer() = runTest {
        val f = fixture(maxText = 3)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("ab😀")

        f.viewModel.submit()

        assertTrue(f.api.createCalls.isEmpty())
    }

    @Test
    fun altTextStillCountsEmojiAsOneCharacter() {
        assertEquals(3, codePointLength("a😀b"))
    }

    @Test
    fun serverRejectionsKeepTheComposerOpenAndExplainWhy() = runTest {
        val cases = listOf(
            HttpStatusException(400, "YOU_HAVE_BEEN_BLOCKED") to ComposerFailure.Blocked,
            HttpStatusException(400, "CONTAINS_TOO_MANY_MENTIONS") to ComposerFailure.TooManyMentions,
            HttpStatusException(400, "CONTAINS_PROHIBITED_WORDS") to ComposerFailure.ProhibitedWords,
            HttpStatusException(400, "NO_SUCH_REPLY_TARGET") to ComposerFailure.TargetGone,
            HttpStatusException(400, "MAX_LENGTH") to ComposerFailure.TooLong,
            HttpStatusException(400, "MAX_CW_LENGTH") to ComposerFailure.TooLong,
            HttpStatusException(429, null) to ComposerFailure.RateLimited,
            HttpStatusException(500, null) to ComposerFailure.Generic,
        )
        cases.forEach { (error, expected) ->
            val f = fixture()
            f.api.createFailure = error
            f.viewModel.open(ComposerTarget.NewPost, null)
            f.viewModel.type("hello")

            f.viewModel.submit()
            f.viewModel.awaitSettled()

            val state = f.viewModel.uiState.value!!
            assertEquals(expected, state.failure)
            assertFalse(state.posting)
            assertEquals("hello", f.viewModel.text.text.toString())
        }
    }

    @Test
    fun aTokenWithoutWritePermissionAsksForReauthorization() = runTest {
        val f = fixture()
        f.api.createFailure = MissingPermissionException()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("hello")

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals(ComposerFailure.MissingPermission, f.viewModel.uiState.value!!.failure)
    }

    @Test
    fun typingIsAutosavedAsADraftAfterTheDebounce() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.type("work in progress")
        advanceTimeBy(DEBOUNCE_MS - 1)
        assertNull(f.drafts.drafts["me/new"])
        advanceTimeBy(2)

        assertEquals("work in progress", f.drafts.drafts.getValue("me/new").text)
    }

    @Test
    fun aKeptDraftComesBackTheNextTimeTheComposerOpens() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("half a thought")
        f.viewModel.close(keepDraft = true)
        advanceTimeBy(DEBOUNCE_MS * 2)

        f.viewModel.type("")
        f.viewModel.open(ComposerTarget.NewPost, null)

        assertEquals("half a thought", f.viewModel.text.text.toString())
    }

    @Test
    fun aDraftOpensBeforeTheProfileHasLoaded() = runTest {
        val session = UserSessionService(FakeTokenStore("token"), FakeUserApi(), accountIds = InMemoryAccountIdStore("me"))
        val f = Fixture(3000, compress = false, nowMillis = 1_000L, remindAltText = false, session = session).also { viewModels += it.viewModel }
        f.drafts.drafts["me/new"] = ComposerDraft(text = "kept before the restart")

        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.uiState.first { it != null }

        assertEquals("kept before the restart", f.viewModel.text.text.toString())
        f.viewModel.type("kept before the restart, and more")
        f.viewModel.close(keepDraft = true)
        advanceTimeBy(DEBOUNCE_MS * 2)
        assertEquals("kept before the restart, and more", f.drafts.drafts.getValue("me/new").text)
        assertNull(f.drafts.drafts["new"])
    }

    @Test
    fun aDraftHoldingTheSameFileTwiceOpensWithOneTile() = runTest {
        val f = fixture()
        val sticker = DraftAttachment(driveFile("sticker"), "", false)
        f.drafts.drafts["me/new"] = ComposerDraft(attachments = listOf(sticker, sticker, DraftAttachment(driveFile("other"), "", false)))

        f.viewModel.open(ComposerTarget.NewPost, null)

        val attachments = f.viewModel.uiState.value!!.attachments
        assertEquals(listOf("sticker", "other"), attachments.map { it.localId })
    }

    @Test
    fun discardingRemovesTheDraft() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("never mind")
        advanceTimeBy(DEBOUNCE_MS * 2)
        assertEquals("never mind", f.drafts.drafts.getValue("me/new").text)

        f.viewModel.close(keepDraft = false)
        advanceTimeBy(DEBOUNCE_MS * 2)

        assertNull(f.drafts.drafts["me/new"])
        assertNull(f.viewModel.uiState.value)
    }

    @Test
    fun anUntouchedReplyPrefillIsNotWorthKeeping() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Reply("p1"), parent())

        assertFalse(f.viewModel.hasUnsavedChanges())
        f.viewModel.close(keepDraft = true)
        advanceTimeBy(DEBOUNCE_MS * 2)

        assertTrue(f.drafts.drafts.isEmpty())
    }

    @Test
    fun repliesToDifferentNotesKeepSeparateDrafts() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Reply("p1"), parent(id = "p1", authorId = "me"))
        f.viewModel.type("for the first")
        f.viewModel.close(keepDraft = true)
        advanceTimeBy(DEBOUNCE_MS * 2)

        f.viewModel.open(ComposerTarget.Reply("p2"), parent(id = "p2", authorId = "me"))

        assertEquals("", f.viewModel.text.text.toString())
        assertEquals("for the first", f.drafts.drafts.getValue("me/reply:p1").text)
    }


    @Test
    fun anAttachedPhotoUploadsAndBecomesReady() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()

        val attachment = f.viewModel.uiState.value!!.attachments.single()
        assertEquals(AttachmentPhase.Ready, attachment.phase)
        assertEquals("file1", attachment.remote!!.id)
        assertEquals(1, f.drive.uploads.size)
    }

    @Test
    fun aPostWithOnlyAPhotoIsAllowedAndCarriesItsFileId() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        val sent = f.api.createCalls.single()
        assertEquals(listOf("file1"), sent.fileIds)
        assertNull(sent.text)
    }

    @Test
    fun postingWaitsUntilEveryUploadHasFinished() = runTest {
        val f = fixture()
        f.drive.gate = CompletableDeferred()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("with a photo")
        f.viewModel.addMedia(listOf(photo()))

        f.viewModel.submit()

        assertTrue(f.api.createCalls.isEmpty())
        assertFalse(f.viewModel.uiState.value!!.posting)
        f.drive.gate!!.complete(Unit)
    }

    @Test
    fun everyPhotoHasItsLocationStrippedBeforeUpload() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()

        assertEquals(1, f.sanitizer.inputs.size)
        assertEquals("content://media/photo.jpg#clean", f.drive.uploads.single().uri)
    }

    @Test
    fun anOversizedFileFailsWithoutBeingUploadedWhenCompressionIsOff() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addMedia(listOf(photo(size = 40L * 1024 * 1024)))
        f.viewModel.awaitUploads()

        val attachment = f.viewModel.uiState.value!!.attachments.single()
        assertEquals(AttachmentPhase.Failed, attachment.phase)
        assertEquals(AttachmentFailure.TooLarge, attachment.failure)
        assertTrue(f.drive.uploads.isEmpty())
        assertTrue(f.compressor.inputs.isEmpty())
    }

    @Test
    fun theCompressionSettingShrinksFilesBeforeUpload() = runTest {
        val f = fixture(compress = true)
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addMedia(listOf(photo(size = 20L * 1024 * 1024)))
        f.viewModel.awaitUploads()

        assertEquals(1, f.compressor.inputs.size)
        assertEquals(2L * 1024 * 1024, f.drive.uploads.single().sizeBytes)
        assertEquals(AttachmentPhase.Ready, f.viewModel.uiState.value!!.attachments.single().phase)
    }

    @Test
    fun compressingJustThisOneRescuesAnOversizedFileWithoutTheSetting() = runTest {
        val f = fixture(compress = false)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo(size = 40L * 1024 * 1024)))
        f.viewModel.awaitUploads()
        val id = f.viewModel.uiState.value!!.attachments.single().localId

        f.viewModel.retryAttachment(id, compress = true)
        f.viewModel.awaitUploads()

        assertEquals(1, f.compressor.inputs.size)
        assertEquals(AttachmentPhase.Ready, f.viewModel.uiState.value!!.attachments.single().phase)
        assertFalse(f.settings.current.compressUploads)
    }

    @Test
    fun discardingTheComposerReleasesTheLocalCopiesOfItsAttachments() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg"), photo("b.jpg")))
        f.viewModel.awaitUploads()

        f.viewModel.close(keepDraft = false)

        assertTrue("content://media/a.jpg" in f.cleaner.released)
        assertTrue("content://media/b.jpg" in f.cleaner.released)
    }

    @Test
    fun keepingTheDraftKeepsTheLocalCopies() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg")))
        f.viewModel.awaitUploads()

        f.viewModel.close(keepDraft = true)

        assertFalse("content://media/a.jpg" in f.cleaner.released)
    }

    @Test
    fun removingATileReleasesOnlyItsLocalCopy() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg"), photo("b.jpg")))
        f.viewModel.awaitUploads()
        val tileA = f.viewModel.uiState.value!!.attachments.first { it.media.name == "a.jpg" }.localId

        f.viewModel.removeAttachment(tileA)

        assertTrue("content://media/a.jpg" in f.cleaner.released)
        assertFalse("content://media/b.jpg" in f.cleaner.released)
    }

    @Test
    fun aLocalCopyStaysUntilTheLastTileUsingItIsGone() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg"), photo("a.jpg")))
        f.viewModel.awaitUploads()
        val tiles = f.viewModel.uiState.value!!.attachments.map { it.localId }

        f.viewModel.removeAttachment(tiles[0])
        assertFalse("content://media/a.jpg" in f.cleaner.released)

        f.viewModel.removeAttachment(tiles[1])
        assertTrue("content://media/a.jpg" in f.cleaner.released)
    }

    @Test
    fun theCopiesMadeForAnUploadAreReleasedOnceItIsDone() = runTest {
        val f = fixture(compress = true)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg")))
        f.viewModel.awaitUploads()
        f.cleaner.awaitReleased(2)

        assertEquals(
            listOf("file:///compressed/a.jpg", "file:///compressed/a.jpg#clean"),
            f.cleaner.released.toList(),
        )
    }

    @Test
    fun aFailedUploadReleasesItsTemporaryCopyButNotTheOriginalNeededToRetry() = runTest {
        val f = fixture()
        f.drive.failures += IOException("offline")
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg")))
        f.viewModel.awaitUploads()
        f.cleaner.awaitReleased(1)

        assertEquals(AttachmentPhase.Failed, f.viewModel.uiState.value!!.attachments.single().phase)
        assertEquals(listOf("content://media/a.jpg#clean"), f.cleaner.released.toList())
    }

    @Test
    fun cancellingAnUploadStillReleasesItsTemporaryCopy() = runTest {
        val f = fixture()
        f.drive.gate = CompletableDeferred()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo("a.jpg")))
        while (f.drive.uploads.isEmpty()) yield()
        val tile = f.viewModel.uiState.value!!.attachments.single().localId

        f.viewModel.removeAttachment(tile)
        f.cleaner.awaitReleased(2)

        assertTrue("content://media/a.jpg#clean" in f.cleaner.released)
        assertTrue("content://media/a.jpg" in f.cleaner.released)
    }

    @Test
    fun theCameraModeIsSavedTheMomentItChanges() = runTest {
        val f = fixture()
        assertEquals(CaptureMode.Auto, f.viewModel.cameraMode.value)

        f.viewModel.setCameraMode(CaptureMode.Night)

        assertEquals(CaptureMode.Night, f.settings.current.cameraMode)
        assertEquals(CaptureMode.Night, f.viewModel.cameraMode.value)
    }

    @Test
    fun theCameraVideoOptionsAreSavedTheMomentTheyChange() = runTest {
        val f = fixture()
        assertEquals(VideoOptions(), f.viewModel.cameraVideoOptions.value)

        f.viewModel.setCameraVideoOptions(VideoOptions(fps60 = true, stabilize = true))

        assertEquals(VideoOptions(fps60 = true, stabilize = true), f.settings.current.cameraVideoOptions)
        assertEquals(VideoOptions(fps60 = true, stabilize = true), f.viewModel.cameraVideoOptions.value)
    }

    @Test
    fun aFailedUploadCanBeRetried() = runTest {
        val f = fixture()
        f.drive.failures += IOException("offline")
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()
        val failed = f.viewModel.uiState.value!!.attachments.single()
        assertEquals(AttachmentFailure.Network, failed.failure)

        f.viewModel.retryAttachment(failed.localId)
        f.viewModel.awaitUploads()

        assertEquals(AttachmentPhase.Ready, f.viewModel.uiState.value!!.attachments.single().phase)
    }

    @Test
    fun aMissingDrivePermissionAsksForReauthorization() = runTest {
        val f = fixture()
        f.drive.failures += MissingPermissionException()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()

        val state = f.viewModel.uiState.value!!
        assertEquals(AttachmentFailure.PermissionMissing, state.attachments.single().failure)
        assertEquals(ComposerFailure.MissingPermission, state.failure)
    }

    @Test
    fun removingAnUploadedFileDeletesItFromDrive() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()

        f.viewModel.removeAttachment(f.viewModel.uiState.value!!.attachments.single().localId)
        f.drive.awaitDeletion()

        assertEquals(listOf("file1"), f.drive.deleted.toList())
        assertTrue(f.viewModel.uiState.value!!.attachments.isEmpty())
    }

    @Test
    fun discardingTheComposerCleansUpItsUploads() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()

        f.viewModel.close(keepDraft = false)
        f.drive.awaitDeletion()

        assertEquals(listOf("file1"), f.drive.deleted.toList())
    }

    @Test
    fun keepingTheDraftKeepsUploadsAndRestoresThemNextTime() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()
        f.viewModel.close(keepDraft = true)
        advanceTimeBy(DEBOUNCE_MS * 2)

        f.viewModel.open(ComposerTarget.NewPost, null)

        val restored = f.viewModel.uiState.value!!.attachments.single()
        assertEquals(AttachmentPhase.Ready, restored.phase)
        assertEquals("file1", restored.remote!!.id)
        assertTrue(f.drive.deleted.isEmpty())
    }

    @Test
    fun editingKeepsExistingFilesAndNeverDeletesThemFromDrive() = runTest {
        val f = fixture()
        val existing = NoteFile("old1", "a.png", "image/png", "https://files/a.png", null, null, false, "alt", null, null)
        val note = parent(id = "n1", authorId = "me").copy(files = listOf(existing))
        f.api.notes["n1"] = note
        f.viewModel.open(ComposerTarget.Edit("n1"), note)
        f.viewModel.type("edited")

        assertEquals("old1", f.viewModel.uiState.value!!.attachments.single().remote!!.id)
        f.viewModel.removeAttachment("old1")
        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertTrue(f.drive.deleted.isEmpty())
        assertTrue(f.api.editCalls.single().second.fileIds.isEmpty())
    }

    private fun deletedPost(): Note {
        val file = NoteFile("old1", "a.png", "image/png", "https://files/a.png", null, null, false, "alt", null, null)
        return testNote("d1", user = testUser("me"), text = "oops typo")
            .copy(cw = "spoilers", visibility = Visibility.Home, localOnly = true, files = listOf(file))
    }

    @Test
    fun redraftingSeedsANewPostFromTheDeletedNoteAndIgnoresStoredDrafts() = runTest {
        val f = fixture()
        f.drafts.drafts["me/new"] = ComposerDraft(text = "an older draft")

        f.viewModel.redraft(deletedPost())

        val state = f.viewModel.uiState.value!!
        assertEquals(ComposerTarget.NewPost, state.target)
        assertEquals("oops typo", f.viewModel.text.text.toString())
        assertEquals("spoilers", f.viewModel.cw.text.toString())
        assertTrue(state.cwEnabled)
        assertEquals(Visibility.Home, state.visibility)
        assertTrue(state.localOnly)
        assertEquals("old1", state.attachments.single().remote!!.id)
        assertTrue(f.viewModel.hasUnsavedChanges())
    }

    @Test
    fun redraftingADirectNoteKeepsItsRecipients() = runTest {
        val f = fixture()
        f.users["u2"] = testUser("u2")

        f.viewModel.redraft(deletedPost().copy(visibility = Visibility.Specified, localOnly = false, visibleUserIds = listOf("u2", "u3")))
        val state = f.viewModel.uiState.first { it?.recipients?.isNotEmpty() == true }!!

        assertEquals(Visibility.Specified, state.visibility)
        assertEquals(listOf("u2"), state.recipients.map { it.id })
        assertEquals(listOf("u3"), state.visibleUserIds)

        f.viewModel.submit()
        f.viewModel.awaitSettled()
        assertEquals(setOf("u2", "u3"), f.api.createCalls.single().visibleUserIds.toSet())
    }

    @Test
    fun redraftingAReplyKeepsItAReplyToTheSameParent() = runTest {
        val f = fixture()
        val parentNote = parent(id = "p1", authorId = "u2")

        f.viewModel.redraft(deletedPost().copy(reply = parentNote))

        val state = f.viewModel.uiState.value!!
        assertEquals(ComposerTarget.Reply("p1"), state.target)
        assertEquals(parentNote, state.contextNote)
        assertEquals("oops typo", f.viewModel.text.text.toString())
    }

    @Test
    fun redraftingAQuoteKeepsTheQuotedNote() = runTest {
        val f = fixture()
        val quoted = parent(id = "q1", authorId = "u2")

        f.viewModel.redraft(deletedPost().copy(renote = quoted))

        assertEquals(ComposerTarget.Quote("q1"), f.viewModel.uiState.value!!.target)
    }

    @Test
    fun redraftedFilesAreNeverDeletedFromDriveWhenRemoved() = runTest {
        val f = fixture()
        f.viewModel.redraft(deletedPost())

        f.viewModel.removeAttachment("old1")

        assertTrue(f.drive.deleted.isEmpty())
        assertTrue(f.viewModel.uiState.value!!.attachments.isEmpty())
    }

    @Test
    fun altTextAndSensitivityAreSyncedBeforeThePostGoesOut() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))
        f.viewModel.awaitUploads()
        f.viewModel.setAttachmentDetails(f.viewModel.uiState.value!!.attachments.single().localId, "a cat on a sofa", true)

        f.viewModel.submit()
        f.viewModel.awaitSettled()

        assertEquals(listOf(Triple("file1", "a cat on a sofa", true)), f.drive.updates.toList())
        assertEquals(1, f.api.createCalls.size)
    }

    @Test
    fun noMoreThanTheMaximumNumberOfFilesCanBeAttached() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addMedia((1..MAX_ATTACHMENTS + 1).map { photo("p$it.jpg") })
        f.viewModel.awaitUploads()

        val state = f.viewModel.uiState.value!!
        assertEquals(MAX_ATTACHMENTS, state.attachments.size)
        assertEquals(ComposerFailure.TooManyAttachments, state.failure)
    }

    @Test
    fun pickedUrisAreDescribedAndUploaded() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addPicked(listOf("content://picker/one.jpg", "content://picker/two.jpg"))
        f.viewModel.uiState.first { it != null && it.attachments.size == 2 }
        f.viewModel.awaitUploads()

        assertEquals(listOf("one.jpg", "two.jpg"), f.drive.uploads.map { it.name }.sorted())
    }

    @Test
    fun anUnreadablePickedFileIsReportedWithoutBlockingTheOthers() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.addPicked(listOf("content://picker/unreadable.jpg", "content://picker/good.jpg"))
        f.viewModel.uiState.first { it != null && it.attachments.size == 1 }
        f.viewModel.awaitUploads()

        val state = f.viewModel.uiState.value!!
        assertEquals(ComposerFailure.UnreadableFile, state.failure)
        assertEquals("good.jpg", state.attachments.single().media.name)
    }

    @Test
    fun typingAMentionOffersPeopleAndAcceptingReplacesTheToken() = runTest {
        val f = fixture()
        f.suggestionsApi.users = listOf(testUser("u1", "alice"))
        f.viewModel.open(ComposerTarget.NewPost, null)

        f.viewModel.type("hi @al")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        val state = f.viewModel.suggestions.first { it != null }!!

        assertEquals(Trigger(TriggerKind.Mention, "al", 3, 6), state.trigger)
        f.viewModel.acceptSuggestion()
        assertEquals("hi @alice ", f.viewModel.text.text.toString())
        assertNull(f.viewModel.suggestions.value)
    }

    @Test
    fun aDismissedSuggestionStaysGoneUntilANewTokenStarts() = runTest {
        val f = fixture()
        f.suggestionsApi.users = listOf(testUser("u1", "alice"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("@al")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        f.viewModel.suggestions.first { it != null }

        f.viewModel.dismissSuggestions()
        assertNull(f.viewModel.suggestions.value)
        f.viewModel.type("@ali")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        assertNull(f.viewModel.suggestions.value)

        f.viewModel.type("@ali and @bo")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        val reopened = f.viewModel.suggestions.first { it != null }!!
        assertEquals(9, reopened.trigger.start)
    }

    @Test
    fun theSelectionWrapsAroundTheSuggestions() = runTest {
        val f = fixture()
        f.suggestionsApi.users = listOf(testUser("u1", "a1"), testUser("u2", "a2"), testUser("u3", "a3"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("@a")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        f.viewModel.suggestions.first { it != null }

        f.viewModel.moveSuggestion(-1)
        assertEquals(2, f.viewModel.suggestions.value!!.selected)
        f.viewModel.moveSuggestion(1)
        assertEquals(0, f.viewModel.suggestions.value!!.selected)
        f.viewModel.moveSuggestion(1)
        f.viewModel.acceptSuggestion()
        assertEquals("@a2 ", f.viewModel.text.text.toString())
    }

    @Test
    fun aSuggestionForTextThatChangedUnderneathItNeverCorruptsTheText() = runTest {
        val f = fixture()
        f.suggestionsApi.users = listOf(testUser("u1", "alice"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("@al")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        f.viewModel.suggestions.first { it != null }

        f.viewModel.text.setTextAndPlaceCursorAtEnd("zzz")
        f.viewModel.acceptSuggestion()

        assertEquals("zzz", f.viewModel.text.text.toString())
    }

    @Test
    fun closingTheComposerClearsAnyOpenSuggestions() = runTest {
        val f = fixture()
        f.suggestionsApi.users = listOf(testUser("u1", "alice"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("@al")
        advanceTimeBy(SUGGESTION_WAIT_MS)
        f.viewModel.suggestions.first { it != null }

        f.viewModel.close(keepDraft = false)

        assertNull(f.viewModel.suggestions.value)
    }

    @Test
    fun anUnfinishedUploadCountsAsUnsavedWork() = runTest {
        val f = fixture()
        f.drive.gate = CompletableDeferred()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.addMedia(listOf(photo()))

        assertTrue(f.viewModel.hasUnsavedChanges())
        f.drive.gate!!.complete(Unit)
    }

    @Test
    fun aSharedLinkOpensWithTheCaretOnTheEmptyFirstLine() = runTest {
        val f = fixture()

        f.viewModel.openShare(SharedContent("\nTitle\nhttps://a.example/", caretAtStart = true, uris = emptyList()))
        f.viewModel.uiState.first { it != null }

        assertEquals("\nTitle\nhttps://a.example/", f.viewModel.text.text.toString())
        assertEquals(0, f.viewModel.text.selection.start)
        assertFalse(f.viewModel.hasUnsavedChanges())
    }

    @Test
    fun plainSharedTextKeepsTheCaretAtTheEnd() = runTest {
        val f = fixture()

        f.viewModel.openShare(SharedContent("hello", caretAtStart = false, uris = emptyList()))
        f.viewModel.uiState.first { it != null }

        assertEquals(5, f.viewModel.text.selection.start)
    }

    @Test
    fun aShareIsNeverSavedAsADraft() = runTest {
        val f = fixture()
        f.drafts.drafts["me/new"] = ComposerDraft(text = "my own draft")

        f.viewModel.openShare(SharedContent("shared", caretAtStart = false, uris = emptyList()))
        f.viewModel.uiState.first { it != null }
        f.viewModel.type("shared and edited")
        withContext(Dispatchers.Default) { delay(DEBOUNCE_MS * 3) }
        f.viewModel.close(keepDraft = true)

        assertEquals(mapOf("me/new" to "my own draft"), f.drafts.drafts.mapValues { it.value.text })
    }

    @Test
    fun sharedFilesUploadAtOnce() = runTest {
        val f = fixture()

        f.viewModel.openShare(SharedContent("", caretAtStart = false, uris = listOf("content://media/a.jpg", "content://media/b.jpg")))
        f.viewModel.uiState.first { it != null && it.attachments.size == 2 }
        f.viewModel.awaitUploads()

        assertTrue(f.viewModel.uiState.value!!.attachments.all { it.owned && it.isReady })
    }

    @Test
    fun filesThatAreNotMediaAreRefusedAndSaySo() = runTest {
        val f = fixture()
        val uris = listOf("content://media/a.jpg", "content://other/doc.pdf", "content://hostile/x", "content://unreadable/y")

        f.viewModel.openShare(SharedContent("", caretAtStart = false, uris = uris))
        val state = f.viewModel.uiState.first { it != null && it.attachments.isNotEmpty() }!!

        assertEquals(listOf("a.jpg"), state.attachments.map { it.media.name })
        assertEquals(ComposerFailure.UnsupportedShare, state.failure)
    }

    @Test
    fun aRefusedFileSaysSoInTheComposer() = runTest {
        val f = fixture()

        f.viewModel.openShare(SharedContent("", caretAtStart = false, uris = emptyList(), refusedFiles = true))
        val state = f.viewModel.uiState.first { it != null }!!

        assertEquals(ComposerFailure.UnsupportedShare, state.failure)
        assertTrue(state.attachments.isEmpty())
    }

    @Test
    fun aFailedQuickReplyComesBackOnceWithItsPrefix() = runTest {
        val f = fixture()
        val note = parent()
        f.drafts.drafts["me/${failedReplySlot(note.id)}"] = ComposerDraft(text = "typed in the shade")

        f.viewModel.open(ComposerTarget.Reply(note.id), note)
        val state = f.viewModel.uiState.first { it != null }!!

        assertEquals(note.visibility, state.visibility)
        assertEquals(replyText(note, "typed in the shade", "me"), f.viewModel.text.text.toString())
        assertFalse(f.drafts.drafts.containsKey("me/${failedReplySlot(note.id)}"))
    }

    @Test
    fun aFailedReplyToADirectNoteStaysDirect() = runTest {
        val f = fixture()
        val note = parent(visibility = Visibility.Specified)
        f.drafts.drafts["me/${failedReplySlot(note.id)}"] = ComposerDraft(text = "private")

        f.viewModel.open(ComposerTarget.Reply(note.id), note)
        val state = f.viewModel.uiState.first { it != null }!!

        assertEquals(Visibility.Specified, state.visibility)
    }

    private val inTwoHours get() = 1_000L + 2 * 3_600_000L

    @Test
    fun schedulingSendsTheNoteToTheScheduleEndpointAndNotToCreate() = runTest {
        val f = fixture()
        val event = async { f.viewModel.events.first() }
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("later")

        f.viewModel.schedule(inTwoHours)
        val scheduled = event.await() as ComposerEvent.Scheduled

        assertEquals("later", f.schedule.created.single().first.text)
        assertEquals(inTwoHours, f.schedule.created.single().second)
        assertTrue(f.api.createCalls.isEmpty())
        assertEquals(inTwoHours, scheduled.atMillis)
        assertEquals(ReplacedScheduled.None, scheduled.replaced)
        assertNull(f.viewModel.uiState.value)
    }

    @Test
    fun aScheduledReplyKeepsItsTarget() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Reply("p1"), parent())
        f.viewModel.type("@u1 later")

        f.viewModel.schedule(inTwoHours)
        f.viewModel.awaitSettled()

        assertEquals("p1", f.schedule.created.single().first.replyId)
    }

    @Test
    fun schedulingClearsTheSavedDraft() = runTest {
        val f = fixture()
        f.drafts.drafts["me/new"] = ComposerDraft(text = "old draft")
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("later")

        f.viewModel.schedule(inTwoHours)
        f.viewModel.awaitSettled()

        assertFalse(f.drafts.drafts.containsKey("me/new"))
    }

    @Test
    fun aTimeLessThanAMinuteAwayIsRefused() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("now-ish")

        f.viewModel.schedule(1_000L + 30_000L)

        assertEquals(ComposerFailure.SchedulePast, f.viewModel.uiState.value?.failure)
        assertTrue(f.schedule.created.isEmpty())
    }

    @Test
    fun dontFederateBlocksScheduling() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("local")
        f.viewModel.setLocalOnly(true)

        f.viewModel.schedule(inTwoHours)

        assertEquals(ComposerFailure.ScheduleUnavailable, f.viewModel.uiState.value?.failure)
        assertTrue(f.schedule.created.isEmpty())
    }

    @Test
    fun aLongContentWarningBlocksScheduling() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("text")
        f.viewModel.setCwEnabled(true)
        f.viewModel.cw.setTextAndPlaceCursorAtEnd("c".repeat(101))
        Snapshot.sendApplyNotifications()

        f.viewModel.schedule(inTwoHours)

        assertEquals(ComposerFailure.ScheduleUnavailable, f.viewModel.uiState.value?.failure)
        assertTrue(f.schedule.created.isEmpty())
    }

    @Test
    fun aPollEndingBeforeThePostGoesOutBlocksScheduling() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.fillPoll("a", "b")
        f.viewModel.setPollEndsAt(inTwoHours - 1)

        f.viewModel.schedule(inTwoHours)

        assertEquals(ComposerFailure.ScheduleUnavailable, f.viewModel.uiState.value?.failure)
        assertTrue(f.schedule.created.isEmpty())
    }

    @Test
    fun schedulingNeedsTheScheduleScopeAndSaysSoWithoutAsking() = runTest {
        val f = fixture(scopesGranted = false)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("later")

        f.viewModel.schedule(inTwoHours)
        f.viewModel.uiState.first { it?.failure != null }

        assertEquals(ComposerFailure.MissingPermission, f.viewModel.uiState.value?.failure)
        assertTrue(f.schedule.created.isEmpty())
    }

    @Test
    fun theRoleLimitShowsItsOwnMessage() = runTest {
        val f = fixture()
        f.schedule.createFailure = HttpStatusException(400, ApiErrorCodes.SCHEDULE_NOTE_MAX)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("one too many")

        f.viewModel.schedule(inTwoHours)
        f.viewModel.awaitSettled()

        assertEquals(ComposerFailure.ScheduleLimit, f.viewModel.uiState.value?.failure)
    }

    @Test
    fun theServerRefusingThePastShowsTheSoonMessage() = runTest {
        val f = fixture()
        f.schedule.createFailure = HttpStatusException(400, ApiErrorCodes.CANNOT_CREATE_ALREADY_EXPIRED_SCHEDULE)
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("clock skew")

        f.viewModel.schedule(inTwoHours)
        f.viewModel.awaitSettled()

        assertEquals(ComposerFailure.SchedulePast, f.viewModel.uiState.value?.failure)
    }

    @Test
    fun theAltTextPromptRemembersThatYouWereScheduling() = runTest {
        val f = fixture(remindAltText = true)
        f.drive.driveFiles = listOf(driveFile("f1"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.openDrive()
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready }
        f.viewModel.toggleDriveFile(driveFile("f1"), slots = 16)
        f.viewModel.attachDriveSelection()

        f.viewModel.schedule(inTwoHours)
        assertEquals(ComposerPrompt.MissingAltText, f.viewModel.uiState.value?.prompt)
        assertTrue(f.schedule.created.isEmpty())

        f.viewModel.confirmPrompt()
        f.viewModel.awaitSettled()

        assertEquals(inTwoHours, f.schedule.created.single().second)
        assertTrue(f.api.createCalls.isEmpty())
    }

    @Test
    fun declinedPromptDoesNotLeaveAScheduleBehindForTheNextPost() = runTest {
        val f = fixture(remindAltText = true)
        f.drive.driveFiles = listOf(driveFile("f1"))
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.openDrive()
        f.viewModel.uiState.first { it?.drive?.status == DriveStatus.Ready }
        f.viewModel.toggleDriveFile(driveFile("f1"), slots = 16)
        f.viewModel.attachDriveSelection()
        f.viewModel.schedule(inTwoHours)

        f.viewModel.dismissPrompt()
        f.viewModel.submit()
        f.viewModel.confirmPrompt()
        f.viewModel.awaitSettled()

        assertEquals(1, f.api.createCalls.size)
        assertTrue(f.schedule.created.isEmpty())
    }

    @Test
    fun editingAScheduledPostSeedsTheComposerWithoutADraftSlot() = runTest {
        val f = fixture()
        val note = testNote("s1", user = testUser("me"), text = "from the queue", visibility = Visibility.Followers)

        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, note))
        val state = f.viewModel.uiState.first { it != null }!!

        assertEquals("s1", state.replacesScheduledId)
        assertNull(state.draftKey)
        assertEquals(Visibility.Followers, state.visibility)
        assertEquals("from the queue", f.viewModel.text.text.toString())
    }

    @Test
    fun editingAScheduledPostNeverTouchesTheNewPostDraft() = runTest {
        val f = fixture()
        f.drafts.drafts["me/new"] = ComposerDraft(text = "my real draft")
        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, testNote("s1", user = testUser("me"), text = "queued")))
        f.viewModel.uiState.first { it != null }

        f.viewModel.type("queued and edited")
        advanceTimeBy(DEBOUNCE_MS * 3)
        f.viewModel.close(keepDraft = true)

        assertEquals("my real draft", f.drafts.drafts["me/new"]?.text)
    }

    @Test
    fun schedulingAnEditedScheduledPostReplacesTheOldOne() = runTest {
        val f = fixture()
        val event = async { f.viewModel.events.first() }
        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, testNote("s1", user = testUser("me"), text = "queued")))
        f.viewModel.uiState.first { it != null }
        f.viewModel.type("queued, edited")

        f.viewModel.schedule(inTwoHours + 3_600_000L)
        val scheduled = event.await() as ComposerEvent.Scheduled

        assertEquals("queued, edited", f.schedule.created.single().first.text)
        assertEquals(listOf("s1"), f.schedule.deleted.toList())
        assertEquals(ReplacedScheduled.Removed, scheduled.replaced)
    }

    @Test
    fun postingAnEditedScheduledPostNowAlsoReplacesTheOldOne() = runTest {
        val f = fixture()
        val event = async { f.viewModel.events.first() }
        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, testNote("s1", user = testUser("me"), text = "queued")))
        f.viewModel.uiState.first { it != null }

        f.viewModel.submit()
        val posted = event.await() as ComposerEvent.Posted

        assertEquals(1, f.api.createCalls.size)
        assertTrue(f.schedule.created.isEmpty())
        assertEquals(listOf("s1"), f.schedule.deleted.toList())
        assertEquals(ReplacedScheduled.Removed, posted.replaced)
    }

    @Test
    fun theOldScheduledPostIsLeftAloneWhenTheNewOneFails() = runTest {
        val f = fixture()
        f.schedule.createFailure = IOException("offline")
        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, testNote("s1", user = testUser("me"), text = "queued")))
        f.viewModel.uiState.first { it != null }

        f.viewModel.schedule(inTwoHours + 3_600_000L)
        f.viewModel.awaitSettled()

        assertTrue(f.schedule.deleted.isEmpty())
        assertEquals("s1", f.viewModel.uiState.value?.replacesScheduledId)
    }

    @Test
    fun aReplacedPostThatCannotBeRemovedIsReportedNotHidden() = runTest {
        val f = fixture()
        f.schedule.deleteFailure = IOException("offline")
        val event = async { f.viewModel.events.first() }
        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, testNote("s1", user = testUser("me"), text = "queued")))
        f.viewModel.uiState.first { it != null }

        f.viewModel.schedule(inTwoHours + 3_600_000L)

        assertEquals(ReplacedScheduled.StillScheduled, (event.await() as ComposerEvent.Scheduled).replaced)
    }

    @Test
    fun aScheduledReplyOpensAsAReplyToItsParent() = runTest {
        val f = fixture()
        val reply = testNote("s1", user = testUser("me"), text = "@u1 later", reply = parent())

        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, reply))
        val state = f.viewModel.uiState.first { it != null }!!

        assertEquals(ComposerTarget.Reply("p1"), state.target)
        assertTrue(state.schedulingOffered)
    }

    @Test
    fun aScheduledQuoteOpensAsAQuote() = runTest {
        val f = fixture()
        val quote = testNote("s1", user = testUser("me"), text = "look", renote = parent())

        f.viewModel.editScheduled(testScheduled("s1", inTwoHours, quote))
        val state = f.viewModel.uiState.first { it != null }!!

        assertEquals(ComposerTarget.Quote("p1"), state.target)
    }

    @Test
    fun editsAndSharesCannotBeScheduled() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Edit("n1"), testNote("n1", user = testUser("me")))
        assertFalse(f.viewModel.uiState.value!!.schedulingOffered)

        f.viewModel.schedule(inTwoHours)
        assertEquals(ComposerFailure.ScheduleUnavailable, f.viewModel.uiState.value?.failure)
        assertTrue(f.schedule.created.isEmpty())
    }

    private companion object {
        const val DEBOUNCE_MS = 100L
        const val SUGGESTION_WAIT_MS = 250L
    }

    @Test
    fun aBlankContentWarningIsNotSentAsNone() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.NewPost, null)
        f.viewModel.type("big spoiler")
        f.viewModel.setCwEnabled(true)
        f.viewModel.submit()
        assertTrue("sent cw=[" + f.api.createCalls.firstOrNull()?.cw + "]", f.api.createCalls.isEmpty())
    }

    @Test
    fun anUnsentReplyAsksBeforeReplacingAnEditedPost() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Edit("n1"), testNote("n1", user = testUser("me")))
        f.viewModel.type("changed")

        f.viewModel.openUnsentReply(parent("p1"))

        assertEquals(ComposerTarget.Edit("n1"), f.viewModel.uiState.value?.target)
        assertEquals("p1", f.viewModel.uiState.value?.waitingReply?.id)
        f.viewModel.dismissWaitingReply()
        assertNull(f.viewModel.uiState.value?.waitingReply)
        assertEquals("changed", f.viewModel.text.text.toString())
    }

    @Test
    fun discardingTheEditOpensTheUnsentReply() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Edit("n1"), testNote("n1", user = testUser("me")))
        f.viewModel.type("changed")
        f.viewModel.openUnsentReply(parent("p1"))

        f.viewModel.discardForWaitingReply()

        assertEquals(ComposerTarget.Reply("p1"), f.viewModel.uiState.value?.target)
        assertNull(f.viewModel.uiState.value?.waitingReply)
    }

    @Test
    fun anUnsentReplyReplacesAnUntouchedEditAtOnce() = runTest {
        val f = fixture()
        f.viewModel.open(ComposerTarget.Edit("n1"), testNote("n1", user = testUser("me")))

        f.viewModel.openUnsentReply(parent("p1"))

        assertEquals(ComposerTarget.Reply("p1"), f.viewModel.uiState.value?.target)
    }
}
