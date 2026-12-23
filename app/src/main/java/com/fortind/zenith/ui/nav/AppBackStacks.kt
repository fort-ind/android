package com.fortind.zenith.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.fortind.zenith.chat.ConversationKey
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

@Stable
class AppBackStacks(
    initialTab: AppDestination = AppDestination.HOME,
    initial: Map<AppDestination, List<AppRoute>> = emptyMap(),
) {
    private val stacks: Map<AppDestination, SnapshotStateList<AppRoute>> = AppDestination.entries.associateWith { destination ->
        mutableStateListOf<AppRoute>().apply { addAll(initial[destination]?.takeIf { it.isNotEmpty() } ?: listOf(destination.root)) }
    }

    var tab: AppDestination by mutableStateOf(initialTab)
        private set

    private val reselections = MutableSharedFlow<AppDestination>(extraBufferCapacity = 1)

    val reselected: SharedFlow<AppDestination> = reselections.asSharedFlow()

    var fixedTab: AppDestination? = null

    var onLeaveFixedTab: (AppDestination, AppRoute?) -> Unit = { _, _ -> }

    private fun leavesFixedTab(destination: AppDestination, route: AppRoute? = null): Boolean {
        val fixed = fixedTab ?: return false
        if (destination == fixed) return false
        onLeaveFixedTab(destination, route)
        return true
    }

    val current: SnapshotStateList<AppRoute> get() = stack(tab)

    val top: AppRoute get() = current.last()

    val openThreadId: String? get() = current.lastOrNull { it is AppRoute.Thread }?.let { (it as AppRoute.Thread).noteId }

    val atHomeRoot: Boolean get() = tab == AppDestination.HOME && current.size == 1

    fun stack(destination: AppDestination): SnapshotStateList<AppRoute> = stacks.getValue(destination)

    fun select(destination: AppDestination) {
        if (leavesFixedTab(destination)) return
        when {
            destination != tab -> tab = destination
            current.size > 1 -> popToRoot()
            else -> reselections.tryEmit(destination)
        }
    }

    fun push(route: AppRoute) {
        if (current.last() != route) current.add(route)
    }

    fun showConversation(key: ConversationKey) {
        while (current.size > 1 && (current.last() is AppRoute.Conversation || current.last() is AppRoute.RoomInfo)) current.removeAt(current.lastIndex)
        push(AppRoute.Conversation(key))
    }

    fun closeRoom(roomId: String) {
        val conversation = AppRoute.Conversation(ConversationKey.Room(roomId))
        val info = AppRoute.RoomInfo(roomId)
        stacks.forEach { (_, stack) ->
            if (stack.any { it == conversation || it == info }) {
                val kept = stack.filterIndexed { index, route -> index == 0 || (route != conversation && route != info) }
                stack.clear()
                stack.addAll(kept)
            }
        }
    }

    fun openIn(destination: AppDestination, route: AppRoute) {
        if (leavesFixedTab(destination, route)) return
        tab = destination
        push(route)
    }

    fun pop(): Boolean {
        if (current.size <= 1) return false
        current.removeAt(current.lastIndex)
        return true
    }

    fun back(): Boolean = when {
        pop() -> true
        fixedTab == null && tab != AppDestination.HOME -> {
            tab = AppDestination.HOME
            true
        }
        else -> false
    }

    fun showRoot(destination: AppDestination) {
        if (leavesFixedTab(destination)) return
        val stack = stack(destination)
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        tab = destination
    }

    fun openEditProfile() {
        if (leavesFixedTab(AppDestination.SETTINGS, AppRoute.Settings(openEditProfile = true))) return
        val settings = stack(AppDestination.SETTINGS)
        settings.clear()
        settings.add(AppRoute.Settings(openEditProfile = true))
        tab = AppDestination.SETTINGS
    }

    fun editProfileHandled() {
        val settings = stack(AppDestination.SETTINGS)
        settings[0] = AppRoute.Settings()
    }

    private fun popToRoot() {
        while (current.size > 1) current.removeAt(current.lastIndex)
    }

    companion object {
        val Saver: Saver<AppBackStacks, List<List<String>>> = Saver(
            save = { stacks ->
                listOf(listOf(stacks.tab.name)) + AppDestination.entries.map { destination ->
                    listOf(destination.name) + stacks.stack(destination).map(AppRoute::encode)
                }
            },
            restore = { saved -> restore(saved) },
        )

        internal fun restore(saved: List<List<String>>): AppBackStacks {
            val tab = AppDestination.entries.firstOrNull { it.name == saved.firstOrNull()?.firstOrNull() } ?: AppDestination.HOME
            val byName = saved.drop(1).filter { it.isNotEmpty() }.associate { it.first() to it.drop(1) }
            val initial = AppDestination.entries.associateWith { destination ->
                byName[destination.name].orEmpty().mapNotNull(AppRoute::decode)
            }
            return AppBackStacks(tab, initial)
        }
    }
}

@Composable
fun rememberAppBackStacks(fixedTab: AppDestination? = null, fixedRoot: AppRoute? = null): AppBackStacks =
    rememberSaveable(saver = AppBackStacks.Saver) {
        AppBackStacks(
            initialTab = fixedTab ?: AppDestination.HOME,
            initial = if (fixedTab != null && fixedRoot != null) mapOf(fixedTab to listOf(fixedRoot)) else emptyMap(),
        )
    }
        .also { it.fixedTab = fixedTab }
