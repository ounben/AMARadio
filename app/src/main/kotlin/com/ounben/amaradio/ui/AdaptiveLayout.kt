package com.ounben.amaradio.ui

import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

/**
 * Ergonomic content width limits aligned with Material 3 & Android Adaptive App Quality Guidelines
 * (Tier 2): prevents excessively long reading lines and stretched dialogs/sheets on tablets,
 * foldables, and desktop windows while remaining edge-to-edge on compact screens.
 */
val MAX_READABLE_CONTENT_WIDTH: Dp = 840.dp
val MAX_BOTTOM_SHEET_WIDTH: Dp = 640.dp
val MAX_DIALOG_WIDTH: Dp = 560.dp

/**
 * Computes horizontal padding that centers content within [maxContentWidth] inside a full-width
 * scrollable container so scrollbars stay flush at the pane edge and mouse-wheel scrolling works
 * anywhere across the pane.
 */
fun adaptiveHorizontalContentPadding(
    availableWidth: Dp,
    maxContentWidth: Dp = MAX_READABLE_CONTENT_WIDTH,
    baseHorizontalPadding: Dp = 0.dp,
): Dp {
    val extraInset = ((availableWidth - maxContentWidth) / 2).coerceAtLeast(0.dp)
    return baseHorizontalPadding + extraInset
}

/**
 * Width classes aligned with the official Material 3 / Android WindowSizeClass breakpoints:
 * - [Compact]: < 600dp (phones in portrait, narrow split-screen)
 * - [Medium]: 600dp .. 839dp (tablets in portrait, unfolded foldables, phones in landscape)
 * - [Expanded]: >= 840dp (tablets in landscape, Chromebooks, desktop windows; includes Large/XL)
 */
enum class AdaptiveWidthClass {
    Compact,
    Medium,
    Expanded,
}

@Immutable
data class AmaradioAdaptiveInfo(
    val windowAdaptiveInfo: WindowAdaptiveInfo,
    val widthClass: AdaptiveWidthClass,
    val isHeightCompact: Boolean,
    val isLandscape: Boolean,
    val availableWidth: Dp,
    val availableHeight: Dp,
) {
    val windowSizeClass: WindowSizeClass get() = windowAdaptiveInfo.windowSizeClass
    val windowPosture: Posture get() = windowAdaptiveInfo.windowPosture

    val isCompactWidth: Boolean get() = widthClass == AdaptiveWidthClass.Compact
    val isMediumWidth: Boolean get() = widthClass == AdaptiveWidthClass.Medium
    val isExpandedWidth: Boolean get() = widthClass == AdaptiveWidthClass.Expanded

    /**
     * Expanded permanent navigation rail/drawer (with text labels) is used on Expanded widths
     * with sufficient height (tablets in landscape, Chromebooks, desktop windows).
     */
    val supportsExpandedNavDrawer: Boolean
        get() = isExpandedWidth && !isHeightCompact

    /**
     * Compact phones / small car head units in landscape (including high UI scale >= 560dp)
     * keep side navigation + side player so bottom chrome does not consume half the height.
     */
    val isCompactLandscape: Boolean
        get() = isCompactWidth && isHeightCompact && isLandscape && availableWidth >= 560.dp

    /**
     * Permanent side-by-side player column on Expanded windows and landscape Medium/Compact-Landscape
     * windows. Portrait Medium windows (tablet portrait / unfolded foldable portrait) keep full width
     * for station lists and use the expandable bottom player.
     */
    val useSidePlayerLayout: Boolean
        get() = isExpandedWidth || (isMediumWidth && isLandscape) || isCompactLandscape

    fun resolveNavigationSuiteType(
        isSearching: Boolean,
        isExpandedDrawerCollapsed: Boolean,
    ): NavigationSuiteType {
        return when {
            supportsExpandedNavDrawer -> {
                if (isExpandedDrawerCollapsed) {
                    NavigationSuiteType.WideNavigationRailCollapsed
                } else {
                    NavigationSuiteType.WideNavigationRailExpanded
                }
            }
            isExpandedWidth || isMediumWidth || isCompactLandscape -> {
                NavigationSuiteType.WideNavigationRailCollapsed
            }
            isSearching -> NavigationSuiteType.None
            else -> NavigationSuiteType.ShortNavigationBarCompact
        }
    }
}

val LocalAmaradioAdaptiveInfo = compositionLocalOf<AmaradioAdaptiveInfo?> { null }

@Composable
fun rememberAmaradioAdaptiveInfo(
    availableWidth: Dp,
    availableHeight: Dp,
): AmaradioAdaptiveInfo {
    val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
    val sizeClass = windowAdaptiveInfo.windowSizeClass
    val widthClass = when {
        sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) ->
            AdaptiveWidthClass.Expanded
        sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ->
            AdaptiveWidthClass.Medium
        else -> AdaptiveWidthClass.Compact
    }
    val isHeightCompact =
        !sizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)

    return AmaradioAdaptiveInfo(
        windowAdaptiveInfo = windowAdaptiveInfo,
        widthClass = widthClass,
        isHeightCompact = isHeightCompact,
        isLandscape = availableWidth > availableHeight,
        availableWidth = availableWidth,
        availableHeight = availableHeight,
    )
}
