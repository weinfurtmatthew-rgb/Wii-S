package app.wiis.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.BatteryIcon
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WifiIcon
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.PillAnchor
import app.wiis.launcher.settings.reportPill
import kotlin.math.roundToInt

/** The pill's sizes, used by the pill and by what grows out of it. */
val PillWifiSize = 16.dp
val PillBatterySize = 18.dp

/** The pill's text: the clock's style at four fifths, in its own direction (mirrored, "8:52 PM" keeps its order). */
fun statusPillText(style: WiisStyle): TextStyle =
    style.clock.copy(fontSize = (style.spec.type.clockSize * 0.8f).roundToInt().sp, color = style.glassText, textDirection = TextDirection.Content)

/**
 * The status pill on Home and in Settings' header: Wi-Fi, battery and the time. [anchor] is told
 * where it and each of its parts are; while [hidden] it keeps its place but is not drawn (it has
 * grown into something else).
 */
@Composable
fun StatusPill(
    online: Boolean,
    percent: Int?,
    modifier: Modifier = Modifier,
    anchor: PillAnchor? = null,
    hidden: () -> Boolean = { false },
) {
    val style = LocalWiis.current
    StatusPillContents(
        online, percent,
        modifier
            .reportPill(anchor)
            .drawWithContent { if (!hidden()) drawContent() }
            .glassBox(style, CircleShape),
        anchor,
    )
}

/** The pill without its glass, as it sits inside whatever is growing out of it (the same size as the pill's inside). */
@Composable
fun StatusPillContents(online: Boolean, percent: Int?, modifier: Modifier = Modifier, anchor: PillAnchor? = null) {
    val style = LocalWiis.current
    val text = statusPillText(style)
    val clock = rememberClockText()
    if (anchor != null) SideEffect { anchor.percent = percent; anchor.online = online; anchor.clock = clock }
    Row(
        modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WifiIcon(PillWifiSize, style.glassText, connected = online, modifier = if (anchor == null) Modifier else Modifier.spot { anchor.wifiAt = it })
        BatteryIcon(PillBatterySize, style.glassText, percent, if (anchor == null) Modifier else Modifier.spot { anchor.batteryAt = it })
        percent?.let {
            Text(
                "$it%", style = text, maxLines = 1,
                modifier = if (anchor == null) Modifier else Modifier.spot { at -> anchor.percentAt = at },
                onTextLayout = { l -> anchor?.percentBaseline = l.firstBaseline },
            )
        }
        Text(
            clock, style = text, maxLines = 1,
            modifier = if (anchor == null) Modifier else Modifier.spot { at -> anchor.clockAt = at },
            onTextLayout = { l -> anchor?.clockLayout = l },
        )
    }
}

/** Reports this node's top left in the root. */
internal fun Modifier.spot(report: (Offset) -> Unit): Modifier = onGloballyPositioned { report(it.positionInRoot()) }
