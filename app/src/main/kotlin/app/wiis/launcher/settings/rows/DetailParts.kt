package app.wiis.launcher.settings.rows

import app.wiis.launcher.settings.instantWhenOff
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.ILLUSTRATIONS
import app.wiis.designsystem.Illustration
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.glassBox
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.cardAccent
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.controls.SettingChips
import app.wiis.launcher.settings.controls.SettingChoiceRow
import app.wiis.launcher.settings.controls.rowValue

/** Gaps for a detail pane: the controller's on top, a little smaller for fingers below. */
internal object DetailSizes {
    @Composable fun gap(): Dp = if (LocalTouchScreen.current) 8.dp else 10.dp
}

/** Counts up each time the row list takes focus; a [DetailPane] under it then scrolls to its top at once. */
val LocalPaneTop = compositionLocalOf { 0 }

/**
 * A row's detail: [lead] (the one big value that says how things are: "76%", the network's name)
 * and, only when it says something the row's name does not, one or two lines of [explanation], with
 * the row's drawing at the top right (in the card's colour); then [content] (facts and controls,
 * full width). No heading: the row on the left already names it. Scrolls when it is taller than
 * the pane; focus moving down brings each control into view.
 */
@Composable
fun DetailPane(
    explanation: String?,
    art: String?,
    modifier: Modifier = Modifier,
    lead: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalWiis.current
    val touch = LocalTouchScreen.current
    val pad = if (touch) 14.dp else 20.dp
    val scroll = rememberScrollState()
    // The row beside the pane took focus again: the pane is back at its top, so going in lands on its first control.
    val top = LocalPaneTop.current
    LaunchedEffect(top) { if (top > 0) scroll.scrollTo(0) }
    Box(modifier.glassBox(style, RoundedCornerShape(if (touch) 20.dp else 24.dp)).clip(RoundedCornerShape(if (touch) 20.dp else 24.dp))) {
        Column(
            // Taller than the pane: it scrolls (a finger below, focus moving down on top) and fades out at the bottom.
            // Less above and below than beside on top: the page gave its height to the header's gap and the hint pill.
            Modifier.fillMaxSize().scrollFade(scroll).verticalScroll(scroll).instantWhenOff(scroll).padding(horizontal = pad, vertical = if (touch) pad else 12.dp),
            verticalArrangement = Arrangement.spacedBy(DetailSizes.gap()),
        ) {
            // The drawing only shows once it has been drawn (missing ones would all look alike).
            val showArt = art != null && art in ILLUSTRATIONS && !touch
            val hasText = lead != null || !explanation.isNullOrEmpty()
            if (hasText || showArt) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lead?.invoke(this)
                        if (!explanation.isNullOrEmpty()) Text(explanation, style = muted(13))
                    }
                    if (showArt && art != null) {
                        Spacer(Modifier.width(12.dp))
                        // The battery has its bolt only while charging.
                        val power by LocalSettingsHost.current.controls.power.collectAsStateWithLifecycle()
                        Illustration(chargingArt(art, power.charging), Modifier.size(96.dp, 72.dp), cardAccent(), style.glassText)
                    }
                }
            }
            content()
        }
    }
}

/** The one big value a status pane leads with ("76%", a network's name), its small caption beside it (under it when both don't fit on one line) and an optional [leading] mark (signal bars). */
@Composable
fun BigValue(value: String, caption: String? = null, leading: (@Composable () -> Unit)? = null) {
    // A name is never cut with "…": a long one gets a smaller size, may wrap to two lines, and the caption drops under it.
    val long = value.length > 14
    // A long name steps down, then wraps as many lines as it needs: nothing is cut.
    val size = if (long) 22f else if (LocalTouchScreen.current) 26f else 32f
    val valueRow: @Composable () -> Unit = {
        Row(verticalAlignment = if (long) Alignment.CenterVertically else Alignment.Bottom) {
            if (leading != null) { Box(Modifier.padding(bottom = 4.dp)) { leading() }; Spacer(Modifier.width(12.dp)) }
            Text(value, style = strong(1, FontWeight.Bold).copy(fontSize = size.sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph), modifier = Modifier.weight(1f, fill = long))
        }
    }
    if (caption == null) valueRow()
    else BesideOrUnder(beside = !long, value = valueRow) { Text(caption, style = muted(14)) }
}

