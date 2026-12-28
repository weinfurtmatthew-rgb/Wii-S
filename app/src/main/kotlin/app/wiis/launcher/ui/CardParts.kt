package app.wiis.launcher.ui

import androidx.compose.ui.platform.LocalDensity
import app.wiis.designsystem.WiisStyle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.ConsoleGlyph
import app.wiis.designsystem.ConsoleIcon
import app.wiis.designsystem.tabFill
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.cssLinearGradient
import app.wiis.designsystem.glass
import app.wiis.designsystem.mix
import androidx.compose.ui.platform.testTag
import app.wiis.emulator.Game
import kotlin.math.roundToInt

// The parts of a game card, shared by the top screen's tiles and the bottom screen's cover.

/**
 * Box art cropped to fill, or the system-colour panel (with the title when [titleSize] is set).
 * [marked]: a [ConsoleMark] is drawn over this cover, so the title keeps below the console tab.
 * [wholeOnly]: the title is drawn whole or not at all. [untitled] is drawn on the panel where the title isn't.
 */
@Composable
internal fun BoxScope.Cover(game: Game, sizePx: Int, color: Color, titleSize: Int? = null, marked: Boolean = false, wholeOnly: Boolean = false, untitled: (@Composable () -> Unit)? = null) {
    val style = LocalWiis.current
    val art = rememberArt(game, sizePx)
    if (art != null) {
        Image(art.asImageBitmap(), contentDescription = game.title, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    } else {
        Box(
            Modifier
                .matchParentSize()
                .drawBehind { drawRect(cssLinearGradient(135f, size, listOf(mix(color, Color.White, 0.2f), mix(color, Color.Black, 0.45f)))) }
                // Under the console tab the name starts below it, and takes back room at the sides and foot so two lines still fit a small tile.
                .then(if (marked && style.spec.tile.consoleIcon == "tab") Modifier.padding(start = 6.dp, end = 6.dp, top = consoleTab(style).dp, bottom = 4.dp) else Modifier.padding(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (titleSize != null) {
                val text = TextStyle(
                    fontFamily = style.fonts.body,
                    fontWeight = FontWeight(style.spec.type.tileTitleWeight.coerceIn(100, 900)),
                    fontSize = titleSize.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                CoverName(game.title, text, wholeOnly = wholeOnly, instead = untitled)
            }
        }
    }
}

/** The always-on ring in the console's colour (`tile.systemRing` dp). */
@Composable
internal fun BoxScope.SystemRing(color: Color, shape: RoundedCornerShape) {
    val ring = LocalWiis.current.spec.tile.systemRing
    if (ring > 0) Box(Modifier.matchParentSize().border(ring.dp, color, shape))
}

/** The side of the console tab in a card's corner, in dp. */
internal fun consoleTab(style: WiisStyle): Int = style.spec.tile.consoleIconSize + 10

/** The console mark in the top-right corner: a line drawing on a glass disc, or a name badge. */
@Composable
internal fun BoxScope.ConsoleMark(systemId: String) {
    val style = LocalWiis.current
    val tile = style.spec.tile
    val color = style.systemColor(systemId)
    when (tile.consoleIcon) {
        "none" -> Unit
        "badge" -> SystemBadge(systemId, style, color, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))
        // iiSU-style: the frame's top-left corner grows into a tab holding the console in white (the tab a deeper shade where white would be faint).
        "tab" -> {
            val box = consoleTab(style)
            Box(
                Modifier.align(Alignment.TopStart).size(box.dp).background(tabFill(color, style.glassFill), RoundedCornerShape(bottomEnd = (box * 0.42f).dp)),
                contentAlignment = Alignment.Center,
            ) {
                ConsoleGlyph(systemId, (box * 0.64f).roundToInt().dp, Color.White, strokeUnits = 2.4f)
            }
        }
        else -> Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp)
                .size((tile.consoleIconSize + 8).dp)
                .glass(style, CircleShape, raised = false),
            contentAlignment = Alignment.Center,
        ) {
            ConsoleIcon(systemId, tile.consoleIconSize.dp, mix(color, Color.Black, 0.15f))
        }
    }
}

/** The faint console icon of a mosaic cell that shows no art and no name. */
private val CELL_ICON = 24.dp
private const val CELL_ICON_ALPHA = 0.4f
internal const val CELL_ICON_TAG = "cell-console"

/**
 * A collection's covers in one box, laid out by how many there are: one fills it, two side by
 * side, three as one tall and two stacked, four in a square. 2 dp lines between them.
 */
@Composable
internal fun CoverMosaic(games: List<Game>, sizePx: Int, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    @Composable
    fun Cell(game: Game, m: Modifier) = Box(m.clipToBounds()) {
        // With neither art nor room for its name, a cell still says which console it is.
        Cover(game, sizePx, style.systemColor(game.systemId), titleSize = 11, wholeOnly = true) {
            ConsoleIcon(game.systemId, CELL_ICON, Color.White.copy(alpha = CELL_ICON_ALPHA), Modifier.testTag(CELL_ICON_TAG))
        }
    }
    val gap = Arrangement.spacedBy(2.dp)
    val g = games.take(4)
    Box(modifier) {
        when (g.size) {
            0 -> Box(Modifier.matchParentSize().background(style.glassText.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                app.wiis.designsystem.SectionIcon("collections", 28.dp, style.glassTextMuted)
            }
            1 -> Cell(g[0], Modifier.matchParentSize())
            2 -> Row(Modifier.matchParentSize(), horizontalArrangement = gap) { g.forEach { Cell(it, Modifier.weight(1f).fillMaxHeight()) } }
            3 -> Row(Modifier.matchParentSize(), horizontalArrangement = gap) {
                Cell(g[0], Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = gap) {
                    Cell(g[1], Modifier.weight(1f).fillMaxWidth())
                    Cell(g[2], Modifier.weight(1f).fillMaxWidth())
                }
            }
            else -> Column(Modifier.matchParentSize(), verticalArrangement = gap) {
                for (r in 0..1) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = gap) {
                        Cell(g[r * 2], Modifier.weight(1f).fillMaxHeight())
                        Cell(g[r * 2 + 1], Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

/** The game being started, for its cards to dim (null: none). Provided by the home screen. */
internal val LocalLaunching = compositionLocalOf<Game?> { null }

/**
 * Over a card while its game starts: the card dims and says "Launching…" (with the title on a card
 * wide enough, [withTitle]). Nothing when this card's game isn't the one starting.
 */
@Composable
internal fun BoxScope.LaunchVeil(game: Game, withTitle: Boolean = false) {
    val launching = LocalLaunching.current
    if (launching?.uri != game.uri) return
    val style = LocalWiis.current
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        CoverName(
            if (withTitle) "Launching ${game.title}…" else "Launching…",
            style.label.copy(color = Color.White, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center),
            Modifier.padding(horizontal = 10.dp),
            maxLines = 2,
            // The fixed word alone may go below 12 sp with large text, so a small tile still says it whole.
            smallest = if (withTitle) 12f else 12f / LocalDensity.current.fontScale,
        )
    }
}
