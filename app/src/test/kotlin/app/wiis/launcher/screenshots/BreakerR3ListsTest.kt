package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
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
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Breaker, polish round 3 review fixes: the lazy whole-row Add a tile lists. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR3ListsTest {
    @get:Rule val compose = createComposeRule()

    private val games = List(30) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }
    private val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
        when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
    } as HeroActions
    private val picked = mutableListOf<String>()

    private fun settle() { compose.mainClock.advanceTimeBy(2000); compose.waitForIdle() }

    private fun addGames(motion: MotionLevel? = null) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            val content = @androidx.compose.runtime.Composable {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = games), none, { _, ref -> picked += ref }, {}) }
            }
            if (motion != null) CompositionLocalProvider(LocalSettingsMotion provides motion) { content() } else content()
        }
        settle()
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
    private fun rows() = compose.onAllNodes(hasClickAction() and hasText("Game ", substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun SemanticsNode.whole() = positionInRoot.y >= list().top - 1 && positionInRoot.y + size.height <= list().bottom + 1

    private fun assertFocusWhole(label: String) {
        val focused = compose.onAllNodes(isFocused() and hasText(label)).fetchSemanticsNodes()
        assertEquals("focus is on $label", 1, focused.size)
        assertTrue("$label has focus but is not whole, so not drawn", focused.single().whole())
    }

    /** At rest there is no blank hole at the top: the first whole row starts where the list does (unless at the end). */
    private fun assertTopWhole() {
        val top = rows().filter { it.whole() }.minOf { it.positionInRoot.y }
        val atEnd = rows().any { it.whole() && compose.onAllNodes(hasClickAction() and hasText("Game 29")).fetchSemanticsNodes().isNotEmpty() }
        if (!atEnd) assertEquals("the list rests with a whole row at its top", list().top, top, 1f)
    }

    private fun key(k: Key, times: Int, gapMs: Long) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(k) }
        compose.mainClock.advanceTimeBy(gapMs)
    }

    @Test fun `a tap where a cut row is not drawn picks nothing`() {
        addGames()
        val list = list()
        val cut = rows().first { it.positionInRoot.y < list.bottom - 4 && it.positionInRoot.y + it.size.height > list.bottom + 1 }
        compose.onRoot().performTouchInput { click(Offset(cut.positionInRoot.x + 40f, (cut.positionInRoot.y + list.bottom) / 2)) }
        settle()
        assertEquals("an invisible row was picked", emptyList<String>(), picked)
    }

    private fun heldKeys(gapMs: Long, motion: MotionLevel? = null) {
        compose.mainClock.autoAdvance = false
        addGames(motion)
        key(Key.DirectionDown, 29, gapMs); settle()
        assertFocusWhole("Game 29")
        key(Key.DirectionUp, 29, gapMs); settle()
        assertFocusWhole("Game 0")
        assertTopWhole()
        key(Key.DirectionDown, 15, gapMs); key(Key.DirectionUp, 3, gapMs); settle()
        assertFocusWhole("Game 12")
        assertTopWhole()
        key(Key.DirectionDown, 9, gapMs); settle()
        assertFocusWhole("Game 21")
        assertTopWhole()
    }

    @Test fun `Down and Up held at key-repeat speed keep the focused row whole`() = heldKeys(50)
    @Test fun `Down and Up pressed every frame keep the focused row whole`() = heldKeys(16)
    @Test fun `Down and Up held with animations removed keep the focused row whole`() = heldKeys(50, MotionLevel.Off)

    @Test fun `touch drags and then the controller still rest on whole rows`() {
        compose.mainClock.autoAdvance = false
        addGames()
        val list = list()
        fun drag(dy: Float, ms: Long) = compose.onRoot().performTouchInput { swipe(Offset(list.center.x, list.center.y), Offset(list.center.x, list.center.y + dy), ms) }
        for ((dy, ms) in listOf(-30f to 500L, -200f to 60L, 70f to 700L, -90f to 40L, -55f to 900L)) {
            drag(dy, ms); settle()
            assertTopWhole()
        }
        // A second finger-down while the fling and the settle are still running.
        drag(-250f, 40); compose.mainClock.advanceTimeBy(32); drag(-20f, 300); settle()
        assertTopWhole()
        drag(-40f, 600); settle()
        assertTopWhole()
    }

    private val kinds = listOf("Games", "Apps", "Collections", "Widgets", "Your own widgets", "Android widgets", "Shortcuts")

    @Test fun `every kind of tile is whole on the screen at the largest text`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        compose.setContent {
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = games), none, { _, _ -> }, {}) }
        }
        settle()
        val popup = compose.onNode(androidx.compose.ui.test.hasTestTag("popup")).fetchSemanticsNode().boundsInRoot
        val min = with(compose.density) { 44.dp.toPx() }
        for (kind in kinds) {
            val row = compose.onNode(hasClickAction() and hasText(kind)).fetchSemanticsNode()
            assertTrue("$kind is ${row.size.height} px tall of at least $min", row.size.height >= min - 1)
            assertTrue("$kind runs past the popup", row.positionInRoot.y + row.size.height <= popup.bottom + 1)
        }
    }
}

