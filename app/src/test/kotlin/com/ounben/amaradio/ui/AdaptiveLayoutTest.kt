package com.ounben.amaradio.ui

import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.ounben.amaradio.station.DataRadioStation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdaptiveLayoutTest {

    private fun buildAdaptiveInfo(
        widthDp: Int,
        heightDp: Int,
        foldablePosture: FoldablePostureState = FoldablePostureState(),
    ): AmaradioAdaptiveInfo {
        val sizeClass = WindowSizeClass(widthDp, heightDp)
        val widthClass = when {
            widthDp >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND -> AdaptiveWidthClass.Expanded
            widthDp >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND -> AdaptiveWidthClass.Medium
            else -> AdaptiveWidthClass.Compact
        }
        return AmaradioAdaptiveInfo(
            windowAdaptiveInfo = WindowAdaptiveInfo(
                windowSizeClass = sizeClass,
                windowPosture = Posture(),
            ),
            widthClass = widthClass,
            isHeightCompact = heightDp < WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND,
            isLandscape = widthDp > heightDp,
            availableWidth = widthDp.dp,
            availableHeight = heightDp.dp,
            foldablePosture = foldablePosture,
        )
    }

    @Test
    fun `phone portrait uses compact bottom bar and no side player`() {
        val info = buildAdaptiveInfo(widthDp = 411, heightDp = 891)

        assertTrue(info.isCompactWidth)
        assertFalse(info.useSidePlayerLayout)
        assertFalse(info.supportsExpandedNavDrawer)
        assertEquals(
            NavigationSuiteType.ShortNavigationBarCompact,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = false),
        )
        assertEquals(
            NavigationSuiteType.None,
            info.resolveNavigationSuiteType(isSearching = true, isExpandedDrawerCollapsed = false),
        )
    }

    @Test
    fun `phone landscape uses navigation rail and side player`() {
        val info = buildAdaptiveInfo(widthDp = 891, heightDp = 411)

        assertTrue(info.isExpandedWidth)
        assertTrue(info.isHeightCompact)
        assertTrue(info.useSidePlayerLayout)
        assertFalse(info.supportsExpandedNavDrawer)
        assertEquals(
            NavigationSuiteType.WideNavigationRailCollapsed,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = false),
        )
    }

    @Test
    fun `compact landscape head-unit keeps rail and side player`() {
        val info = buildAdaptiveInfo(widthDp = 580, heightDp = 360)

        assertTrue(info.isCompactWidth)
        assertTrue(info.isCompactLandscape)
        assertTrue(info.useSidePlayerLayout)
        assertEquals(
            NavigationSuiteType.WideNavigationRailCollapsed,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = false),
        )
    }

    @Test
    fun `medium portrait tablet uses navigation rail and bottom mini player`() {
        val info = buildAdaptiveInfo(widthDp = 673, heightDp = 841)

        assertTrue(info.isMediumWidth)
        assertFalse(info.useSidePlayerLayout)
        assertFalse(info.supportsExpandedNavDrawer)
        assertEquals(
            NavigationSuiteType.WideNavigationRailCollapsed,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = false),
        )
    }

    @Test
    fun `expanded tablet or desktop supports collapsible permanent drawer and side player`() {
        val info = buildAdaptiveInfo(widthDp = 1280, heightDp = 800)

        assertTrue(info.isExpandedWidth)
        assertTrue(info.useSidePlayerLayout)
        assertTrue(info.supportsExpandedNavDrawer)
        assertEquals(
            NavigationSuiteType.WideNavigationRailExpanded,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = false),
        )
        assertEquals(
            NavigationSuiteType.WideNavigationRailCollapsed,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = true),
        )
    }

    @Test
    fun `foldable book posture forces vertical hinge split and compact rail`() {
        val bookPosture = FoldablePostureState(
            isBook = true,
            verticalHingeBounds = listOf(Rect(414f, 0f, 427f, 673f)),
        )
        val info = buildAdaptiveInfo(widthDp = 841, heightDp = 673, foldablePosture = bookPosture)

        assertTrue(info.isBookPosture)
        assertTrue(info.isVerticalHingeSplit)
        assertTrue(info.useSidePlayerLayout)
        assertFalse(info.supportsExpandedNavDrawer)
        assertEquals(
            NavigationSuiteType.WideNavigationRailCollapsed,
            info.resolveNavigationSuiteType(isSearching = false, isExpandedDrawerCollapsed = false),
        )
    }

    @Test
    fun `foldable tabletop posture exposes horizontal hinge state`() {
        val tabletopPosture = FoldablePostureState(
            isTabletop = true,
            horizontalHingeBounds = Rect(0f, 320f, 841f, 340f),
            isHorizontalHingeOccluding = true,
        )
        val info = buildAdaptiveInfo(widthDp = 841, heightDp = 673, foldablePosture = tabletopPosture)

        assertTrue(info.isTabletopPosture)
        assertFalse(info.isVerticalHingeSplit)
        assertTrue(info.foldablePosture.isHorizontalHingeOccluding)
    }

    @Test
    fun `adaptiveHorizontalContentPadding centers content above max width`() {
        assertEquals(16.dp, adaptiveHorizontalContentPadding(availableWidth = 400.dp, baseHorizontalPadding = 16.dp))
        assertEquals(16.dp, adaptiveHorizontalContentPadding(availableWidth = 840.dp, baseHorizontalPadding = 16.dp))
        assertEquals(236.dp, adaptiveHorizontalContentPadding(availableWidth = 1280.dp, baseHorizontalPadding = 16.dp))
    }

    @Test
    fun `formatStationDragText formats station name and stream URL for cross-app drops`() {
        val station = DataRadioStation(
            Name = "FIP Radio",
            StreamUrl = "https://icecast.radiofrance.fr/fip-hifi.aac",
        )
        assertEquals(
            "FIP Radio – https://icecast.radiofrance.fr/fip-hifi.aac",
            formatStationDragText(station),
        )
        assertEquals(
            "https://example.org/live.mp3",
            formatStationDragText(DataRadioStation(Name = "", StreamUrl = "https://example.org/live.mp3")),
        )
    }

    @Test
    fun `suggestStationNameFromUrl derives readable station names`() {
        assertEquals("groovesalad 256 mp3", suggestStationNameFromUrl("https://ice2.somafm.com/groovesalad-256-mp3"))
        assertEquals("fip hifi", suggestStationNameFromUrl("https://icecast.radiofrance.fr/fip-hifi.aac"))
    }
}
