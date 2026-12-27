package app.wiis.launcher.screenshots

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.AddTilePicker
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Breaker, polish round 3: the long Add a tile list under fast presses, a drag, and Motion Off. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR3ListTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val games = List(30) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }
    private val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
        when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
    } as HeroActions

    private fun open(motion: MotionLevel? = null) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = games), none, { _, _ -> }, {}) }
            }
        }
        settle()
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun settle() { compose.mainClock.advanceTimeBy(1500); compose.waitForIdle() }
    private fun rows() = compose.onAllNodes(hasClickAction() and hasText("Game ", substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
    private fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }
    private fun tops() = list().let { l -> rows().map { it.positionInRoot.y - l.top }.sorted() }

    /** Rows wholly inside the list that have nothing drawn, by their distance from the list's top. */
    private fun blank(shot: String): List<Float> {
        val file = File(outDir, "$shot.png")
        compose.onRoot().captureRoboImage(file.path)
        val image = BitmapFactory.decodeFile(file.path)
        val list = list()
        val scale = image.width / compose.onRoot().fetchSemanticsNode().size.width.toFloat()
        return rows().filter { row ->
            val top = row.positionInRoot.y
            val bottom = top + row.size.height
            if (top < list.top - 0.5f || bottom > list.bottom + 0.5f) return@filter false
            val x = (row.positionInRoot.x * scale).toInt() until ((row.positionInRoot.x + row.size.width * 0.4f) * scale).toInt()
            ((top * scale).toInt() + 1 until (bottom * scale).toInt() - 1).none { y -> x.any { Color.luminance(image.getPixel(it, y)) < 0.2f } }
        }.map { it.positionInRoot.y - list.top }
    }

    @Test fun `fast Downs leave no whole row blank while the list glides`() {
        open()
        compose.mainClock.autoAdvance = false
        val seen = mutableListOf<List<Float>>()
        repeat(22) { i ->
            press(Key.DirectionDown)
            repeat(3) { compose.mainClock.advanceTimeByFrame() }
            compose.waitForIdle()
            if (i >= 16) seen += blank("breaker-r3-fast-$i")
        }
        assertEquals("rows wholly in the list but not drawn, per sample: $seen", 0, seen.maxOf { it.size })
    }

    /** A finger drags the list on; with [press], the controller says Down while it does. */
    private fun drag(press: Boolean) {
        open()
        compose.mainClock.autoAdvance = false
        val l = compose.onNode(hasScrollAction())
        l.performTouchInput { down(Offset(width * 0.8f, height * 0.9f)); repeat(5) { moveBy(Offset(0f, -20f)) } }
        compose.mainClock.advanceTimeByFrame()
        if (press) press(Key.DirectionDown)
        compose.mainClock.advanceTimeByFrame()
        repeat(12) { l.performTouchInput { moveBy(Offset(0f, -60f)) }; compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()
        val hidden = blank(if (press) "breaker-r3-drag-down" else "breaker-r3-drag")
        assertEquals("rows wholly in the list but not drawn: $hidden", 0, hidden.size)
    }

    @Test fun `a finger's drag draws every row under it`() = drag(press = false)

    @Test fun `a Down during a finger's drag does not blank the rows under the finger`() = drag(press = true)

    @Test fun `a Down during a fling does not blank the rows`() {
        open()
        compose.mainClock.autoAdvance = false
        compose.onNode(hasScrollAction()).performTouchInput { swipe(Offset(width * 0.8f, height * 0.9f), Offset(width * 0.8f, height * 0.3f), 40) }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        press(Key.DirectionDown)
        val hidden = List(8) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle(); blank("breaker-r3-fling-down-$it").size }
        assertEquals("rows wholly in the list but not drawn, per frame: $hidden", 0, hidden.max())
    }

    /** Focus far down the list, then a finger back to the top: the next Down goes a long way. */
    private fun deepThenDragToTop() {
        repeat(15) { press(Key.DirectionDown); settle() }
        repeat(3) {
            compose.onNode(hasScrollAction()).performTouchInput { swipe(Offset(width * 0.8f, height * 0.1f), Offset(width * 0.8f, height * 0.95f), 100) }
            settle()
        }
    }

    private fun longDown(motion: MotionLevel?) {
        open(motion)
        deepThenDragToTop()
        compose.mainClock.autoAdvance = false
        press(Key.DirectionDown)
        val seen = List(120) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle(); tops() }
        val last = seen.last()
        if (motion == MotionLevel.Off) {
            val moved = seen.drop(1).count { it != last }
            assertEquals("Motion Off: the list still moves after the first frame: ${seen.map { it.first() }.distinct()}", 0, moved)
        }
        assertEquals("rests with a row at the list's top: $last", true, last.any { kotlin.math.abs(it) <= 1f })
    }

    @Test fun `a long Down after a drag lands on a row top`() = longDown(null)

    @Test fun `a long Down after a drag is at once with motion off`() = longDown(MotionLevel.Off)

    private fun walkBothWays(motion: MotionLevel?) {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        open(motion)
        for ((key, n) in listOf(Key.DirectionDown to 29, Key.DirectionUp to 29, Key.DirectionDown to 6)) {
            repeat(n) { i ->
                press(key); settle()
                val f = compose.onNode(isFocused()).fetchSemanticsNode()
                val l = list()
                val top = f.positionInRoot.y - l.top
                assertEquals("$key $i: the focused row is whole: $top of ${l.height}", true, top >= -1f && top + f.size.height <= l.height + 1f)
                assertEquals("$key $i: a row rests at the top, or the list is at its end: ${tops()}", true,
                    tops().any { kotlin.math.abs(it) <= 1f } || compose.onAllNodes(hasText("Game 29")).fetchSemanticsNodes().isNotEmpty())
            }
            assertEquals(emptyList<Float>(), blank("breaker-r3-walk-$n"))
        }
    }

    @Test fun `at large text Down and Up keep the focused row whole`() = walkBothWays(null)

    @Test fun `at large text with motion off Down and Up keep the focused row whole`() = walkBothWays(MotionLevel.Off)

    @Test fun `Up and Down turned round mid glide ends on a row`() {
        open()
        repeat(8) { press(Key.DirectionDown); settle() }
        compose.mainClock.autoAdvance = false
        for (i in 0 until 12) {
            press(if (i % 3 == 2) Key.DirectionUp else Key.DirectionDown)
            repeat(1 + i % 4) { compose.mainClock.advanceTimeByFrame() }
        }
        repeat(10) { press(Key.DirectionUp); compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.autoAdvance = true
        settle()
        assertEquals("a row rests at the top: ${tops()}", true, tops().any { kotlin.math.abs(it) <= 1f })
        assertEquals(emptyList<Float>(), blank("breaker-r3-reverse"))
    }

    /** As the fast test, two presses a frame: a held stick outrunning the glide. */
    @Test fun `very fast Downs leave no whole row blank`() {
        open()
        compose.mainClock.autoAdvance = false
        val seen = mutableListOf<List<Float>>()
        val where = mutableListOf<Float>()
        repeat(28) { i ->
            press(Key.DirectionDown)
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            if (i in 16..27) { seen += blank("breaker-r3-vfast-$i"); where += compose.onNode(isFocused()).fetchSemanticsNode().positionInRoot.y - list().top }
        }
        assertEquals("rows wholly in the list but not drawn, per sample: $seen", 0, seen.maxOf { it.size })
    }
}
