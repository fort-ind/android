package com.fortind.zenith.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fortind.zenith.timeline.NoteUser

private val ThemeColor = Regex("#[0-9a-fA-F]{6}")

fun NoteUser.showsTicker(): Boolean = host != null && instance != null && (instance.name != null || host.isNotEmpty())

@Composable
fun InstanceTickerChip(user: NoteUser, modifier: Modifier = Modifier, iconSize: Dp = 14.dp) {
    val ticker = user.instance ?: return
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val background = remember(ticker.themeColor, surface) {
        ticker.themeColor?.takeIf(ThemeColor::matches)
            ?.let { Color(it.removePrefix("#").toLong(16) or 0xFF000000L).copy(alpha = 0.18f).compositeOver(surface) }
            ?: surface
    }
    Surface(color = background, contentColor = MaterialTheme.colorScheme.onSurface, shape = CircleShape, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            if (ticker.iconUrl != null) {
                AsyncImage(model = ticker.iconUrl, contentDescription = null, modifier = Modifier.size(iconSize).clip(CircleShape))
            }
            Text(
                text = ticker.name ?: user.host.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
