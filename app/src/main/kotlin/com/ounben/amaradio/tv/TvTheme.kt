package com.ounben.amaradio.tv

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.KeyCharacterMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.annotation.DrawableRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.AmaradioDarkColorScheme
import com.ounben.amaradio.ui.AmaradioLightColorScheme
import com.ounben.amaradio.ui.AmaradioTypography
import com.ounben.amaradio.ui.StationIcon
import com.ounben.amaradio.ui.disableAutofillContextMenu
import com.ounben.amaradio.ui.verticalScrollbar
import com.ounben.amaradio.utils.EmojiUtils
import com.ounben.amaradio.utils.LocaleUtils

// 10-foot TV safe-area overscan padding (5% TV safe margin)
val TvOverscanHorizontal: Dp = 44.dp
val TvOverscanVertical: Dp = 24.dp

/**
 * Disables Material3's translucent white focus/hover/press state-layer overlay on TV buttons
 * so every surface renders strictly with solid opaque AMARadio colors.
 */
private object TvNoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

private val TvShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(6.dp)
)

@Composable
fun AmaradioTvTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val useDarkTheme = when (Utils.getTheme(context)) {
        "dark" -> true
        "light" -> false
        else -> darkTheme
    }
    val baseScheme = if (useDarkTheme) AmaradioDarkColorScheme else AmaradioLightColorScheme
    val tvColorScheme = baseScheme.copy(
        primaryContainer = baseScheme.surfaceVariant,
        onPrimaryContainer = baseScheme.primary,
        tertiaryContainer = baseScheme.surfaceVariant,
        onTertiaryContainer = baseScheme.primary,
        errorContainer = baseScheme.error,
        onErrorContainer = baseScheme.onError
    )
    MaterialTheme(
        colorScheme = tvColorScheme,
        typography = AmaradioTypography,
        shapes = TvShapes
    ) {
        CompositionLocalProvider(LocalIndication provides TvNoIndication) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                content = content
            )
        }
    }
}

internal fun isTvConfirmKey(key: Key): Boolean =
    key == Key.DirectionCenter ||
        key == Key.Enter ||
        key == Key.NumPadEnter ||
        key == Key.ButtonA

