package app.wiis.launcher.screenshots

import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.LocalSettingsMotion
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertTrue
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

    private fun addGames(list: List<Game>, motion: MotionLevel? = null) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = list), none, { _, _ -> }, {}) }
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
}
