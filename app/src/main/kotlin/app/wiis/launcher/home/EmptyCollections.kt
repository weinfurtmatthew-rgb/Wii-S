package app.wiis.launcher.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.ConsoleGlyph
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.cssLinearGradient
import app.wiis.designsystem.glassBox
import app.wiis.designsystem.mix

private const val EMPTY_TITLE = "Make your first collection"
/** The body, then (when it does not fit whole) only the sentence that says how, then nothing. */
private val EMPTY_BODIES = listOf(
    "Keep games together, from any console. On a game, press Select, then Add to collection.",
    "On a game, press Select, then Add to collection.",
)
private const val SEE_ALL = "See all games"

private val CARD_MAX_HEIGHT = 262.dp
private val CARD_TOP = 12.dp
private val CARD_SIDE = 36.dp
private val CARD_INSET = 12.dp
private val COLUMN_GAP = 24.dp
private val TEXT_GAP = 10.dp
private val PILL_ABOVE = 8.dp
private val BODY_MAX_WIDTH = 330.dp
/** The art is hidden when the words would get less than this beside it. */
private val TEXT_MIN_WIDTH = 330.dp
private val ART_WIDTH = 300.dp
private val ART_HEIGHT = 200.dp
private val PILL_HEIGHT = 44.dp
private val BADGE = 24.dp

/** The title stops growing past this font scale. */
private const val TITLE_MAX_SCALE = 1.3f

/**
 * No collections and no suggested series left: one card saying how to make one, with what a collection looks like and one thing to press.
 * A or a tap shows all games. Without games to show ([canOpen] false) it is words only, with no button and no focus.
 */
