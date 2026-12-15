package app.wiis.launcher.settings.controls

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.wiis.designsystem.LocalWiis
import app.wiis.launcher.ui.ActionTile

/** True on the bottom screen: controls are drawn for fingers (bigger, dragged, no focus ring). */
val LocalTouchScreen = staticCompositionLocalOf { false }

/*
 * The controls Settings, the quick panel and the bottom screen share (docs/SETTINGS.md,
 * "Controls"). Each works with the controller on top (focus, A, Left/Right) and with touch on
 * the bottom screen (LocalTouchScreen).
 *
 * STUBS with the final signatures; the quick-settings work draws them properly.
 */

/** A row with a label and an On/Off switch. A or a tap flips it. */
@Composable
fun SettingSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    ActionTile("$label: ${if (on) "On" else "Off"}", onClick = { if (enabled) onChange(!on) }, modifier = modifier.fillMaxWidth(), emphasized = on)

/** A slider 0..1 with [valueText]; Left/Right move it by [step] (held: repeats), or drag it. */
@Composable
fun SettingSlider(label: String, value: Float, onChange: (Float) -> Unit, valueText: String, modifier: Modifier = Modifier, enabled: Boolean = true, step: Float = 0.05f) =
    ActionTile("$label: $valueText", onClick = { if (enabled) onChange((value + step).coerceAtMost(1f)) }, modifier = modifier.fillMaxWidth())

/** A full-width button; [primary] is the page's main action; [handsOff] adds the "opens Android" arrow. */
@Composable
fun SettingButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, handsOff: Boolean = false, enabled: Boolean = true) =
    ActionTile(if (handsOff) "$label ↗" else label, onClick = { if (enabled) onClick() }, modifier = modifier.fillMaxWidth(), emphasized = primary)

/** A choice showing its current [value] and a chevron; A opens the choice popup. */
@Composable
fun SettingChoiceRow(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    ActionTile("$label: $value ›", onClick = onClick, modifier = modifier.fillMaxWidth())

/** Up to 4 options inline (touch): (id, label) pairs, [selected] filled. */
@Composable
fun SettingChips(options: List<Pair<String, String>>, selected: String?, onPick: (String) -> Unit, modifier: Modifier = Modifier) =
    Row(modifier) { options.forEach { (id, label) -> ActionTile(label, onClick = { onPick(id) }, emphasized = id == selected) } }

/** A label and a value on one line (status facts in a detail pane). */
@Composable
fun SettingFact(label: String, value: String, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    Text("$label  $value", style = style.body, modifier = modifier)
}
