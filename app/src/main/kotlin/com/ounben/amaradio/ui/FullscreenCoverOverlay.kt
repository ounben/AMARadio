package com.ounben.amaradio.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.OutcomeReceiver
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.R
import com.ounben.amaradio.players.PlayState
import kotlinx.coroutines.flow.StateFlow

private const val FULLSCREEN_TAG = "FullscreenCoverOverlay"

private tailrec fun Context.findActivityForFullscreen(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForFullscreen()
    else -> null
}

/**
 * Immersive fullscreen cover-art display (Tier 1 `Request_Fullscreen_Mode`):
 * - Uses [Activity.requestFullscreenMode] (`FULLSCREEN_MODE_REQUEST_ENTER` / `EXIT`) on Android 15+
 *   (API 35+) to enter true OS-level fullscreen even from Desktop Windowing / Freeform mode.
 * - Hides and restores system bars cleanly via [WindowInsetsControllerCompat] on all API levels.
 */
@Composable
fun FullscreenCoverOverlay(
    playerViewModel: PlayerViewModel,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivityForFullscreen() }
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()

    val station = uiState.currentStation
    val liveInfo = uiState.liveInfo
    val isPlaying = uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying
    val songTitle = liveInfo.track.ifEmpty { liveInfo.title }
    val artistName = if (liveInfo.track.isNotEmpty()) liveInfo.artist else ""
    val activeArtUrl = if (isPlaying) liveInfo.artUrl.ifBlank { null } else null

    var controlsVisible by remember { mutableStateOf(true) }

    BackHandler(onBack = onExitFullscreen)

    DisposableEffect(activity, view) {
        val window = activity?.window
        val insetsController = if (window != null) {
            WindowCompat.getInsetsController(window, view)
        } else {
            null
        }
        val prevBehavior = insetsController?.systemBarsBehavior
            ?: WindowInsetsControllerCompat.BEHAVIOR_DEFAULT

        if (insetsController != null) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }

        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            try {
                activity.requestFullscreenMode(
                    Activity.FULLSCREEN_MODE_REQUEST_ENTER,
                    object : OutcomeReceiver<Void, Throwable> {
                        override fun onResult(result: Void?) {
                            Log.d(FULLSCREEN_TAG, "Entered OS fullscreen mode")
                        }

                        override fun onError(error: Throwable) {
                            Log.d(FULLSCREEN_TAG, "OS fullscreen enter declined: ${error.message}")
                        }
                    },
                )
            } catch (t: Throwable) {
                Log.w(FULLSCREEN_TAG, "requestFullscreenMode(ENTER) failed", t)
            }
        }

        onDispose {
            if (insetsController != null) {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
                insetsController.systemBarsBehavior = prevBehavior
            }
            if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                try {
                    activity.requestFullscreenMode(
                        Activity.FULLSCREEN_MODE_REQUEST_EXIT,
                        object : OutcomeReceiver<Void, Throwable> {
                            override fun onResult(result: Void?) {
                                Log.d(FULLSCREEN_TAG, "Exited OS fullscreen mode")
                            }

                            override fun onError(error: Throwable) {
                                Log.d(FULLSCREEN_TAG, "OS fullscreen exit notice: ${error.message}")
                            }
                        },
                    )
                } catch (t: Throwable) {
                    Log.w(FULLSCREEN_TAG, "requestFullscreenMode(EXIT) failed", t)
                }
            }
        }
    }

    val exitDesc = stringResource(R.string.action_exit_fullscreen)
    val prevDesc = stringResource(R.string.description_btn_skip_to_previous)
    val playPauseDesc = stringResource(if (isPlaying) R.string.detail_pause else R.string.detail_play)
    val nextDesc = stringResource(R.string.description_btn_skip_to_next)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                if (!controlsVisible && keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.DirectionCenter, Key.Enter,
                        Key.DirectionUp, Key.DirectionDown,
                        Key.DirectionLeft, Key.DirectionRight -> {
                            controlsVisible = true
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                controlsVisible = !controlsVisible
            }
            .systemBarsPadding()
            .padding(24.dp),
    ) {
        val isWide = maxWidth > maxHeight && maxWidth >= 600.dp

        // Top-right persistent Exit Fullscreen + Audio Output controls when visible
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AudioOutputSwitcherButton(
                    tint = Color.White,
                    tooltipAbove = false,
                )
                AmaradioTooltip(text = "$exitDesc (Esc)", above = false) {
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = exitDesc },
                    ) {
                        Icon(
                            imageVector = Icons.Default.FullscreenExit,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }

        // Main Cover Art + Station/Track Typography (hard-locked pixel heights & top anchor so nothing shifts by even 1px)
        if (isWide) {
            val artSize = minOf(maxHeight - 88.dp, maxWidth * 0.44f).coerceIn(160.dp, 420.dp)
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 1080.dp)
                    .fillMaxWidth()
                    .padding(top = 36.dp, bottom = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
            ) {
                Surface(
                    modifier = Modifier.size(artSize),
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF141414),
                    border = BorderStroke(1.5.dp, AmaradioAmber.copy(alpha = 0.65f)),
                ) {
                    TrackOrStationArtwork(
                        artUrl = activeArtUrl,
                        stationName = station?.Name ?: "",
                        stationUuid = station?.StationUuid ?: "",
                        stationIconUrl = station?.IconUrl,
                        cornerRadius = 20.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                FullscreenTrackMetadata(
                    stationName = station?.Name.orEmpty(),
                    songTitle = songTitle,
                    artistName = artistName,
                    playState = uiState.playState,
                    bandwidthFlow = playerViewModel.bandwidth,
                    errorMessageResId = uiState.errorMessageResId,
                    warningMessageResId = uiState.warningMessageResId,
                    stationStyle = MaterialTheme.typography.headlineLarge,
                    titleStyle = MaterialTheme.typography.headlineMedium,
                    artistStyle = MaterialTheme.typography.headlineMedium,
                    rowSpacing = 8.dp,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            val stationStyle = MaterialTheme.typography.headlineMedium
            val titleStyle = MaterialTheme.typography.titleLarge
            val artistStyle = MaterialTheme.typography.titleLarge
            val rowSpacing = 6.dp
            val stationSlotHeight = rememberFixedTextSlotHeight(stationStyle, FontWeight.Bold, lines = 2)
            val titleSlotHeight = rememberFixedTextSlotHeight(titleStyle, FontWeight.SemiBold, lines = 2)
            val artistSlotHeight = rememberFixedTextSlotHeight(artistStyle, FontWeight.SemiBold, lines = 2)
            val metadataHeight = stationSlotHeight +
                titleSlotHeight +
                artistSlotHeight +
                STATUS_ROW_FIXED_HEIGHT +
                rowSpacing * 3
            val topBarReserve = 48.dp
            val bottomBarReserve = 76.dp
            val coverToTextGap = 16.dp
            val availableStageHeight = (maxHeight - topBarReserve - bottomBarReserve).coerceAtLeast(160.dp)
            val artSize = minOf(
                maxWidth - 32.dp,
                maxHeight * 0.44f,
                (availableStageHeight - metadataHeight - coverToTextGap).coerceAtLeast(160.dp),
            ).coerceIn(160.dp, 380.dp)
            val totalBlockHeight = artSize + coverToTextGap + metadataHeight
            val coverTopOffset = topBarReserve + ((availableStageHeight - totalBlockHeight) / 2f).coerceAtLeast(0.dp)

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(artSize)
                    .padding(top = coverTopOffset, bottom = bottomBarReserve),
                horizontalAlignment = Alignment.Start,
            ) {
                Surface(
                    modifier = Modifier.size(artSize),
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF141414),
                    border = BorderStroke(1.5.dp, AmaradioAmber.copy(alpha = 0.65f)),
                ) {
                    TrackOrStationArtwork(
                        artUrl = activeArtUrl,
                        stationName = station?.Name ?: "",
                        stationUuid = station?.StationUuid ?: "",
                        stationIconUrl = station?.IconUrl,
                        cornerRadius = 20.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Spacer(modifier = Modifier.height(coverToTextGap))

                FullscreenTrackMetadata(
                    stationName = station?.Name.orEmpty(),
                    songTitle = songTitle,
                    artistName = artistName,
                    playState = uiState.playState,
                    bandwidthFlow = playerViewModel.bandwidth,
                    errorMessageResId = uiState.errorMessageResId,
                    warningMessageResId = uiState.warningMessageResId,
                    stationStyle = stationStyle,
                    titleStyle = titleStyle,
                    artistStyle = artistStyle,
                    rowSpacing = rowSpacing,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Bottom Playback Controls Bar
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AmaradioTooltip(text = "$prevDesc (Ctrl+←)", above = true) {
                    IconButton(
                        onClick = { playerViewModel.skipToPrevious() },
                        modifier = Modifier
                            .size(56.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = prevDesc },
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                AmaradioTooltip(text = "$playPauseDesc (Space)", above = true) {
                    IconButton(
                        onClick = { playerViewModel.togglePlayPause() },
                        modifier = Modifier
                            .size(72.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = playPauseDesc },
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                            contentDescription = null,
                            tint = AmaradioAmber,
                            modifier = Modifier.size(64.dp),
                        )
                    }
                }

                AmaradioTooltip(text = "$nextDesc (Ctrl+→)", above = true) {
                    IconButton(
                        onClick = { playerViewModel.skipToNext() },
                        modifier = Modifier
                            .size(56.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = nextDesc },
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }
        }
    }
}

private val STATUS_ROW_FIXED_HEIGHT = 22.dp

/**
 * Measures the exact pixel height of [lines] rendered lines for the current font, weight,
 * density, and system font scale so a fixed-height [Box] never clips line 2 to 1 line
 * (e.g. when OEM font metrics + font padding exceed nominal `lineHeight`) while remaining
 * 100% constant across station/track changes.
 */
@Composable
private fun rememberFixedTextSlotHeight(
    style: TextStyle,
    fontWeight: FontWeight,
    lines: Int,
): Dp {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val resolvedStyle = remember(style, fontWeight) {
        style.copy(fontWeight = fontWeight)
    }
    return remember(textMeasurer, density, resolvedStyle, lines) {
        val sampleText = (1..lines).joinToString("\n") { "Äg" }
        val measuredHeightPx = textMeasurer.measure(
            text = sampleText,
            style = resolvedStyle,
            maxLines = lines,
            softWrap = false,
        ).size.height
        with(density) { measuredHeightPx.toDp() } + 4.dp
    }
}

/**
 * Fixed-height metadata stack for [FullscreenCoverOverlay].
 * Every slot (station name, track title, artist, status) is wrapped in a hard-sized [Box]
 * measured via [rememberFixedTextSlotHeight] so 2-line texts always render both lines cleanly
 * while artwork and neighboring rows stay completely static.
 */
@Composable
private fun FullscreenTrackMetadata(
    stationName: String,
    songTitle: String,
    artistName: String,
    playState: PlayState,
    bandwidthFlow: StateFlow<String>,
    errorMessageResId: Int?,
    warningMessageResId: Int?,
    stationStyle: TextStyle,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    rowSpacing: Dp,
    modifier: Modifier = Modifier,
) {
    val stationSlotHeight = rememberFixedTextSlotHeight(stationStyle, FontWeight.Bold, lines = 2)
    val titleSlotHeight = rememberFixedTextSlotHeight(titleStyle, FontWeight.SemiBold, lines = 2)
    val artistSlotHeight = rememberFixedTextSlotHeight(artistStyle, FontWeight.SemiBold, lines = 2)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(rowSpacing),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(stationSlotHeight),
            contentAlignment = Alignment.TopStart,
        ) {
            if (stationName.isNotBlank()) {
                Text(
                    text = stationName,
                    style = stationStyle,
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(modifier = Modifier.clearAndSetSemantics {})
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(titleSlotHeight),
            contentAlignment = Alignment.TopStart,
        ) {
            if (songTitle.isNotBlank()) {
                Text(
                    text = songTitle,
                    style = titleStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(modifier = Modifier.clearAndSetSemantics {})
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(artistSlotHeight),
            contentAlignment = Alignment.TopStart,
        ) {
            if (artistName.isNotBlank()) {
                Text(
                    text = artistName,
                    style = artistStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Spacer(modifier = Modifier.clearAndSetSemantics {})
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(STATUS_ROW_FIXED_HEIGHT),
            contentAlignment = Alignment.CenterStart,
        ) {
            PlayerStatusRow(
                playState = playState,
                bandwidthFlow = bandwidthFlow,
                errorMessageResId = errorMessageResId,
                warningMessageResId = warningMessageResId,
                maxLines = 1,
            )
        }
    }
}