@Composable
internal fun EmptyCollections(canOpen: Boolean, target: HeroFocus?, actions: HeroActions, onFocused: (Focused) -> Unit) {
    val style = LocalWiis.current
    val spec = style.spec
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = CARD_TOP)) {
        val height = minOf(CARD_MAX_HEIGHT, maxHeight)
        val cardWidth = maxWidth
        val titleScale = if (density.fontScale > TITLE_MAX_SCALE) TITLE_MAX_SCALE / density.fontScale else 1f
        val title = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = (28 * titleScale).sp, lineHeight = 1.15.em, color = style.glassText)
        val body = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 1.45.em, color = style.glassTextMuted)
        val pillText = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = style.tabActiveText)
        val measurer = rememberTextMeasurer()
        // What fits, from the text as it is drawn: the art goes first, then the body's sentences, never half a line.
        // The body keeps to 330 dp beside the art, unless that would leave one word alone on its last line and the column
        // has room to spare. Without the art it takes the whole column.
        fun bodyWidth(column: Dp, text: String, art: Boolean): Dp = with(density) {
            if (!art || column <= BODY_MAX_WIDTH) return column
            fun widowed(width: Dp): Boolean {
                val laid = measurer.measure(text, body, constraints = Constraints(maxWidth = width.roundToPx()))
                return laid.lineCount > 1 && ' ' !in text.substring(laid.getLineStart(laid.lineCount - 1)).trim()
            }
            if (widowed(BODY_MAX_WIDTH) && !widowed(column)) column else BODY_MAX_WIDTH
        }
        fun textHeight(column: Dp, text: String?, art: Boolean): Dp = with(density) {
            val columnPx = column.roundToPx()
            val titleH = measurer.measure(EMPTY_TITLE, title, constraints = Constraints(maxWidth = columnPx)).size.height
            val bodyH = text?.let { measurer.measure(it, body, constraints = Constraints(maxWidth = bodyWidth(column, it, art).roundToPx())).size.height + TEXT_GAP.roundToPx() } ?: 0
            val pillH = if (canOpen) TEXT_GAP.roundToPx() + PILL_ABOVE.roundToPx() + maxOf(PILL_HEIGHT.roundToPx(), measurer.measure(SEE_ALL, pillText).size.height) else 0
            (titleH + bodyH + pillH).toDp()
        }
        val wide = cardWidth - CARD_SIDE * 2
        val beside = wide - ART_WIDTH - COLUMN_GAP
        val room = height - CARD_INSET * 2
        val (art, text) = buildList {
            if (beside >= TEXT_MIN_WIDTH) add(true to EMPTY_BODIES[0])
            add(false to EMPTY_BODIES[0])
            add(false to EMPTY_BODIES[1])
        }.firstOrNull { (art, text) -> textHeight(if (art) beside else wide, text, art) <= room } ?: (false to null)

        val shape = RoundedCornerShape(spec.glass.radius.dp)
        val content: @Composable () -> Unit = {
            Row(
                Modifier.fillMaxSize().padding(horizontal = CARD_SIDE),
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TEXT_GAP)) {
                    BasicText(EMPTY_TITLE, style = title)
                    if (text != null) BasicText(text, style = body, modifier = Modifier.widthIn(max = bodyWidth(if (art) beside else wide, text, art)))
                    if (canOpen) Row(
                        Modifier.padding(top = PILL_ABOVE).heightIn(min = PILL_HEIGHT).background(style.tabActiveFill, CircleShape).padding(start = 12.dp, end = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(BADGE).background(style.tabActiveText, CircleShape), contentAlignment = Alignment.Center) {
                            // The badge's letter keeps its size: the circle does not grow.
                            BasicText("A", style = pillText.copy(color = style.tabActiveFill, fontSize = (13 / density.fontScale).sp))
                        }
                        BasicText(SEE_ALL, style = pillText, softWrap = false, maxLines = 1)
                    }
                }
                if (art) CollectionArt(style)
            }
        }
        val card = Modifier.fillMaxWidth().height(height)
        if (canOpen) {
            WiisTile(
                onClick = { actions.openSystemFrom(HomeModel.ALL, HomeViewModel.KEY_NO_COLLECTIONS) },
                shape = shape,
                fill = style.glassFill,
                fillFocused = style.glassFill,
                ringRadius = spec.glass.radius.dp,
                modifier = card
                    .focusTarget(HomeViewModel.KEY_NO_COLLECTIONS, target, actions)
                    .navSpot(HomeViewModel.KEY_NO_COLLECTIONS, "collections")
                    .onFocusChanged { if (it.isFocused) onFocused(Focused.SeeAll) },
            ) {
                Box(Modifier.fillMaxSize()) {
                    content()
                    if (spec.glass.borderWidth > 0f) Box(Modifier.matchParentSize().border(spec.glass.borderWidth.dp, style.glassBorder, shape))
                }
            }
        } else {
            Box(card.glassBox(style, shape).onFocusChanged { if (it.hasFocus) onFocused(Focused.Other) }) { content() }
        }
    }
}

/** Three console cards, fanned out: what a collection gathers. */
@Composable
private fun CollectionArt(style: WiisStyle) {
    Box(Modifier.size(ART_WIDTH, ART_HEIGHT)) {
        ArtSlot(style, 18.dp, 36.dp, -9f, "n64")
        ArtSlot(style, 178.dp, 36.dp, 9f, "gc")
        ArtSlot(style, 98.dp, 22.dp, 0f, "nds")
    }
}

@Composable
private fun ArtSlot(style: WiisStyle, x: Dp, y: Dp, tilt: Float, system: String) {
    val shape = RoundedCornerShape(14.dp)
    val colour = style.systemColor(system)
    val shadow = Color.Black.copy(alpha = 0.16f)
    Box(
        Modifier
            .offset(x, y)
            .size(104.dp, 138.dp)
            .graphicsLayer { rotationZ = tilt }
            .shadow(4.dp, shape, ambientColor = shadow, spotColor = shadow)
            .background(
                with(LocalDensity.current) {
                    cssLinearGradient(135f, Size(104.dp.toPx(), 138.dp.toPx()), listOf(mix(colour, Color.White, 0.25f), mix(colour, Color.Black, 0.12f)))
                },
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        ConsoleGlyph(system, 60.dp, Color.White)
    }
}
