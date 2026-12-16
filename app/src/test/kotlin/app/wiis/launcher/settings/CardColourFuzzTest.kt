package app.wiis.launcher.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.wiis.designsystem.ColorTokens
import app.wiis.designsystem.GlassTokens
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.toColorOr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The card-colour guard holds for any glass, background and colour, and "card:" never changes a plain system id. */
class CardColourFuzzTest {
    private fun hex(r: Random) = "#%06X".format(r.nextInt(0x1000000))
    private fun ratio(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    @Test fun guardedColourIsAlwaysReadable() {
        val r = Random(7)
        val bad = mutableListOf<String>()
        repeat(2000) {
            val bg = hex(r); val fill = hex(r); val op = r.nextFloat(); val c = hex(r)
            val spec = ThemeSpec(
                colors = ColorTokens(background = bg, accent = hex(r)),
                glass = GlassTokens(fill = fill, opacity = op),
                systemColors = mapOf("recent" to c),
            )
            val out = spec.systemColor("card:recent")
            val glass = fill.toColorOr(Color.Magenta).copy(alpha = op).compositeOver(bg.toColorOr(Color.Magenta))
            if (ratio(out, glass) < 3f - 0.01f) bad += "bg=$bg fill=$fill op=$op c=$c -> %.2f".format(ratio(out, glass))
        }
        assertTrue("under 3:1: ${bad.take(5)} (${bad.size})", bad.isEmpty())
    }

    @Test fun plainIdsAreUntouchedAndUnknownCardIdsFallBack() {
        val spec = ThemeSpec(systemColors = mapOf("nes" to "#E4483C"))
        assertEquals(spec.systemColor("nes"), Color(0xFFE4483C))
        // A theme with no colour for the card at all still gives a readable colour (the accent, guarded), never a crash.
        val out = spec.systemColor("card:recent")
        assertTrue(out.alpha == 1f)
    }

    @Test fun missingSystemColoursKeepThreeDistinctCards() {
        // A theme that lists no system colours: all three cards fall back to the accent, so they look identical.
        val spec = ThemeSpec(systemColors = emptyMap())
        val colours = SettingsTree.cards.map { spec.systemColor(it.colour) }.toSet()
        assertTrue("three cards, ${colours.size} colour(s)", colours.size == 3)
    }

    /** A theme colour with its own alpha ("#00E4483C", 8 digits are accepted) must not make a card's edge, drawing or switch vanish. */
    @Test fun translucentSystemColourStaysVisible() {
        val spec = ThemeSpec(systemColors = mapOf("recent" to "#00008CB4", "snes" to "#408C6CF0"))
        val glass = spec.glass.fill.toColorOr(Color.White).copy(alpha = spec.glass.opacity).compositeOver(spec.colors.background.toColorOr(Color.Black))
        for (id in listOf("card:recent", "card:snes")) {
            val c = spec.systemColor(id)
            val shown = c.compositeOver(glass)
            assertTrue("$id has alpha ${c.alpha}: on the glass it is %.2f:1".format(ratio(shown, glass)), ratio(shown, glass) >= 3f)
        }
    }
}
