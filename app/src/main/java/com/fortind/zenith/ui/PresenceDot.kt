package com.fortind.zenith.ui

import androidx.annotation.StringRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fortind.zenith.R
import com.fortind.zenith.timeline.OnlineStatus

private val OnlineColor = Color(0xFF58D4C9)
private val ActiveColor = Color(0xFFE4BC48)
private val OfflineColor = Color(0xFFEA5353)

fun OnlineStatus.dotColor(): Color? = when (this) {
    OnlineStatus.Online -> OnlineColor
    OnlineStatus.Active -> ActiveColor
    OnlineStatus.Offline -> OfflineColor
    OnlineStatus.Unknown -> null
}

@StringRes
fun OnlineStatus.labelRes(): Int? = when (this) {
    OnlineStatus.Online -> R.string.presence_online
    OnlineStatus.Active -> R.string.presence_active
    OnlineStatus.Offline -> R.string.presence_offline
    OnlineStatus.Unknown -> null
}

fun Modifier.presenceDot(status: OnlineStatus, ring: Color, diameter: Dp = 12.dp): Modifier {
    val color = status.dotColor() ?: return this
    return drawWithContent {
        drawContent()
        val radius = diameter.toPx() / 2f
        val inset = size.minDimension * 0.146f
        val center = Offset(size.width - inset, size.height - inset)
        drawCircle(ring, radius = radius + 2.dp.toPx(), center = center)
        drawCircle(color, radius = radius, center = center)
    }
}
