package com.fortind.zenith.window

import android.app.Activity
import androidx.core.content.ContextCompat
import androidx.window.core.ExperimentalWindowApi
import androidx.window.area.WindowAreaCapability
import androidx.window.area.WindowAreaController
import androidx.window.area.WindowAreaInfo
import androidx.window.area.WindowAreaSession
import androidx.window.area.WindowAreaSessionCallback
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class RearDisplayState { Unsupported, Unavailable, Available, Active }

@OptIn(ExperimentalWindowApi::class)
class RearDisplay {
    private val controller by lazy { WindowAreaController.getOrCreate() }
    private val session = MutableStateFlow<WindowAreaSession?>(null)

    private val callback = object : WindowAreaSessionCallback {
        override fun onSessionStarted(session: WindowAreaSession) {
            this@RearDisplay.session.value = session
        }

        override fun onSessionEnded(t: Throwable?) {
            session.value = null
        }
    }

    private val rearArea: Flow<WindowAreaInfo?> by lazy {
        controller.windowAreaInfos
            .map { infos -> infos.firstOrNull { it.type == WindowAreaInfo.Type.TYPE_REAR_FACING } }
            .catch { emit(null) }
    }

    val state: Flow<RearDisplayState> by lazy {
        combine(rearArea, session) { area, current ->
            if (current != null) return@combine RearDisplayState.Active
            when (area?.getCapability(WindowAreaCapability.Operation.OPERATION_TRANSFER_ACTIVITY_TO_AREA)?.status) {
                WindowAreaCapability.Status.WINDOW_AREA_STATUS_ACTIVE -> RearDisplayState.Active
                WindowAreaCapability.Status.WINDOW_AREA_STATUS_AVAILABLE -> RearDisplayState.Available
                WindowAreaCapability.Status.WINDOW_AREA_STATUS_UNAVAILABLE -> RearDisplayState.Unavailable
                else -> RearDisplayState.Unsupported
            }
        }.distinctUntilChanged()
    }

    suspend fun toggle(activity: Activity) {
        session.value?.let { current ->
            current.close()
            return
        }
        val token = rearArea.first()?.token ?: return
        controller.transferActivityToWindowArea(token, activity, ContextCompat.getMainExecutor(activity), callback)
    }

    fun stop() {
        session.value?.close()
    }
}
