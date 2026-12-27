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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.hintsFor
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
class Round3ReviewFixTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun `a long menu is tight from its first frame`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(feedback = UiFeedback.None) {
                QuickMenu("Game", "System", List(10) { MenuEntry("Line $it", "pin") {} }, onDismiss = {})
            }
        }
        val row = compose.onNode(hasText("Line 0") and hasClickAction()).fetchSemanticsNode()
        assertEquals(with(compose.density) { 36.dp.roundToPx() }, row.size.height)
    }

    @Test fun `an empty list shows one button for A and no Y`() {
        val wifi = SettingsRoute("thor", "wifi", page = "networks")
        assertEquals(listOf("A" to "Scan", "B" to "Back"), hintsFor(wifi.copy(item = "no-networks")))
        val devices = SettingsRoute("thor", "bluetooth", page = "devices")
        assertEquals(listOf("A" to "Search", "B" to "Back"), hintsFor(devices.copy(item = "nothing-found")))
    }

    private val games = List(2000) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }
    private val collections = List(14) { CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }
    // Every action does nothing: the picker only asks for the widget lists.
    private val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
        when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
    } as HeroActions

    private fun rows(prefix: String) = compose.onAllNodes(hasClickAction() and hasText(prefix, substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun settle() { compose.mainClock.advanceTimeBy(1000); compose.waitForIdle() }

    /** Every row is wholly inside its list, or nothing of it is drawn. */
    private fun assertWholeOrNotDrawn(prefix: String, shot: String) {
        val file = File(outDir, "$shot.png")
        compose.onRoot().captureRoboImage(file.path)
        val image = BitmapFactory.decodeFile(file.path)
        val list = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
        val scale = image.width / compose.onRoot().fetchSemanticsNode().size.width.toFloat()
        for (row in rows(prefix)) {
            val top = row.positionInRoot.y
            val bottom = top + row.size.height
            if (top >= list.top - 1 && bottom <= list.bottom + 1) continue
            val from = (maxOf(top, list.top) * scale).toInt() + 1
            val to = (minOf(bottom, list.bottom) * scale).toInt() - 1
            val x = ((row.positionInRoot.x * scale).toInt() until ((row.positionInRoot.x + row.size.width * 0.4f) * scale).toInt()) // the label's side: the arrow is in the middle
            val dark = (from until to).sumOf { y -> x.count { Color.luminance(image.getPixel(it, y)) < 0.2f } }
            assertEquals("$shot: a cut row is drawn", 0, dark)
        }
    }

    private fun walk(prefix: String, last: String, count: Int, shot: String) {
        settle()
        assertWholeOrNotDrawn(prefix, "$shot-top")
        repeat(count) {
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
        }
        settle()
        val focused = compose.onAllNodes(isFocused() and hasText(last)).fetchSemanticsNodes()
        assertEquals("Down reaches $last and it has focus", 1, focused.size)
        assertWholeOrNotDrawn(prefix, "$shot-end")
    }

    @Test fun `a long collection list shows whole rows and Down reaches the last`() {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { CollectionPicker("Echo Run", collections, {}, {}, {}) }
        }
        walk("ollection ", "Collection 13", collections.size, "r3-add-to-collection-long")
    }

    /** What Add a tile shows; a test may change it while the list is open. */
    private var library by mutableStateOf(emptyList<Game>())

    private fun addGames(list: List<Game>, motion: MotionLevel? = null) {
        library = list
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = library), none, { _, _ -> }, {}) }
            }
        }
        settle()
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    @Test fun `two thousand games build only the rows near the screen`() {
        addGames(games)
        assertTrue("${rows("Game ").size} rows", rows("Game ").size in 1..20)
    }

    @Test fun `a long Add a tile list shows whole rows and Down reaches the last`() {
        addGames(games.take(30))
        walk("Game ", "Game 29", 29, "r3-add-a-tile-long")
    }

    /** Where the list's first rows are, frame by frame, after the Down that goes past the fold. */
    private fun frames(): List<Float> {
        val list = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
        fun at(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        // Down to the last whole row: nothing has moved yet.
        while (true) {
            val rows = rows("Game ")
            val focused = compose.onNode(isFocused()).fetchSemanticsNode()
            if (rows.none { it.positionInRoot.y > focused.positionInRoot.y && it.positionInRoot.y + it.size.height <= list.bottom + 1 }) break
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            settle()
        }
        val start = at("Game 3")!!
        compose.mainClock.autoAdvance = false
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        val seen = listOf(start) + List(90) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle(); at("Game 3")!! }
        // It rests with a row's top at the list's top.
        assertTrue("rests between rows: ${rows("Game ").map { it.positionInRoot.y - list.top }}", rows("Game ").any { kotlin.math.abs(it.positionInRoot.y - list.top) <= 1f })
        return seen
    }

    @Test fun `Down past the fold glides one way onto a row and stops there`() {
        addGames(games.take(30))
        val seen = frames()
        assertTrue("it did not move: $seen", seen.last() < seen.first())
        assertTrue("it turned back: $seen", seen.zipWithNext().all { (a, b) -> b <= a + 0.5f })
        val landed = seen.indexOfFirst { kotlin.math.abs(it - seen.last()) <= 0.5f }
        assertTrue("it rested and moved again: $seen", seen.drop(landed).all { kotlin.math.abs(it - seen.last()) <= 0.5f })
        // One row's move: a row and the gap after it.
        assertEquals("$seen", with(compose.density) { 48.dp.toPx() }, seen.first() - seen.last(), 2f)
    }

    @Test fun `with motion off the first frame is where it stays`() {
        addGames(games.take(30), MotionLevel.Off)
        val seen = frames()
        assertEquals("$seen", seen.last(), seen[1], 0.5f)
    }

    // ---- The more-arrows stand where the list rests -----------------------------------------------

    /**
     * The tops of what is drawn only in the middle of the list: the arrows. A row's background and focus
     * ring run straight across, so the middle strip is compared with the blank just to its right.
     */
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

    private fun down() = compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    /** Down, frame by frame, past the fold several times; both arrows showing once it has scrolled. */
    private fun arrowsThroughDowns(before: Int) {
        repeat(before) { down(); settle() }
        val rest = arrowTops()
        compose.mainClock.autoAdvance = false
        val seen = mutableListOf<List<Int>>()
        repeat(3) {
            down()
            repeat(30) { frame(); seen += arrowTops() }
        }
        assertOnlyAt(rest, seen)
    }

    @Test fun `the arrows of Add to collection never follow a row`() {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { CollectionPicker("Echo Run", collections, {}, {}, {}) }
        }
        settle()
        arrowsThroughDowns(before = 8)
    }

    @Test fun `the arrows of Add a tile never follow a row`() {
        addGames(games.take(30))
        arrowsThroughDowns(before = 10)
    }

    private fun y(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().first().positionInRoot.y

    /** A slow drag of one and a half rows, let go; where "Game 6" is in each frame after. */
    private fun dragAndLetGo(motion: MotionLevel?, during: () -> Unit = {}): List<Float> {
        addGames(games.take(30), motion)
        repeat(10) { down(); settle() }
        compose.mainClock.autoAdvance = false
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        repeat(12) {
            list.performTouchInput { moveBy(Offset(0f, -6.dp.toPx())) }
            frame()
            during()
        }
        list.performTouchInput { advanceEventTime(400); up() }
        return List(90) { frame(); during(); y("Game 6") }
    }

    @Test fun `after a drag the list glides to a row top`() {
        val seen = dragAndLetGo(null)
        val between = seen.distinct().size
        assertTrue("moved in $between steps: $seen", between > 4)
        val list = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("rests between rows", rows("Game ").any { abs(it.positionInRoot.y - list.top) <= 1f })
    }

    @Test fun `with motion off the list is at the row top in one frame after a drag`() {
        val seen = dragAndLetGo(MotionLevel.Off).distinct()
        assertTrue("$seen", seen.size <= 2)
        assertARowAtTheTop()
    }

    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot

    private fun assertARowAtTheTop() {
        val top = list().top
        assertTrue("rests between rows: ${rows("Game ").map { it.positionInRoot.y - top }}", rows("Game ").any { abs(it.positionInRoot.y - top) <= 1f })
    }

    /** A row at the list's top, the up arrow just above it, and the last game whole. */
    private fun assertRestsOnARow() {
        assertARowAtTheTop()
        val list = list()
        val arrow = arrowTops().first()
        // The arrow's base stands 4 dp above the row; with its 5 dp point and the line's cap, its top is 10 dp above.
        assertEquals("the up arrow just above the first row", list.top - with(compose.density) { 10.dp.toPx() }, arrow.toFloat(), 3f)
        val last = rows("Game 29").single()
        assertTrue("the last row is cut", last.positionInRoot.y + last.size.height <= list.bottom + 1)
    }

    /** One finger gesture on the list: [moves], then a pause, so it is let go with no fling. */
    private fun drag(moves: (move: (Float) -> Unit) -> Unit) {
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        moves { by ->
            list.performTouchInput { moveBy(Offset(0f, by.dp.toPx())) }
            frame()
        }
        list.performTouchInput { advanceEventTime(400); up() }
        repeat(90) { frame() }
    }

    private fun dragToTheEnd() {
        addGames(games.take(30))
        compose.mainClock.autoAdvance = false
        repeat(12) { drag { move -> repeat(10) { move(-20f) } } }
    }

    @Test fun `dragged to the end the list rests with a row at its top`() {
        dragToTheEnd()
        assertRestsOnARow()
    }

    @Test fun `let go just short of the end the list rests with a row at its top`() {
        dragToTheEnd()
        fun lastY() = rows("Game 29").single().positionInRoot.y
        drag { move ->
            // To the very end, then a little back.
            repeat(12) { move(-6f) }
            val end = lastY()
            repeat(3) { move(6f) }
            val back = lastY() - end
            assertTrue("not just short of the end: $back", back > 2f && back < with(compose.density) { 19.dp.toPx() })
        }
        assertRestsOnARow()
    }

    @Test fun `a game gone while Add a tile rests at the end leaves the up arrow by the first row shown`() {
        addGames(games.take(30))
        repeat(29) { down(); settle() }
        library = library.dropLast(1)
        settle()
        val list = list()
        val tops = rows("Game ").map { it.positionInRoot.y - list.top }
        assertTrue("the list came to rest on a row, so this tests nothing: $tops", tops.none { abs(it) <= 1f })
        val first = tops.filter { it >= -1f }.min()
        // As in [assertRestsOnARow]: the arrow's top is 10 dp above its row.
        assertEquals("rows at $tops", list.top + first - with(compose.density) { 10.dp.toPx() }, arrowTops().first().toFloat(), 3f)
    }

    @Test fun `the arrows of Add to collection stay put under a finger and a fling`() {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { CollectionPicker("Echo Run", collections, {}, {}, {}) }
        }
        settle()
        repeat(8) { down(); settle() }
        val before = arrowTops()
        val start = y("Collection 8")
        compose.mainClock.autoAdvance = false
        val list = compose.onNode(hasScrollAction())
        val seen = mutableListOf<List<Int>>()
        list.performTouchInput { down(center) }
        repeat(8) {
            list.performTouchInput { moveBy(Offset(0f, 7.dp.toPx())) }
            frame()
            seen += arrowTops()
        }
        val letGo = y("Collection 8")
        list.performTouchInput { up() }
        repeat(150) { frame(); seen += arrowTops() }
        assertTrue("the drag moved nothing", letGo > start + 10f)
        assertTrue("no fling: $letGo then ${y("Collection 8")}", y("Collection 8") > letGo + 10f)
        val after = arrowTops()
        val strays = seen.flatten().filter { at -> (before + after).none { abs(it - at) <= 2 } }.distinct()
        assertEquals("arrows away from $before and $after in ${seen.distinct()}", emptyList<Int>(), strays)
    }

    @Test fun `the arrows stay put under a finger`() {
        val seen = mutableListOf<List<Int>>()
        dragAndLetGo(null) {
            seen += arrowTops()
        }
        compose.mainClock.autoAdvance = true
        settle()
        val rest = arrowTops()
        assertOnlyAt(rest, seen)
    }
}