/**
 * Shared D-Pad container with strict solid opaque AMARadio surfaces, crisp focus border,
 * zero translucent ripple/focus overlays, and long-press/menu-key context trigger.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvFocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(4.dp),
    unfocusedColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    selectedColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    focusedColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    focusedBorderColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedBorderColor: Color = MaterialTheme.colorScheme.primary,
    showUnfocusedBorder: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    contentAlignment: Alignment = Alignment.TopStart,
    onFocused: (() -> Unit)? = null,
    content: @Composable (isFocused: Boolean) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    var confirmKeyPressedOnSelf by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val backgroundColor = when {
        isFocused -> focusedColor
        selected -> selectedColor
        else -> unfocusedColor
    }
    val borderStroke = when {
        isFocused -> BorderStroke(2.5.dp, focusedBorderColor)
        selected -> BorderStroke(1.5.dp, selectedBorderColor)
        showUnfocusedBorder -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        else -> null
    }

    Surface(
        modifier = modifier
            .clip(shape)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (!state.isFocused) {
                    confirmKeyPressedOnSelf = false
                }
                if (state.isFocused) {
                    onFocused?.invoke()
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (!enabled) return@onPreviewKeyEvent false

                if (onLongClick != null &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.nativeKeyEvent.repeatCount == 0
                ) {
                    if (keyEvent.key == Key.Menu || keyEvent.key == Key.Info) {
                        onLongClick()
                        return@onPreviewKeyEvent true
                    }
                }

                // Prevent D-Pad long-press key repeats and the subsequent KeyUp release from
                // activating a newly focused button (e.g. inside a context dialog just opened by
                // onLongClick). Only accept clicks whose initial KeyDown (repeatCount == 0)
                // occurred on this surface.
                if (isTvConfirmKey(keyEvent.key) || keyEvent.key == Key.Spacebar) {
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                                confirmKeyPressedOnSelf = true
                                return@onPreviewKeyEvent false
                            } else {
                                return@onPreviewKeyEvent true
                            }
                        }
                        KeyEventType.KeyUp -> {
                            if (!confirmKeyPressedOnSelf) {
                                return@onPreviewKeyEvent true
                            }
                            confirmKeyPressedOnSelf = false
                            return@onPreviewKeyEvent false
                        }
                        else -> Unit
                    }
                }
                false
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        color = backgroundColor,
        border = borderStroke,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier.padding(contentPadding),
            contentAlignment = contentAlignment
        ) {
            content(isFocused)
        }
    }
}

@Composable
fun TvChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    accentDanger: Boolean = false
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = selected,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedBorderColor = if (accentDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
        modifier = modifier.defaultMinSize(minHeight = 42.dp)
    ) { _ ->
        val contentTint = when {
            accentDanger -> MaterialTheme.colorScheme.error
            selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = contentTint
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = contentTint
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TvActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true
) {
    TvFocusableSurface(
        onClick = onClick,
        enabled = enabled,
        selected = primary && enabled,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = if (!enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = if (!enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        selectedBorderColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
        modifier = modifier.defaultMinSize(minHeight = 44.dp)
    ) { _ ->
        val contentTint = when {
            !enabled -> MaterialTheme.colorScheme.outline
            danger -> MaterialTheme.colorScheme.error
            primary -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = contentTint
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = contentTint
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TvIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    danger: Boolean = false,
    size: Dp = 46.dp,
    iconSize: Dp = 22.dp
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = highlighted,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedBorderColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.size(size)
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = when {
                    danger -> MaterialTheme.colorScheme.error
                    highlighted -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
fun TvIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    danger: Boolean = false,
    size: Dp = 46.dp,
    iconSize: Dp = 22.dp
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = highlighted,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedBorderColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.size(size)
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = when {
                    danger -> MaterialTheme.colorScheme.error
                    highlighted -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

/**
 * 10-foot station row with explicit focus ring, playing indicator, metadata,
 * Long-Press / Menu-key context menu trigger AND a dedicated focusable Options button
 * so every context action is reachable on any TV remote.
 */
