package com.fortind.zenith.ui.nav

import com.fortind.zenith.chat.ConversationKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class AppBackStacksTest {

    @Test
    fun discoveryRoutesSurviveSaving() {
        listOf(AppRoute.Tag("日本語"), AppRoute.Search("two: words / more"), AppRoute.Search("alex", people = true), AppRoute.Hashtags, AppRoute.Scheduled).forEach { route ->
            assertEquals(route, AppRoute.decode(route.encode()))
        }
        assertEquals(null, AppRoute.decode("tag:"))
        assertEquals(null, AppRoute.decode("search:"))
    }

    @Test
    fun showRootClearsThatTabsStack() {
        val stacks = AppBackStacks()
        stacks.push(AppRoute.Tag("a"))
        stacks.select(AppDestination.PROFILE)

        stacks.showRoot(AppDestination.HOME)

        assertEquals(AppDestination.HOME, stacks.tab)
        assertEquals(1, stacks.current.size)
    }

    @Test
    fun reselectingATabAtItsRootAnnouncesItOnce() = runTest(UnconfinedTestDispatcher()) {
        val stacks = AppBackStacks()
        val heard = mutableListOf<AppDestination>()
        backgroundScope.launch { stacks.reselected.collect { heard += it } }

        stacks.select(AppDestination.PROFILE)
        stacks.push(AppRoute.Thread("a"))
        stacks.select(AppDestination.PROFILE)
        assertEquals(emptyList<AppDestination>(), heard)
        assertEquals(1, stacks.current.size)

        stacks.select(AppDestination.PROFILE)
        assertEquals(listOf(AppDestination.PROFILE), heard)
    }

    @Test
    fun everyTabStartsOnItsRoot() {
        val stacks = AppBackStacks()

        AppDestination.entries.forEach { assertEquals(listOf(it.root), stacks.stack(it).toList()) }
        assertEquals(AppDestination.HOME, stacks.tab)
        assertTrue(stacks.atHomeRoot)
    }

    @Test
    fun eachTabKeepsItsOwnStack() {
        val stacks = AppBackStacks()
        stacks.push(AppRoute.Thread("a"))
        stacks.select(AppDestination.NOTIFICATIONS)
        stacks.push(AppRoute.Thread("b"))

        stacks.select(AppDestination.HOME)

        assertEquals(AppRoute.Thread("a"), stacks.top)
        assertEquals(AppRoute.Thread("b"), stacks.stack(AppDestination.NOTIFICATIONS).last())
    }

    @Test
    fun pushingTheCurrentRouteAgainIsIgnored() {
        val stacks = AppBackStacks()
        stacks.push(AppRoute.Thread("a"))
        stacks.push(AppRoute.Thread("a"))

        assertEquals(2, stacks.current.size)
    }

    @Test
    fun reselectingATabPopsToItsRoot() {
        val stacks = AppBackStacks()
        stacks.push(AppRoute.Thread("a"))
        stacks.push(AppRoute.Thread("b"))

        stacks.select(AppDestination.HOME)

        assertEquals(listOf<AppRoute>(AppRoute.Home), stacks.current.toList())
    }

    @Test
    fun backPopsThenLeavesThroughHomeThenStops() {
        val stacks = AppBackStacks()
        stacks.select(AppDestination.PROFILE)
        stacks.push(AppRoute.Person("p"))

        assertTrue(stacks.back())
        assertEquals(AppRoute.Profile, stacks.top)
        assertTrue(stacks.back())
        assertEquals(AppDestination.HOME, stacks.tab)
        assertFalse(stacks.back())
    }

    @Test
    fun popNeverEmptiesAStackOrSwitchesTab() {
        val stacks = AppBackStacks()
        stacks.select(AppDestination.GAMES)

        assertFalse(stacks.pop())
        assertEquals(AppDestination.GAMES, stacks.tab)
        assertEquals(1, stacks.current.size)
    }

    @Test
    fun openThreadIdIsTheDeepestThreadInTheCurrentTab() {
        val stacks = AppBackStacks()
        assertNull(stacks.openThreadId)

        stacks.push(AppRoute.Thread("a"))
        stacks.push(AppRoute.Thread("b"))
        assertEquals("b", stacks.openThreadId)

        stacks.select(AppDestination.GAMES)
        assertNull(stacks.openThreadId)
    }

    @Test
    fun editProfileOpensSettingsAndHandlingClearsTheRequest() {
        val stacks = AppBackStacks()

        stacks.openEditProfile()
        assertEquals(AppDestination.SETTINGS, stacks.tab)
        assertEquals(AppRoute.Settings(openEditProfile = true), stacks.top)

        stacks.editProfileHandled()
        assertEquals(AppRoute.Settings(), stacks.top)
    }

    @Test
    fun savedStateRestoresEveryStackAndTheTab() {
        val stacks = AppBackStacks()
        stacks.push(AppRoute.Thread("a"))
        stacks.select(AppDestination.PROFILE)
        stacks.push(AppRoute.Person("p"))
        stacks.push(AppRoute.Thread("b"))

        val saved = with(AppBackStacks.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(stacks) }!!
        val restored = AppBackStacks.restore(saved)

        assertEquals(AppDestination.PROFILE, restored.tab)
        assertEquals(listOf(AppRoute.Profile, AppRoute.Person("p"), AppRoute.Thread("b")), restored.current.toList())
        assertEquals(listOf(AppRoute.Home, AppRoute.Thread("a")), restored.stack(AppDestination.HOME).toList())
    }

    @Test
    fun pickingAnotherConversationReplacesTheOpenOneAndItsInfo() {
        val stacks = AppBackStacks(AppDestination.CHAT)
        stacks.showConversation(ConversationKey.Room("r1"))
        stacks.push(AppRoute.RoomInfo("r1"))

        stacks.showConversation(ConversationKey.Person("bob"))

        assertEquals(listOf(AppRoute.Chat, AppRoute.Conversation(ConversationKey.Person("bob"))), stacks.current.toList())
    }

    @Test
    fun aRoomThatIsGoneLeavesEveryTabButAPersonStays() {
        val stacks = AppBackStacks()
        stacks.push(AppRoute.Conversation(ConversationKey.Person("bob")))
        stacks.push(AppRoute.Conversation(ConversationKey.Room("r1")))
        stacks.select(AppDestination.CHAT)
        stacks.push(AppRoute.Conversation(ConversationKey.Room("r1")))
        stacks.push(AppRoute.RoomInfo("r1"))

        stacks.closeRoom("r1")

        assertEquals(listOf<AppRoute>(AppRoute.Chat), stacks.current.toList())
        assertEquals(listOf(AppRoute.Home, AppRoute.Conversation(ConversationKey.Person("bob"))), stacks.stack(AppDestination.HOME).toList())
    }

    @Test
    fun corruptSavedStateFallsBackToRoots() {
        val restored = AppBackStacks.restore(listOf(listOf("NOPE"), listOf("mystery", "thread:bad id"), emptyList()))

        assertEquals(AppDestination.HOME, restored.tab)
        assertEquals(listOf<AppRoute>(AppRoute.Home), restored.stack(AppDestination.HOME).toList())
    }

    @Test
    fun routesRoundTripAndRejectUnsafeNoteIds() {
        val routes = listOf(
            AppRoute.Home, AppRoute.Games, AppRoute.Notifications, AppRoute.Profile, AppRoute.Settings(),
            AppRoute.Settings(openEditProfile = true), AppRoute.Person("p1"), AppRoute.Thread("9abc"),
            AppRoute.Chat, AppRoute.Conversation(ConversationKey.Person("p1")), AppRoute.Conversation(ConversationKey.Room("r1")), AppRoute.RoomInfo("r1"),
        )
        routes.forEach { assertEquals(it, AppRoute.decode(it.encode())) }

        assertNull(AppRoute.decode("thread:../../etc"))
        assertNull(AppRoute.decode("thread:"))
        assertNull(AppRoute.decode("conversation:../x"))
        assertNull(AppRoute.decode("roominfo:"))
        assertFalse(AppRoute.isValidNoteId("a b"))
    }
}
