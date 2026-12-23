package com.fortind.zenith.window

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isCaptionBarVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.annotation.RequiresApi
import com.fortind.zenith.ComposerWindowActivity
import com.fortind.zenith.MainActivity
import com.fortind.zenith.chat.ConversationKey
import com.fortind.zenith.MediaWindowActivity
import com.fortind.zenith.ui.nav.AppDestination
import com.fortind.zenith.settings.WindowBounds
import com.fortind.zenith.settings.WindowSizeDp
import com.fortind.zenith.ui.nav.AppRoute
import kotlin.math.roundToInt

sealed interface ComposerWindowTarget {
    data object NewPost : ComposerWindowTarget

    data class Edit(val noteId: String) : ComposerWindowTarget
}

object AppWindows {
    const val EXTRA_OPENER_WINDOW_ID = "com.fortind.zenith.extra.OPENER_WINDOW_ID"
    const val EXTRA_MEDIA_INDEX = "com.fortind.zenith.extra.MEDIA_INDEX"

    private const val SCHEME = "zenith-window"
    private const val COMPOSE = "compose"
    private const val NEW_POST = "new"
    private const val EDIT = "edit"
    private const val TAB = "tab"
    private const val MEDIA = "media"
    private const val CASCADE_STEP_DP = 48
    private const val DROP_REQUEST_CODE = 7

    private val DefaultComposerSize = WindowSizeDp(widthDp = 560, heightDp = 640)
    private val DefaultChatSize = WindowSizeDp(widthDp = 480, heightDp = 720)
    private val DefaultMediaSize = WindowSizeDp(widthDp = 960, heightDp = 720)

    val PoppableTabs: List<AppDestination> = AppDestination.entries - AppDestination.SETTINGS

    fun composerUri(target: ComposerWindowTarget): Uri {
        val builder = Uri.Builder().scheme(SCHEME).authority(COMPOSE)
        when (target) {
            ComposerWindowTarget.NewPost -> builder.appendPath(NEW_POST)
            is ComposerWindowTarget.Edit -> builder.appendPath(EDIT).appendPath(target.noteId)
        }
        return builder.build()
    }

    fun composerTarget(uri: Uri?): ComposerWindowTarget? {
        if (uri?.scheme != SCHEME || uri.authority != COMPOSE) return null
        val segments = uri.pathSegments
        return when {
            segments == listOf(NEW_POST) -> ComposerWindowTarget.NewPost
            segments.size == 2 && segments[0] == EDIT && AppRoute.isValidNoteId(segments[1]) -> ComposerWindowTarget.Edit(segments[1])
            else -> null
        }
    }

