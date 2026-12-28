package app.wiis.designsystem

import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clearer console colours: the values design/workbench.html's tileInk, tabInk and clearOn give for the built-in theme. */
class ClearInkTest {
    private class Inks(val tab: String, val title: String)

    private val spec = ThemeSpec()
    private val glass = spec.glass.fill.toColorOr(androidx.compose.ui.graphics.Color.Black)

    private val workbench = mapOf(
        "nes" to Inks("#FFFFFF", "#C23D33"),
        "snes" to Inks("#FFFFFF", "#775CCC"),
        "n64" to Inks("#23212D", "#289C5B"),
        "gb" to Inks("#23212D", "#859C31"),
        "gbc" to Inks("#FFFFFF", "#A847B8"),
        "gba" to Inks("#FFFFFF", "#4D5CD9"),
        "nds" to Inks("#23212D", "#368ED0"),
        "n3ds" to Inks("#FFFFFF", "#C93F54"),
        "gc" to Inks("#FFFFFF", "#694ED9"),
        "wii" to Inks("#23212D", "#369EC8"),
        "wiiu" to Inks("#23212D", "#1D8DAA"),
        "switch" to Inks("#FFFFFF", "#D9404A"),
        "genesis" to Inks("#FFFFFF", "#285EC2"),
        "psx" to Inks("#23212D", "#9194A1"),
        "ps2" to Inks("#FFFFFF", "#344DB8"),
        "psp" to Inks("#FFFFFF", "#697380"),
        "xbox360" to Inks("#23212D", "#69A339"),
        "steam" to Inks("#FFFFFF", "#4D78CB"),
    )

    private fun color(hex: String) = hex.toColorOr(androidx.compose.ui.graphics.Color.Unspecified)

    @Test fun `light mode colours match the workbench`() {
        for ((id, inks) in workbench) {
            val c = spec.systemColor(id)
            assertEquals(id, color(inks.tab), tabInk(c, glass))
            assertEquals(id, color(inks.title), clearOn(mix(c, androidx.compose.ui.graphics.Color.Black, 0.15f), glass))
        }
    }

    @Test fun `a clear colour has 3 to 1 on the glass`() {
        for (id in workbench.keys) assertTrue(id, contrastOf(clearOn(spec.systemColor(id), glass), glass) >= 3.0)
    }

    @Test fun `every console's page title drawing is 3 to 1 on the card in light mode`() {
        val t = spec.resolve(false)
        val fill = color(t.glass.fill)
        val card = fill.copy(alpha = t.glass.opacity).compositeOver(color(t.colors.background))
        for (id in workbench.keys) {
            val ratio = contrastOf(titleInk(t.systemColor(id), fill), card)
            assertTrue("$id $ratio", ratio >= 3.0)
        }
        for ((id, inks) in workbench) assertEquals(id, color(inks.title), titleInk(spec.systemColor(id), glass))
    }

    @Test fun `dark mode's page title drawing is lightened to 3 to 1 on the card, and no further than it needs`() {
        val dark = spec.resolve(true)
        val fill = color(dark.glass.fill)
        var lightened = 0
        for (id in workbench.keys) {
            val own = dark.systemColor(id)
            val base = mix(own, androidx.compose.ui.graphics.Color.Black, 0.15f)
            val ink = titleInk(own, fill)
            assertTrue("$id ${contrastOf(ink, fill)}", contrastOf(ink, fill) >= 3.0)
            if (contrastOf(base, fill) >= 3.0) assertEquals(id, base, ink) else {
                lightened++
                assertTrue("$id is lightened more than it needs", contrastOf(ink, fill) < 3.2)
            }
        }
        assertTrue("no drawing needed it", lightened > 0)
    }

    @Test fun `dark glass keeps the white tab drawing`() {
        val dark = spec.resolve(true)
        for (id in workbench.keys) assertEquals(androidx.compose.ui.graphics.Color.White, tabInk(dark.systemColor(id), dark.glass.fill.toColorOr(androidx.compose.ui.graphics.Color.White)))
    }
}
