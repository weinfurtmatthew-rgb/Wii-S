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

/** Round 4 breaker: the card-colour guard with colours that have their own alpha, junk strings and extreme glass. */
class CardColourRound4Test {
    private fun ratio(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)
    private val junk = listOf("", "#", "red", "#GGGGGG", "#12345", "#FFFFFFFFF", "-12345", "+12345", "#-1234567", "  #E4483C  ", "0x00FF00", "rgb(1,2,3)", "\u0000", "#٣٣٣٣٣٣")

    private fun hex8(r: Random) = "#%08X".format(r.nextInt())

    /** Whatever alpha the theme's colour and glass fill carry (the background is opaque: a translucent one has no defined contrast), the card colour comes back opaque and 3:1 on the glass it sits on (glass painted over the opaque background). */
    @Test fun alphaEverywhereStaysOpaqueAndReadable() {
        val r = Random(11)
        val bad = mutableListOf<String>()
        repeat(4000) {
            val bg = "#%06X".format(r.nextInt(0x1000000)); val fill = hex8(r); val op = r.nextFloat(); val c = hex8(r)
            val spec = ThemeSpec(colors = ColorTokens(background = bg), glass = GlassTokens(fill = fill, opacity = op), systemColors = mapOf("recent" to c))
            val out = spec.systemColor("card:recent")
            val screenBg = bg.toColorOr(Color.Black)
            val glass = fill.toColorOr(Color.White).copy(alpha = op).compositeOver(screenBg)
            if (out.alpha != 1f) bad += "alpha ${out.alpha} bg=$bg fill=$fill op=$op c=$c"
            else if (ratio(out, glass) < 3f - 0.01f) bad += "bg=$bg fill=$fill op=$op c=$c -> %.2f".format(ratio(out, glass))
        }
        assertTrue("${bad.size} of 4000, e.g. ${bad.take(4)}", bad.isEmpty())
    }

    @Test fun junkStringsNeverCrashAndFallBack() {
        for (j in junk) {
            val spec = ThemeSpec(colors = ColorTokens(background = j, accent = j), glass = GlassTokens(fill = j, opacity = -3f), systemColors = mapOf("recent" to j, "snes" to j, "nes" to j))
            for (id in listOf("card:recent", "card:snes", "card:nes", "card:nope", "card:", "card:card:recent")) {
                val c = spec.systemColor(id)
                assertEquals("junk '$j' $id", 1f, c.alpha)
                assertTrue("junk '$j' $id gave $c", !c.red.isNaN() && !c.green.isNaN() && !c.blue.isNaN())
            }
        }
    }

    /** Glass opacity outside 0..1 and mid-grey glass (the hardest case for 3:1) still end readable. */
    @Test fun extremeGlassStaysReadable() {
        for (op in listOf(-5f, 0f, 1f, 7f)) for (g in listOf("#777777", "#767676", "#757575", "#000000", "#FFFFFF", "#808080")) for (c in listOf("#777777", "#000000", "#FFFFFF", "#FF00FF", "#00FF00")) {
            val spec = ThemeSpec(colors = ColorTokens(background = g), glass = GlassTokens(fill = g, opacity = op), systemColors = mapOf("recent" to c))
            val out = spec.systemColor("card:recent")
            val glass = g.toColorOr(Color.White).copy(alpha = op.coerceIn(0f, 1f)).compositeOver(g.toColorOr(Color.Black))
            assertTrue("op=$op glass=$g c=$c -> $out %.2f".format(ratio(out, glass)), ratio(out, glass) >= 3f - 0.01f && out.alpha == 1f)
        }
    }
}
