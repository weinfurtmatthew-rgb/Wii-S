package app.wiis.designsystem

import org.junit.Assert.assertSame
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The raised, soft look (docs/DESIGN.md "The new look"): its contrasts and how themes take it. */
class NewLookTest {
    private val modes = listOf("light" to ThemeSpec(), "dark" to ThemeSpec().resolve(true))

    private fun colour(hex: String) = hex.toColorOr(Color.Magenta)

    /** A raised card's colour at the top and foot of its shade (WiisStyle draws the gradient between them). */
    private fun shadeEnds(style: WiisStyle): Pair<Color, Color> {
        val g = style.spec.gloss
        fun end(with: String, by: Float) = mix(style.glassFill, with.toColorOr(style.glassFill).copy(alpha = style.glassFill.alpha), by)
        return end(g.shadeTopColor, g.shadeTop) to end(g.shadeBottomColor, g.shadeBottom)
    }

    @Test fun `every console's white drawing has 3 to 1 at the tile's centre in both modes`() {
        for ((mode, spec) in modes) {
            val gloss = spec.gloss
            for ((id, hex) in DEFAULT_SYSTEM_COLORS) {
                val tile = solidTileColor(colour(hex), colour(gloss.tileDeepenColor), gloss.tileDeepen)
                val middle = mix(tile, Color.White, TILE_MIDDLE_SHEEN.toFloat())
                val ratio = contrastOf(Color.White, middle)
                assertTrue("$mode $id $ratio", ratio >= 2.98)
            }
            val cream = mix(colour(gloss.allTile), Color.White, TILE_MIDDLE_SHEEN.toFloat())
            assertTrue("$mode all", contrastOf(colour(gloss.allInk), cream) >= 3.0)
        }
    }

    @Test fun `text has 4 and a half to 1 at both ends of the card shade`() {
        for ((mode, spec) in modes) {
            val style = WiisStyle(spec, WiisFonts())
            val (top, bottom) = shadeEnds(style)
            val texts = mapOf("text" to style.glassText, "muted" to style.glassTextMuted, "hint label" to style.textMuted, "page text" to style.text)
            for ((end, surface) in listOf("top" to top, "bottom" to bottom)) {
                for ((name, text) in texts) {
                    val ratio = contrastOf(text, surface)
                    println("$mode $name on the $end of the shade: ${"%.2f".format(ratio)}")
                    assertTrue("$mode $name on $end: $ratio", ratio >= 4.5)
                }
            }
        }
    }

    @Test fun `plain controls on a dark card read, and what marks a state stands out`() {
        val style = WiisStyle(ThemeSpec().resolve(true), WiisFonts())
        fun over(top: Color, under: Color) = mix(under, top.copy(alpha = 1f), top.alpha)
        val (top, bottom) = shadeEnds(style)
        for (card in listOf(top, bottom)) {
            val row = over(style.plainFill, card)
            assertTrue("text on a row", contrastOf(style.glassText, row) >= 4.5)
            assertTrue("muted text on a row", contrastOf(style.glassTextMuted, row) >= 4.5)
            // A switched-off knob on its track, and the chosen chip beside an unchosen one.
            val offTrack = over(style.glassText.copy(alpha = 0.16f), row)
            assertTrue("off knob ${contrastOf(style.glassTextMuted, offTrack)}", contrastOf(style.glassTextMuted, offTrack) >= 3.0)
            assertTrue("chosen chip", contrastOf(style.tabActiveFill, row) >= 3.0)
        }
        val light = WiisStyle(ThemeSpec(), WiisFonts())
        assertEquals("light keeps its tile colour", light.tile, light.plainFill)
    }

    @Test fun `a wordmark whose accent can't be read takes a colour that can`() {
        val plain = WiisStyle(ThemeSpec(), WiisFonts())
        assertEquals(plain.accent, plain.logoColor(plain.background))
        val mine = WiisStyle(
            ThemeSpec.parse("""{"schema":3,"name":"Mine","colors":{"background":"#15141E","text":"#FFFFFF"},"glass":{"fill":"#FFFFFF","text":"#1E1B27"}}"""),
            WiisFonts(),
        )
        assertTrue(contrastOf(mine.logoColor(mine.background), mine.background) >= 3.0)
    }

