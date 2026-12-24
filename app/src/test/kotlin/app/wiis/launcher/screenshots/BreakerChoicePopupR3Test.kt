package app.wiis.launcher.screenshots

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.hasContentDescription
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker, launch round 2, third pass (4585c69): the choice popup cards after the "tallest card, widen with the font" change. Every test says what SHOULD hold.
 * Run with -Pscreenshots (like the other tests in this package).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerChoicePopupR3Test {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi") }

    private fun open(id: String, current: String, fontScale: Float, screen: String = "w833dp-h468dp") {
        RuntimeEnvironment.setQualifiers("+$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    }

    /** The cards of the popup, left to right: focusable nodes at least 100 dp tall (a Settings row is under 50 dp). (left, top, right, bottom) in px at 2 px per dp. */
    private fun cards(): List<List<Float>> =
        compose.onAllNodes(isFocusable(), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }.filter { it.height >= 200f }.sortedBy { it.left }
            .map { listOf(it.left, it.top, it.right, it.bottom) }

    /**
     * BREAK P3 (Medium). The card width is `min(176 * fontScale, share of the screen).coerceAtLeast(176 dp)`: the floor beats the screen. On a screen narrower than
     * 4 cards need (Android "Display size" at its largest makes the top screen 641 dp wide: 4 x 172 + gaps is 724 dp, the popup has 605 dp) the Row runs out
     * of width and the LAST card is squeezed to 43 dp, one letter per line, and since every card now takes the tallest card's height, all four become
     * 215 dp tall (123 dp at 833 dp wide). Repeat: Android Settings > Display > Display size > Largest; Wii-S Settings > Appearance > the Appearance row.
     * Should: all four cards are the same width and wide enough to read (at least 100 dp), whatever the screen.
     */
    @Test fun `the appearance cards keep their width when the screen is narrower`() {
        open("theme.appearance", "light", 1f, "w641dp-h360dp")
        val c = cards()
        val widths = c.map { (it[2] - it[0]) / 2 }
        assertTrue("expected 4 cards, got ${c.size}", c.size == 4)
        assertTrue("card widths in dp: $widths (the last is squeezed; heights ${c.map { (it[3] - it[1]) / 2 }})", widths.all { it >= 100f } && widths.max() - widths.min() < 1f)
    }

    /** Control: the same popup on the real 833 dp screen has four equal cards (123 dp tall). */
    @Test fun `control - the appearance cards are even on the top screen`() {
        open("theme.appearance", "light", 1f)
        val c = cards()
        val widths = c.map { it[2] - it[0] }; val heights = c.map { it[3] - it[1] }
        assertTrue("4 cards", c.size == 4)
        assertTrue("equal widths $widths", widths.max() - widths.min() < 2f)
        assertTrue("equal heights $heights", heights.max() - heights.min() < 2f)
    }

    /** Control: font scale 2 on the top screen: four even cards, all of them inside the 468 dp screen. */
    @Test fun `control - appearance at font scale 2 fits the screen`() {
        open("theme.appearance", "light", 1.3f)
        val c = cards()
        assertTrue("4 cards, got ${c.size}", c.size == 4)
        assertTrue("inside the screen: $c", c.all { it[0] >= 0f && it[2] <= 1666f && it[1] >= 0f && it[3] <= 936f })
        val heights = c.map { it[3] - it[1] }
        assertTrue("equal heights $heights", heights.max() - heights.min() < 2f)
    }

    /**
     * Judging the builder's change to the check-mark test: the old test measured the glyph against its circle; the new one asserts a 44 px circle (which `.size(22.dp)` makes
     * true whatever is drawn) and that no text "check" exists, so it would pass with NO check drawn at all. This one looks at the pixels: the circle is there, the mark's
     * colour appears in it, and it stays inside the circle, at font scale 2. (A control: it holds at 4585c69.)
     */
    @Test fun `control - the check mark is drawn inside its circle at font scale 2`() {
        open("launch.anim", "on", 1.3f)
        val circle = compose.onAllNodes(hasContentDescription("Current"), useUnmergedTree = true).fetchSemanticsNodes().last().boundsInRoot
        val file = java.io.File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots", "breaker-r3-check.png").also { it.parentFile?.mkdirs() }
        compose.onRoot().captureRoboImage(file.path)
        val whole = android.graphics.BitmapFactory.decodeFile(file.path)
        val bmp = android.graphics.Bitmap.createBitmap(whole, circle.left.toInt(), circle.top.toInt(), circle.width.toInt(), circle.height.toInt())
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        val ring = px[(h / 2) * w + 3]              // the circle's own colour, left of the mark
        fun far(a: Int, b: Int) = Math.abs(((a shr 16) and 255) - ((b shr 16) and 255)) + Math.abs(((a shr 8) and 255) - ((b shr 8) and 255)) + Math.abs((a and 255) - (b and 255)) > 120
        val cx = w / 2f; val cy = h / 2f; val r = w / 2f
        val mark = px.indices.filter { i -> val dx = (i % w) + 0.5f - cx; val dy = (i / w) + 0.5f - cy; dx * dx + dy * dy <= (0.8f * r) * (0.8f * r) && far(px[i], ring) }
        assertTrue("a drawn mark in the circle: ${mark.size} pixels differ from the circle colour", mark.size > 20)
    }
}
