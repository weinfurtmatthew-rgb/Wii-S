package app.wiis.launcher.home

import androidx.compose.foundation.layout.ColumnScope
import app.wiis.launcher.ui.WholeCardsColumn
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import app.wiis.launcher.settings.instantItem
import app.wiis.launcher.settings.instantViewport
import app.wiis.launcher.settings.rememberInstantViewport
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisTile
import app.wiis.emulator.EmulatorChoice
import app.wiis.launcher.ui.ActionTile
import app.wiis.launcher.ui.AppIcon
import app.wiis.system.AppEntry

/**
 * A picker over the dimmed screen, drawn as the other popups are (raised glass). B, Back, Cancel and a tap outside it
 * close it; focus stays inside.
 */
@Composable
private fun PickerPopup(title: String, width: Dp, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalWiis.current
    // Nothing behind it takes a touch.
    Box(Modifier.fillMaxSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } }) {
        PopupLayer(onDismiss, width, Modifier.padding(vertical = 12.dp).pointerInput(Unit) { detectTapGestures { } }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    title,
                    style = style.heading.copy(fontSize = style.tileTitle.fontSize * 1.2f, color = style.glassText),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                content()
                ActionTile("Cancel", onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(end = 6.dp))
            }
        }
    }
}

/** Room inside a list for a focused item's ring, growth and lift. */
private val RING_ROOM = 14.dp

/** Y on a game: which emulator to play it with. */
@Composable
fun EmulatorPickerDialog(picker: EmulatorPicker, onPick: (EmulatorChoice) -> Unit, onDismiss: () -> Unit) {
    val style = LocalWiis.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    PickerPopup("Play ${picker.game.title} with…", 420.dp, onDismiss) {
        // Whole rows only; arrows mark what is hidden.
        WholeCardsColumn(Modifier.weight(1f, fill = false), spacing = 10.dp, padding = RING_ROOM, arrows = style.glassTextMuted) {
            picker.options.forEachIndexed { i, opt ->
                ActionTile(
                    label = if (opt.installed) opt.name else "${opt.name} (not installed)",
                    onClick = { onPick(opt.choice) },
                    modifier = Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                )
            }
        }
    }
}

/** Y on a dock app: pick the app for that spot. Focus starts on the app already there. */
@Composable
fun DockPickerDialog(picker: DockPicker, current: AppEntry?, onPick: (AppEntry) -> Unit, onDismiss: () -> Unit) {
    val style = LocalWiis.current
    val start = remember { FocusRequester() }
    val startKey = current?.key ?: picker.options.firstOrNull()?.key
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { start.requestFocus() } }
    PickerPopup("App for this spot", 520.dp, onDismiss) {
        val gridState = rememberLazyGridState()
        val viewport = rememberInstantViewport()
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(112.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            // Room inside for a focused app's ring.
            contentPadding = PaddingValues(RING_ROOM),
            modifier = Modifier.weight(1f, fill = false).heightIn(max = 260.dp + RING_ROOM * 2).instantViewport(viewport),
        ) {
            items(picker.options, key = { it.key }) { app ->
                WiisTile(
                    onClick = { onPick(app) },
                    fill = if (style.glassIsDark) style.plainFill else style.tile,
                    fillFocused = if (style.glassIsDark) style.plainFillFocused else style.tileFocused,
                    elevated = false,
                    modifier = Modifier.instantItem(viewport, gridState).then(if (app.key == startKey) Modifier.focusRequester(start) else Modifier),
                ) {
                    Column(Modifier.padding(10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        AppIcon(app, 44)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            app.label,
                            style = style.label.copy(color = if (style.glassIsDark) style.glassText else style.text),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
