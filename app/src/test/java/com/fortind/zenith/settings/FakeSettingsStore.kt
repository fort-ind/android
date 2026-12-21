package com.fortind.zenith.settings

import com.fortind.zenith.ink.SheetBackground
import com.fortind.zenith.ink.SheetShape
import com.fortind.zenith.media.CaptureMode
import com.fortind.zenith.media.VideoOptions
import com.fortind.zenith.notifications.NotificationCategory
import com.fortind.zenith.timeline.FilterScope
import com.fortind.zenith.timeline.TimelineFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeSettingsStore(initial: AppSettings = AppSettings()) : SettingsStore {
    private val state = MutableStateFlow(initial)
    val current: AppSettings get() = state.value

    override val settings: Flow<AppSettings> = state

    override suspend fun setThemeMode(mode: ThemeMode) {
        state.update { it.copy(themeMode = mode) }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        state.update { it.copy(dynamicColor = enabled) }
    }

    override suspend fun setShowHomeFavorites(show: Boolean) {
        state.update { it.copy(showHomeFavorites = show) }
    }

    override suspend fun setHomeFavoritesExpanded(expanded: Boolean) {
        state.update { it.copy(homeFavoritesExpanded = expanded) }
    }

    override suspend fun setSystemNotifications(enabled: Boolean) {
        state.update { it.copy(systemNotifications = enabled) }
    }

    override suspend fun setCompressUploads(enabled: Boolean) {
        state.update { it.copy(compressUploads = enabled) }
    }

    override suspend fun setCameraMode(mode: CaptureMode) {
        state.update { it.copy(cameraMode = mode) }
    }

    override suspend fun setCameraVideoOptions(options: VideoOptions) {
        state.update { it.copy(cameraVideoOptions = options) }
    }

    override suspend fun setRailCollapsed(collapsed: Boolean) {
        state.update { it.copy(railCollapsed = collapsed) }
    }

    override suspend fun setListPaneAnchor(index: Int) {
        state.update { it.copy(listPaneAnchor = index) }
    }

    override suspend fun setComposerWindowSize(size: WindowSizeDp) {
        state.update { it.copy(composerWindowSize = size) }
    }

    override suspend fun setPopOutBounds(tab: String, bounds: WindowBounds) {
        state.update { it.copy(popOutBounds = it.popOutBounds + (tab to bounds)) }
    }

    override suspend fun setNotificationCategory(category: NotificationCategory, enabled: Boolean) {
        state.update {
            it.copy(
                notificationCategories = if (enabled) it.notificationCategories + category else it.notificationCategories - category
            )
        }
    }

    override suspend fun setTimelineFilter(scope: FilterScope, filter: TimelineFilter) {
        state.update { it.copy(timelineFilters = it.timelineFilters + (scope to filter)) }
    }

    override suspend fun setGroupNotifications(enabled: Boolean) {
        state.update { it.copy(groupNotifications = enabled) }
    }

    override suspend fun setInkDrawWithMouse(enabled: Boolean) {
        state.update { it.copy(inkDrawWithMouse = enabled) }
    }

    override suspend fun setInkTouchStopsAfterPen(enabled: Boolean) {
        state.update { it.copy(inkTouchStopsAfterPen = enabled) }
    }

    override suspend fun setDrawingShape(shape: SheetShape) {
        state.update { it.copy(drawingShape = shape) }
    }

    override suspend fun setDrawingBackground(background: SheetBackground) {
        state.update { it.copy(drawingBackground = background) }
    }
}
