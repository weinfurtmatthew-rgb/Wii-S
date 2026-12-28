@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.colouredFace
import app.wiis.designsystem.glassBox
import app.wiis.emulator.Game
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.SystemEntry
import app.wiis.system.DeviceStatus
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The new look: the kept shadow layers follow the look and the size, and no hidden console takes a touch. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookTouchAndThemeTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(): android.graphics.Bitmap {
        val f = File.createTempFile("probe", ".png")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(f.path)
        return android.graphics.BitmapFactory.decodeFile(f.path)
    }

    /** A surface switched to dark, resized and back draws the same pixels as one built that way. */
    @Test fun `kept surface layers follow dark mode and size`() {
        var dark by mutableStateOf(false)
        var wide by mutableStateOf(200)
        var fresh by mutableStateOf(0)
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                androidx.compose.runtime.key(fresh) {
                    Box(Modifier.fillMaxSize().background(Color.White).padding(40.dp)) {
                        Box(Modifier.size(wide.dp, 100.dp).glassBox(style, RoundedCornerShape(18.dp)))
                        Box(Modifier.padding(top = 140.dp).size(wide.dp, 90.dp).colouredFace(style, RoundedCornerShape(18.dp), Color(0xFF3FA7F5)))
                    }
                }
            }
        }
        val light = shot()
        dark = true; wide = 320
        val switched = shot()
        fresh++
        val built = shot()
        assertTrue("the look did change", !light.sameAs(switched))
        assertTrue("switched in place equals built that way", switched.sameAs(built))
        dark = false; wide = 200
        assertTrue("and back again", shot().sameAs(light))
    }

    /** Consoles in the third row are not drawn; a touch under the grid must not open one of them. */
    @Test fun `a touch under the consoles opens no hidden console`() {
        val opened = mutableListOf<String>()
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc").map { SystemEntry(it, it, 1) }
        val game = Game("sample:gba/a", "sample", "a", "A", "a.rom", "gba", 1)
        val state = HomeUiState(library = LibraryStatus.Ready, hero = game, pinned = emptyList(), systems = systems, games = listOf(game))
        val actions = object : app.wiis.launcher.home.HeroActions by NoActions {
            override fun openSystem(id: String) { opened += id }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val d = compose.density.density
        // The grid's two rows end at 78 + 2 x 96 + 18 = 288 dp; the third row would start at 306 dp.
        val hits = StringBuilder()
        for (y in listOf(292, 300, 308, 316, 324, 332, 340, 348)) for (x in listOf(464, 597, 730)) {
            val before = opened.size
            compose.onRoot().performTouchInput { click(Offset(x * d, y * d)) }
            repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            if (opened.size > before) hits.append("($x,$y dp) opens ${opened.last()}; ")
        }
        assertEquals("touches under the grid", "", hits.toString())
    }

    /**
     * A console row scrolled into place keeps the focused tile's shadow below it: it looks as a row that needed no
     * scrolling does, at screen densities where the block and the rows round to different pixels too.
     */
    private fun scrolledRowKeepsItsShadow(dark: Boolean) {
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc").map { SystemEntry(it, it, 1) }
        val game = Game("sample:gba/a", "sample", "a", "A", "a.rom", "gba", 1)
        fun focusOn(id: String, token: Long) = app.wiis.launcher.home.HeroFocus(app.wiis.launcher.home.HomeViewModel.sysKey(id), token)
        // First the same console where it needs no scrolling: the shadow takes the tile's colour, so like with like.
        var state by mutableStateOf(
            HomeUiState(
                library = LibraryStatus.Ready, hero = game, pinned = emptyList(), games = listOf(game),
                systems = systems.filterNot { it.id.startsWith("gb") }, heroFocus = focusOn("nds", 1L),
            ),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val input = androidx.compose.ui.platform.LocalInputModeManager.current
            var ready by androidx.compose.runtime.remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(Unit) { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard); ready = true }
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                if (ready) HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
            }
        }
        fun settle() = repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(15) }
        fun focused() = compose.onNode(androidx.compose.ui.test.isFocused()).fetchSemanticsNode().boundsInRoot
        settle()
        val before = focused()
        val second = shot()
        state = state.copy(systems = systems, heroFocus = focusOn("gb", 2L))
        settle()
        compose.onNode(androidx.compose.ui.test.isFocused()).performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        settle()
        val after = focused()
        val third = shot()
        third.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, File("build/screenshots/tester-consoles-row3-${compose.density.density}-$dark.png").outputStream())
        assertEquals("the third row scrolls into the second row's place", before.top, after.top, 3f)
        val d = compose.density.density
        var worst = 0
        var at = ""
        // Under the middle of the focused tile, from below its ring to where its shadow has faded.
        for (dp in 8..18) {
            val x = before.center.x.toInt()
            val a = second.getPixel(x, (before.bottom + dp * d).toInt())
            val b = third.getPixel(x, (after.bottom + dp * d).toInt())
            val diff = maxOf(
                kotlin.math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
                kotlin.math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
                kotlin.math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
            )
            if (diff > worst) { worst = diff; at = "$dp dp under the tile: #%06X, in the second row #%06X".format(b and 0xFFFFFF, a and 0xFFFFFF) }
        }
        assertTrue("the shadow under a scrolled row differs by $worst ($at); tile $before then $after", worst <= 6)
    }

    @Test fun `a scrolled console row keeps its shadow`() = scrolledRowKeepsItsShadow(false)

    @Test @Config(qualifiers = "w731dp-h411dp-land-420dpi") fun `a scrolled console row keeps its shadow at 420 dpi`() = scrolledRowKeepsItsShadow(false)

    @Test @Config(qualifiers = "w833dp-h468dp-land-369dpi") fun `a scrolled console row keeps its shadow at 369 dpi`() = scrolledRowKeepsItsShadow(false)

    /**
     * A drag can leave a row lying across the window's foot. Below the foot that row is not drawn, so a touch there
     * must not open it either; its visible part still opens.
     */
    @Test fun `after a drag between rows no undrawn console takes a touch`() {
        val opened = mutableListOf<String>()
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc").map { SystemEntry(it, it, 1) }
        val game = Game("sample:gba/a", "sample", "a", "A", "a.rom", "gba", 1)
        val state = HomeUiState(library = LibraryStatus.Ready, hero = game, pinned = emptyList(), systems = systems, games = listOf(game))
        val actions = object : app.wiis.launcher.home.HeroActions by NoActions {
            override fun openSystem(id: String) { opened += id }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
            }
        }
        fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        settle()
        val d = compose.density.density
        // Up by about half a row from the middle of the first row, resting before the finger lifts (no fling).
        compose.onRoot().performTouchInput { down(Offset(464 * d, 200 * d)) }
        for (k in 1..24) {
            compose.onRoot().performTouchInput { moveTo(Offset(464 * d, (200 - 3 * k) * d), delayMillis = 16) }
            compose.mainClock.advanceTimeBy(16)
            compose.waitForIdle()
        }
        repeat(10) {
            compose.onRoot().performTouchInput { moveTo(Offset(464 * d, 128 * d), delayMillis = 40) }
            compose.mainClock.advanceTimeBy(40)
        }
        compose.onRoot().performTouchInput { up() }
        settle()
        val scrolled = compose.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("the drag left the grid between rows: $scrolled px", scrolled > 20 * d && scrolled < 100 * d)
        shot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, File("build/screenshots/tester-consoles-between-rows.png").outputStream())
        assertEquals("the drag itself opens nothing", emptyList<String>(), opened)
        val hits = StringBuilder()
        // The window ends at 288 dp and its margin for the ring a few dp further down.
        for (y in listOf(304, 312, 320, 328, 336, 344)) for (x in listOf(464, 597, 730)) {
            val before = opened.size
            compose.onRoot().performTouchInput { click(Offset(x * d, y * d)) }
            settle()
            if (opened.size > before) hits.append("($x,$y dp) opens ${opened.last()}; ")
        }
        assertEquals("touches under the grid at scroll $scrolled px", "", hits.toString())
    }

    /**
     * Wherever a drag leaves the rows, a press below the grid's window or beside it opens no console, and one inside
     * it still does. The window is what's left of the scrolling area without the room around it and below it.
     */
    private fun noTouchOutsideTheWindowAfterDrags() {
        val opened = mutableListOf<String>()
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc").map { SystemEntry(it, it, 1) }
        val game = Game("sample:gba/a", "sample", "a", "A", "a.rom", "gba", 1)
        val state = HomeUiState(library = LibraryStatus.Ready, hero = game, pinned = emptyList(), systems = systems, games = listOf(game))
        val actions = object : app.wiis.launcher.home.HeroActions by NoActions {
            override fun openSystem(id: String) { opened += id }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
            }
        }
        fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        settle()
        val d = compose.density.density
        fun grid() = compose.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode()
        fun scrolled() = grid().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        val style = app.wiis.designsystem.WiisStyle(ThemeSpec(), app.wiis.designsystem.WiisFonts())
        val room = app.wiis.launcher.home.room(style, 140) * d
        val under = style.spec.gloss.shadowFocus * 2 * d
        // A finger drag of [dy] px that rests before it lifts, so nothing flings.
        fun drag(dy: Float) {
            val box = grid().boundsInRoot
            val from = Offset(box.left + box.width / 6, box.top + box.height / 2)
            compose.onRoot().performTouchInput { down(from) }
            for (k in 1..24) {
                compose.onRoot().performTouchInput { moveTo(Offset(from.x, from.y + dy * k / 24), delayMillis = 16) }
                compose.mainClock.advanceTimeBy(16)
                compose.waitForIdle()
            }
            repeat(10) {
                compose.onRoot().performTouchInput { moveTo(Offset(from.x, from.y + dy), delayMillis = 40) }
                compose.mainClock.advanceTimeBy(40)
            }
            compose.onRoot().performTouchInput { up() }
            settle()
        }
        fun tap(at: Offset): Boolean {
            val before = opened.size
            compose.onRoot().performTouchInput { click(at) }
            settle()
            return opened.size > before
        }
        for (distance in listOf(0, 30, 55, 80, 105, 160)) {
            drag(400 * d)
            assertEquals("back at the top", 0f, scrolled(), 0.5f)
            if (distance > 0) drag(-distance * d)
            val at = scrolled()
            assertEquals("a drag opens nothing", emptyList<String>(), opened)
            val box = grid().boundsInRoot
            val left = box.left + room
            val width = box.width - 2 * room
            val foot = box.bottom - room - under
            val columns = listOf(1, 3, 5).map { left + width * it / 6 }
            val hits = StringBuilder()
            for (dy in listOf(2, 8, 16, 24, 32, 40)) for (x in columns) {
                if (foot + dy * d < box.bottom && tap(Offset(x, foot + dy * d))) hits.append("(${x / d},${(foot + dy * d) / d}) opens ${opened.last()}; ")
            }
            for (y in listOf(0.15f, 0.5f, 0.85f)) for (x in listOf(box.left + 2 * d, box.right - 2 * d)) {
                val py = box.top + room + (foot - box.top - room) * y
                if (tap(Offset(x, py))) hits.append("(${x / d},${py / d}) opens ${opened.last()}; ")
            }
            assertEquals("touches outside the window after a $distance dp drag (scroll $at px)", "", hits.toString())
            assertTrue("inside the window a console still opens after a $distance dp drag", listOf(0.2f, 0.5f, 0.8f, 0.95f).any { y ->
                tap(Offset(columns[0], box.top + room + (foot - box.top - room) * y))
            })
            opened.clear()
        }
    }

    @Test fun `no touch outside the window after drags at xhdpi`() = noTouchOutsideTheWindowAfterDrags()

    @Test @Config(qualifiers = "w731dp-h411dp-land-420dpi") fun `no touch outside the window after drags at 420 dpi`() = noTouchOutsideTheWindowAfterDrags()

    @Test @Config(qualifiers = "w833dp-h468dp-land-369dpi") fun `no touch outside the window after drags at 369 dpi`() = noTouchOutsideTheWindowAfterDrags()

    /** The same rule for a second finger: the first rests in the grid, the second presses below its window. */
    @Test fun `a second finger below the window opens no hidden console`() {
        val opened = mutableListOf<String>()
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc").map { SystemEntry(it, it, 1) }
        val game = Game("sample:gba/a", "sample", "a", "A", "a.rom", "gba", 1)
        val state = HomeUiState(library = LibraryStatus.Ready, hero = game, pinned = emptyList(), systems = systems, games = listOf(game))
        val actions = object : app.wiis.launcher.home.HeroActions by NoActions {
            override fun openSystem(id: String) { opened += id }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
            }
        }
        fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        settle()
        val d = compose.density.density
        // Between the two shown rows (they end at 174 and start at 192 dp), then below the window.
        compose.onRoot().performTouchInput { down(0, Offset(464 * d, 183 * d)) }
        compose.mainClock.advanceTimeBy(50)
        compose.onRoot().performTouchInput { down(1, Offset(597 * d, 320 * d)) }
        compose.mainClock.advanceTimeBy(50)
        compose.onRoot().performTouchInput { up(1) }
        compose.onRoot().performTouchInput { up(0) }
        settle()
        assertEquals("a second finger under the grid", emptyList<String>(), opened)
    }
}
