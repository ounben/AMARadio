package com.ounben.amaradio.tv

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ounben.amaradio.R
import com.ounben.amaradio.ui.TrackOrStationArtwork
import com.ounben.amaradio.ui.showAppToast
import java.net.URLEncoder

private const val TV_SHARE_TAG = "TvTrackShareDialog"

data class TvTrackShareTarget(
    val trackTitle: String,
    val artist: String,
    val stationName: String,
    val stationUuid: String,
    val stationIconUrl: String?,
    val artUrl: String?,
    val subtitle: String? = null
) {
    fun formattedQuery(): String {
        return when {
            artist.isNotBlank() && trackTitle.isNotBlank() -> "$artist - $trackTitle"
            trackTitle.isNotBlank() -> trackTitle
            artist.isNotBlank() -> artist
            else -> stationName
        }.trim()
    }
}

private data class TvTrackSearchService(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val url: String
)

private data class TvTrackServiceGroup(
    @StringRes val titleRes: Int,
    val services: List<TvTrackSearchService>
)

/**
 * 10-foot Android TV Track Share & Search dialog mirroring the main app's TrackOptionsDialog
 * (Web search, Bandcamp, SoundCloud, YouTube, YouTube Music, Discogs, MusicBrainz, commercial
 * services, Copy info, plus optional Play Station) with a live scannable QR code panel on the right
 * for seamless smartphone handoff whenever no TV browser is installed.
 */
