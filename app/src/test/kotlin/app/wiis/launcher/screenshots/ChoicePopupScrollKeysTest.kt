package app.wiis.launcher.screenshots

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launch round 2, fix round 3 (tester): on a short screen the capped choice popup's card row scrolls from the controller. Down scrolls it forward, Up back,
 * and neither does anything when the row is already at that end (so focus can still move). Keys go to the root, as the controller's do.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ChoicePopupScrollKeysTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi") }

    private fun open(fontScale: Float, id: String = "launch.anim", current: String = "on", screen: String? = "w833dp-h360dp") {
        // At 1.3x every row of cards fits the Thor's screen: a lower one makes it scroll.
        if (screen != null) RuntimeEnvironment.setQualifiers("+$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        advance(2_000)
    }

    private fun advance(ms: Int) { var left = ms; while (left > 0) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); left -= 50 }; Thread.sleep(20) }
    private fun press(k: Key, settle: Int = 700) { compose.onRoot().performKeyInput { pressKey(k) }; advance(settle) }
    private fun cardTop() = compose.onAllNodes(isFocusable(), useUnmergedTree = true).fetchSemanticsNodes()
        .filter { it.boundsInRoot.width > 150f && it.boundsInRoot.height > 100f }.minOf { it.boundsInRoot.top }

    @Test fun `at 13x Up and Down scroll the card row, and at either end the key does nothing`() {
        open(1.3f)
        // Taking focus brings the focused card into view, so the row starts scrolled to its end: Up goes back first.
        val atEnd = cardTop()
        press(Key.DirectionDown)
        assertEquals("Down at the end does nothing", atEnd, cardTop(), 0.5f)
        press(Key.DirectionUp)
        val up1 = cardTop()
        assertTrue("Up scrolled the row back (cards moved down): $atEnd -> $up1", up1 > atEnd)
        repeat(8) { press(Key.DirectionUp) }
        val start = cardTop()
        press(Key.DirectionUp)
        assertEquals("Up at the start does nothing", start, cardTop(), 0.5f)
        press(Key.DirectionDown)
        assertTrue("Down scrolled forward again", cardTop() < start)
        repeat(8) { press(Key.DirectionDown) }
        assertEquals("Down all the way is the end again", atEnd, cardTop(), 0.5f)
    }

    private fun range() = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange] }.filter { it.maxValue() > 0f }

    /** Round 2: a card row that overflows by more than 60 dp would open with its titles out of sight, so it is the list instead. */
    @Config(qualifiers = "w833dp-h200dp-land-xhdpi") @Test fun `a row that would overflow by more than 60 dp is a list`() {
        open(1.3f, "theme.appearance", "light", screen = null)
        val focused = compose.onNode(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("a list row, not a card: $focused", focused.height < 150f)
    }

    /**
     * Accepted by the user 2026-12-22: at large text a focused card taller than the row opens at the card's end; the top fade covers the card's top until Up.
     * Shown on a lower screen: since the theme's name left the first card, these cards fit whole at 468 dp.
     */
    @Test fun `at 13x the row opens at the card's end and Up brings its top back`() {
        open(1.3f, "theme.appearance", "dark", screen = "w833dp-h270dp")
        val before = range().last()
        assertTrue("the row scrolls at 1.3x", before.maxValue() > 0f)
        assertEquals("it opens at the card's end (its bottom and ring in view), so the top fade is on", before.maxValue(), before.value(), 0.5f)
        val was = before.value()
        press(Key.DirectionUp)
        assertEquals("one Up (60 dp, 120 px) brings the top back", maxOf(0f, was - 120f), range().last().value(), 2f)
    }

    /** What Up has uncovered stays uncovered while focus moves along the cards. */
    private fun sidewaysKeepsTheScroll(screen: String, id: String, current: String, sideways: Key) {
        open(1.3f, id, current, screen)
        fun at() = range().last().value()
        val end = range().last().maxValue()
        assertEquals("opens at the end", end, at(), 0.5f)
        press(Key.DirectionUp); press(Key.DirectionUp)
        val up = at()
        assertTrue("Up scrolled the row: $end -> $up", up < end)
        press(sideways)
        assertEquals("$sideways leaves the row where Up put it", up, at(), 0.5f)
    }

    @Test fun `after Up, Right leaves the row where it is`() = sidewaysKeepsTheScroll("w833dp-h360dp", "launch.anim", "on", Key.DirectionRight)
    @Test fun `after Up, Left leaves the row where it is`() = sidewaysKeepsTheScroll("w833dp-h270dp", "theme.appearance", "light", Key.DirectionLeft)

    private fun reopened(afterMs: Int) {
        open(1.3f)
        val end = range().last().maxValue()
        press(Key.DirectionUp); press(Key.DirectionUp)
        press(Key.ButtonB, afterMs)
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice("launch.anim", "on")))
        advance(2_000)
        assertEquals("opened again, at the end", end, range().last().value(), 0.5f)
        press(Key.DirectionRight)
        assertEquals("and sideways stays there", end, range().last().value(), 0.5f)
    }

    @Test fun `a popup opened again starts at the end`() = reopened(2_000)
    @Test fun `a popup opened again while it is still closing starts at the end`() = reopened(50)

    /**
     * The focused card bobs while it idles, so one picture is not enough: the ring is measured every 100 ms over 4 s. Returns the thinnest the ring
     * gets at the top (pixels, on the column through the card's middle), the thickness of its side, and when that was.
     */
    private fun thinnestTop(scale: Float, screen: String, id: String, current: String): Triple<Int, Int, Int> {
        open(scale, id, current, screen)
        val file = java.io.File.createTempFile("ring", ".png")
        var worst = Triple(Int.MAX_VALUE, 0, 0)
        for (t in 0 until 4_000 step 100) {
            compose.mainClock.advanceTimeBy(100); compose.waitForIdle()
            compose.onRoot().captureRoboImage(file.path)
            val img = android.graphics.BitmapFactory.decodeFile(file.path)
            fun mint(x: Int, y: Int): Boolean { val p = img.getPixel(x, y); val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255; return g > r + 80 && g > b + 30 }
            val box = compose.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
            val cx = ((box.left + box.right) / 2).toInt(); val cy = ((box.top + box.bottom) / 2).toInt()
            val top = (maxOf(0, box.top.toInt() - 45)..box.top.toInt() + 20).count { mint(cx, it) }
            val left = (maxOf(0, box.left.toInt() - 45)..box.left.toInt() + 20).count { mint(it, cy) }
            if (top < worst.first) worst = Triple(top, left, t)
        }
        file.delete()
        return worst
    }

    private fun ringNotCut(scale: Float, screen: String = "w833dp-h468dp", id: String = "theme.appearance", current: String = "light") {
        val (top, left, at) = thinnestTop(scale, screen, id, current)
        println("RING $id $screen $scale thinnest top $top px, side $left px, at +$at ms")
        assertTrue("$id at ${scale}x on $screen: the focus ring is only $top px at the top ($left px at the side), $at ms into the bob", top >= left - 1)
    }

    @Test fun `the ring's top is never cut while the card bobs, appearance 1x`() = ringNotCut(1f)
    @Test fun `the ring's top is never cut while the card bobs, launch 1x`() = ringNotCut(1f, id = "launch.anim", current = "on")
    @Test fun `the ring's top is never cut while the card bobs, appearance 1_3x`() = ringNotCut(1.3f)
    @Test fun `the ring's top is never cut while the card bobs, appearance 1_3x on a narrow screen`() = ringNotCut(1.3f, "w641dp-h468dp")
    @Test fun `the ring's top is never cut while the card bobs, launch 1_3x on a narrow screen`() = ringNotCut(1.3f, "w641dp-h468dp", "launch.anim", "on")

    private fun focusShot(name: String, scale: Float, id: String = "launch.anim", current: String = "on") {
        open(scale, id, current, screen = null)
        val dir = java.io.File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        compose.onRoot().captureRoboImage(java.io.File(dir, "$name.png").path)
        assertTrue("one card has focus", compose.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes().size == 1)
    }
    @Test fun `focused card shot 1x`() = focusShot("choice-r3-focused-1.0x-light", 1f)
    @Test fun `focused card shot 13x`() = focusShot("choice-r3-focused-13x-light", 1.3f)
    @Test fun `focused card shot 13x at the start of the scroll`() {
        focusShot("choice-r3-focused-13x-appearance-light", 1.3f, "theme.appearance", "light")
    }

    /** True when a mint pixel (the focus ring) lies within [reach] px of [y] on the column [x]. */
    private fun ringNear(img: android.graphics.Bitmap, x: Int, y: Int, reach: Int) =
        (maxOf(0, y - reach)..minOf(img.height - 1, y + reach)).any { yy -> val p = img.getPixel(x, yy); val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255; g > r + 80 && g > b + 30 }

    private fun ringIsWhole(scale: Float) {
        open(scale, screen = null)
        val file = java.io.File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots", "choice-r3-ring-${scale}x.png").also { it.parentFile!!.mkdirs() }
        compose.onRoot().captureRoboImage(file.path)
        val img = android.graphics.BitmapFactory.decodeFile(file.path)
        val box = compose.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
        val x = ((box.left + box.right) / 2).toInt()
        // Control: the ring is drawn at all (on the card's left side, half way down).
        val midY = ((box.top + box.bottom) / 2).toInt()
        assertTrue("control: the focused card has a ring on its left side", (box.left.toInt() - 30..box.left.toInt() + 30).any { xx -> val p = img.getPixel(xx, midY); ((p shr 8) and 255) > ((p shr 16) and 255) + 80 })
        // The ring runs round the whole card; the scroll area it sits in must not cut it off at the top or the bottom (30 px either way: the card grows when focused).
        assertTrue("the focus ring is cut off at the top of the card at ${scale}x (card top ${box.top})", ringNear(img, x, box.top.toInt(), 30))
        assertTrue("the focus ring is cut off at the bottom of the card at ${scale}x (card bottom ${box.bottom})", ringNear(img, x, box.bottom.toInt(), 30))
    }
    @Test fun `the focus ring of the focused card is whole at 1x`() = ringIsWhole(1f)

    @Test fun `at 1x nothing scrolls on Up or Down`() {
        open(1f, screen = null)
        val top0 = cardTop()
        press(Key.DirectionDown); press(Key.DirectionUp)
        assertEquals(top0, cardTop(), 0.5f)
    }

}
