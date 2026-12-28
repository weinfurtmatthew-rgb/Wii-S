package app.wiis.launcher.settings.rows

import androidx.compose.runtime.remember
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.bleed
import app.wiis.launcher.settings.cardAccent
import app.wiis.launcher.settings.instantWhenOff
import app.wiis.launcher.ui.WholeCardsColumn
import app.wiis.designsystem.Illustration
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import app.wiis.launcher.settings.controls.SettingButton

/**
 * How a page's items take focus: the top screen gives each item a FocusRequester, follows it into
 * SettingsRoute.item and forgets it when the item goes.
 */
val LocalItemFocus = staticCompositionLocalOf<@Composable (String) -> Modifier> { { Modifier } }

/** The part of a page beside its list: whether focus is in it, and how to take focus back to the list. */
class PagePane {
    var leave: () -> Unit = {}
}

/** The room round a page's rows for the focus ring (the ring is 3 dp, 1 dp out). */
private val RING_ROOM = 6.dp
/** A row's least height and its padding above and below: little enough that the full-width lists keep their rows. */
internal val ITEM_HEIGHT = 50.dp
private val ITEM_PAD = 2.dp

/** A page's list: whole rows only, 4 dp apart, with room for the focus ring that takes no layout room. */
@Composable
internal fun RowList(modifier: Modifier = Modifier, arrows: Color? = null, content: @Composable () -> Unit) =
    WholeCardsColumn(modifier.bleed(RING_ROOM), spacing = ROW_SPACE, padding = RING_ROOM, arrows = arrows, content = content)

/** Between a page's rows, and the least a row is where a list is tightened to fit the screen. */
internal val ROW_SPACE = 4.dp
internal val LEAST_ROW = 29.dp

/**
 * One row of a level-3 page: glass, [leading] (an icon or signal bars), the title with a grey (or
 * [subtitleColor]) [subtitle], a [value] at the right that shows whole or not at all, and [trailing]
 * marks after it (a chevron, a switch, a lock). A or a tap runs [onClick]. [showing]: the row whose
 * buttons have focus beside the list, drawn as a dark pill. The row grows with its words.
 */
@Composable
fun PageItem(
    id: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color? = null,
    value: String? = null,
    /** Said where [value] is too long for the row. */
    standIn: String? = null,
    /** The row's least height; a tightened list gives less than the usual. */
    height: Dp = ITEM_HEIGHT,
    showing: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val style = LocalWiis.current
    val fill = if (showing) style.tabActiveFill else style.glassFill
    val fg = if (showing) style.tabActiveText else style.glassText
    val quiet = if (showing) style.tabActiveText.copy(alpha = 0.72f) else style.glassTextMuted
    val host = LocalSettingsHost.current
    val own = remember { FocusRequester() }
    WiisTile(
        // A tap highlights the row as the controller would, so what goes with the highlight follows it.
        onClick = {
            if (host.graph.shared.settings.value?.item != id) host.move { it.copy(item = id) }
            runCatching { own.requestFocus() }
            onClick()
        },
        shape = RoundedCornerShape(16.dp),
        fill = fill,
        fillFocused = fill,
        grow = false,
        elevated = false,
        modifier = LocalItemFocus.current(id).focusRequester(own).then(modifier).fillMaxWidth().heightIn(min = height),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = height).padding(horizontal = 18.dp, vertical = if (height < ITEM_HEIGHT) 0.dp else ITEM_PAD), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
            Column(if (value == null) Modifier.weight(1f) else Modifier) {
                Text(title, style = strong(15).copy(color = fg))
                if (!subtitle.isNullOrEmpty()) Text(subtitle, style = muted(12).copy(color = subtitleColor ?: quiet))
            }
            if (value != null) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    // The value whole, else its stand-in, else nothing: decided in layout, so a too-long one never draws a frame.
                    Layout(
                        content = {
                            listOfNotNull(value, standIn).forEach { Text(it, style = muted(13).copy(color = quiet), maxLines = 1, softWrap = false) }
                        },
                        modifier = Modifier.padding(start = 12.dp),
                    ) { measurables, constraints ->
                        val free = constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity)
                        val p = measurables.firstNotNullOfOrNull { m -> m.measure(free).takeIf { it.width <= constraints.maxWidth } }
                        if (p == null) layout(0, 0) {} else layout(p.width, p.height) { p.place(0, 0) }
                    }
                }
            }
            if (trailing != null) trailing()
        }
    }
}