@Composable
fun TvTrackShareDialog(
    target: TvTrackShareTarget,
    onDismiss: () -> Unit,
    onPlayStation: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val cleanQuery = remember(target) { target.formattedQuery() }
    val encodedQuery = remember(cleanQuery) {
        try {
            URLEncoder.encode(cleanQuery, "UTF-8")
        } catch (_: Throwable) {
            Uri.encode(cleanQuery)
        }
    }
    val encodedPathQuery = remember(cleanQuery) { Uri.encode(cleanQuery) }

    val serviceGroups = remember(encodedQuery, encodedPathQuery) {
        listOf(
            TvTrackServiceGroup(
                titleRes = R.string.track_search_group_free,
                services = listOf(
                    TvTrackSearchService(R.string.track_search_bandcamp, Icons.Default.Storefront, "https://bandcamp.com/search?q=$encodedQuery"),
                    TvTrackSearchService(R.string.track_search_soundcloud, Icons.Default.Cloud, "https://soundcloud.com/search?q=$encodedQuery"),
                    TvTrackSearchService(R.string.track_search_youtube, Icons.Default.SmartDisplay, "https://www.youtube.com/results?search_query=$encodedQuery"),
                    TvTrackSearchService(R.string.track_search_youtube_music, Icons.Default.MusicNote, "https://music.youtube.com/search?q=$encodedQuery")
                )
            ),
            TvTrackServiceGroup(
                titleRes = R.string.track_search_group_open,
                services = listOf(
                    TvTrackSearchService(R.string.track_search_discogs, Icons.Default.Album, "https://www.discogs.com/search/?q=$encodedQuery&type=all"),
                    TvTrackSearchService(R.string.track_search_musicbrainz, Icons.Default.Public, "https://musicbrainz.org/search?query=$encodedQuery&type=recording")
                )
            ),
            TvTrackServiceGroup(
                titleRes = R.string.track_search_group_commercial,
                services = listOf(
                    TvTrackSearchService(R.string.track_search_amazon_music, Icons.Default.PlayCircleOutline, "https://music.amazon.com/search/$encodedPathQuery"),
                    TvTrackSearchService(R.string.track_search_apple_music, Icons.Default.LibraryMusic, "https://music.apple.com/search?term=$encodedQuery"),
                    TvTrackSearchService(R.string.track_search_deezer, Icons.Default.Headphones, "https://www.deezer.com/search/$encodedPathQuery"),
                    TvTrackSearchService(R.string.track_search_qobuz, Icons.Default.HighQuality, "https://www.qobuz.com/search?q=$encodedQuery"),
                    TvTrackSearchService(R.string.track_search_spotify, Icons.Default.GraphicEq, "https://open.spotify.com/search/$encodedPathQuery"),
                    TvTrackSearchService(R.string.track_search_tidal, Icons.Default.Waves, "https://listen.tidal.com/search?q=$encodedQuery")
                )
            )
        )
    }

    val defaultQrService = remember(serviceGroups) {
        serviceGroups.first().services.firstOrNull { it.labelRes == R.string.track_search_youtube }
            ?: serviceGroups.first().services.first()
    }
    var activeQrService by remember(cleanQuery) { mutableStateOf(defaultQrService) }
    val firstFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstFocusRequester.requestFocus() }
    }

    fun launchService(service: TvTrackSearchService) {
        activeQrService = service
        val opened = openTvTrackService(context, service.labelRes, cleanQuery, service.url)
        if (opened) {
            onDismiss()
        } else {
            showAppToast(context, R.string.error_no_browser)
        }
    }

    TvDialogFrame(
        title = stringResource(R.string.detail_share),
        subtitle = cleanQuery,
        maxWidth = 860.dp,
        onDismiss = onDismiss
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(368.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Left Pane: Scrollable D-Pad list of actions & search services matching AMARadio TrackOptionsDialog
            LazyColumn(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                var firstAssigned = false
                fun nextFocusModifier(): Modifier {
                    if (!firstAssigned) {
                        firstAssigned = true
                        return Modifier.focusRequester(firstFocusRequester)
                    }
                    return Modifier
                }

                if (onPlayStation != null) {
                    val playMod = nextFocusModifier()
                    item(key = "tv_share_play") {
                        TvShareActionRow(
                            label = stringResource(R.string.detail_play),
                            icon = Icons.Default.PlayCircle,
                            highlighted = true,
                            onClick = {
                                onPlayStation()
                                onDismiss()
                            },
                            modifier = playMod
                        )
                    }
                }

                if (onAddToPlaylist != null) {
                    val playlistMod = nextFocusModifier()
                    item(key = "tv_share_playlist") {
                        TvShareActionRow(
                            label = stringResource(R.string.action_manage_station_playlists),
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            onClick = {
                                onAddToPlaylist()
                                onDismiss()
                            },
                            modifier = playlistMod
                        )
                    }
                }

                val copyMod = nextFocusModifier()
                item(key = "tv_share_copy") {
                    TvShareActionRow(
                        label = stringResource(R.string.action_copy_info),
                        icon = Icons.Default.ContentCopy,
                        onClick = {
                            try {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                if (clipboard != null) {
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Track info", cleanQuery))
                                    showAppToast(context, R.string.notify_track_info_copied)
                                }
                            } catch (t: Throwable) {
                                Log.w(TV_SHARE_TAG, "Failed to copy track info", t)
                            }
                            onDismiss()
                        },
                        modifier = copyMod
                    )
                }

                val webSearchQr = TvTrackSearchService(
                    labelRes = R.string.track_search_web,
                    icon = Icons.Default.Search,
                    url = "https://www.google.com/search?q=$encodedQuery"
                )
                item(key = "tv_share_web") {
                    TvShareActionRow(
                        label = stringResource(R.string.track_search_web),
                        icon = Icons.Default.Search,
                        onFocused = { activeQrService = webSearchQr },
                        onClick = {
                            activeQrService = webSearchQr
                            val opened = openTvWebSearch(context, cleanQuery, encodedQuery)
                            if (opened) {
                                onDismiss()
                            } else {
                                showAppToast(context, R.string.error_no_browser)
                            }
                        }
                    )
                }

                serviceGroups.forEach { group ->
                    item(key = "tv_share_group_${group.titleRes}") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            Text(
                                text = stringResource(group.titleRes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    group.services.forEach { service ->
                        item(key = "tv_share_service_${service.labelRes}") {
                            TvShareActionRow(
                                label = stringResource(service.labelRes),
                                icon = service.icon,
                                onFocused = { activeQrService = service },
                                onClick = { launchService(service) }
                            )
                        }
                    }
                }
            }

            // Right Pane: AMARadio track summary (Station Amber -> Title Bold -> Artist -> Date) + live QR Code
            val panelShape = RoundedCornerShape(6.dp)
            Column(
                modifier = Modifier
                    .width(260.dp)
                    .fillMaxHeight()
                    .clip(panelShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outline, panelShape)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TrackOrStationArtwork(
                        artUrl = target.artUrl?.takeIf { it.isNotBlank() },
                        stationName = target.stationName.ifEmpty { target.stationUuid },
                        stationUuid = target.stationUuid,
                        stationIconUrl = target.stationIconUrl,
                        modifier = Modifier.size(48.dp),
                        cornerRadius = 4.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        if (target.stationName.isNotBlank()) {
                            Text(
                                text = target.stationName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val displayTitle = target.trackTitle.ifBlank { target.stationName }
                        if (displayTitle.isNotBlank() && displayTitle != target.stationName) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (target.artist.isNotBlank() && target.artist != displayTitle) {
                            Text(
                                text = target.artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!target.subtitle.isNullOrBlank()) {
                            Text(
                                text = target.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline
                )

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    TvQrCodeImage(
                        content = activeQrService.url,
                        modifier = Modifier.size(188.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(activeQrService.labelRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TvShareActionRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onFocused: (() -> Unit)? = null
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = false,
        showUnfocusedBorder = false,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surface,
        selectedColor = MaterialTheme.colorScheme.surface,
        focusedColor = MaterialTheme.colorScheme.surfaceVariant,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
        onFocused = onFocused,
        modifier = modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isFocused || highlighted) FontWeight.Bold else FontWeight.Normal,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun tryStartTvIntent(context: Context, intent: Intent): Boolean {
    return try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (t: Throwable) {
        Log.w(TV_SHARE_TAG, "Intent could not be handled: ${intent.action} / ${intent.data}", t)
        false
    }
}

private fun openTvTrackService(
    context: Context,
    @StringRes labelRes: Int,
    cleanQuery: String,
    fallbackUrl: String
): Boolean {
    return when (labelRes) {
        R.string.track_search_youtube -> {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
            if (tryStartTvIntent(context, viewIntent)) return true

            val ytTvSearch = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube.tv")
                putExtra(SearchManager.QUERY, cleanQuery)
            }
            tryStartTvIntent(context, ytTvSearch)
        }

        R.string.track_search_spotify -> {
            val spotifyQuery = cleanQuery.replace(Regex("""\s+[-–—]\s+"""), " ").trim()
            val encodedSpotify = Uri.encode(spotifyQuery)
            val spotifyUri = Uri.parse("spotify:search:$encodedSpotify")

            val tvSpotifyIntent = Intent(Intent.ACTION_VIEW, spotifyUri).apply {
                setPackage("com.spotify.tv.android")
            }
            if (tryStartTvIntent(context, tvSpotifyIntent)) return true

            val mobileSpotifyIntent = Intent(Intent.ACTION_VIEW, spotifyUri).apply {
                setPackage("com.spotify.music")
            }
            if (tryStartTvIntent(context, mobileSpotifyIntent)) return true

            if (tryStartTvIntent(context, Intent(Intent.ACTION_VIEW, spotifyUri))) return true

            tryStartTvIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/$encodedSpotify")))
        }

        else -> {
            tryStartTvIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)))
        }
    }
}

private fun openTvWebSearch(context: Context, cleanQuery: String, encodedQuery: String): Boolean {
    val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
        putExtra(SearchManager.QUERY, cleanQuery)
    }
    if (tryStartTvIntent(context, webSearchIntent)) return true
    return tryStartTvIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encodedQuery")))
}
