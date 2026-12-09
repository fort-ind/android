package com.fortind.zenith.ui.nav

import androidx.compose.runtime.Immutable
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth

internal fun WindowAdaptiveInfo.isBookPosture(): Boolean =
    windowPosture.separatingVerticalHingeBounds.isNotEmpty()

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun shellPaneDirective(info: WindowAdaptiveInfo): PaneScaffoldDirective =
    if (info.isBookPosture()) {
        calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(info)
    } else {
        calculatePaneScaffoldDirective(info)
    }

@Immutable
internal data class PaneSetup(
    val directive: PaneScaffoldDirective,
    val expansion: PaneExpansionState,
    val detailCollapsed: Boolean,
    val resizable: Boolean,
)
