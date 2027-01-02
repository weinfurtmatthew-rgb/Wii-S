package app.wiis.launcher.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import app.wiis.designsystem.APP_NAME
import app.wiis.designsystem.shownWordmark
import app.wiis.designsystem.lineBox
import app.wiis.designsystem.glassBox
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import android.graphics.Bitmap
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.WiisTile
import app.wiis.emulator.Game
import app.wiis.launcher.graph
import app.wiis.launcher.sound.AppFeedback
import app.wiis.system.AppEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Applies the active theme (colours, fonts, sounds, haptics) to everything inside. */
@Composable
fun WiisRoot(content: @Composable () -> Unit) {
    val graph = LocalContext.current.graph
    val spec by graph.themes.spec.collectAsStateWithLifecycle()
    val fonts by graph.fonts.fonts.collectAsStateWithLifecycle()
    val appearance by graph.appearance.collectAsStateWithLifecycle()
    val dark = isDark(appearance, spec.appearance, isSystemInDarkTheme())
    val resolved = remember(spec, dark) { spec.resolve(dark) }
    val view = LocalView.current
    val feedback = remember(view, spec.haptics) { AppFeedback(graph.sounds, view, spec.haptics) }
    // A new source when box art is turned on or off, so every tile loads (or hides) its art again.
    val artOn by graph.artEnabledFlow.collectAsStateWithLifecycle()
    val images = remember(graph, artOn) { GraphImageSource(graph) }
    CompositionLocalProvider(
        LocalImageSource provides images,
        app.wiis.launcher.launch.LocalLaunchGraph provides graph,
        app.wiis.launcher.launch.LocalLaunchPictures provides graph.launchPictures,
    ) {
        WiisTheme(spec = resolved, fonts = fonts, feedback = feedback, content = content)
    }
}

/**
 * Light or dark: the device setting wins ("light", "dark", "system"); "theme" defers to the
 * theme's own appearance, where "system" means Android's dark theme setting.
 */
fun isDark(deviceSetting: String, themeAppearance: String, systemDark: Boolean): Boolean {
    val mode = if (deviceSetting == "theme" || deviceSetting.isBlank()) themeAppearance else deviceSetting
    return when (mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
}

/** Box art for [game], or nothing (returns false) when none is cached yet. Reloads when art arrives. */
@Composable
fun GameArt(game: Game, sizePx: Int, fit: ContentScale, modifier: Modifier = Modifier): Boolean {
    val bmp = rememberArt(game, sizePx) ?: return false
    Image(bmp.asImageBitmap(), contentDescription = game.title, contentScale = fit, modifier = modifier)
    return true
}

/** Box art for [game] at about [sizePx], reloading when the art arrives later; null while there is none. */
@Composable
fun rememberArt(game: Game?, sizePx: Int): Bitmap? {
    val images = LocalImageSource.current
    val key = game?.stableKey
    var version by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, images) { if (key != null) images.artUpdates.filter { it == key }.collect { version++ } }
    val bitmap by produceState<Bitmap?>(null, key, version, sizePx, images) { value = game?.let { images.art(it, sizePx) } }
    return bitmap
}

@Composable
fun AppIcon(app: AppEntry, size: Int = 64) {
    val images = LocalImageSource.current
    val bitmap by produceState<Bitmap?>(null, app.key, images) { value = images.icon(app) }
    val bmp = bitmap
    if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size.dp))
    else Spacer(Modifier.size(size.dp))
}

@Composable
fun ClockText(textStyle: TextStyle = LocalWiis.current.clock) {
    Text(rememberClockText(), style = textStyle, maxLines = 1)
}

/** The time as the theme formats it, updated on the minute. */
@Composable
fun rememberClockText(): String = rememberClockForms().first()

/** [rememberClockText] and, when it shows the date, the shorter ways to say it: no year, then the time alone. */
@Composable
fun rememberClockForms(): List<String> {
    val header = LocalWiis.current.spec.header
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000 - value % 60_000)
        }
    }
    val time = SimpleDateFormat(if (header.clock24h) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(now))
    if (!header.showDate) return listOf(time)
    return listOf("${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(now))}  $time", "${regionalDate("MMMd", now)}  $time", time)
}

