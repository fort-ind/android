package com.fortind.zenith.ui.chat

import com.fortind.zenith.auth.UserSessionService
import com.fortind.zenith.drive.DRIVE_PAGE_SIZE
import com.fortind.zenith.drive.DriveApi
import com.fortind.zenith.drive.DriveFolder
import com.fortind.zenith.timeline.NoteFile
import com.fortind.zenith.ui.composer.DrivePickerActions
import com.fortind.zenith.ui.composer.DrivePickerState
import com.fortind.zenith.ui.composer.DriveStatus
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DriveBrowser(
    private val session: UserSessionService,
    private val drive: DriveApi,
    private val scope: CoroutineScope,
) : DrivePickerActions {
    private val _state = MutableStateFlow<DrivePickerState?>(null)
    val state: StateFlow<DrivePickerState?> = _state.asStateFlow()

    private var lastPath: List<DriveFolder> = emptyList()
    private var onPicked: (NoteFile) -> Unit = {}
    private var job: Job? = null

    fun open(onPicked: (NoteFile) -> Unit) {
        this.onPicked = onPicked
        _state.value = DrivePickerState(path = lastPath)
        load(lastPath)
    }

    fun close() {
        job?.cancel()
        _state.value = null
    }

    override fun openDriveFolder(folder: DriveFolder) = navigate(_state.value?.path.orEmpty() + folder)

    override fun driveUp() = navigate(_state.value?.path.orEmpty().dropLast(1))

    override fun reloadDrive() = navigate(_state.value?.path.orEmpty())

    override fun loadMoreDrive() {
        val current = _state.value ?: return
        val cursor = current.files.lastOrNull()?.id ?: return
        if (current.loadingMore || current.endReached) return
        change { it.copy(loadingMore = true) }
        job = scope.launch {
            try {
                val page = session.token()?.let { drive.files(it, current.path.lastOrNull()?.id, cursor, DRIVE_PAGE_SIZE) }.orEmpty()
                change { state ->
                    val known = state.files.mapTo(HashSet()) { it.id }
                    state.copy(files = state.files + page.filter { known.add(it.id) }, loadingMore = false, endReached = page.isEmpty())
                }
            } catch (_: IOException) {
                change { it.copy(loadingMore = false) }
            }
        }
    }

    override fun toggleDriveFile(file: NoteFile, slots: Int) = change { state ->
        state.copy(selected = if (state.selected.any { it.id == file.id }) emptyList() else listOf(file))
    }

    override fun selectDriveRange(file: NoteFile, slots: Int, attachedIds: Set<String>) = change { it.copy(selected = listOf(file)) }

    override fun selectAllDrive(slots: Int, attachedIds: Set<String>) = Unit

    override fun openDriveMenu(fileId: String) = change { it.copy(menuFileId = fileId) }

    override fun closeDriveMenu() = change { it.copy(menuFileId = null) }

    override fun attachDriveSelection() {
        val picked = _state.value?.selected?.firstOrNull() ?: return
        close()
        onPicked(picked)
    }

    private fun navigate(path: List<DriveFolder>) {
        if (_state.value == null) return
        lastPath = path
        change { DrivePickerState(path = path, selected = it.selected) }
        load(path)
    }

    private fun load(path: List<DriveFolder>) {
        job?.cancel()
        job = scope.launch {
            try {
                val token = session.token() ?: return@launch change { it.copy(status = DriveStatus.Failed) }
                val folderId = path.lastOrNull()?.id
                val folders = drive.folders(token, folderId)
                val files = drive.files(token, folderId, null, DRIVE_PAGE_SIZE)
                change { it.copy(status = DriveStatus.Ready, folders = folders, files = files, endReached = files.isEmpty()) }
            } catch (_: IOException) {
                change { it.copy(status = DriveStatus.Failed) }
            }
        }
    }

    private fun change(transform: (DrivePickerState) -> DrivePickerState) = _state.update { it?.let(transform) }
}
