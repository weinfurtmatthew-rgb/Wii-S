package app.wiis.launcher.screenshots

import app.wiis.designsystem.drawFocusEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasClickAction
import org.robolectric.RuntimeEnvironment
import app.wiis.launcher.ui.HINT_PILL_TAG
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The new look: the Settings cards' 2 dp colour outline is over the card's rim and lip, whole on every side. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookCardOutlineTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); graph.setAppearance("system") }

    private fun show(dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        graph.setAppearance(if (dark) "dark" else "light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
            }
        }
        repeat(40) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }
    }

    private fun shot(name: String): android.graphics.Bitmap {
        val file = File(out, "$name.png")
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path)
    }

    private fun colourOf(card: Int, dark: Boolean) = graph.themes.spec.value.resolve(dark).systemColor(SettingsTree.cards[card].colour).toArgb()

    /** All four pixel rows of the outline (2 dp at 2x), in the middle of each side of the box. */
    private fun assertOutline(shot: android.graphics.Bitmap, left: Int, top: Int, right: Int, bottom: Int, colour: Int) {
        val x = (left + right) / 2
        val y = (top + bottom) / 2
        for (depth in 0..3) {
            listOf("top" to shot.getPixel(x, top + depth), "bottom" to shot.getPixel(x, bottom - 1 - depth), "left" to shot.getPixel(left + depth, y), "right" to shot.getPixel(right - 1 - depth, y))
                .forEach { (side, p) ->
                    val off = maxOf(
                        kotlin.math.abs(android.graphics.Color.red(p) - android.graphics.Color.red(colour)),
                        kotlin.math.abs(android.graphics.Color.green(p) - android.graphics.Color.green(colour)),
                        kotlin.math.abs(android.graphics.Color.blue(p) - android.graphics.Color.blue(colour)),
                    )
                    assertTrue("$side, $depth px in: ${Integer.toHexString(p)} for ${Integer.toHexString(colour)}", off <= 6)
                }
        }
    }

    private fun landing(dark: Boolean) {
        graph.shared.openSettings(SettingsRoute())
        show(dark) { val r by graph.shared.settings.collectAsState(); r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) } }
        val image = shot("newlook-settings-outline${if (dark) "-dark" else ""}")
        val cards = compose.onAllNodes(isFocusable()).fetchSemanticsNodes().map { it.boundsInRoot }
            .filter { it.width > 300f && it.height > 300f }.sortedBy { it.left }
        assertTrue("three cards, ${cards.size}", cards.size == 3)
        // The first has focus and shows the ring instead.
        for (i in 1..2) assertOutline(image, cards[i].left.toInt(), cards[i].top.toInt(), cards[i].right.toInt(), cards[i].bottom.toInt(), colourOf(i, dark))
    }

    @Test fun `the landing cards' outlines are whole`() = landing(false)
    @Test fun `the landing cards' outlines are whole in dark mode`() = landing(true)

    private fun bottom(dark: Boolean) {
        val card = SettingsTree.cards.first()
        graph.shared.openSettings(SettingsRoute(card.id, card.rows.first().id))
        show(dark) { val r by graph.shared.settings.collectAsState(); r?.let { SettingsBottom(it) } }
        val image = shot("newlook-settings-bottom-outline${if (dark) "-dark" else ""}")
        // 20 dp in at the sides, 16 at the top; the two buttons (56 dp), their 14 dp gap and 16 dp below.
        assertOutline(image, 40, 32, image.width - 40, image.height - 2 * (16 + 56 + 14), colourOf(0, dark))
    }

    @Test @Config(qualifiers = "w538dp-h468dp-land-xhdpi") fun `the bottom card's outline is whole`() = bottom(false)
    @Test @Config(qualifiers = "w538dp-h468dp-land-xhdpi") fun `the bottom card's outline is whole in dark mode`() = bottom(true)

    /** Settings' hint pill stands 10 dp off the screen's foot, as Home's pills do (its rim is the colour looked for). */
    @Test fun `the hint pill stands clear of the screen's foot`() {
        graph.shared.openSettings(SettingsRoute())
        show(true) { val r by graph.shared.settings.collectAsState(); r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) } }
        val image = shot("newlook-settings-pill-gap")
        val rim = 0xFF454B78.toInt()
        fun isRim(p: Int) = maxOf(
            kotlin.math.abs(android.graphics.Color.red(p) - android.graphics.Color.red(rim)),
            kotlin.math.abs(android.graphics.Color.green(p) - android.graphics.Color.green(rim)),
            kotlin.math.abs(android.graphics.Color.blue(p) - android.graphics.Color.blue(rim)),
        ) <= 8
        // The lowest rim-coloured pixel in the right-hand third, under the cards: the pill's foot.
        val lowest = (image.height - 1 downTo image.height - 100).first { y -> (image.width * 2 / 3 until image.width).any { isRim(image.getPixel(it, y)) } }
        val gap = (image.height - 1 - lowest) / 2f
        assertTrue("$gap dp between the pill and the screen's foot", gap in 9f..11f)
    }

    /** What is over the pill (the landing page's cards, a section's rows) ends at least 8 dp above it. */
    private fun pillClearsThePage(scale: Float, route: SettingsRoute, name: String) {
        RuntimeEnvironment.setFontScale(scale)
        try {
            graph.shared.openSettings(route)
            show(true) { val r by graph.shared.settings.collectAsState(); r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) } }
            shot(name)
            val pill = compose.onNodeWithTag(HINT_PILL_TAG).fetchSemanticsNode().boundsInRoot
            val above = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.top < pill.top && it.height > 0 }
            val gap = (pill.top - above.maxOf { it.bottom }) / compose.density.density
            assertTrue("$gap dp between the page and the hint pill", gap >= 8f)
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test fun `the hint pill stands clear of the cards`() = pillClearsThePage(1f, SettingsRoute(), "newlook-settings-pill-over")
    @Test fun `the hint pill stands clear of the cards at large text`() = pillClearsThePage(1.3f, SettingsRoute(), "newlook-settings-pill-over-13x")
    @Test fun `the hint pill stands clear of a section's rows`() = pillClearsThePage(1f, SettingsRoute("wiis", "clock"), "newlook-settings-pill-card")
    @Test fun `the hint pill stands clear of a section's rows at large text`() = pillClearsThePage(1.3f, SettingsRoute("wiis", "clock"), "newlook-settings-pill-card-13x")

    // ---- The line inside the focus ring, on light cards --------------------------------------------

    private val line = 0xFF23212D.toInt()

    /** A focused 100 dp tile: the pixels just left of it, at mid height, from its edge outwards. */
    private fun outside(dark: Boolean): List<Int> {
        val requester = androidx.compose.ui.focus.FocusRequester()
        show(dark) {
            LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { }; requester.requestFocus() }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                app.wiis.designsystem.WiisTile(onClick = {}, grow = false, modifier = Modifier.size(100.dp).testTag("tile").focusRequester(requester)) {}
            }
        }
        val bounds = compose.onNodeWithTag("tile").fetchSemanticsNode().boundsInRoot
        val shot = shot("newlook-ring-line-${if (dark) "dark" else "light"}")
        return (1..8).map { shot.getPixel(bounds.left.toInt() - it, bounds.center.y.toInt()) }
    }

    @Test fun theRingHasADarkLineInsideItOnLightCards() {
        val px = outside(false)
        // 1 dp of line filling the gap (2 px at 2x), then the mint.
        assertTrue(px.joinToString { Integer.toHexString(it) }, px[0] == line && px[1] == line)
        assertTrue(px.joinToString { Integer.toHexString(it) }, px.subList(3, 8).all { it == 0xFF3FD39A.toInt() })
    }

    @Test fun theRingHasNoLineOnDarkCards() {
        val px = outside(true)
        assertTrue(px.joinToString { Integer.toHexString(it) }, px.none { it == line } && px[4] == 0xFF3FD39A.toInt())
    }

    @Test fun theLineStaysAgainstTheRingAndIsLeftOutWithoutAGapOrARing() {
        show(false) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                drawRect(Color.White)
                val tile = androidx.compose.ui.geometry.Size(100f, 100f)
                fun edge(y: Float, gap: Float, ring: Float, width: Float) = drawFocusEdge(Color.Black, 1f, androidx.compose.ui.geometry.Offset(100f, y), tile, 0f, gap, ring, width)
                edge(20f, 8f, 6f, 2f)
                edge(220f, 0f, 6f, 2f)
                edge(420f, 2f, 0f, 2f)
                edge(620f, 2f, 6f, 0f)
            }
        }
        val shot = shot("newlook-ring-line-themed")
        fun dark(x: Int, y: Int) = android.graphics.Color.red(shot.getPixel(x, y)) < 128
        // A 8 px gap: clear of the target for 6 px, then the 2 px line and 1 px under the ring.
        assertTrue((1..5).none { dark(100 - it, 70) })
        assertTrue(dark(100 - 7, 70) && dark(100 - 8, 70))
        for (y in listOf(270, 470, 670)) assertTrue("$y", (1..10).none { dark(100 - it, y) })
    }
}
