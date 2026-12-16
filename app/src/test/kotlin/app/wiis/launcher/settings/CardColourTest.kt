package app.wiis.launcher.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.wiis.designsystem.DEFAULT_SYSTEM_COLORS
import app.wiis.designsystem.toColorOr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The three card colours come from the theme's system colours, differ, and stay readable as graphics (3:1) on both themes' glass. */
class CardColourTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = if (a.luminance() >= b.luminance()) a to b else b to a
        return (hi.luminance() + 0.05f) / (lo.luminance() + 0.05f)
    }

    private val lightGlass = Color(0xFFFFFFFF)
    private val darkGlass = Color(0xFF23222D)

    @Test fun everyCardHasItsOwnSystemColour() {
        val ids = SettingsTree.cards.map { it.colour.removePrefix("card:") }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { assertTrue("$it is a system colour", it in DEFAULT_SYSTEM_COLORS) }
    }

    @Test fun cardColoursKeepGraphicsContrast() {
        SettingsTree.cards.forEach { card ->
            val c = DEFAULT_SYSTEM_COLORS.getValue(card.colour.removePrefix("card:")).toColorOr(Color.Magenta)
            assertTrue("${card.id} on light glass", contrast(c, lightGlass) >= 3f)
            assertTrue("${card.id} on dark glass", contrast(c, darkGlass) >= 3f)
        }
    }
}
