package app.wiis.launcher.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.AddTilePicker
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.CollectionPicker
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
import kotlin.math.abs
import kotlin.math.roundToInt

/** The settle goes to the nearest row: a finger that wobbles as it lifts, and a touch that stops a flick. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3Break7Test {
    @get:Rule val compose = createComposeRule()

    private var prefix = "Collection "
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun frames(n: Int = 150) = repeat(n) { frame() }
    private fun l() = compose.onNode(hasScrollAction())
    private fun list() = l().fetchSemanticsNode().boundsInRoot
    private fun rows() = compose.onAllNodes(hasClickAction() and hasText(prefix, substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun num(n: SemanticsNode) = n.config.toString().substringAfter(prefix).takeWhile { it.isDigit() }.toInt()

    /** How far down the list the top is, in px; rows are 96 px apart. */
    private fun at(): Float {
        val r = rows().map { num(it) to it.positionInRoot.y - list().top }.filter { it.second > -96f }.minBy { it.second }
        return r.first * 96f - r.second
    }
    private fun onRow() = rows().any { abs(it.positionInRoot.y - list().top) <= 1f }

    private fun show(content: @Composable () -> Unit, motion: MotionLevel? = null) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None, content = content)
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
    }

    private fun picker() = show({
        CollectionPicker("Echo Run", List(24) { CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }, {}, {}, {})
    })

    private fun addGames() {
        prefix = "Game "
        val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, m, a ->
            when (m.name) { "equals" -> self === a[0]; "hashCode" -> 0; else -> null }
        } as HeroActions
        show({ AddTilePicker(HomeUiState(games = List(30) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }), none, { _, _ -> }, {}) })
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
    }

    /** dp > 0: the finger moves down, back towards the start of the list. */
    private fun move(dp: Float) { l().performTouchInput { moveBy(Offset(0f, dp.dp.toPx())) }; frame() }
    private fun down() = l().performTouchInput { down(center) }
    private fun lift() = l().performTouchInput { advanceEventTime(400); up() }
    private fun drag(dp: Float, n: Int) { down(); repeat(n) { move(dp) }; lift(); frames() }

    /** Some way down the list, at rest, the last gesture having gone [on]. */
    private fun start(on: Boolean = true) {
        compose.mainClock.autoAdvance = false
        repeat(3) { drag(-20f, 8) }
        if (!on) drag(20f, 4)
    }

    /** 52 dp one way, then 1 px the other as the finger lifts: the list still ends on the row nearest where it is. */
    private fun wobble(dp: Float) {
        picker()
        start()
        down()
        repeat(8) { move(dp) }
        l().performTouchInput { moveBy(Offset(0f, if (dp < 0) 1f else -1f)) }
        frame()
        val let = at()
        lift()
        frames()
        assertEquals("let go at $let", (let / 96f).roundToInt() * 96f, at(), 1.5f)
    }

    @Test fun `a 1 px wobble at the lift of a drag on changes nothing`() = wobble(-6.5f)

    @Test fun `a 1 px wobble at the lift of a drag back changes nothing`() = wobble(6.5f)

    /** A flick, then a still finger on the list while it is still flying: it settles within half a row. */
    private fun stopAFlick(back: Boolean) {
        val sign = if (back) 1f else -1f
        val before = at()
        down()
        repeat(4) { move(sign * 14f) }
        l().performTouchInput { up() }
        frames(4)
        down()
        frames(10)
        val held = at()
        l().performTouchInput { up() }
        frames()
        val to = at()
        assertTrue("the flick did not move: $before, $held", (held - before) * -sign > 0f)
        assertTrue("on a row", onRow())
        assertTrue("stopped at $held, then moved to $to", abs(to - held) <= 49f)
    }

    @Test fun `a flick back stopped by a touch moves at most half a row`() { picker(); start(); stopAFlick(back = true) }

    @Test fun `a flick on stopped by a touch moves at most half a row`() { picker(); start(on = false); stopAFlick(back = false) }

    @Test fun `a flick back of Add a tile stopped by a touch moves at most half a row`() { addGames(); start(); stopAFlick(back = true) }
}
