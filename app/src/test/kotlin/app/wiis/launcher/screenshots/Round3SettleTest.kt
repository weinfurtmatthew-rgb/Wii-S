package app.wiis.launcher.screenshots

import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.assertEquals
import androidx.compose.runtime.Composable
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
import app.wiis.launcher.home.MenuEntry
import app.wiis.launcher.home.QuickMenu
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Every long list with arrows ends a drag or fling with a row whole at its top. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3SettleTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun rows(prefix: String) = compose.onAllNodes(hasClickAction() and hasText(prefix, substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
    private fun settle() { compose.mainClock.advanceTimeBy(1000); compose.waitForIdle() }
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun frames(n: Int = 150) = repeat(n) { frame() }
    private fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }
    private fun y(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().first().positionInRoot.y

    private fun assertARowAtTheTop(prefix: String) {
        val top = list().top
        assertTrue("rests between rows: ${rows(prefix).map { it.positionInRoot.y - top }}", rows(prefix).any { abs(it.positionInRoot.y - top) <= 1f })
    }

    private fun show(motion: MotionLevel? = null, content: @Composable () -> Unit) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None, content = content)
            }
        }
        settle()
    }

    private fun collectionPicker(motion: MotionLevel? = null) = show(motion) {
        CollectionPicker("Echo Run", List(14) { CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }, {}, {}, {})
    }

    private val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
        when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
    } as HeroActions

    private fun addGames(motion: MotionLevel? = null) {
        show(motion) { AddTilePicker(HomeUiState(games = List(30) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }), none, { _, _ -> }, {}) }
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** A finger drag of [steps] x [by] dp, then a pause, so it is let go with no fling. */
    private fun drag(by: Float, steps: Int) {
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        repeat(steps) { list.performTouchInput { moveBy(Offset(0f, by.dp.toPx())) }; frame() }
        list.performTouchInput { advanceEventTime(400); up() }
    }

    /** Frames until [name] has moved from where it was let go: the glide is under way. */
    private fun untilGliding(name: String) {
        val start = y(name)
        repeat(20) {
            frame()
            if (abs(y(name) - start) > 1f) return
        }
        throw AssertionError("no glide")
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    @Test fun `after a drag Add to collection glides on to a row`() {
        collectionPicker()
        compose.mainClock.autoAdvance = false
        drag(-6f, 12)
        val seen = List(150) { frame(); y("Collection 6") }
        assertTrue("moved in ${seen.distinct().size} steps: $seen", seen.distinct().size > 4)
        assertARowAtTheTop("Collection ")
        shot("r3-add-to-collection-settled")
    }

    @Test fun `with motion off Add to collection is on the row at once`() {
        collectionPicker(MotionLevel.Off)
        compose.mainClock.autoAdvance = false
        drag(-6f, 12)
        val seen = List(90) { frame(); y("Collection 6") }.distinct()
        assertTrue("$seen", seen.size <= 2)
        assertARowAtTheTop("Collection ")
    }

    @Test fun `Add to collection dragged to the end rests with a whole row at the top`() {
        collectionPicker()
        compose.mainClock.autoAdvance = false
        repeat(6) { drag(-20f, 10); frames() }
        assertARowAtTheTop("Collection ")
        val last = rows("Collection 13").single()
        assertTrue("the last row is cut", last.positionInRoot.y + last.size.height <= list().bottom + 1)
    }

    @Test fun `a new drag during the column's glide still ends on a row`() {
        collectionPicker()
        compose.mainClock.autoAdvance = false
        drag(-6f, 12)
        untilGliding("Collection 6")
        drag(-6f, 9)
        frames()
        assertARowAtTheTop("Collection ")
    }

    private fun pressDuringTheGlide(prefix: String, watch: String) {
        compose.mainClock.autoAdvance = false
        drag(-6f, 12)
        untilGliding(watch)
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        frames(30)
        list.performTouchInput { up() }
        frames()
        assertARowAtTheTop(prefix)
    }

    @Test fun `a press that stops the column's glide does not leave it between rows`() {
        collectionPicker()
        pressDuringTheGlide("Collection ", "Collection 6")
    }

    @Test fun `a press that stops the Add a tile glide does not leave it between rows`() {
        addGames()
        pressDuringTheGlide("Game ", "Game 6")
    }

    @Test fun `Down during the column's glide still ends on a row`() {
        collectionPicker()
        compose.mainClock.autoAdvance = false
        drag(-6f, 12)
        untilGliding("Collection 6")
        press(Key.DirectionDown)
        frames()
        assertARowAtTheTop("Collection ")
    }

    @Test fun `with motion off, Down just after a drag at the end still ends on a row`() {
        addGames(MotionLevel.Off)
        repeat(29) { press(Key.DirectionDown); settle() }
        repeat(2) { press(Key.DirectionUp); settle() }
        compose.mainClock.autoAdvance = false
        drag(-20f, 10)
        frame()
        press(Key.DirectionDown)
        frames()
        assertARowAtTheTop("Game ")
    }

    @Test fun `a long Select menu rests on a line after a drag`() {
        show { QuickMenu("Game", "System", List(20) { MenuEntry("Line $it", "pin") {} }, onDismiss = {}) }
        compose.mainClock.autoAdvance = false
        drag(-6f, 12)
        frames()
        assertARowAtTheTop("Line ")
        shot("r3-select-menu-settled")
    }

    /** A drag of [dp] (less the touch slop) from a row, back or on: it ends [rows] rows that way. */
    private fun addATileNearest(dp: Float, rows: Int) {
        addGames()
        compose.mainClock.autoAdvance = false
        repeat(2) { drag(-20f, 8); frames() }
        val at = y("Game 6")
        drag(dp / 10, 10)
        frames()
        val pitch = with(compose.density) { 48.dp.toPx() }
        assertEquals("$dp dp", rows * pitch * (if (dp > 0) 1 else -1), y("Game 6") - at, 2f)
        assertARowAtTheTop("Game ")
    }

    @Test fun `Add a tile dragged back under half a row returns`() = addATileNearest(24f, 0)
    @Test fun `Add a tile dragged back over half a row goes back one`() = addATileNearest(48f, 1)
    @Test fun `Add a tile dragged on under half a row returns`() = addATileNearest(-24f, 0)
    @Test fun `Add a tile dragged on over half a row advances one`() = addATileNearest(-48f, 1)

    @Test fun `Add a tile flung back settles within half a row of where it ran out`() {
        addGames()
        compose.mainClock.autoAdvance = false
        repeat(2) { drag(-20f, 8); frames() }
        val seen = mutableListOf(y("Game 6"))
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        repeat(4) { list.performTouchInput { moveBy(Offset(0f, 14.dp.toPx())) }; frame(); seen += y("Game 6") }
        list.performTouchInput { up() }
        repeat(200) { frame(); seen += y("Game 6") }
        val half = with(compose.density) { 24.dp.toPx() }
        assertTrue("turned more than half a row: $seen", seen.max() - seen.last() <= half + 1)
        assertARowAtTheTop("Game ")
    }

    @Test fun `a press that stops a glide still ends on the nearest row`() {
        collectionPicker()
        compose.mainClock.autoAdvance = false
        repeat(2) { drag(-20f, 8); frames() }
        drag(6f, 6)
        untilGliding("Collection 6")
        val list = compose.onNode(hasScrollAction())
        list.performTouchInput { down(center) }
        frames(30)
        val held = y("Collection 6")
        list.performTouchInput { up() }
        frames()
        val half = with(compose.density) { 24.dp.toPx() }
        assertTrue("moved from $held to ${y("Collection 6")}", abs(y("Collection 6") - held) <= half + 1)
        assertARowAtTheTop("Collection ")
    }

    /** The row cut at the bottom, whose words are in view, is drawn in every frame from the lift until the glide ends. */
    @Test fun `Add a tile blanks no row between the lift and the glide`() {
        addGames()
        compose.mainClock.autoAdvance = false
        drag(-6f, 14)
        val blank = (0 until 8).flatMap { at ->
            val file = File.createTempFile("cut", ".png")
            compose.onRoot().captureRoboImage(file.path)
            val image = BitmapFactory.decodeFile(file.path)
            file.delete()
            val box = list()
            val gone = rows("Game ").filter { row ->
                val from = maxOf(row.positionInRoot.y, box.top)
                val to = minOf(row.positionInRoot.y + row.size.height, box.bottom)
                to - from > row.size.height * 0.7f && (from.toInt() until to.toInt()).none { y ->
                    (row.positionInRoot.x.toInt() until (row.positionInRoot.x + 300).toInt()).any { x -> Color.luminance(image.getPixel(x, y)) < 0.2f }
                }
            }
            frame()
            gone.map { "frame $at: ${it.positionInRoot.y - box.top}" }
        }
        assertEquals("rows blank after the finger lifted", emptyList<String>(), blank)
    }
}
