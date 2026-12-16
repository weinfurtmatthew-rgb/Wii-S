package app.wiis.launcher.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.toColorOr
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A card's colour is a graphic on the glass (its edge, its drawing, a switch that is on): it needs
 * 3:1 against the glass of every theme that ships in design/themes, in light and dark, not only the
 * default. Draft 1 and Draft 2 paint "recent" yellow (#FFD24A) on white glass.
 */
class ShippedThemesCardColourTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = if (a.luminance() >= b.luminance()) a to b else b to a
        return (hi.luminance() + 0.05f) / (lo.luminance() + 0.05f)
    }

    @Test fun everyShippedThemeKeepsCardColoursReadable() {
        val failures = mutableListOf<String>()
        File("../design/themes").listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }.forEach { file ->
            val parsed = ThemeSpec.parse(file.readText())
            listOf(false, true).forEach { dark ->
                val spec = parsed.resolve(dark)
                val bg = spec.colors.background.toColorOr(Color.Black)
                val glass = spec.glass.fill.toColorOr(Color.White).copy(alpha = spec.glass.opacity.coerceIn(0f, 1f)).compositeOver(bg)
                SettingsTree.cards.forEach { card ->
                    val c = spec.systemColor(card.colour)
                    val ratio = contrast(c, glass)
                    if (ratio < 3f) failures += "${file.name} ${if (dark) "dark" else "light"} ${card.id}: %.2f:1".format(ratio)
                }
            }
        }
        assertTrue("card colours under 3:1 on the glass:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
