package com.fortind.zenith.ui.nav

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.ui.graphics.vector.ImageVector
import com.fortind.zenith.R
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.people.FollowListKind
import com.fortind.zenith.ui.icons.GamesIcon

enum class AppDestination(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME(R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    CHAT(R.string.nav_chat, Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    GAMES(R.string.nav_games, Icons.Outlined.SportsEsports, GamesIcon),
    NOTIFICATIONS(R.string.nav_notifications, Icons.Outlined.Notifications, Icons.Filled.Notifications),
    PROFILE(R.string.nav_profile, Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
    SETTINGS(R.string.nav_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
    ;

    val root: AppRoute
        get() = when (this) {
            HOME -> AppRoute.Home
            CHAT -> AppRoute.Chat
            GAMES -> AppRoute.Games
            NOTIFICATIONS -> AppRoute.Notifications
            PROFILE -> AppRoute.Profile
            SETTINGS -> AppRoute.Settings()
        }
}

sealed interface AppRoute {
    fun encode(): String

    val isDetailPage: Boolean
        get() = this is Thread || this is Person || this is PersonHandle || this is FollowList || this is Tag || this is Search || this is Hashtags || this is Scheduled || this is Announcements ||
            this is Conversation || this is RoomInfo

    val isListPane: Boolean
        get() = this is Home || this is Chat || this is Notifications || this is Profile || this is Person || this is PersonHandle || this is Tag || this is Search

    data object Home : AppRoute {
        override fun encode() = "home"
    }

    data object Chat : AppRoute {
        override fun encode() = "chat"
    }

    data class Conversation(val key: ConversationKey) : AppRoute {
        override fun encode() = "$CONVERSATION_PREFIX${key.encode()}"
    }

    data class RoomInfo(val roomId: String) : AppRoute {
        override fun encode() = "$ROOM_INFO_PREFIX$roomId"
    }

    data object Games : AppRoute {
        override fun encode() = "games"
    }

    data object Notifications : AppRoute {
        override fun encode() = "notifications"
    }

    data object Profile : AppRoute {
        override fun encode() = "profile"
    }

    data class Settings(val openEditProfile: Boolean = false) : AppRoute {
        override fun encode() = if (openEditProfile) "settings:edit" else "settings"
    }

    data class Thread(val noteId: String) : AppRoute {
        override fun encode() = "$THREAD_PREFIX$noteId"
    }

    data class Person(val userId: String) : AppRoute {
        override fun encode() = "$PERSON_PREFIX$userId"
    }

    data class PersonHandle(val username: String, val host: String?) : AppRoute {
        override fun encode() = "$HANDLE_PREFIX$username@${host.orEmpty()}"
    }

    data class FollowList(val userId: String, val kind: FollowListKind) : AppRoute {
        override fun encode() = "$FOLLOWS_PREFIX${kind.name}:$userId"
    }

    data class Tag(val tag: String) : AppRoute {
        override fun encode() = "$TAG_PREFIX$tag"
    }

    data class Search(val query: String, val people: Boolean = false) : AppRoute {
        override fun encode() = if (people) "$PEOPLE_SEARCH_PREFIX$query" else "$SEARCH_PREFIX$query"
    }

    data object Hashtags : AppRoute {
        override fun encode() = "hashtags"
    }

    data object Scheduled : AppRoute {
        override fun encode() = "scheduled"
    }

    data object Announcements : AppRoute {
        override fun encode() = "announcements"
    }

    companion object {
        private const val CONVERSATION_PREFIX = "conversation:"
        private const val ROOM_INFO_PREFIX = "roominfo:"
        private const val TAG_PREFIX = "tag:"
        private const val SEARCH_PREFIX = "search:"
        private const val PEOPLE_SEARCH_PREFIX = "searchpeople:"
        private const val THREAD_PREFIX = "thread:"
        private const val PERSON_PREFIX = "person:"
        private const val HANDLE_PREFIX = "handle:"
        private const val FOLLOWS_PREFIX = "follows:"
        private val Handle = Regex("([A-Za-z0-9_.-]{1,128})@([A-Za-z0-9.-]{0,253})")
        private val NoteId = Regex("[A-Za-z0-9]{1,64}")

        fun isValidNoteId(noteId: String): Boolean = NoteId.matches(noteId)

        fun decode(encoded: String): AppRoute? = when {
            encoded == "home" -> Home
            encoded == "chat" -> Chat
            encoded == "games" -> Games
            encoded == "notifications" -> Notifications
            encoded == "profile" -> Profile
            encoded == "settings" -> Settings()
            encoded == "settings:edit" -> Settings(openEditProfile = true)
            encoded == "hashtags" -> Hashtags
            encoded == "scheduled" -> Scheduled
            encoded == "announcements" -> Announcements
            encoded.startsWith(CONVERSATION_PREFIX) -> ConversationKey.decode(encoded.removePrefix(CONVERSATION_PREFIX))?.let(::Conversation)
            encoded.startsWith(ROOM_INFO_PREFIX) -> encoded.removePrefix(ROOM_INFO_PREFIX).takeIf(::isValidNoteId)?.let(::RoomInfo)
            encoded.startsWith(TAG_PREFIX) -> encoded.removePrefix(TAG_PREFIX).takeIf(String::isNotEmpty)?.let(::Tag)
            encoded.startsWith(SEARCH_PREFIX) -> encoded.removePrefix(SEARCH_PREFIX).takeIf(String::isNotEmpty)?.let { Search(it) }
            encoded.startsWith(PEOPLE_SEARCH_PREFIX) ->
                encoded.removePrefix(PEOPLE_SEARCH_PREFIX).takeIf(String::isNotEmpty)?.let { Search(it, people = true) }
            encoded.startsWith(THREAD_PREFIX) -> encoded.removePrefix(THREAD_PREFIX).takeIf(::isValidNoteId)?.let(::Thread)
            encoded.startsWith(PERSON_PREFIX) -> encoded.removePrefix(PERSON_PREFIX).takeIf(::isValidNoteId)?.let(::Person)
            encoded.startsWith(HANDLE_PREFIX) -> Handle.matchEntire(encoded.removePrefix(HANDLE_PREFIX))?.let { match ->
                PersonHandle(match.groupValues[1], match.groupValues[2].takeIf(String::isNotEmpty))
            }
            encoded.startsWith(FOLLOWS_PREFIX) -> decodeFollowList(encoded.removePrefix(FOLLOWS_PREFIX))
            else -> null
        }

        private fun decodeFollowList(encoded: String): FollowList? {
            val kind = FollowListKind.entries.firstOrNull { it.name == encoded.substringBefore(':') } ?: return null
            val userId = encoded.substringAfter(':').takeIf(::isValidNoteId) ?: return null
            return FollowList(userId, kind)
        }
    }
}
