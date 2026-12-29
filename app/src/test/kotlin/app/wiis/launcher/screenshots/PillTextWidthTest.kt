package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.settings.QuickMorph
import app.wiis.launcher.settings.quick.panelBatteryStyle
import app.wiis.launcher.settings.quick.panelTimeStyle
import app.wiis.launcher.settings.quick.rememberTextWidths
import app.wiis.launcher.ui.statusPillText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The time and percentage as they travel from the pill to the quick panel: drawn in two styles, to one width. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w833dp-h468dp-land-xhdpi")
class PillTextWidthTest {
    @get:Rule val compose = createComposeRule()

    private class Case(val pill: Float, val header: Float, val growth: Float, var drawnPill: Int = 0, var drawnHeader: Int = 0)

    /** The widths the flyers work from, and the widths the Texts that draw them really come out at. */
    private fun measured(): List<Case> {
        val texts = listOf("8:52 PM", "12:00 AM", "23:48", "7%", "76%", "100%")
        val cases = arrayOfNulls<Case>(texts.size)
        compose.setContent {
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                val pill = statusPillText(style)
                Column {
                    texts.forEachIndexed { i, text ->
                        val header: TextStyle = if ('%' in text) panelBatteryStyle(style) else panelTimeStyle(style)
                        val (pw, hw) = rememberTextWidths(text, pill, header)
                        val growth = with(LocalDensity.current) { header.fontSize.toPx() / pill.fontSize.toPx() }
                        cases[i] = cases[i] ?: Case(pw, hw, growth)
                        Text(text, Modifier.testTag("pill$i"), style = pill, maxLines = 1, softWrap = false)
                        Text(text, Modifier.testTag("header$i"), style = header, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        compose.waitForIdle()
        fun drawn(tag: String): Int {
            val into = mutableListOf<TextLayoutResult>()
            compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(into)
            return into.first().size.width
        }
        return cases.mapIndexed { i, c -> c!!.also { it.drawnPill = drawn("pill$i"); it.drawnHeader = drawn("header$i") } }
    }

    @Test fun neitherStyleIsSquashedOrStretched() {
        for (c in measured()) {
            for (i in 0..100) {
                val p = i / 100f
                val grow = 1f + (c.growth - 1f) * p
                val wide = QuickMorph.textWidth(c.pill, c.header, c.growth, grow, p)
                // Across over down, for the layer that shows at p.
                val shape = if (QuickMorph.pillStyleAlpha(p) == 1f) (wide / c.pill) / grow else (wide / c.header) / (grow / c.growth)
                assertTrue("at $p a layer is drawn $shape times as wide as its font makes it (${c.pill} to ${c.header} x ${c.growth})", shape in 0.95f..1.05f)
            }
        }
    }

    @Test fun theSwapDoesNotJump() {
        for (c in measured()) {
            val grow = 1f + (c.growth - 1f) * 0.5f
            val wide = QuickMorph.textWidth(c.pill, c.header, c.growth, grow, 0.5f)
            assertEquals(c.drawnPill * (wide / c.pill), c.drawnHeader * (wide / c.header), 1f)
        }
    }
}
