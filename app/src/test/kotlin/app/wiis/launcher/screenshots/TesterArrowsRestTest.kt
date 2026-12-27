package app.wiis.launcher.screenshots

import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.LocalSettingsMotion
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertTrue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import kotlin.math.abs
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.CollectionPicker
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.AddTilePicker
import app.wiis.emulator.Game
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.InputMode
import androidx.compose.runtime.LaunchedEffect
import android.graphics.Color
import android.graphics.BitmapFactory
import java.io.File
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.home.MenuEntry
import app.wiis.launcher.home.QuickMenu
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TesterArrowsRestTest {
    @get:Rule val compose = createComposeRule()

    private val games = List(30) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }
    private val collections = List(14) { CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }
    private val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
        when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
    } as HeroActions

    private fun rows(prefix: String) = compose.onAllNodes(hasClickAction() and hasText(prefix, substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun settle() { compose.mainClock.advanceTimeBy(1000); compose.waitForIdle() }
    private fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
    private fun y(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().first().positionInRoot.y

    /** The tops of what is drawn only in the middle of the list: the arrows. */
    private fun arrowTops(): List<Int> {
        val file = File.createTempFile("arrows", ".png")
        compose.onRoot().captureRoboImage(file.path)
        val image = BitmapFactory.decodeFile(file.path)
        file.delete()
        val list = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
        val scale = image.width / compose.onRoot().fetchSemanticsNode().size.width.toFloat()
        val dp = with(compose.density) { 1.dp.toPx() } * scale
        val middle = (list.center.x * scale).toInt()
        fun far(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) > 45
        val from = (list.top * scale - 12 * dp).toInt().coerceAtLeast(0)
        val to = (list.bottom * scale + 12 * dp).toInt().coerceAtMost(image.height - 1)
        val marked = (from..to).filter { y ->
            val blank = image.getPixel(middle + (30 * dp).toInt(), y)
            (middle - (8 * dp).toInt()..middle + (8 * dp).toInt()).any { far(image.getPixel(it, y), blank) }
        }
        return marked.filterIndexed { i, y -> i == 0 || y - marked[i - 1] > 2 }
    }

    private fun assertOnlyAt(rest: List<Int>, seen: List<List<Int>>) {
        assertEquals("an arrow above and one below at rest: $rest", 2, rest.size)
        val strays = seen.flatten().filter { y -> rest.none { abs(it - y) <= 2 } }.distinct()
        assertEquals("arrows away from $rest in ${seen.distinct()}", emptyList<Int>(), strays)
    }


    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            content()
        }
        settle()
    }

    private fun selectMenu() = show {
        WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { QuickMenu("Game", "System", List(20) { MenuEntry("Line $it", "pin") {} }, onDismiss = {}) }
    }

    private fun collectionPicker() = show {
        WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { CollectionPicker("Echo Run", collections, {}, {}, {}) }
    }

    private fun addGames(motion: MotionLevel? = null) {
        show {
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = games), none, { _, _ -> }, {}) }
            }
        }
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** [key] frame by frame, [times] over, from a rest with both arrows: no arrow anywhere but there, and the list moved. */
    private fun arrowsStayThrough(key: Key, times: Int, watch: String) {
        val rest = arrowTops()
        val start = y(watch)
        compose.mainClock.autoAdvance = false
        val seen = mutableListOf<List<Int>>()
        repeat(times) {
            press(key)
            repeat(30) { frame(); seen += arrowTops() }
        }
        assertTrue("the list did not move", abs(y(watch) - start) > 10f)
        assertOnlyAt(rest, seen)
    }

    @Test fun `the arrows of a long Select menu never follow a line, going down`() {
        selectMenu()
        repeat(11) { press(Key.DirectionDown); settle() }
        arrowsStayThrough(Key.DirectionDown, 3, "Line 10")
    }

    @Test fun `the arrows of a long Select menu never follow a line, going up`() {
        selectMenu()
        repeat(15) { press(Key.DirectionDown); settle() }
        repeat(7) { press(Key.DirectionUp); settle() }
        arrowsStayThrough(Key.DirectionUp, 4, "Line 10")
    }

    @Test fun `the arrows of Add to collection never follow a row, going up`() {
        collectionPicker()
        repeat(12) { press(Key.DirectionDown); settle() }
        repeat(6) { press(Key.DirectionUp); settle() }
        arrowsStayThrough(Key.DirectionUp, 3, "Collection 8")
    }

    @Test fun `the arrows of a long Select menu stay put under a finger and a fling`() {
        selectMenu()
        repeat(12) { press(Key.DirectionDown); settle() }
        val before = arrowTops()
        val start = y("Line 8")
        compose.mainClock.autoAdvance = false
        val list = compose.onNode(hasScrollAction())
        val seen = mutableListOf<List<Int>>()
        list.performTouchInput { down(center) }
        repeat(8) {
            list.performTouchInput { moveBy(Offset(0f, 7.dp.toPx())) }
            frame()
            seen += arrowTops()
        }
        assertTrue("the drag moved nothing", y("Line 8") > start + 10f)
        list.performTouchInput { up() }
        repeat(150) { frame(); seen += arrowTops() }
        val after = arrowTops()
        val strays = seen.flatten().filter { at -> (before + after).none { abs(it - at) <= 2 } }.distinct()
        assertEquals("arrows away from $before and $after in ${seen.distinct()}", emptyList<Int>(), strays)
    }

    // ---- The snap after a drag, at and near the end -----------------------------------------------

    private fun drag(by: Float, steps: Int, pause: Boolean = true) {
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        repeat(steps) {
            list.performTouchInput { moveBy(Offset(0f, by.dp.toPx())) }
            frame()
        }
        list.performTouchInput { if (pause) advanceEventTime(400); up() }
        repeat(150) { frame() }
    }

    private fun assertRestsOnARow(what: String, end: Boolean) {
        val list = list()
        assertTrue("$what rests between rows: ${rows("Game ").map { it.positionInRoot.y - list.top }}", rows("Game ").any { abs(it.positionInRoot.y - list.top) <= 1f })
        val arrows = arrowTops()
        assertEquals("$what: the up arrow just above the first row: $arrows", list.top - with(compose.density) { 10.dp.toPx() }, arrows.first().toFloat(), 3f)
        if (end) {
            val last = rows("Game 29").single()
            assertTrue("$what: the last row is cut", last.positionInRoot.y + last.size.height <= list.bottom + 1)
        }
    }

    private fun toTheEnd() {
        compose.mainClock.autoAdvance = false
        repeat(12) { drag(-20f, 10) }
    }

    @Test fun `let go at any distance from the end it rests on a row`() {
        addGames()
        toTheEnd()
        for (back in 1..16) {
            toTheEnd()
            // Past the touch slop and back to the end, then [back] steps of 4 dp short of it.
            val list = compose.onNode(hasScrollAction())
            list.performTouchInput { down(center) }
            fun move(by: Float) { list.performTouchInput { moveBy(Offset(0f, by.dp.toPx())) }; frame() }
            repeat(10) { move(-6f) }
            repeat(back) { move(4f) }
            list.performTouchInput { advanceEventTime(400); up() }
            repeat(150) { frame() }
            assertRestsOnARow("$back steps back", end = false)
        }
    }

    @Test fun `flung to the end it rests on a row`() {
        addGames()
        compose.mainClock.autoAdvance = false
        repeat(6) { drag(-40f, 5, pause = false) }
        assertRestsOnARow("flung", end = true)
    }

    @Test fun `with motion off, dragged to the end it rests on a row`() {
        addGames(MotionLevel.Off)
        toTheEnd()
        assertRestsOnARow("motion off", end = true)
    }

    @Test fun `a second drag during the glide still ends on a row`() {
        addGames()
        compose.mainClock.autoAdvance = false
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        repeat(12) { list.performTouchInput { moveBy(Offset(0f, -6.dp.toPx())) }; frame() }
        list.performTouchInput { advanceEventTime(400); up() }
        repeat(5) { frame() }
        drag(-6f, 9)
        assertRestsOnARow("second drag", end = false)
    }

    @Test fun `Down during the glide still ends on a row`() {
        addGames()
        compose.mainClock.autoAdvance = false
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        repeat(12) { list.performTouchInput { moveBy(Offset(0f, -6.dp.toPx())) }; frame() }
        list.performTouchInput { advanceEventTime(400); up() }
        repeat(5) { frame() }
        press(Key.DirectionDown)
        repeat(150) { frame() }
        val top = list().top
        assertTrue("rests between rows: ${rows("Game ").map { it.positionInRoot.y - top }}", rows("Game ").any { abs(it.positionInRoot.y - top) <= 1f })
    }
}
