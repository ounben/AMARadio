package com.ounben.amaradio.ui

import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.ui.Modifier

private val ExcludeAutofillContextMenuFilter: (TextContextMenuComponent) -> Boolean = { component ->
    component.key != TextContextMenuKeys.AutofillKey
}

/**
 * Workaround for a Compose Foundation <= 1.13.x bug (b/481087608, fixed in 1.14.0-alpha02):
 * tapping "Autofill" in the floating text toolbar as a text field detaches throws
 * `IllegalStateException: LayoutNode should be attached to an owner`.
 *
 * Safe to remove once Compose Foundation >= 1.14.0 stable is adopted.
 */
fun Modifier.disableAutofillContextMenu(): Modifier =
    filterTextContextMenuComponents(ExcludeAutofillContextMenuFilter)