/** [caption] at the foot of [value]'s line when [beside] and both fit whole on one line, else under it. */
@Composable
private fun BesideOrUnder(beside: Boolean, value: @Composable () -> Unit, caption: @Composable () -> Unit) {
    Layout(contents = listOf(value, caption)) { (values, captions), constraints ->
        val gap = 10.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val v = values.first()
        val c = captions.first()
        val fits = beside && v.maxIntrinsicWidth(Constraints.Infinity) + gap + c.maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
        val placedValue = v.measure(loose)
        val placedCaption = c.measure(loose)
        if (fits) {
            val width = placedValue.width + gap + placedCaption.width
            layout(width.coerceAtLeast(constraints.minWidth), placedValue.height) {
                placedValue.placeRelative(0, 0)
                placedCaption.placeRelative(placedValue.width + gap, placedValue.height - placedCaption.height - 5.dp.roundToPx())
            }
        } else {
            val under = 2.dp.roundToPx()
            layout(maxOf(placedValue.width, placedCaption.width, constraints.minWidth), placedValue.height + under + placedCaption.height) {
                placedValue.placeRelative(0, 0)
                placedCaption.placeRelative(0, placedValue.height + under)
            }
        }
    }
}

@Composable
internal fun muted(size: Int): TextStyle {
    val style = LocalWiis.current
    return TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = size.sp, color = style.glassTextMuted)
}

@Composable
internal fun strong(size: Int, weight: FontWeight = FontWeight.SemiBold): TextStyle {
    val style = LocalWiis.current
    return TextStyle(fontFamily = style.fonts.body, fontWeight = weight, fontSize = size.sp, color = style.glassText)
}

/** A muted line in a detail pane (how something works, what Android allows). */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) = Text(text, style = muted(13), modifier = modifier)

/** A small heading inside a detail pane ("Paired devices"). */
@Composable
fun SubHeading(text: String) = Text(text, style = strong(13), modifier = Modifier.padding(top = 4.dp))

/** The last thing that happened in [rowId] ("Connected as …"), when there is one. */
@Composable
fun RowMessage(rowId: String) {
    val host = LocalSettingsHost.current
    val messages by host.session.messages.collectAsStateWithLifecycle()
    // While a scan runs, Games folder says so in its lead.
    messages[rowId]?.takeIf { it != HomeViewModel.LOOKING_MESSAGE }?.let { Text(it, style = strong(13, FontWeight.Medium)) }
}

/**
 * A choice: on top a row showing the current option (A opens the popup); on the bottom screen up
 * to four options as chips, more as a row that opens the list.
 */
@Composable
fun ChoiceControl(id: String, label: String, modifier: Modifier = Modifier) {
    val host = LocalSettingsHost.current
    val choice = rememberChoice(id) ?: return
    val current = choice.options.firstOrNull { it.id == choice.current }
    if (LocalTouchScreen.current && choice.options.size <= 4) {
        // Chips only while every label fits its chip; otherwise the row that opens the list sheet.
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val style = LocalWiis.current
        val chipText = rowValue(style).copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val n = choice.options.size
            val chipWidth = (maxWidth - 8.dp * (n - 1)) / n - 20.dp
            val fits = choice.options.all { o ->
                with(density) { measurer.measure(o.short, chipText, maxLines = 1).size.width.toDp() } <= chipWidth
            }
            if (fits) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label, style = strong(13, FontWeight.Medium))
                    SettingChips(choice.options.map { it.id to it.short }, choice.current, onPick = { choice.pick(it) }, Modifier.fillMaxWidth())
                }
            } else {
                SettingChoiceRow(label, current?.title ?: "", onClick = { host.popup(SettingsPopup.Choice(id, choice.current)) })
            }
        }
    } else {
        SettingChoiceRow(label, current?.title ?: "", onClick = { host.popup(SettingsPopup.Choice(id, choice.current)) }, modifier = modifier)
    }
}

/** A bar filled to [fraction] (battery, storage), in the glass text colour. */
@Composable
fun LevelBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 10.dp) {
    val style = LocalWiis.current
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(style.glassText.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).clip(RoundedCornerShape(height / 2)).background(style.glassText))
    }
}
