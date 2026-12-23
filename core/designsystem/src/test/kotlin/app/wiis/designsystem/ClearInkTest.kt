package app.wiis.designsystem

import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clearer console colours: the values design/workbench.html's tileInk, tabInk and clearOn give for the built-in theme. */
class ClearInkTest {
    private class Inks(val from: String, val to: String, val tab: String, val title: String)

    private val spec = ThemeSpec()
    private val glass = spec.glass.fill.toColorOr(androidx.compose.ui.graphics.Color.Black)

    private val workbench = mapOf(
        "nes" to Inks("#D92B1E", "#B22319", "#FFFFFF", "#C23D33"),
        "snes" to Inks("#7A55EE", "#6446C3", "#FFFFFF", "#775CCC"),
        "n64" to Inks("#23874F", "#1D6F41", "#23212D", "#289C5B"),
        "gb" to Inks("#6B7E28", "#586721", "#23212D", "#859C31"),
        "gbc" to Inks("#B92ED0", "#9826AB", "#FFFFFF", "#A847B8"),
        "gba" to Inks("#4C5EFF", "#3E4DD1", "#FFFFFF", "#4D5CD9"),
        "nds" to Inks("#0A77C9", "#0862A5", "#23212D", "#368ED0"),
        "n3ds" to Inks("#E11837", "#B9142D", "#FFFFFF", "#C93F54"),
        "gc" to Inks("#7452FF", "#5F43D1", "#FFFFFF", "#694ED9"),
        "wii" to Inks("#0D7FAC", "#0B688D", "#23212D", "#369EC8"),
        "wiiu" to Inks("#1A7E98", "#15677D", "#23212D", "#1D8DAA"),
        "switch" to Inks("#E90010", "#BF000D", "#FFFFFF", "#D9404A"),
        "genesis" to Inks("#2A6CE3", "#2259BA", "#FFFFFF", "#285EC2"),
        "psx" to Inks("#6E7691", "#5A6177", "#23212D", "#9194A1"),
        "ps2" to Inks("#3D5BD9", "#324BB2", "#FFFFFF", "#344DB8"),
        "psp" to Inks("#6A7584", "#57606C", "#FFFFFF", "#697380"),
        "xbox360" to Inks("#54852D", "#456D25", "#23212D", "#69A339"),
        "steam" to Inks("#2D6DEA", "#2559C0", "#FFFFFF", "#4D78CB"),
    )

    private fun color(hex: String) = hex.toColorOr(androidx.compose.ui.graphics.Color.Unspecified)

    @Test fun `light mode colours match the workbench`() {
        for ((id, inks) in workbench) {
            val c = spec.systemColor(id)
            assertEquals(id, listOf(color(inks.from), color(inks.to)), tileInk(c, glass, spec.systemTile.tint))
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

    @Test fun `dark mode's page title drawing is the colour a little darker, as before`() {
        val dark = spec.resolve(true)
        for (id in workbench.keys) {
            val own = dark.systemColor(id)
            assertEquals(id, mix(own, androidx.compose.ui.graphics.Color.Black, 0.15f), titleInk(own, color(dark.glass.fill)))
        }
    }

    @Test fun `dark glass keeps the white tab drawing`() {
        val dark = spec.resolve(true)
        for (id in workbench.keys) assertEquals(androidx.compose.ui.graphics.Color.White, tabInk(dark.systemColor(id), dark.glass.fill.toColorOr(androidx.compose.ui.graphics.Color.White)))
    }
}
