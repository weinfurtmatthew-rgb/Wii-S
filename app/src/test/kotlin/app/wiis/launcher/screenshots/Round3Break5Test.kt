package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.CollectionPicker
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.AddTilePicker
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3Break5Test {
    @get:Rule val compose = createComposeRule()

    private val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
        when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
    } as HeroActions

    private fun games(n: Int, name: (Int) -> String = { "Game $it" }) = List(n) { Game("g:$it", "g", name(it), name(it), "$it.nds", "nds", 1) }
    private var library by mutableStateOf(emptyList<Game>())

    private fun rows() = compose.onAllNodes(hasClickAction() and hasText("Game ", substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
    private fun offsets() = rows().map { it.positionInRoot.y - list().top }.sorted()
    private fun settle() { compose.mainClock.advanceTimeBy(1000); compose.waitForIdle() }
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun frames(n: Int) = repeat(n) { frame() }
    private fun key(k: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(k) }
    private fun y(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y

    private fun open(list: List<Game>, motion: MotionLevel? = null) {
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

    private fun assertARowAtTheTop(what: String) =
        assertTrue("$what: rests between rows: ${offsets()}", offsets().any { abs(it) <= 1f })

    /** A finger drag of [steps] x [by] dp, then a pause, so it is let go with no fling. */
    private fun dragAndRelease(steps: Int, by: Float) {
        val l = compose.onNode(hasScrollAction())
        l.performTouchInput { down(center) }
        repeat(steps) { l.performTouchInput { moveBy(Offset(0f, by.dp.toPx())) }; frame() }
        l.performTouchInput { advanceEventTime(400); up() }
    }

    /** At the end of 30 games with focus on the last, then dragged on into the room under it and let go. */
    private fun atTheEndAndLetGo(motion: MotionLevel? = null): Float {
        open(games(30), motion)
        repeat(29) { key(Key.DirectionDown); settle() }
        assertARowAtTheTop("after walking down")
        compose.mainClock.autoAdvance = false
        dragAndRelease(10, -20f)
        return y("Game 29")!!
    }

    /** Frames until the glide is under way. */
    private fun untilGliding(start: Float) {
        repeat(20) {
            frame()
            if (abs(y("Game 29")!! - start) > 2f) return
        }
        throw AssertionError("no glide")
    }

    @Test fun `Up pressed during the glide at the end still rests on a row`() {
        val start = atTheEndAndLetGo()
        untilGliding(start)
        key(Key.DirectionUp)
        frames(150)
        assertARowAtTheTop("Up during the end glide")
    }

    @Test fun `Up pressed during the glide at the end still rests on a row - Calm`() {
        val start = atTheEndAndLetGo(MotionLevel.Calm)
        untilGliding(start)
        key(Key.DirectionUp)
        frames(150)
        assertARowAtTheTop("Up during the end glide, Calm")
    }

    /** Control: the same press before the glide starts. */
    @Test fun `control - Up pressed before the glide starts`() {
        atTheEndAndLetGo()
        key(Key.DirectionUp)
        frames(150)
        assertARowAtTheTop("Up before the glide")
    }

    @Test fun `Down pressed during the glide at the end still rests on a row`() {
        open(games(30))
        repeat(29) { key(Key.DirectionDown); settle() }
        repeat(2) { key(Key.DirectionUp); settle() }
        compose.mainClock.autoAdvance = false
        dragAndRelease(10, -20f)
        untilGliding(y("Game 29")!!)
        key(Key.DirectionDown)
        frames(150)
        assertARowAtTheTop("Down during the end glide")
    }

    /** Add to collection is a column of cards, not the lazy list: what comes into view under a finger. */
    @Test fun `a drag of Add to collection draws the rows that come into view`() {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) {
                CollectionPicker("Echo Run", List(14) { CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }, {}, {}, {})
            }
        }
        settle()
        capture()
        compose.mainClock.autoAdvance = false
        val l = compose.onNode(hasScrollAction())
        l.performTouchInput { down(center) }
        repeat(10) { l.performTouchInput { moveBy(Offset(0f, -17.dp.toPx())) }; frame() }
        val image = capture()
        val box = list()
        val scale = image.width / compose.onRoot().fetchSemanticsNode().size.width.toFloat()
        val inside = compose.onAllNodes(hasClickAction() and hasText("Collection ", substring = true)).fetchSemanticsNodes()
            .filter { it.positionInRoot.y >= box.top && it.positionInRoot.y + it.size.height <= box.bottom }
        val blank = inside.filter { row ->
            val x = (row.positionInRoot.x * scale).toInt() until ((row.positionInRoot.x + row.size.width * 0.4f) * scale).toInt()
            val y = (row.positionInRoot.y * scale).toInt() until ((row.positionInRoot.y + row.size.height) * scale).toInt()
            y.none { py -> x.any { Color.luminance(image.getPixel(it, py)) < 0.2f } }
        }
        l.performTouchInput { up() }
        assertEquals("${blank.size} of ${inside.size} rows wholly in view are blank under the finger", 0, blank.size)
    }

    private fun capture(): android.graphics.Bitmap {
        val file = File.createTempFile("brk5", ".png")
        compose.onRoot().captureRoboImage(file.path)
        return BitmapFactory.decodeFile(file.path).also { file.delete() }
    }
}
