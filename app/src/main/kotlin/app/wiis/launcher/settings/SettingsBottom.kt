package app.wiis.launcher.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.launcher.settings.controls.rememberSystemControls
import app.wiis.launcher.settings.rows.rowArt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.Illustration
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.launcher.graph
import app.wiis.launcher.settings.rows.PAGE_TITLES
import app.wiis.launcher.settings.rows.strong
import app.wiis.launcher.ui.Hint

/**
 * The bottom screen while Settings is open on top: the card Settings is in, filling the space above the buttons in its colour, with the
 * drawing of the highlighted card or row, its name, one line about it ([SETTINGS_HELP]), what the buttons do right now, and a large Back
 * (and Done) for fingers. Back moves the shared route one step, like B. The keyboard is CompanionScreen's job, while a text popup is open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsBottom(route: SettingsRoute) {
    val graph = LocalContext.current.graph
    val style = LocalWiis.current
    val back = route.back()
    val controls = rememberSystemControls()
    DisposableEffect(controls) {
        controls.start()
        onDispose { controls.stop() }
    }
    val (networksState, devicesState) = rememberPageStates(controls)
    val power by controls.power.collectAsStateWithLifecycle()
    // The card in play: the focused one on the landing page, else the one Settings is in.
    val card = SettingsTree.card(route.card ?: route.row) ?: SettingsTree.cards.first()
    val colour = cardColour(card)
    val shape = RoundedCornerShape(style.spec.shape.cardRadius.minus(4).coerceAtLeast(10).dp)
    // Inside a card (or one of its pages, or a popup over it) the highlighted row's own drawing and line; else the card's.
    val row = route.card?.let { card.rows.firstOrNull { it.id == route.row } }
    val art = row?.let { rowArt(it.id, power.charging) } ?: card.art
    val name = route.page?.let { PAGE_TITLES[it] ?: it } ?: row?.title ?: card.title
    val line = SETTINGS_HELP[row?.id ?: card.id].orEmpty()
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // The colour edge first, so it is drawn over the card's rim.
                .border(style.spec.shape.cardEdgeWidth.dp, colour, shape)
                .glassBox(style, shape)
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            About(art, name, line, colour, Modifier.weight(1f).fillMaxWidth())
            // Hints wrap rather than go off the card.
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                hintsFor(route, networksState, devicesState, graph.settingsSession.inPane.collectAsStateWithLifecycle().value).forEach { (button, label) -> Hint(button, label) }
            }
        }
        Row(Modifier.fillMaxWidth().height(BUTTON_HEIGHT), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BottomButton(
                if (back == null) "Close Settings" else "‹ Back",
                onClick = {
                    // Clearing the field closes its popup: a step back on top of that would leave the page too.
                    if (route.popup is SettingsPopup.Text) graph.shared.setText(null)
                    else if (back == null) graph.shared.closeSettings()
                    else graph.shared.moveSettings { (it.back() ?: it).copy(by = SettingsScreenSide.Bottom) }
                },
                fill = style.glassFill,
                color = style.glassText,
                modifier = Modifier.weight(1f),
            )
            if (back != null) {
                BottomButton(
                    "Done",
                    onClick = { graph.shared.closeSettings() },
                    fill = style.tabActiveFill,
                    color = style.tabActiveText,
                    modifier = Modifier.weight(0.6f),
                )
            }
        }
    }
}

/**
 * The drawing, name and line in the middle of the card. The words keep their room; the drawing shrinks from 176 × 132 as they grow and,
 * below 48 dp high, goes. Should the words alone be taller than the room, they scroll.
 */
@Composable
private fun About(art: String, name: String, line: String, colour: Color, modifier: Modifier) {
    val style = LocalWiis.current
    BoxWithConstraints(modifier) {
        val room = constraints.maxHeight
        Layout(
            content = {
                Illustration(art, Modifier.fillMaxSize(), colour, style.glassText)
                Text(
                    name,
                    style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, color = style.glassText),
                    textAlign = TextAlign.Center,
                )
                Text(
                    line,
                    style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 1.4.em, color = style.glassTextMuted, lineBreak = LineBreak.Heading),
                    textAlign = TextAlign.Center,
                )
            },
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
        ) { (drawing, title, words), constraints ->
            val width = constraints.maxWidth
            val gap = ABOUT_GAP.roundToPx()
            val above = TITLE_ABOVE.roundToPx()
            // Each takes its whole width, so what it reports is what it draws (centred text).
            val t = title.measure(Constraints(minWidth = width, maxWidth = width))
            val lineWidth = minOf(width, LINE_MAX_WIDTH.roundToPx())
            val w = words.measure(Constraints(minWidth = lineWidth, maxWidth = lineWidth))
            val textHeight = t.height + gap + w.height
            val artHeight = minOf(CARD_ART_HEIGHT.roundToPx(), room - textHeight - gap - above)
            val picture = if (artHeight >= CARD_ART_MIN.roundToPx()) drawing.measure(Constraints.fixed(artHeight * 4 / 3, artHeight)) else null
            val total = textHeight + (picture?.let { it.height + gap + above } ?: 0)
            val height = maxOf(total, constraints.minHeight)
            layout(width, height) {
                var y = (height - total) / 2
                if (picture != null) {
                    picture.place((width - picture.width) / 2, y)
                    y += picture.height + gap + above
                }
                t.place((width - t.width) / 2, y)
                w.place((width - w.width) / 2, y + t.height + gap)
            }
        }
    }
}

/** The drawing on the bottom screen, 4:3, and the least height worth drawing. */
private val CARD_ART_HEIGHT = 132.dp
private val CARD_ART_MIN = 48.dp
private val ABOUT_GAP = 8.dp
private val TITLE_ABOVE = 8.dp
private val LINE_MAX_WIDTH = 400.dp

/** Large touch buttons: 56 dp tall, over the 44 dp minimum. */
private val BUTTON_HEIGHT = 56.dp

@Composable
private fun BottomButton(label: String, onClick: () -> Unit, fill: Color, color: Color, modifier: Modifier) {
    WiisTile(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        fill = fill,
        fillFocused = fill,
        ring = false,
        grow = false,
        // The glass one is a raised pill; the dark one stays flat.
        elevated = fill == LocalWiis.current.glassFill,
        modifier = modifier.fillMaxHeight(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, style = strong(17).copy(color = color), maxLines = 1)
        }
    }
}
