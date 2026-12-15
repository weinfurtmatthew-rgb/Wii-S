package app.wiis.launcher.settings.rows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalTouchScreen

/**
 * How a page's items take focus: the top screen gives each item a FocusRequester and follows it
 * into SettingsRoute.item; the bottom screen has no focus and gives nothing.
 */
val LocalItemFocus = staticCompositionLocalOf<(String) -> Modifier> { { Modifier } }

/** Page rows: 52 dp on top, 56 dp for fingers. */
@Composable
internal fun itemHeight(): Dp = if (LocalTouchScreen.current) 56.dp else 52.dp

/**
 * One row of a level-3 page: glass, [leading] (an icon or signal bars), the title with a grey
 * [subtitle], and [trailing] (small buttons or a state) at the right. A or a tap runs [onClick].
 */
@Composable
fun PageItem(
    id: String,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    val shape = RoundedCornerShape(16.dp)
    Row(modifier.fillMaxWidth().height(itemHeight()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WiisTile(
            onClick = {
                if (host.touch) host.move { it.copy(item = id) }
                onClick()
            },
            shape = shape,
            fill = style.glassFill,
            fillFocused = lerpGlass(style.glassFill, style.glassText),
            ring = false,
            grow = false,
            elevated = false,
            modifier = LocalItemFocus.current(id).weight(1f).fillMaxSize(),
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(title, style = strong(15), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrEmpty()) Text(subtitle, style = muted(12), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (trailing != null) trailing()
    }
}

private fun lerpGlass(fill: Color, text: Color): Color = androidx.compose.ui.graphics.lerp(fill, text, 0.12f).copy(alpha = maxOf(fill.alpha, 0.9f))

/** A small pill button at the end of a page row ("Use my file…", "Remove"). */
@Composable
fun SmallButton(id: String, label: String, onClick: () -> Unit) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    WiisTile(
        onClick = {
            if (host.touch) host.move { it.copy(item = id) }
            onClick()
        },
        shape = RoundedCornerShape(50),
        fill = style.glassFill,
        fillFocused = lerpGlass(style.glassFill, style.glassText),
        ring = false,
        grow = false,
        elevated = false,
        modifier = LocalItemFocus.current(id).height(itemHeight()),
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, style = strong(13), maxLines = 1)
        }
    }
}

/** A glass card explaining why a page is empty, with its buttons below (they take focus on top). */
@Composable
fun ExplainerCard(title: String, text: String, buttons: @Composable () -> Unit = {}) {
    val style = LocalWiis.current
    Column(
        Modifier.fillMaxWidth().glassBox(style, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = strong(16))
        Text(text, style = muted(13))
        buttons()
    }
}

/** A section heading in a page list ("Paired", "Found nearby"). */
@Composable
fun PageHeading(text: String, detail: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = strong(13), modifier = Modifier.weight(1f))
        if (detail != null) Text(detail, style = muted(12))
    }
}

/** Wi-Fi signal as four rising bars, [bars] of them filled. */
@Composable
fun SignalBars(bars: Int, color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        val w = this.size.width / 4f
        val gap = w * 0.25f
        for (i in 0 until 4) {
            val h = this.size.height * (0.35f + 0.65f * i / 3f)
            drawRoundRect(
                color = if (i < bars.coerceIn(0, 4)) color else color.copy(alpha = 0.22f),
                topLeft = Offset(i * w + gap / 2, this.size.height - h),
                size = Size(w - gap, h),
                cornerRadius = CornerRadius(w * 0.2f),
            )
        }
    }
}

/** A line icon in the glass text colour, at page-row size. */
@Composable
fun RowIcon(id: String) = TileIcon(id, 20.dp, LocalWiis.current.glassText)

@Composable
internal fun StateText(text: String) = Text(text, style = muted(13).copy(fontWeight = FontWeight.Medium), maxLines = 1)
