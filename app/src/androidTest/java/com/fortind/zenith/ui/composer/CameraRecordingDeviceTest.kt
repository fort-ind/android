package com.fortind.zenith.ui.composer

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Application
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.graphics.Rect
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fortind.zenith.R
import com.fortind.zenith.media.CaptureMode
import com.fortind.zenith.media.LocalMedia
import com.fortind.zenith.media.VideoOptions
import com.fortind.zenith.ui.theme.ZenithTheme
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraRecordingDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val application = context.applicationContext as Application
    private val automation: UiAutomation = instrumentation.uiAutomation
    private val captured = CopyOnWriteArrayList<LocalMedia>()
    private val created = CopyOnWriteArrayList<WeakReference<Activity>>()
    private var options = VideoOptions()
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var rotationSettings: List<Pair<String, String>>

    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity.javaClass != ComponentActivity::class.java) return
            created += WeakReference(activity)
            (activity as ComponentActivity).setContent { ZenithTheme { Host() } }
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    @Composable
    private fun Host() {
        var open by rememberSaveable { mutableStateOf(true) }
        var settingsOpen by rememberSaveable { mutableStateOf(false) }
        if (!open) return
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            CameraCaptureOverlay(
                videoSizeLimitBytes = 200L * 1024 * 1024,
                captureMode = CaptureMode.Off,
                onCaptureModeChange = {},
                videoOptions = options,
                onVideoOptionsChange = {},
                settingsOpen = settingsOpen,
                onSettingsOpenChange = { settingsOpen = it },
                onCaptured = { media ->
                    captured += media
                    open = false
                },
                onClose = { open = false },
            )
        }
    }

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA))
        listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).forEach { automation.grantRuntimePermission(context.packageName, it) }
        rotationSettings = listOf("accelerometer_rotation", "user_rotation").map { it to shell("settings get system $it").trim() }
        automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
        captures().forEach { it.delete() }
        application.registerActivityLifecycleCallbacks(callbacks)
    }

    @After
    fun tearDown() {
        application.unregisterActivityLifecycleCallbacks(callbacks)
        if (::scenario.isInitialized) scenario.close()
        if (::rotationSettings.isInitialized) rotationSettings.forEach { (name, value) -> shell("settings put system $name $value") }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun captures(): List<File> = File(context.cacheDir, "captures").listFiles().orEmpty().toList()

    private fun AccessibilityNodeInfo.find(label: String): AccessibilityNodeInfo? {
        if (!refresh()) return null
        if (contentDescription?.toString() == label || text?.toString() == label) return this
        return (0 until childCount).firstNotNullOfOrNull { getChild(it)?.find(label) }
    }

    private fun AccessibilityNodeInfo.clickableAround(): AccessibilityNodeInfo? = if (isClickable) this else parent?.clickableAround()

    private fun shown(label: String): AccessibilityNodeInfo? = automation.rootInActiveWindow?.find(label)

    private fun <T> waitFor(what: String, timeoutMillis: Long = 12_000, check: () -> T?): T {
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < deadline) {
            check()?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out waiting for $what")
    }

    private fun click(@StringRes label: Int) = click(context.getString(label))

    private fun click(name: String) {
        waitFor(name) { shown(name)?.clickableAround()?.takeIf { it.isEnabled }?.takeIf { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) } }
    }

    private fun startRecording(with: VideoOptions = VideoOptions(), prepare: () -> Unit = {}) {
        options = with
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        click(R.string.camera_video)
        SystemClock.sleep(CAMERA_SETTLE_MILLIS)
        prepare()
        click(R.string.camera_start_recording)
        waitFor("the recording to start") { shown(context.getString(R.string.camera_stop_recording)) }
    }

    private fun turn(rotation: Int) {
        val before = created.size
        automation.setRotation(rotation)
        waitFor("the screen to be rebuilt") { true.takeIf { created.size > before } }
    }

    private fun rotate(rotation: Int) {
        turn(rotation)
        waitFor("the recording to carry on") { shown(context.getString(R.string.camera_stop_recording)) }
    }

    private fun assertEveryControlIsClear(vararg labels: Int) {
        val places = labels.map { label ->
            val name = context.getString(label)
            name to Rect().also { waitFor(name) { shown(name)?.clickableAround() }.getBoundsInScreen(it) }
        }
        places.forEachIndexed { index, (name, place) ->
            places.drop(index + 1).forEach { (other, otherPlace) -> assertFalse("$name is under $other", Rect.intersects(place, otherPlace)) }
        }
    }

    private class Clip(val durationMillis: Long, val width: Int, val height: Int, val rotation: Int, val hasAudio: Boolean)

    private fun onlyClip(name: String): Clip {
        waitFor("the clip") { captured.firstOrNull() }
        assertEquals(1, captured.size)
        val media = captured.single()
        val reader = MediaMetadataRetriever()
        fun value(key: Int) = reader.extractMetadata(key)
        return try {
            reader.setDataSource(context, media.uri.toUri())
            Clip(
                durationMillis = value(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(),
                width = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt(),
                height = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt(),
                rotation = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)!!.toInt(),
                hasAudio = value(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
            ).also { Log.i(TAG, "$name ${it.durationMillis}ms ${it.width}x${it.height} rotation=${it.rotation} audio=${it.hasAudio} bytes=${media.sizeBytes}") }
        } finally {
            reader.release()
            File(media.uri.toUri().path!!).delete()
        }
    }

    private fun recordThroughTwoTurns(name: String, with: VideoOptions, prepare: () -> Unit = {}, inLandscape: () -> Unit = {}, backInPortrait: () -> Unit = {}) {
        startRecording(with, prepare)
        SystemClock.sleep(SEGMENT_MILLIS)
        rotate(UiAutomation.ROTATION_FREEZE_90)
        inLandscape()
        SystemClock.sleep(SEGMENT_MILLIS)
        rotate(UiAutomation.ROTATION_FREEZE_0)
        backInPortrait()
        SystemClock.sleep(SEGMENT_MILLIS)

        assertTrue(captured.isEmpty())
        click(R.string.camera_stop_recording)

        val clip = onlyClip(name)
        assertTrue("the clip is only ${clip.durationMillis} ms long", clip.durationMillis >= 3 * SEGMENT_MILLIS)
        assertTrue(clip.hasAudio)
        waitFor("the screens from before each turn to be freed") {
            Runtime.getRuntime().gc()
            true.takeIf { created.dropLast(1).all { it.get() == null } }
        }
    }

    @Test
    fun aRecordingCarriesOnWhileThePhoneTurns() = recordThroughTwoTurns("turn", VideoOptions())

    @Test
    fun aSixtyFpsRecordingCarriesOnWhileThePhoneTurns() = recordThroughTwoTurns("turn60", VideoOptions(fps60 = true))

    @Test
    fun aStabilizedRecordingCarriesOnWhileThePhoneTurns() = recordThroughTwoTurns("turnsteady", VideoOptions(stabilize = true))

    @Test
    fun theTorchAndZoomComeBackAfterATurn() {
        val torchOn = context.getString(R.string.camera_torch_on)
        val zoomed = context.getString(R.string.camera_zoom_ratio, "2")
        val expectBoth = {
            waitFor("the torch") { shown(torchOn) }
            waitFor("the zoom") { shown(zoomed) }
            Unit
        }
        recordThroughTwoTurns(
            name = "torch",
            with = VideoOptions(),
            prepare = {
                assumeTrue(shown(context.getString(R.string.camera_torch_off)) != null)
                click(R.string.camera_torch_off)
                click(context.getString(R.string.camera_zoom_to, "2"))
                expectBoth()
            },
            inLandscape = expectBoth,
            backInPortrait = expectBoth,
        )
    }

    @Test
    fun noControlCoversAnotherInLandscape() {
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH))
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        click(R.string.camera_video)
        turn(UiAutomation.ROTATION_FREEZE_90)
        val always = intArrayOf(R.string.camera_close, R.string.camera_torch_off, R.string.camera_settings, R.string.camera_photo, R.string.camera_video, R.string.camera_mute)
        waitFor("the camera") { shown(context.getString(R.string.camera_torch_off)) }

        assertEveryControlIsClear(*always, R.string.camera_start_recording)
        click(R.string.camera_start_recording)

        assertEveryControlIsClear(*always, R.string.camera_stop_recording, R.string.camera_pause_recording)
    }

    @Test
    fun leavingTheAppStopsTheRecordingAndKeepsTheClip() {
        startRecording()
        SystemClock.sleep(SEGMENT_MILLIS)

        automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)

        val clip = onlyClip("home")
        assertTrue("the clip is only ${clip.durationMillis} ms long", clip.durationMillis >= SEGMENT_MILLIS / 2)
        context.startActivity(Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Test
    fun closingTheCameraThrowsTheClipAway() {
        startRecording()
        SystemClock.sleep(SEGMENT_MILLIS)

        click(R.string.camera_close)

        waitFor("the clip to be deleted") { true.takeIf { captures().isEmpty() } }
        assertTrue(captured.isEmpty())
    }

    private companion object {
        const val TAG = "CameraRecordingTest"
        const val SEGMENT_MILLIS = 3_000L
        const val CAMERA_SETTLE_MILLIS = 1_500L
    }
}
