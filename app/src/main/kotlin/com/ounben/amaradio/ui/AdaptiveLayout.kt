package com.ounben.amaradio.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.allHorizontalHingeBounds
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.occludingHorizontalHingeBounds
import androidx.compose.material3.adaptive.occludingVerticalHingeBounds
import androidx.compose.material3.adaptive.separatingHorizontalHingeBounds
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf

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

/**
 * Resolved foldable posture and physical hinge geometry combining Jetpack WindowManager
 * ([WindowInfoTracker] / [FoldingFeature]) with Material 3 Adaptive ([Posture]).
 *
 * All [Rect] bounds are expressed in root window pixel coordinates.
 */
@Immutable
data class FoldablePostureState(
    val isTabletop: Boolean = false,
    val isBook: Boolean = false,
    val horizontalHingeBounds: Rect? = null,
    val isHorizontalHingeOccluding: Boolean = false,
    val verticalHingeBounds: List<Rect> = emptyList(),
    val isVerticalHingeOccluding: Boolean = false,
) {
    val hasSeparatingVerticalHinge: Boolean
        get() = verticalHingeBounds.isNotEmpty()
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

@Composable
fun rememberFoldablePostureState(windowPosture: Posture): FoldablePostureState {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val windowLayoutInfoFlow = remember(activity) {
        if (activity != null) {
            try {
                WindowInfoTracker.getOrCreate(activity)
                    .windowLayoutInfo(activity)
                    .catch { t ->
                        Log.w("AdaptiveLayout", "WindowInfoTracker flow failed", t)
                    }
            } catch (t: Throwable) {
                Log.w("AdaptiveLayout", "Failed creating WindowInfoTracker", t)
                flowOf<WindowLayoutInfo?>(null)
            }
        } else {
            flowOf<WindowLayoutInfo?>(null)
        }
    }
    val windowLayoutInfo by windowLayoutInfoFlow.collectAsStateWithLifecycle(initialValue = null)

    return remember(windowPosture, windowLayoutInfo) {
        val foldingFeatures = windowLayoutInfo
            ?.displayFeatures
            ?.filterIsInstance<FoldingFeature>()
            .orEmpty()

        val horizontalFeatures = foldingFeatures.filter {
            it.orientation == FoldingFeature.Orientation.HORIZONTAL
        }
        val verticalFeatures = foldingFeatures.filter {
            it.orientation == FoldingFeature.Orientation.VERTICAL
        }

        val isTabletop = windowPosture.isTabletop || horizontalFeatures.any {
            it.state == FoldingFeature.State.HALF_OPENED
        }

        val isBook = !isTabletop && (
            verticalFeatures.any { it.state == FoldingFeature.State.HALF_OPENED } ||
                windowPosture.hingeList.any { it.isVertical && !it.isFlat && it.isSeparating }
            )

        val horizontalFeature = horizontalFeatures.firstOrNull {
            it.state == FoldingFeature.State.HALF_OPENED
        } ?: horizontalFeatures.firstOrNull {
            it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL
        } ?: horizontalFeatures.firstOrNull()

        val horizontalHingeBounds = horizontalFeature?.bounds?.toComposeRect()
            ?: windowPosture.separatingHorizontalHingeBounds.firstOrNull()
            ?: windowPosture.occludingHorizontalHingeBounds.firstOrNull()
            ?: windowPosture.allHorizontalHingeBounds.firstOrNull()

        val isHorizontalHingeOccluding =
            horizontalFeature?.occlusionType == FoldingFeature.OcclusionType.FULL ||
                windowPosture.occludingHorizontalHingeBounds.isNotEmpty()

        val postureVerticalBounds = (
            windowPosture.separatingVerticalHingeBounds +
                windowPosture.occludingVerticalHingeBounds
            ).distinct()
        val featureVerticalBounds = verticalFeatures
            .filter {
                it.state == FoldingFeature.State.HALF_OPENED ||
                    it.isSeparating ||
                    it.occlusionType == FoldingFeature.OcclusionType.FULL
            }
            .map { it.bounds.toComposeRect() }
        val verticalHingeBounds = if (postureVerticalBounds.isNotEmpty()) {
            postureVerticalBounds
        } else {
            featureVerticalBounds
        }.sortedBy { it.left }

        val isVerticalHingeOccluding =
            verticalFeatures.any { it.occlusionType == FoldingFeature.OcclusionType.FULL } ||
                windowPosture.occludingVerticalHingeBounds.isNotEmpty()

        FoldablePostureState(
            isTabletop = isTabletop,
            isBook = isBook,
            horizontalHingeBounds = horizontalHingeBounds,
            isHorizontalHingeOccluding = isHorizontalHingeOccluding,
            verticalHingeBounds = verticalHingeBounds,
            isVerticalHingeOccluding = isVerticalHingeOccluding,
        )
    }
}

@Immutable
data class AmaradioAdaptiveInfo(
    val windowAdaptiveInfo: WindowAdaptiveInfo,
    val widthClass: AdaptiveWidthClass,
    val isHeightCompact: Boolean,
    val isLandscape: Boolean,
    val availableWidth: Dp,
    val availableHeight: Dp,
    val foldablePosture: FoldablePostureState = FoldablePostureState(),
) {
    val windowSizeClass: WindowSizeClass get() = windowAdaptiveInfo.windowSizeClass
    val windowPosture: Posture get() = windowAdaptiveInfo.windowPosture

    val isTabletopPosture: Boolean get() = foldablePosture.isTabletop
    val isBookPosture: Boolean get() = foldablePosture.isBook
    val hasSeparatingVerticalHinge: Boolean get() = foldablePosture.hasSeparatingVerticalHinge

    /**
     * Active whenever a vertical folding hinge separates the window into left/right logical
     * displays (Book posture HALF_OPENED or dual-screen vertical occluding hinge).
     */
    val isVerticalHingeSplit: Boolean get() = isBookPosture || hasSeparatingVerticalHinge

    val isCompactWidth: Boolean get() = widthClass == AdaptiveWidthClass.Compact
    val isMediumWidth: Boolean get() = widthClass == AdaptiveWidthClass.Medium
    val isExpandedWidth: Boolean get() = widthClass == AdaptiveWidthClass.Expanded

    /**
     * Expanded permanent navigation rail/drawer (with text labels) is used on Expanded widths
     * with sufficient height (tablets in landscape, Chromebooks, desktop windows), except in
     * Book/vertical-hinge posture where a compact rail preserves room for the left pane.
     */
    val supportsExpandedNavDrawer: Boolean
        get() = isExpandedWidth && !isHeightCompact && !isVerticalHingeSplit

    /**
     * Compact phones / small car head units in landscape (including high UI scale >= 560dp)
     * keep side navigation + side player so bottom chrome does not consume half the height.
     */
    val isCompactLandscape: Boolean
        get() = isCompactWidth && isHeightCompact && isLandscape && availableWidth >= 560.dp

    /**
     * Permanent side-by-side player column on Expanded windows, landscape Medium/Compact-Landscape
     * windows, and vertical-hinge foldables (Book posture / dual-screen).
     * Flat portrait Medium windows keep full width for station lists and use the expandable bottom player.
     */
    val useSidePlayerLayout: Boolean
        get() = isExpandedWidth ||
            (isMediumWidth && isLandscape) ||
            isCompactLandscape ||
            isVerticalHingeSplit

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
            isExpandedWidth || isMediumWidth || isCompactLandscape || isVerticalHingeSplit -> {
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
    val foldablePosture = rememberFoldablePostureState(windowAdaptiveInfo.windowPosture)
    val isInPreview = androidx.compose.ui.platform.LocalInspectionMode.current
    val sizeClass = windowAdaptiveInfo.windowSizeClass
    val widthClass = if (isInPreview) {
        when {
            availableWidth >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND.dp ->
                AdaptiveWidthClass.Expanded
            availableWidth >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp ->
                AdaptiveWidthClass.Medium
            else -> AdaptiveWidthClass.Compact
        }
    } else {
        when {
            sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) ->
                AdaptiveWidthClass.Expanded
            sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ->
                AdaptiveWidthClass.Medium
            else -> AdaptiveWidthClass.Compact
        }
    }
    val isHeightCompact = if (isInPreview) {
        availableHeight < WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND.dp
    } else {
        !sizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    }

    return AmaradioAdaptiveInfo(
        windowAdaptiveInfo = windowAdaptiveInfo,
        widthClass = widthClass,
        isHeightCompact = isHeightCompact,
        isLandscape = availableWidth > availableHeight,
        availableWidth = availableWidth,
        availableHeight = availableHeight,
        foldablePosture = foldablePosture,
    )
}
