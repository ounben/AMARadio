package com.ounben.amaradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Adds a high-contrast [AmaradioAmber] keyboard focus ring (`2.dp`), subtle mouse hover
 * highlight, and a pointer hand cursor for external keyboard, mouse, and trackpad users
 * (Google Play Adaptive App Quality Guidelines Tier 2).
 */
@Composable
fun Modifier.amaradioFocusHover(
    shape: Shape = RoundedCornerShape(8.dp),
    focusBorderWidth: Dp = 2.dp,
    showHandCursor: Boolean = true,
    hoverHighlight: Boolean = true,
): Modifier {
    val hoverInteractionSource = remember { MutableInteractionSource() }
    val isHovered by hoverInteractionSource.collectIsHoveredAsState()
    var isFocused by remember { mutableStateOf(false) }

    return this
        .onFocusChanged { isFocused = it.isFocused }
        .hoverable(interactionSource = hoverInteractionSource)
        .then(if (showHandCursor) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .then(
            when {
                isFocused -> Modifier.border(focusBorderWidth, AmaradioAmber, shape)
                isHovered && hoverHighlight -> Modifier
                    .background(AmaradioAmber.copy(alpha = 0.08f), shape)
                    .border(1.dp, AmaradioAmber.copy(alpha = 0.45f), shape)
                else -> Modifier
            }
        )
}

/**
 * Wraps an interactive control (such as an IconButton) in a Material 3 [TooltipBox] with a
 * high-contrast [PlainTooltip] shown on mouse hover, keyboard focus, or long-press.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmaradioTooltip(
    text: String,
    modifier: Modifier = Modifier,
    above: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (text.isBlank()) {
        content()
        return
    }
    val position = if (above) TooltipAnchorPosition.Above else TooltipAnchorPosition.Below
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(position),
        tooltip = {
            PlainTooltip(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 2.dp,
            ) {
                Text(text = text)
            }
        },
        state = rememberTooltipState(),
        modifier = modifier,
        content = content,
    )
}

/**
 * Detects secondary mouse button presses (right-click) and reports the pointer [Offset]
 * in local composable coordinates so a contextual [androidx.compose.material3.DropdownMenu]
 * can be anchored directly at the cursor position.
 */
fun Modifier.onSecondaryClick(
    enabled: Boolean = true,
    onSecondaryClick: (Offset) -> Unit,
): Modifier {
    if (!enabled) return this
    return this.pointerInput(onSecondaryClick) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    val change = event.changes.firstOrNull()
                    if (change != null && !change.isConsumed) {
                        change.consume()
                        onSecondaryClick(change.position)
                    }
                }
            }
        }
    }
}
