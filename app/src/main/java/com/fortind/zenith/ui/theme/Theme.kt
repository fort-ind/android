package com.fortind.zenith.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.core.layout.WindowSizeClass
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.fortind.zenith.settings.AppIcon

@Composable
fun isThemeDark(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
fun ZenithTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    appIcon: AppIcon = AppIcon.DEFAULT,
    contrast: Contrast? = null,
    content: @Composable () -> Unit
) {
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        remember(context, configuration, darkTheme) {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
    } else {
        val resolvedContrast = contrast ?: rememberSystemContrast()
        remember(appIcon, darkTheme, resolvedContrast) { paletteFor(appIcon).scheme(darkTheme, resolvedContrast) }
    }

    SyncCaptionBar(darkTheme)
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND)

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = if (wide) WideTypography else Typography,
        content = content
    )
}
