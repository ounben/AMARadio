package com.ounben.amaradio.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

private const val SLIDER_LOG_TAG = "ama_slider"

/**
 * Thin wrapper around Material 3 [Slider] using AMARadio's color scheme,
 * a generous touch-safe thumb footprint inside the slider bounds,
 * D-Pad Left/Right stepping with a visible focus outline for TV/keyboard users, and
 * drag-safe state handling.
 */
@Composable
fun AmaradioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    onDragStateChanged: ((Boolean) -> Unit)? = null,
    debugTag: String = "slider",
) {
    val safeRange = if (valueRange.endInclusive >= valueRange.start) {
        valueRange
    } else {
        valueRange.start..valueRange.start
    }
    val safeSteps = steps.coerceAtLeast(0)

    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    var dragValue by remember { mutableFloatStateOf(value.coerceIn(safeRange.start, safeRange.endInclusive)) }
    var lastBoundsLog by remember { mutableStateOf("") }

    LaunchedEffect(value, isDragged) {
        if (!isDragged) {
            dragValue = value.coerceIn(safeRange.start, safeRange.endInclusive)
        }
    }

    val currentOnDragStateChanged by rememberUpdatedState(onDragStateChanged)
    LaunchedEffect(isDragged) {
        currentOnDragStateChanged?.invoke(isDragged)
    }

    LaunchedEffect(isDragged, isPressed) {
        Log.d(
            SLIDER_LOG_TAG,
            "[$debugTag] interaction pressed=$isPressed dragged=$isDragged value=$dragValue range=$safeRange"
        )
    }

    val displayValue = (if (isDragged) dragValue else value)
        .coerceIn(safeRange.start, safeRange.endInclusive)

    val sliderState = remember(safeSteps, safeRange) {
        SliderState(
            value = displayValue,
            steps = safeSteps,
            trackRange = safeRange
        )
    }
    sliderState.value = displayValue

    val sliderColors = SliderDefaults.colors(
        thumbColor = AmaradioAmber,
        activeTrackColor = AmaradioAmber,
        inactiveTrackColor = MaterialTheme.colorScheme.outline
    )

    val keyStepDelta = remember(safeRange, safeSteps) {
        val span = safeRange.endInclusive - safeRange.start
        if (span <= 0f) 0f
        else if (safeSteps > 0) span / (safeSteps + 1)
        else span / 20f
    }

    Slider(
        state = sliderState,
        onValueChange = { newValue ->
            dragValue = newValue
            Log.d(SLIDER_LOG_TAG, "[$debugTag] onValueChange=$newValue (isDragged=$isDragged)")
            onValueChange(newValue)
        },
        onValueChangeFinished = {
            Log.d(SLIDER_LOG_TAG, "[$debugTag] onValueChangeFinished value=$dragValue")
            onValueChangeFinished?.invoke()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        colors = sliderColors,
        thumb = {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 4.dp, height = 22.dp)
                        .background(
                            color = if (enabled) AmaradioAmber else sliderColors.disabledThumbColor,
                            shape = RoundedCornerShape(2.dp)
                        )
                )
            }
        },
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                modifier = Modifier.height(4.dp),
                enabled = enabled,
                colors = sliderColors,
                drawStopIndicator = null,
                drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isFocused) {
                    Modifier
                        .border(2.dp, AmaradioAmber, RoundedCornerShape(8.dp))
                        .padding(horizontal = 4.dp)
                } else {
                    Modifier
                }
            )
            .onPreviewKeyEvent { keyEvent ->
                if (!enabled || keyStepDelta <= 0f || keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                val direction = when (keyEvent.key) {
                    Key.DirectionLeft, Key.Minus -> -1f
                    Key.DirectionRight, Key.Plus, Key.Equals -> 1f
                    else -> 0f
                }
                if (direction == 0f) return@onPreviewKeyEvent false
                val stepped = (displayValue + direction * keyStepDelta)
                    .coerceIn(safeRange.start, safeRange.endInclusive)
                if (stepped != displayValue) {
                    dragValue = stepped
                    onValueChange(stepped)
                    onValueChangeFinished?.invoke()
                }
                true
            }
            .systemGestureExclusion()
            .onGloballyPositioned { coords ->
                val rect = coords.boundsInWindow()
                val summary = "bounds=[${rect.left.toInt()}..${rect.right.toInt()}, ${rect.top.toInt()}..${rect.bottom.toInt()}] size=${coords.size.width}x${coords.size.height}"
                if (summary != lastBoundsLog) {
                    lastBoundsLog = summary
                    Log.d(SLIDER_LOG_TAG, "[$debugTag] layout $summary range=$safeRange steps=$safeSteps")
                }
            }
    )
}
