package app.wiis.launcher.settings.rows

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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.ILLUSTRATIONS
import app.wiis.designsystem.Illustration
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.cardAccent
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.controls.SettingChips
import app.wiis.launcher.settings.controls.SettingChoiceRow
import app.wiis.launcher.settings.controls.rowValue

/** Text sizes and gaps for a detail pane: the controller's on top, a little smaller for fingers below. */
internal object DetailSizes {
    @Composable fun title() = if (LocalTouchScreen.current) 16.sp else 18.sp
    @Composable fun gap(): Dp = if (LocalTouchScreen.current) 8.dp else 10.dp
}

/**
 * A row's detail: its drawing at the top right (when there is one), the title, one or two lines of
 * explanation, then [content] (facts and controls, full width). Scrolls when it is taller than
 * the pane; focus moving down brings each control into view.
 */
@Composable
fun DetailPane(title: String, explanation: String?, art: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalWiis.current
    val touch = LocalTouchScreen.current
    val pad = if (touch) 14.dp else 20.dp
    val scroll = rememberScrollState()
    Box(modifier.glassBox(style, RoundedCornerShape(if (touch) 20.dp else 24.dp)).clip(RoundedCornerShape(if (touch) 20.dp else 24.dp))) {
        Column(
            // Taller than the pane: it scrolls (a finger below, focus moving down on top) and fades out at the bottom.
            Modifier.fillMaxSize().bottomFade(scroll).verticalScroll(scroll).padding(pad),
            verticalArrangement = Arrangement.spacedBy(DetailSizes.gap()),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = DetailSizes.title(), color = style.glassText),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (!explanation.isNullOrEmpty()) Text(explanation, style = muted(13), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                // The drawing only shows once it has been drawn (missing ones would all look alike).
                if (art != null && art in ILLUSTRATIONS && !touch) {
                    Spacer(Modifier.width(12.dp))
                    Illustration(art, Modifier.size(96.dp, 72.dp), cardAccent(), style.glassText)
                }
            }
            content()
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
    messages[rowId]?.let { Text(it, style = strong(13, FontWeight.Medium)) }
}

/**
 * A choice: on top a row showing the current option (A opens the popup); on the bottom screen up
 * to four options as chips, more as a row that opens the list.
 */
@Composable
fun ChoiceControl(id: String, label: String) {
    val host = LocalSettingsHost.current
    val choice = rememberChoice(id) ?: return
    val current = choice.options.firstOrNull { it.id == choice.current }
    if (LocalTouchScreen.current && choice.options.size <= 4) {
        // Chips only while every label fits its chip; otherwise the row that opens the list sheet.
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val style = LocalWiis.current
        val chipText = rowValue(style).copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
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
        SettingChoiceRow(label, current?.title ?: "", onClick = { host.popup(SettingsPopup.Choice(id, choice.current)) })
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