    fun openComposer(opener: Activity, target: ComposerWindowTarget, openerWindowId: String, size: WindowSizeDp?) {
        val intent = Intent(opener, ComposerWindowActivity::class.java)
            .setData(composerUri(target))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            .putExtra(EXTRA_OPENER_WINDOW_ID, openerWindowId)
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            composerLaunchOptions(opener.windowManager.maximumWindowMetrics.bounds, opener.resources.displayMetrics.density, size)
        } else {
            null
        }
        opener.startActivity(intent, options)
    }

    fun outsideComposerIntent(context: Context): Intent = Intent(context, ComposerWindowActivity::class.java)
        .setData(composerUri(ComposerWindowTarget.NewPost))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)

    fun defaultDisplayComposerOptions(context: Context, size: WindowSizeDp?): Bundle? {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val metrics = context.createDisplayContext(display).resources.displayMetrics
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) return null
        return composerLaunchOptions(Rect(0, 0, metrics.widthPixels, metrics.heightPixels), metrics.density, size)
    }

    fun composerLaunchOptions(display: Rect, density: Float, size: WindowSizeDp?): Bundle {
        val wanted = size ?: DefaultComposerSize
        val width = (wanted.widthDp * density).roundToInt().coerceAtMost(display.width())
        val height = (wanted.heightDp * density).roundToInt().coerceAtMost(display.height())
        val left = display.left + (display.width() - width) / 2
        val top = display.top + (display.height() - height) / 2
        return ActivityOptions.makeBasic().setLaunchBounds(Rect(left, top, left + width, top + height)).toBundle()
    }

    fun tabUri(destination: AppDestination): Uri =
        Uri.Builder().scheme(SCHEME).authority(TAB).appendPath(destination.name).build()

    fun poppedOutTab(uri: Uri?): AppDestination? {
        if (uri?.scheme != SCHEME || uri.authority != TAB) return null
        val name = uri.pathSegments.firstOrNull() ?: return null
        val tab = PoppableTabs.firstOrNull { it.name == name } ?: return null
        return tab.takeIf { uri.pathSegments.size == 1 || poppedOutConversation(uri) != null }
    }

    fun conversationUri(key: ConversationKey): Uri =
        Uri.Builder().scheme(SCHEME).authority(TAB).appendPath(AppDestination.CHAT.name).appendPath(key.encode()).build()

    fun poppedOutConversation(uri: Uri?): ConversationKey? {
        if (uri?.scheme != SCHEME || uri.authority != TAB) return null
        val segments = uri.pathSegments
        if (segments.size != 2 || segments[0] != AppDestination.CHAT.name) return null
        return ConversationKey.decode(segments[1])
    }

    fun openConversation(opener: Activity, key: ConversationKey) {
        val uri = conversationUri(key)
        val intent = Intent(opener, MainActivity::class.java).setData(uri).addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !windowExists(opener, uri)) {
            composerLaunchOptions(opener.windowManager.maximumWindowMetrics.bounds, opener.resources.displayMetrics.density, DefaultChatSize)
        } else {
            null
        }
        opener.startActivity(intent, options)
    }

    fun tabIntent(context: Context, destination: AppDestination, route: AppRoute?): Intent {
        val intent = Intent(context, MainActivity::class.java)
            .setData(tabUri(destination))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        route?.let { intent.putExtra(MainActivity.EXTRA_ROUTE, it.encode()) }
        return intent
    }

    fun tabSender(context: Context, destination: AppDestination, route: AppRoute): IntentSender {
        val intent = tabIntent(context, destination, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getActivity(context, DROP_REQUEST_CODE, intent, flags).intentSender
    }

    fun openTab(opener: Activity, destination: AppDestination, route: AppRoute? = null, remembered: WindowBounds? = null) {
        val intent = tabIntent(opener, destination, route)
        val placeNew = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !tabWindowExists(opener, destination)
        val options = if (placeNew) {
            ActivityOptions.makeBasic().setLaunchBounds(popOutBounds(opener, remembered)).toBundle()
        } else {
            null
        }
        opener.startActivity(intent, options)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun popOutBounds(opener: Activity, remembered: WindowBounds?): Rect {
        val display = opener.windowManager.maximumWindowMetrics.bounds
        remembered?.let { Rect(it.left, it.top, it.right, it.bottom) }?.takeIf { display.contains(it) }?.let { return it }
        val step = (CASCADE_STEP_DP * opener.resources.displayMetrics.density).roundToInt()
        val bounds = Rect(opener.windowManager.currentWindowMetrics.bounds)
        bounds.offset(step, step)
        if (bounds.right > display.right || bounds.bottom > display.bottom) bounds.offset(-2 * step, -2 * step)
        val width = minOf(bounds.width(), display.width())
        val height = minOf(bounds.height(), display.height())
        val left = bounds.left.coerceIn(display.left, display.right - width)
        val top = bounds.top.coerceIn(display.top, display.bottom - height)
        return Rect(left, top, left + width, top + height)
    }

    fun currentBounds(activity: Activity): WindowBounds? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !activity.isInMultiWindowMode) return null
        val bounds = activity.windowManager.currentWindowMetrics.bounds
        return WindowBounds(bounds.left, bounds.top, bounds.right, bounds.bottom).takeIf { bounds.width() > 0 && bounds.height() > 0 }
    }

    fun tabWindowExists(context: Context, destination: AppDestination): Boolean = windowExists(context, tabUri(destination))

    fun mediaUri(noteId: String): Uri = Uri.Builder().scheme(SCHEME).authority(MEDIA).appendPath(noteId).build()

    fun mediaNoteId(uri: Uri?): String? {
        if (uri?.scheme != SCHEME || uri.authority != MEDIA) return null
        return uri.pathSegments.singleOrNull()?.takeIf(AppRoute::isValidNoteId)
    }

    fun openMedia(opener: Activity, noteId: String, index: Int) {
        val uri = mediaUri(noteId)
        val intent = Intent(opener, MediaWindowActivity::class.java)
            .setData(uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            .putExtra(EXTRA_MEDIA_INDEX, index)
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !windowExists(opener, uri)) {
            composerLaunchOptions(opener.windowManager.maximumWindowMetrics.bounds, opener.resources.displayMetrics.density, DefaultMediaSize)
        } else {
            null
        }
        opener.startActivity(intent, options)
    }

    private fun windowExists(context: Context, uri: Uri): Boolean {
        val tasks = context.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
        return tasks.any { task ->
            try {
                task.taskInfo?.baseIntent?.data == uri
            } catch (_: IllegalArgumentException) {
                false
            }
        }
    }

    fun setWindowLabel(activity: Activity, label: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setTaskDescription(ActivityManager.TaskDescription.Builder().setLabel(label).build())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberMediaWindowOpener(): ((String, Int) -> Unit)? {
    val activity = LocalActivity.current
    val available = WindowInsets.isCaptionBarVisible && activity != null
    return remember(activity, available) {
        if (available) { noteId: String, index: Int -> AppWindows.openMedia(activity, noteId, index) } else null
    }
}
