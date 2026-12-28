package app.wiis.launcher.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * Which of Home's items has focus, so that a popup can give focus back to exactly that one. Compose's own
 * saved child cannot tell apart two items of one list.
 */
internal class FocusMemory {
    var last: FocusRequester? = null
}

internal val LocalFocusMemory = staticCompositionLocalOf<FocusMemory?> { null }

/** True while Settings is over Home: see [focusTarget]. */
internal val LocalUnderSettings = compositionLocalOf { false }

/** Notes this item in [LocalFocusMemory] while focus is in it. Goes before the item's focusable. */
@Composable
internal fun Modifier.remembersFocus(requester: FocusRequester = remember { FocusRequester() }): Modifier {
    val memory = LocalFocusMemory.current
    return focusRequester(requester).onFocusChanged {
        if (it.hasFocus) memory?.last = requester
        else if (memory?.last === requester) memory.last = null
    }
}

/** A group of items that focus does not come into while [blocked] says a popup is over them. */
internal fun Modifier.blockedUnder(blocked: () -> Boolean): Modifier =
    focusProperties { onEnter = { if (blocked()) cancelFocusChange() } }
