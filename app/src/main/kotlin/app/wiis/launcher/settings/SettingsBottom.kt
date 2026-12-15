package app.wiis.launcher.settings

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.launcher.graph
import app.wiis.launcher.settings.rows.strong
import app.wiis.launcher.ui.Hint

/**
 * The bottom screen while Settings is open on top: hints only. The top screen is the one place
 * Settings is drawn; this one says where it is (the breadcrumb), what the controller does right
 * now, and has a large Back (and Done) for fingers. Back moves the shared route one step, like B.
 * The keyboard is CompanionScreen's job, while a text popup is open.
 */
@Composable
fun SettingsBottom(route: SettingsRoute) {
    val graph = LocalContext.current.graph
    val style = LocalWiis.current
    val (crumb, title) = breadcrumb(route)
    val back = route.back()
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(
                crumb,
                style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, color = style.textMuted),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                title,
                style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, color = style.text),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        // What the controller does right now.
        Column(
            Modifier.weight(1f).fillMaxWidth().glassBox(style, RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Text("On the top screen", style = strong(13, FontWeight.Medium).copy(color = style.glassTextMuted))
            Text(controllerLine(route), style = strong(17), maxLines = 3)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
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

/** One short sentence on what the controller does where Settings is now. */
fun controllerLine(route: SettingsRoute): String = when {
    route.popup is SettingsPopup.Text -> "Type on this screen's keyboard, or with Android's. A saves it, B cancels."
    route.popup is SettingsPopup.Choice -> "Move to an option and press A. B closes this without changing anything."
    route.popup != null -> "Cancel is highlighted first. A confirms, B cancels."
    route.page == "test" -> "Press any button or move a stick to see it light up. Hold B to leave."
    route.page == "report" -> "Up and Down scroll the report. B goes back."
    route.page != null -> "Up and Down move through the list. A chooses, B goes back."
    route.card != null -> "Up and Down pick a row, Right opens its controls. L1 and R1 change card."
    else -> "Left and Right pick a card, A opens it. B or Start closes Settings."
}