/**
 * The wordmark with the blue curve under it: the app's name smiles under its "ob", any other wordmark keeps a long
 * shallow curve. [lineHeight] is the box it takes (the header keeps its height; the larger letters and the curve just
 * spill out of it). [under]: what it stands on when that isn't the theme's background.
 */
@Composable
fun Wordmark(modifier: Modifier = Modifier, lineHeight: TextUnit = TextUnit.Unspecified, under: Color? = null) {
    val style = LocalWiis.current
    val text = style.spec.header.shownWordmark
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    val box = if (lineHeight.isSpecified) modifier.lineBox(lineHeight) else modifier
    Text(
        text,
        style = style.logo.copy(color = style.logoColor(under ?: style.background)),
        maxLines = 1,
        softWrap = false,
        onTextLayout = { laid = it },
        modifier = box.testTag(WORDMARK_TAG).drawWithCache {
            val curve = laid?.takeIf { it.layoutInput.text.text == text }?.let { wordmarkCurve(it, size.width) }
            val line = Stroke(CURVE_WIDTH.toPx(), cap = StrokeCap.Round)
            val path = curve?.let {
                Path().apply {
                    moveTo(it.from, it.ends)
                    quadraticTo((it.from + it.to) / 2, it.ends + it.dip * 2, it.to, it.ends)
                }
            }
            onDrawBehind { path?.let { drawPath(it, style.logoCurve, style = line) } }
        },
    )
}

/** Where the curve under a wordmark runs, in pixels: across from [from] to [to], its ends at [ends], [dip] deeper midway. */
class WordmarkCurve(val from: Float, val to: Float, val ends: Float, val dip: Float)

fun Density.wordmarkCurve(laid: TextLayoutResult, width: Float): WordmarkCurve {
    if (laid.layoutInput.text.text != APP_NAME) {
        return WordmarkCurve(width * CURVE_FROM, width * CURVE_TO, laid.firstBaseline + CURVE_BELOW.toPx(), CURVE_DIP.toPx())
    }
    val o = laid.getBoundingBox(APP_NAME.indexOf('o'))
    val b = laid.getBoundingBox(APP_NAME.indexOf('b'))
    return WordmarkCurve(o.left + o.width * SMILE_FROM, b.left + b.width * SMILE_TO, laid.firstBaseline + SMILE_BELOW.toPx(), SMILE_DIP.toPx())
}

const val WORDMARK_TAG = "wordmark"

// The smile under "ob": from this far into the o to this far into the b, its ends under the baseline, dipping midway.
private const val SMILE_FROM = 0.32f
private const val SMILE_TO = 0.68f
private val SMILE_BELOW = 4.dp
private val SMILE_DIP = 6.5.dp
private val CURVE_WIDTH = 3.dp

// A wordmark of your own: ends this far under the baseline and this far across the word, dipping by CURVE_DIP.
private val CURVE_BELOW = 5.dp
private val CURVE_DIP = 3.dp
private const val CURVE_FROM = 0.095f
private const val CURVE_TO = 0.765f

/** Extra room under the wordmark where a line of text follows it (the idle bottom screen): the smile hangs there. */
val SMILE_ROOM = 12.dp

/** How far the hint pill runs past its hints: before the first badge, after the last word, and above and below. */
val HINT_PILL_START = 6.dp
val HINT_PILL_END = 10.dp
private val HINT_PILL_OVER = 4.dp
/** The raised pill itself, for a test to find. */
const val HINT_PILL_TAG = "hintPill"

/**
 * A raised pill behind a row of hints that takes no room up or down: [HINT_PILL_OVER] taller than the row each way,
 * with the start and end room the row keeps.
 */
@Composable
private fun PilledRow(modifier: Modifier, onPillTop: (Float) -> Unit, content: @Composable () -> Unit) {
    val style = LocalWiis.current
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .layout { measurable, constraints ->
                    val over = HINT_PILL_OVER.roundToPx()
                    val pill = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + 2 * over))
                    layout(constraints.maxWidth, constraints.maxHeight) { pill.place(0, -over) }
                }
                .onGloballyPositioned { onPillTop(it.positionInRoot().y) }
                .testTag(HINT_PILL_TAG)
                .glassBox(style, CircleShape),
        )
        Box(Modifier.padding(start = HINT_PILL_START, end = HINT_PILL_END)) { content() }
    }
}

