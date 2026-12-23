package com.fortind.zenith.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.fortind.zenith.ui.theme.isThemeDark

@Composable
fun DialogSystemBars(coversScreen: Boolean) {
    val view = LocalView.current
    val darkIcons = coversScreen && !isThemeDark()
    SideEffect(view, darkIcons) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
        }
    }
}
