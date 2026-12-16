package app.wiis.launcher.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.style.TextOverflow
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
 * The bottom screen while Settings is open on top: the card Settings is in, drawn large in its
 * colour (its drawing and its title, and the page or row under it), the buttons the controller
 * has right now, and a large Back (and Done) for fingers. Back moves the shared route one step,
 * like B. On the landing page it shows the focused card. The keyboard is CompanionScreen's job,
 * while a text popup is open.
 */
@Composable
fun SettingsBottom(route: SettingsRoute) {
    val graph = LocalContext.current.graph
    val style = LocalWiis.current
    val back = route.back()
    // The card in play: the focused one on the landing page, else the one Settings is in.
    val card = SettingsTree.card(route.card ?: route.row) ?: SettingsTree.cards.first()
    val colour = cardColour(card)
    val shape = RoundedCornerShape(style.spec.shape.cardRadius.minus(4).coerceAtLeast(10).dp)
    val under = when {
        route.page != null -> PAGE_TITLES[route.page] ?: route.page
        route.card != null -> card.rows.firstOrNull { it.id == route.row }?.title
        else -> null
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        // The card hugs its content and sits right above the buttons; the space left over is above it.
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom),
    ) {
        // The card: its drawing and title in its colour, and what the buttons do now.
        Column(
            Modifier
                .fillMaxWidth()
                .glassBox(style, shape)
                .border(style.spec.shape.focusRingWidth.dp, colour, shape)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The drawing gives way when the font is large, so the title and hints keep their room.
            val largeFont = LocalDensity.current.fontScale > 1.3f
            if (largeFont) Illustration(card.art, Modifier.fillMaxWidth().height(CARD_ART_HEIGHT_LARGE_FONT), colour, style.glassText)
            else Illustration(card.art, Modifier.fillMaxWidth().height(CARD_ART_HEIGHT), colour, style.glassText)
            // The title is large type already: past 1.3x it stops growing, so it stays whole beside the hints.
            val fontScale = LocalDensity.current.fontScale
            val titleScale = if (fontScale > 1.3f) 1.3f / fontScale else 1f
            Text(
                card.title,
                style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = (28 * titleScale).sp, lineHeight = (34 * titleScale).sp, color = style.glassText),
                maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            if (under != null && !largeFont) Text(under, style = strong(15, FontWeight.Medium).copy(color = style.glassTextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                hintsFor(route).forEach { (button, label) -> Hint(button, label) }
            }
        }
        Row(Modifier.fillMaxWidth().height(BUTTON_HEIGHT), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BottomButton(
                if (back == null) "Close Settings" else "‹ Back",
                onClick = {
                    if (route.popup is SettingsPopup.Text) graph.shared.setText(null)
                    if (back == null) graph.shared.closeSettings()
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

/** The card's drawing on the bottom screen. */
private val CARD_ART_HEIGHT = 140.dp
private val CARD_ART_HEIGHT_LARGE_FONT = 48.dp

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
        elevated = false,
        modifier = modifier.fillMaxHeight(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, style = strong(17).copy(color = color), maxLines = 1)
        }
    }
}