/**
 * Controller legend, styled by the theme's hint tokens; [pill]: in a raised pill that hugs the hints, and
 * [onPillTop] says where its top is on the screen (it can stand above the row).
 */
@Composable
fun HintBar(hints: List<Pair<String, String>>, modifier: Modifier = Modifier, fill: Boolean = true, gap: Dp = 18.dp, pill: Boolean = false, onPillTop: (Float) -> Unit = {}) {
    val style = LocalWiis.current
    val tokens = style.spec.hints
    if (!tokens.show || hints.isEmpty()) return
    val arrangement = when (tokens.align) {
        "start" -> Arrangement.spacedBy(gap, Alignment.Start)
        "center" -> Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
        else -> Arrangement.spacedBy(gap, Alignment.End)
    }
    if (!pill) {
        Row(if (fill) modifier.fillMaxWidth() else modifier, horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
            hints.forEach { (button, label) -> Hint(button, label) }
        }
        return
    }
    Row(if (fill) modifier.fillMaxWidth() else modifier, horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
        PilledRow(Modifier, onPillTop) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                hints.forEach { (button, label) -> Hint(button, label, ink = style.glassText) }
            }
        }
    }
}

/** A round badge stays round as its letter grows: never narrower than it is tall. */
internal fun Modifier.atLeastAsWideAsTall(): Modifier = layout { measurable, constraints ->
    val tall = maxOf(constraints.minHeight, measurable.maxIntrinsicHeight(constraints.maxWidth))
    val placeable = measurable.measure(constraints.copy(minWidth = maxOf(constraints.minWidth, tall).coerceAtMost(constraints.maxWidth)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** One button hint: the badge, then what it does. */
@Composable
fun Hint(button: String, label: String, modifier: Modifier = Modifier, ink: Color = Color.Unspecified) {
    val style = LocalWiis.current
    val tokens = style.spec.hints
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val shape = when {
            tokens.badgeShape == "square" -> RoundedCornerShape(3.dp)
            tokens.badgeShape == "rounded" -> RoundedCornerShape(7.dp)
            else -> CircleShape
        }
        Box(
            Modifier
                // At least 22 dp, growing with the text so a large font does not cut the glyphs.
                .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                .atLeastAsWideAsTall()
                .background(style.hintColor(button), shape)
                .padding(horizontal = if (button.length == 1) 3.dp else 7.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(button, style = style.label.copy(color = style.hintBadgeText), maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.width(6.dp))
        // In a pill the words are on glass, not on the background: [ink] is then the glass's text colour.
        Text(label, style = if (ink == Color.Unspecified) style.label else style.label.copy(color = ink), maxLines = 1, softWrap = false)
    }
}

@Composable
fun MessageBar(text: String, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    Text(
        text,
        style = style.body,
        modifier = modifier
            .fillMaxWidth()
            .background(style.messageBar, style.cardShape)
            .padding(14.dp),
    )
}

/**
 * A text button for menus and settings: a tile with a label. [onGlass]: it sits on a popup's glass, so on dark glass it
 * is the see-through wash with the glass's text; elsewhere (and on light glass) the theme's tile with the page's text.
 */
@Composable
fun ActionTile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, emphasized: Boolean = false, centered: Boolean = false, onGlass: Boolean = true, grow: Boolean = !centered) {
    val style = LocalWiis.current
    val washed = onGlass && style.glassIsDark
    WiisTile(
        onClick = onClick,
        modifier = modifier,
        shape = style.cardShape,
        fill = if (emphasized) style.accent else if (washed) style.plainFill else style.tile,
        fillFocused = if (emphasized) style.accent else if (washed) style.plainFillFocused else style.tileFocused,
        elevated = false,
        grow = grow,
    ) {
        val text: @Composable () -> Unit = {
            Text(
                label,
                style = style.body.copy(color = if (emphasized) style.tabActiveText else if (washed) style.glassText else style.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
            )
        }
        // Centred: for a tile whose height the caller sets and that keeps it (a popup's two buttons share one: no grow).
        if (centered) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { text() } else text()
    }
}

fun formatLastPlayed(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return "Never"
    val days = ((now - millis) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 7 -> "$days days ago"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
    }
}