    @Test fun `the card shade ends on the approved colours`() {
        val light = WiisStyle(ThemeSpec(), WiisFonts())
        assertEquals(Color(0xFFFFFFFF), shadeEnds(light).first)
        val dark = WiisStyle(ThemeSpec().resolve(true), WiisFonts())
        assertEquals(0xFF2A2E52.toInt(), shadeEnds(dark).first.toArgb())
        assertEquals(0xFF212542.toInt(), shadeEnds(dark).second.toArgb())
        assertEquals(0xFF15172C.toInt(), dark.glassLip.toArgb())
        assertEquals(0xFFD6D4EA.toInt(), light.glassLip.toArgb())
    }

    @Test fun `a theme without gloss takes the new look from its own glass`() {
        val four = ThemeSpec.parse("""{"schema":4,"name":"Mine","glass":{"fill":"#FFEECC"},"dark":{"glass":{"fill":"#331111"}}}""")
        assertEquals(GlossTokens(), four.gloss)
        assertEquals(DARK_GLOSS, four.dark.gloss)
        assertEquals(DARK_GLOSS, four.resolve(true).gloss)
        // An older theme has one palette, so its dark mode is its light one.
        val three = ThemeSpec.parse("""{"schema":3,"name":"Old","glass":{"fill":"#FFEECC"}}""")
        assertEquals(three.gloss, three.resolve(true).gloss)
        assertEquals("#FFEECC", three.resolve(true).glass.fill)
    }

    @Test fun `numbers out of range are held to it`() {
        val spec = ThemeSpec.parse(
            """{"schema":4,"gloss":{"shadeBottom":9,"lip":-3,"shadowRest":999,"tileHighlight":-1},"dark":{"gloss":{"shadowFocus":500,"shadowFar":4}}}""",
        )
        assertEquals(1f, spec.gloss.shadeBottom)
        assertEquals(0f, spec.gloss.lip)
        assertEquals(40f, spec.gloss.shadowRest)
        assertEquals(0f, spec.gloss.tileHighlight)
        assertEquals(40f, spec.dark.gloss.shadowFocus)
        assertEquals(1f, spec.dark.gloss.shadowFar)
    }

    @Test fun `text on a focused or pressed row has 4 and a half to 1 in dark mode`() {
        val style = WiisStyle(ThemeSpec().resolve(true), WiisFonts())
        val (top, bottom) = shadeEnds(style)
        for (card in listOf(top, bottom)) {
            val row = style.plainFillFocused.compositeOver(card)
            assertTrue("text", contrastOf(style.glassText, row) >= 4.5)
            assertTrue("muted ${contrastOf(style.glassTextMuted, row)}", contrastOf(style.glassTextMuted, row) >= 4.5)
        }
    }

    @Test fun `a card colour written as words on a row has 4 and a half to 1`() {
        for ((mode, spec) in modes) {
            val style = WiisStyle(spec, WiisFonts())
            val row = style.glassFill.compositeOver(style.background)
            for (card in DEFAULT_SYSTEM_COLORS.keys) {
                val words = style.textOnRow(spec.systemColor("card:$card"))
                assertTrue("$mode $card ${contrastOf(words, row)}", contrastOf(words, row) >= 4.5)
            }
        }
    }

    @Test fun `a card colour has 3 to 1 at both ends of the card shade`() {
        for ((mode, spec) in modes) {
            val style = WiisStyle(spec, WiisFonts())
            val (top, bottom) = shadeEnds(style)
            // Every console colour and a pale grey that just passes on the plain glass.
            for (c in DEFAULT_SYSTEM_COLORS.values.map(::colour) + Color(0xFF949494)) {
                val read = spec.readableOnGlass(c)
                for (end in listOf(top, bottom)) {
                    val ratio = contrastOf(read, end.compositeOver(style.background))
                    assertTrue("$mode $c $ratio", ratio >= 2.98)
                }
            }
        }
    }

    @Test fun `a solid drawing is split once per system`() {
        for (id in listOf("nes", "switch", "pad", "something else")) assertSame(consoleSolidDrawing(id), consoleSolidDrawing(id))
    }
}
