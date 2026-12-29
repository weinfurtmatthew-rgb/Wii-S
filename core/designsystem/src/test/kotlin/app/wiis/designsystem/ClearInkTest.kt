package app.wiis.designsystem

import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clearer console colours: the values design/workbench.html's tabFill and clearOn give for the built-in theme. */
class ClearInkTest {
    /** [tab] is the deeper tab colour, or null where the console's own colour already takes white. */
    private class Inks(val tab: String?, val title: String)

    private val spec = ThemeSpec()
    private val glass = spec.glass.fill.toColorOr(androidx.compose.ui.graphics.Color.Black)

    private val workbench = mapOf(
        "nes" to Inks(null, "#C23D33"),
        "snes" to Inks(null, "#775CCC"),
        "n64" to Inks("#2BA862", "#289C5B"),
        "gb" to Inks("#859D31", "#859C31"),
        "gbc" to Inks(null, "#A847B8"),
        "gba" to Inks(null, "#4D5CD9"),
        "nds" to Inks("#229AF3", "#368ED0"),
        "n3ds" to Inks(null, "#C93F54"),
        "gc" to Inks(null, "#694ED9"),
        "wii" to Inks("#119FD7", "#369EC8"),
        "wiiu" to Inks("#219FBF", "#1D8DAA"),
        "switch" to Inks(null, "#D9404A"),
        "genesis" to Inks(null, "#285EC2"),
        "psx" to Inks("#8E94A9", "#9194A1"),
        "ps2" to Inks(null, "#344DB8"),
        "psp" to Inks(null, "#697380"),
        "xbox360" to Inks("#67A337", "#69A339"),
        "steam" to Inks(null, "#4D78CB"),
    )

    private fun color(hex: String) = hex.toColorOr(androidx.compose.ui.graphics.Color.Unspecified)

    @Test fun `light mode colours match the workbench`() {
        for ((id, inks) in workbench) {
            val c = spec.systemColor(id)
            assertEquals(id, inks.tab?.let(::color) ?: c, tabFill(c))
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

    @Test fun `a white drawing is 3 to 1 on every tab, and no tab is deepened further than it needs`() {
        for ((id, inks) in workbench) {
            val fill = tabFill(spec.systemColor(id))
            val ratio = contrastOf(androidx.compose.ui.graphics.Color.White, fill)
            assertTrue("$id $ratio", ratio >= 3.0)
            if (inks.tab != null) assertTrue("$id is deeper than it needs: $ratio", ratio < 3.2)
        }
        assertEquals(setOf("nds", "gb", "n64", "wii", "wiiu", "psx", "xbox360"), workbench.filterValues { it.tab != null }.keys)
    }

    @Test fun `dark mode's tabs take the same deeper colours, white 3 to 1 on each`() {
        val dark = spec.resolve(true)
        for ((id, inks) in workbench) {
            val fill = tabFill(dark.systemColor(id))
            assertTrue(id, contrastOf(androidx.compose.ui.graphics.Color.White, fill) >= 3.0)
            assertEquals(id, inks.tab?.let(::color) ?: dark.systemColor(id), fill)
        }
    }
}
