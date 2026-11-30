package com.fortind.zenith.ui.composer

import android.widget.Toast
import com.fortind.zenith.R
import com.fortind.zenith.ZenithApplication
import com.fortind.zenith.window.WindowEvent

fun ComposerEvent.SendFailed.messageRes(): Int =
    if (keptAsDraft) R.string.composer_send_failed_draft else R.string.composer_send_failed

fun announceUnattendedSend(app: ZenithApplication, event: ComposerEvent) {
    val windows = app.container.windowEvents.link(app)
    when (event) {
        is ComposerEvent.Posted -> {
            windows.publish(WindowEvent.NotePosted(event.note, edited = event.target is ComposerTarget.Edit))
            if (event.replaced != ReplacedScheduled.None) windows.publish(WindowEvent.ScheduledChanged())
        }
        is ComposerEvent.Scheduled -> windows.publish(WindowEvent.ScheduledChanged())
        is ComposerEvent.SendFailed -> Toast.makeText(app, event.messageRes(), Toast.LENGTH_LONG).show()
        ComposerEvent.StillSending -> Toast.makeText(app, R.string.composer_still_sending, Toast.LENGTH_LONG).show()
    }
}
