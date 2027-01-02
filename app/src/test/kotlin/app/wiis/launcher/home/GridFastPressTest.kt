package app.wiis.launcher.home

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.launcher.HomeWithBottomHarness
import app.wiis.launcher.graph
import app.wiis.launcher.theme.MotionLevel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Field report, 0.9.1: "if the user clicks down too fast it goes directly to the navigation pill at the bottom". */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-mdpi")
class GridFastPressTest : HomeWithBottomHarness() {
    private val count = 63

    private fun name(i: Int) = "Item%02d".format(i)

    /** [count] games of one system, apps and collections, each named by its place. */
    private fun seed() {
        val games = (0 until count).map {
            Game("content://com.android.externalstorage.documents/tree/primary%3AROMs/document/primary%3AROMs%2Fnds%2F${name(it)}.nds", "com.android.externalstorage.documents", "primary:ROMs/nds/${name(it)}.nds", name(it), "${name(it)}.nds", "nds", 1_000L + it)
        }
        File(app.filesDir, "library.json").writeText(Json { encodeDefaults = true }.encodeToString(LibrarySnapshot.serializer(), LibrarySnapshot("content://tree/primary%3AROMs", System.currentTimeMillis(), games)))
        games.forEach { g -> app.graph.editCollections { CollectionsModel.create(it, "Set " + g.title, g.stableKey).first } }
    }

    private fun at(): Int? = Regex("Item(\\d\\d)").find(focused())?.groupValues?.get(1)?.toInt()

    private fun tap(code: Int, gap: Long) {
        key(code, KeyEvent.ACTION_DOWN)
        key(code, KeyEvent.ACTION_UP)
        if (gap > 0) run(gap)
    }

    /** From the first item: down and up again at each spacing, then a held Down to the dock. */
    private fun walk(what: String) {
        paint = false
        run(900)
        val first = at() ?: error("$what: setup, focus=${focused()}")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        val columns = at()!! - first
        assertTrue("$what: setup, columns=$columns", columns in 4..8)
        press(KeyEvent.KEYCODE_DPAD_UP)
        for (gap in longArrayOf(0, 16, 32, 64, 100, 150)) {
            val n = 4
            repeat(n) {
                tap(KeyEvent.KEYCODE_DPAD_DOWN, gap)
                assertEquals("$what: Down ${it + 1} at $gap ms, focus=${focused()}", first + (it + 1) * columns, at())
            }
            run(900)
            repeat(n) {
                tap(KeyEvent.KEYCODE_DPAD_UP, gap)
                assertEquals("$what: Up ${it + 1} at $gap ms, focus=${focused()}", first + (n - it - 1) * columns, at())
            }
            run(900)
        }
        // Held: every row to the last, never the dock on the way; one more goes to the dock.
        val rows = (count - 1) / columns
        key(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN)
        for (row in 1..rows) {
            if (row > 1) key(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, repeat = row)
            assertEquals("$what: held, row $row, focus=${focused()}", minOf(first + row * columns, count - 1), at())
            run(50)
        }
        key(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("$what: past the last row", null, at())
    }

    @Test fun `All games moves a row a press`() = start(::seed) {
        homeViewModel().openSystem(HomeModel.ALL)
        walk("All games")
    }

    @Test fun `a system at Motion Off moves a row a press`() = start(::seed) {
        app.graph.themes.setLook { it.copy(motion = MotionLevel.Off) }
        homeViewModel().openSystem("nds")
        walk("system")
    }

    @Test fun `a collection moves a row a press`() = start(::seed) {
        val all = app.graph.currentGames()
        app.graph.editCollections { file -> all.fold(file) { f, g -> CollectionsModel.add(f, "c:1", g.stableKey) } }
        run(900)
        homeViewModel().selectSection(Section.Collections)
        run(900)
        homeViewModel().openCollection("c:1")
        walk("collection")
    }

    @Test fun `Apps moves a row a press`() = start(::seed) {
        setApps((0 until count).map(::name))
        press(KeyEvent.KEYCODE_BUTTON_R1)
        walk("Apps")
    }

    @Test fun `the Collections cards move a row a press`() = start(::seed) {
        homeViewModel().selectSection(Section.Collections)
        walk("Collections")
    }
}