@Composable
fun TvStationRow(
    station: DataRadioStation,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onOptionsClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingModifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val flagEmoji = remember(station.CountryCode) { EmojiUtils.getFlagEmoji(station.CountryCode) ?: "" }
    val details = remember(station.ClickCount, station.Votes, station.Language, station.Bitrate, station.Codec) {
        station.getShortDetails(context)
    }
    val detailsLine = if (flagEmoji.isNotEmpty()) "$flagEmoji $details" else details

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvFocusableSurface(
                onClick = onClick,
                onLongClick = onOptionsClick,
                selected = false,
                showUnfocusedBorder = false,
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.background,
                selectedColor = MaterialTheme.colorScheme.background,
                focusedColor = MaterialTheme.colorScheme.background,
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
                modifier = leadingModifier.weight(1f)
            ) { _ ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StationIcon(
                        stationName = station.Name,
                        stationUuid = station.StationUuid,
                        iconUrl = station.IconUrl,
                        modifier = Modifier.size(52.dp),
                        cornerRadius = 4.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = station.Name.ifBlank { station.StreamUrl },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = detailsLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (station.TagsAll.isNotEmpty()) {
                            Text(
                                text = station.TagsAll,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.accessibility_favorite_selected
                            else R.string.accessibility_favorite_not_selected
                        ),
                        modifier = Modifier.size(22.dp),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            TvFocusableSurface(
                onClick = onOptionsClick,
                selected = false,
                showUnfocusedBorder = false,
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.background,
                selectedColor = MaterialTheme.colorScheme.background,
                focusedColor = MaterialTheme.colorScheme.background,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(44.dp)
            ) { _ ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.accessibility_station_options),
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

/**
 * Compact 10-foot toggle button for quickly switching station screens between Grid and List view.
 */
@Composable
fun TvStationViewToggleButton(
    isGridView: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableSurface(
        onClick = onToggle,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
        modifier = modifier.defaultMinSize(minHeight = 36.dp)
    ) { isFocused ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(if (isGridView) R.string.action_list_view else R.string.action_grid_view),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/**
 * 10-foot station grid card with solid opaque AMARadio surfaces, crisp white focus border,
 * amber active playback accent, favorite star badge, and Long-Press / Menu-key options trigger.
 */
@Composable
fun TvStationGridCard(
    station: DataRadioStation,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onOptionsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val flagEmoji = remember(station.CountryCode) { EmojiUtils.getFlagEmoji(station.CountryCode) ?: "" }
    val tagsText = remember(station.TagsAll) {
        station.TagsAll
            .replace('\n', ' ')
            .replace('\r', ' ')
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
    }
    val metaLine = remember(flagEmoji, tagsText, station.CountryCode) {
        when {
            flagEmoji.isNotEmpty() && tagsText.isNotEmpty() -> "$flagEmoji $tagsText"
            tagsText.isNotEmpty() -> tagsText
            flagEmoji.isNotEmpty() -> flagEmoji
            else -> station.CountryCode.trim()
        }
    }

    TvFocusableSurface(
        onClick = onClick,
        onLongClick = onOptionsClick,
        selected = isPlaying,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = modifier.fillMaxWidth()
    ) { _ ->
        Box(modifier = Modifier.fillMaxWidth()) {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = stringResource(R.string.accessibility_favorite_selected),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                StationIcon(
                    stationName = station.Name,
                    stationUuid = station.StationUuid,
                    iconUrl = station.IconUrl,
                    modifier = Modifier
                        .size(76.dp)
                        .align(Alignment.CenterHorizontally),
                    cornerRadius = 4.dp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = station.Name.ifBlank { station.StreamUrl },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine.ifBlank { " " },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    minLines = 1,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Shared 10-foot station container supporting both Grid View (default on TV) and List View
 * with deterministic D-Pad rail exit (column 0 in Grid, every row in List) and focus restoration.
 */
@Composable
fun TvStationCollection(
    stations: List<DataRadioStation>,
    isGridView: Boolean,
    playingStationUuid: String?,
    favoriteIds: Set<String>,
    listState: LazyListState,
    gridState: LazyGridState,
    railFocusRequester: FocusRequester,
    onStationClick: (DataRadioStation) -> Unit,
    onStationOptions: (DataRadioStation) -> Unit,
    modifier: Modifier = Modifier,
    firstStationFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null
) {
    val scrollbarThumbColor = MaterialTheme.colorScheme.primary
    val scrollbarTrackColor = MaterialTheme.colorScheme.surfaceVariant

    if (isGridView) {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val gridColumns = maxOf(3, ((maxWidth - 12.dp) / 150.dp).toInt())
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 2.dp, end = 12.dp, bottom = 12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScrollbar(
                        state = gridState,
                        color = scrollbarThumbColor,
                        trackColor = scrollbarTrackColor,
                        width = 5.dp,
                        endMargin = 2.dp,
                        minThumbHeight = 32.dp
                    )
                    .focusRestorer()
            ) {
                gridItemsIndexed(
                    items = stations,
                    key = { index, s -> "${s.StationUuid}_$index" }
                ) { index, station ->
                    val isFirstColumn = index % gridColumns == 0
                    val isFirstRow = index < gridColumns
                    val cardModifier = Modifier
                        .then(
                            if (index == 0 && firstStationFocusRequester != null) {
                                Modifier.focusRequester(firstStationFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .then(
                            if (isFirstColumn || (isFirstRow && upFocusRequester != null)) {
                                Modifier.focusProperties {
                                    if (isFirstColumn) start = railFocusRequester
                                    if (isFirstRow && upFocusRequester != null) up = upFocusRequester
                                }
                            } else {
                                Modifier
                            }
                        )
                    TvStationGridCard(
                        station = station,
                        isPlaying = playingStationUuid == station.StationUuid,
                        isFavorite = favoriteIds.contains(station.StationUuid),
                        onClick = { onStationClick(station) },
                        onOptionsClick = { onStationOptions(station) },
                        modifier = cardModifier
                    )
                }
            }
        }
    } else {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(end = 12.dp, bottom = 12.dp),
            modifier = modifier
                .fillMaxSize()
                .verticalScrollbar(
                    state = listState,
                    color = scrollbarThumbColor,
                    trackColor = scrollbarTrackColor,
                    width = 5.dp,
                    endMargin = 2.dp,
                    minThumbHeight = 32.dp
                )
                .focusRestorer()
        ) {
            itemsIndexed(
                items = stations,
                key = { index, s -> "${s.StationUuid}_$index" }
            ) { index, station ->
                TvStationRow(
                    station = station,
                    isPlaying = playingStationUuid == station.StationUuid,
                    isFavorite = favoriteIds.contains(station.StationUuid),
                    onClick = { onStationClick(station) },
                    onOptionsClick = { onStationOptions(station) },
                    leadingModifier = Modifier
                        .then(
                            if (index == 0 && firstStationFocusRequester != null) {
                                Modifier.focusRequester(firstStationFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusProperties {
                            start = railFocusRequester
                            if (index == 0 && upFocusRequester != null) up = upFocusRequester
                        }
                )
            }
        }
    }
}

/**
 * Allows typing directly from a hardware/emulator keyboard on a focused click-to-edit field.
 */
fun Modifier.tvDirectTypingInterceptor(
    currentText: String,
    onTextChange: (String) -> Unit,
    onStartEditing: () -> Unit
): Modifier = this.onPreviewKeyEvent { keyEvent ->
    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    if (keyEvent.isCtrlPressed || keyEvent.isAltPressed || keyEvent.isMetaPressed) {
        return@onPreviewKeyEvent false
    }
    when (keyEvent.key) {
        Key.Backspace -> {
            if (currentText.isNotEmpty()) {
                onTextChange(currentText.dropLast(1))
            }
            onStartEditing()
            true
        }
        else -> {
            val unicodeChar = keyEvent.nativeKeyEvent.unicodeChar
            val isPrintable = unicodeChar > ' '.code &&
                !Character.isISOControl(unicodeChar) &&
                (unicodeChar and KeyCharacterMap.COMBINING_ACCENT) == 0
            if (isPrintable) {
                onTextChange(currentText + unicodeChar.toChar())
                onStartEditing()
                true
            } else {
                false
            }
        }
    }
}

/**
 * 10-foot D-Pad search/text input bar:
 * - Browsing across it with D-Pad does NOT pop up the TV IME keyboard.
 * - Pressing OK/Center enters edit mode and opens the TV soft keyboard.
 * - Typing directly on a hardware/emulator keyboard starts editing immediately with cursor at end.
 * - Optional Voice Input button using Android TV RecognizerIntent (auto-hidden if unavailable).
 */
@Composable
fun TvDirectInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    startFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Search,
    showVoiceButton: Boolean = false,
    onSubmit: () -> Unit = {},
    onMoveDown: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var isEditing by remember { mutableStateOf(false) }
    var hadEditFocus by remember { mutableStateOf(false) }
    var restoreIdleFocus by remember { mutableStateOf(false) }
    val editFocusRequester = remember { FocusRequester() }

    val voiceIntent = remember(placeholder) {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, placeholder)
        }
    }
    val hasVoiceRecognizer = remember(context, showVoiceButton) {
        showVoiceButton && try {
            voiceIntent.resolveActivity(context.packageManager) != null
        } catch (_: Throwable) {
            false
        }
    }
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                onValueChange(spoken)
                onSubmit()
            }
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            hadEditFocus = false
            val focused = runCatching { editFocusRequester.requestFocus() }.isSuccess
            if (!focused) {
                withFrameNanos { }
                runCatching { editFocusRequester.requestFocus() }
            }
            keyboardController?.show()
        } else if (restoreIdleFocus) {
            restoreIdleFocus = false
            hadEditFocus = false
            val focused = runCatching { focusRequester.requestFocus() }.isSuccess
            if (!focused) {
                withFrameNanos { }
                runCatching { focusRequester.requestFocus() }
            }
        }
    }

    if (isEditing) {
        BackHandler {
            keyboardController?.hide()
            restoreIdleFocus = true
            isEditing = false
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!isEditing) {
            TvFocusableSurface(
                onClick = { isEditing = true },
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .focusRequester(focusRequester)
                    .then(
                        if (startFocusRequester != null || downFocusRequester != null) {
                            Modifier.focusProperties {
                                if (startFocusRequester != null) start = startFocusRequester
                                if (downFocusRequester != null) down = downFocusRequester
                            }
                        } else {
                            Modifier
                        }
                    )
                    .tvDirectTypingInterceptor(
                        currentText = value,
                        onTextChange = onValueChange,
                        onStartEditing = { isEditing = true }
                    )
            ) { _ ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = if (value.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = value.ifEmpty { placeholder },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            var tfvState by remember {
                mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
            }
            val tfv = if (tfvState.text == value) tfvState else TextFieldValue(text = value, selection = TextRange(value.length))
            SideEffect {
                if (tfvState != tfv) tfvState = tfv
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(4.dp))
                    .border(2.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                    .pointerInput(Unit) {
                        detectTapGestures {
                            runCatching { editFocusRequester.requestFocus() }
                            keyboardController?.show()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    BasicTextField(
                        value = tfv,
                        onValueChange = { updated ->
                            tfvState = updated
                            if (updated.text != value) onValueChange(updated.text)
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(
                            hintLocales = LocaleUtils.getLatinHintLocales(),
                            imeAction = imeAction
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                restoreIdleFocus = false
                                isEditing = false
                                onSubmit()
                            },
                            onDone = {
                                keyboardController?.hide()
                                restoreIdleFocus = true
                                isEditing = false
                                onSubmit()
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .disableAutofillContextMenu()
                            .focusRequester(editFocusRequester)
                            .onFocusChanged { state ->
                                if (state.hasFocus) {
                                    hadEditFocus = true
                                } else if (hadEditFocus) {
                                    hadEditFocus = false
                                    restoreIdleFocus = false
                                    isEditing = false
                                }
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (keyEvent.key) {
                                    Key.Escape -> {
                                        keyboardController?.hide()
                                        restoreIdleFocus = true
                                        isEditing = false
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        keyboardController?.hide()
                                        restoreIdleFocus = false
                                        isEditing = false
                                        if (onMoveDown != null) onMoveDown()
                                        else focusManager.moveFocus(FocusDirection.Down)
                                        true
                                    }
                                    else -> false
                                }
                            },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (value.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
            }
        }

        if (value.isNotEmpty()) {
            TvIconButton(
                icon = Icons.Default.Clear,
                contentDescription = stringResource(R.string.accessibility_clear_text),
                onClick = { onValueChange("") },
                size = 48.dp,
                modifier = if (downFocusRequester != null) {
                    Modifier.focusProperties { down = downFocusRequester }
                } else {
                    Modifier
                }
            )
        }

        if (hasVoiceRecognizer) {
            TvIconButton(
                icon = Icons.Default.Mic,
                contentDescription = stringResource(R.string.action_search),
                onClick = {
                    runCatching { voiceLauncher.launch(voiceIntent) }
                },
                highlighted = false,
                size = 48.dp,
                modifier = if (downFocusRequester != null) {
                    Modifier.focusProperties { down = downFocusRequester }
                } else {
                    Modifier
                }
            )
        }
    }
}
