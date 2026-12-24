package app.wiis.launcher.ui

import app.wiis.launcher.home.wholeWords
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.ConsoleGlyph
import app.wiis.designsystem.ConsoleIcon
import app.wiis.designsystem.tabInk
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.cssLinearGradient
import app.wiis.designsystem.glass
import app.wiis.designsystem.mix
import app.wiis.emulator.Game
import kotlin.math.roundToInt

// The parts of a game card, shared by the top screen's tiles and the bottom screen's cover.

/** Box art cropped to fill, or the system-colour panel (with the title when [titleSize] is set). */
@Composable
internal fun BoxScope.Cover(game: Game, sizePx: Int, color: Color, titleSize: Int? = null) {
    val style = LocalWiis.current
    val art = rememberArt(game, sizePx)
    if (art != null) {
        Image(art.asImageBitmap(), contentDescription = game.title, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    } else {
        Box(
            Modifier
                .matchParentSize()
                .drawBehind { drawRect(cssLinearGradient(135f, size, listOf(mix(color, Color.White, 0.2f), mix(color, Color.Black, 0.45f)))) }
                .padding(10.dp),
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
                val measurer = rememberTextMeasurer()
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    // A name too long for the card is cut after a word, not inside one.
                    val room = constraints.copy(minWidth = 0, minHeight = 0)
                    val shown = wholeWords(game.title) { !measurer.measure(it, text, maxLines = 4, constraints = room).hasVisualOverflow }
                    // Kept for screen readers when it is cut.
                    val spoken = if (shown != game.title) Modifier.semantics { contentDescription = game.title } else Modifier
                    Text(shown, style = text, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = spoken)
                }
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

/** The console mark in the top-right corner: a line drawing on a glass disc, or a name badge. */
@Composable
internal fun BoxScope.ConsoleMark(systemId: String) {
    val style = LocalWiis.current
    val tile = style.spec.tile
    val color = style.systemColor(systemId)
    when (tile.consoleIcon) {
        "none" -> Unit
        "badge" -> SystemBadge(systemId, style, color, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))
        // iiSU-style: the frame's top-left corner grows into a tab holding the console in white (dark where white is too faint).
        "tab" -> {
            val box = tile.consoleIconSize + 10
            Box(
                Modifier.align(Alignment.TopStart).size(box.dp).background(color, RoundedCornerShape(bottomEnd = (box * 0.42f).dp)),
                contentAlignment = Alignment.Center,
            ) {
                ConsoleGlyph(systemId, (box * 0.64f).roundToInt().dp, tabInk(color, style.glassFill), strokeUnits = 2.4f)
            }
        }
        else -> Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp)
                .size((tile.consoleIconSize + 8).dp)
                .glass(style, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ConsoleIcon(systemId, tile.consoleIconSize.dp, mix(color, Color.Black, 0.15f))
        }
    }
}

/**
 * A collection's covers in one box, laid out by how many there are: one fills it, two side by
 * side, three as one tall and two stacked, four in a square. 2 dp lines between them.
 */
@Composable
internal fun CoverMosaic(games: List<Game>, sizePx: Int, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    @Composable
    fun Cell(game: Game, m: Modifier) = Box(m.clipToBounds()) { Cover(game, sizePx, style.systemColor(game.systemId), titleSize = 11) }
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
        Text(
            if (withTitle) "Launching ${game.title}…" else "Launching…",
            style = style.label.copy(color = Color.White, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}
