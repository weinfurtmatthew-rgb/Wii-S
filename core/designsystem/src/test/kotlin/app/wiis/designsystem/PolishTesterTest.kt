package app.wiis.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Tester, production polish round 1: checks 2, 7 and 30. */
class PolishTesterTest {
    private val spec = ThemeSpec()
    private val consoles = spec.systemColors.keys.toList() - "recent"

    @Test fun `the detailed drawing starts at 28 dp, at its own widths`() {
        assertEquals(18, consoles.size)
        for (id in consoles) {
            val (small, smallWidth) = consoleDrawing(id, 27.9f, 2.4f)
            val (big, bigWidth) = consoleDrawing(id, 28f, 2.4f)
            assertEquals("$id small takes the caller's width", 2.4f, smallWidth, 0f)
            assertEquals("$id large takes 1.6", 1.6f, bigWidth, 0f)
            assertNotEquals("$id has two drawings", small.size to small.map { it.path.getBounds() }, big.size to big.map { it.path.getBounds() })
        }
        assertEquals(1.6f, consoleDrawing("all", 150f, 1.2f).second, 0f)
        assertEquals(1.2f, consoleDrawing("all", 20f, 1.2f).second, 0f)
    }

    @Test fun `an unknown id draws the pad`() {
        for (size in listOf(20f, 40f)) {
            assertTrue(consoleDrawing("something else", size, 2f).first === consoleDrawing("pad", size, 2f).first)
        }
    }

    private fun ratios(dark: Boolean): Map<String, Pair<Double, Double>> {
        val t = spec.resolve(dark)
        val bg = t.colors.background.toColorOr(Color.Black)
        val card = t.glass.fill.toColorOr(Color.White).copy(alpha = t.glass.opacity).compositeOver(bg)
        val fill = t.glass.fill.toColorOr(Color.White).copy(alpha = 1f)
        return (consoles + "accent").associateWith { id ->
            val c = if (id == "accent") t.colors.accent.toColorOr(Color.Red) else t.systemColor(id)
            val stats = contrastOf(t.readableOnGlass(c), card)
            // The page title's glyph, as HeroHome draws it: clearOn only on light glass.
            val ink = mix(c, Color.Black, 0.15f)
            val title = contrastOf(if (dark) ink else clearOn(ink, fill), card)
            stats to title
        }
    }

    @Test fun `stats colour is 3 to 1 on the card for every console, light and dark`() {
        for (dark in listOf(false, true)) {
            val r = ratios(dark)
            println((if (dark) "dark  " else "light ") + r.entries.joinToString { "%s stats %.2f title %.2f".format(Locale.US, it.key, it.value.first, it.value.second) })
            r.forEach { (id, v) -> assertTrue("stats $id ${if (dark) "dark" else "light"} ${v.first}", v.first >= 3.0) }
        }
    }

    @Test fun `the page title colour is 3 to 1 in light mode`() {
        ratios(false).filterKeys { it != "accent" }.forEach { (id, v) -> assertTrue("title $id ${v.second}", v.second >= 3.0) }
    }
}