/**
 * The line where a list has nothing. The controller can rest on it (with the focus ring), so the page
 * has focus and a long list scrolls to it; A looks again.
 */
@Composable
internal fun EmptyLine(id: String, text: String, onClick: () -> Unit) {
    WiisTile(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        fill = Color.Transparent,
        fillFocused = Color.Transparent,
        grow = false,
        elevated = false,
        // Room above, so the ring keeps clear of a title or heading over it.
        modifier = Modifier.padding(top = 6.dp).then(LocalItemFocus.current(id)).fillMaxWidth(),
    ) {
        // A row's height and padding, so the words stand clear of the ring.
        Box(Modifier.fillMaxWidth().heightIn(min = ITEM_HEIGHT).padding(horizontal = 18.dp, vertical = 4.dp), contentAlignment = Alignment.CenterStart) {
            Text(text, style = muted(13))
        }
    }
}

/**
 * An inline button in a page (Allow, Share…): the detail pane's button. [primary] is the page's
 * main action (the filled one); [handsOff] adds the "opens Android" arrow.
 */
@Composable
fun SmallButton(
    id: String,
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    handsOff: Boolean = false,
    fullWidth: Boolean = false,
    onClick: () -> Unit,
) {
    SettingButton(
        label,
        onClick = onClick,
        modifier = LocalItemFocus.current(id).then(modifier),
        primary = primary,
        handsOff = handsOff,
        fullWidth = fullWidth,
    )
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
        Spacer(Modifier.height(2.dp))
        buttons()
    }
}

/**
 * An explainer that fills the page: the drawing [art], [text] and its buttons (up to 300 dp wide)
 * beside it. The drawing leaves on a narrow page, and the words scroll where they are too tall.
 */
@Composable
fun DrawnExplainer(art: String, text: String, modifier: Modifier = Modifier, buttons: @Composable () -> Unit) {
    val style = LocalWiis.current
    BoxWithConstraints(modifier.fillMaxWidth().glassBox(style, RoundedCornerShape(24.dp)), contentAlignment = Alignment.CenterStart) {
        val drawn = maxWidth >= DRAWING_FROM
        Row(Modifier.padding(horizontal = if (drawn) 48.dp else 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp - RING_ROOM)) {
            if (drawn) Illustration(art, Modifier.size(200.dp, 150.dp), style.glassText, cardAccent())
            val scroll = rememberScrollState()
            Column(
                Modifier.widthIn(max = 360.dp + RING_ROOM * 2).bottomFade(scroll).verticalScroll(scroll).instantWhenOff(scroll).padding(horizontal = RING_ROOM, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(text, style = muted(15).copy(color = style.glassText, lineHeight = 1.5.em))
                Column(Modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
            }
        }
    }
}

private val DRAWING_FROM = 480.dp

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
fun RowIcon(id: String, tint: Color = LocalWiis.current.glassText) = TileIcon(id, 20.dp, tint)

/**
 * Fades the last [fade] of a scrolling area out while there is more below it, so a cut-off list or
 * pane reads as "scrolls" and not as "broken".
 */
fun Modifier.bottomFade(scroll: ScrollState, fade: Dp = 28.dp): Modifier = scrollFade(scroll, fade, top = false)

/** As [bottomFade], and the first [fade] too while there is more above (a card row that scrolls both ways); [top] false: the bottom only. */
fun Modifier.scrollFade(scroll: ScrollState, fade: Dp = 28.dp, top: Boolean = true): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = fade.toPx().coerceAtMost(size.height / 2)
        if (scroll.canScrollForward) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - h, endY = size.height),
                blendMode = BlendMode.DstIn,
            )
        }
        if (top && scroll.canScrollBackward) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h),
                blendMode = BlendMode.DstIn,
            )
        }
    }
