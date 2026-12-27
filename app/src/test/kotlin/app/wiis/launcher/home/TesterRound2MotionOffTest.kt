@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.home

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.os.Process
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LayoutTokens
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.RomScanner
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.settings.quick.QuickPanel
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.AppRepository
import app.wiis.system.controls.PreviewSystemControls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Tester, round 2 (second pass): Motion Off on the layouts and pickers that had no test. Each press must leave the focus where
 * it is 48 ms later (no glide), and the Calm/Normal control must glide, so a passing "no glide" means something.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TesterRound2MotionOffTest {
    /** Four systems of nine games: enough rows and columns to scroll. */
    class Games : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            val id = DocumentsContract.getDocumentId(uri)
            if (id == "root") SYSTEMS.forEach { c.addRow(arrayOf<Any>(it, it, DocumentsContract.Document.MIME_TYPE_DIR, 0L)) }
            if (id in SYSTEMS) (1..9).forEach { n -> val f = "Game $n.${id}"; c.addRow(arrayOf<Any>("$id/$f", f, "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object { val SYSTEMS = listOf("nes", "gba", "nds", "gb") }
    }

    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private var vm: HomeViewModel? = null
    private var watch: Job? = null
    @After fun stop() { watch?.cancel(); vm?.viewModelScope?.cancel(); RuntimeEnvironment.setFontScale(1f) }

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    /** The real view model on the four-system library above. */
    private fun model(): HomeViewModel {
        app.graph.artLibretro = false
        Robolectric.buildContentProvider(Games::class.java).create("motion.docs")
        val tree = DocumentsContract.buildTreeDocumentUri("motion.docs", "root")
        val found = RomScanner(app.contentResolver, app.graph.detector).scan(tree)
        app.graph.libraryStore.save(LibrarySnapshot(tree.toString(), System.currentTimeMillis(), found.games, found.unrecognized, found.unrecognizedExamples, false))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val model = HomeViewModel(app.graph).also { vm = it }
        watch = CoroutineScope(Dispatchers.Main).launch { model.state.collect {} }
        assertTrue("library did not load", pump { model.state.value.games.size == 36 })
        pump(1_000) { false }
        return model
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    /** Sets the content in Motion [motion] and the home layout [layout] ("shelves", "grid" or "hero"). */
    private fun render(layout: String, motion: MotionLevel, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = ThemeSpec(layout = LayoutTokens(games = layout)).resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(
                        LocalImageSource provides noArt, LocalSettingsMotion provides motion,
                        LocalSystemControls provides PreviewSystemControls(), LocalSettingsHost provides PreviewSettingsHost(),
                    ) { Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() } }
                }
            }
        }
        settle()
    }

    private fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }

    /**
     * Each key, then how far the focus is from where it lands once settled, 48 ms after the press. Motion Off: about 0.
     * Also returns the focus's centre before the presses, to show the focus moved at all.
     */
    private fun glides(keys: List<Key>): Pair<List<Float>, Boolean> {
        fun centre(): Offset = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot.center
        val out = mutableListOf<Float>()
        var moved = false
        trace.clear(); trace += "start ${focusName()} at ${centre()}"
        for (key in keys) {
            val before = centre()
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(48)
            compose.waitForIdle()
            val early = centre()
            settle()
            out += (early - centre()).getDistance()
            // A press that moved the focus or its place on screen: a Down and an Up that cancel out still count.
            if (centre() != before || early != before) moved = true
            trace += "$key -> ${focusName()} at ${centre()}"
        }
        return out to moved
    }

    private val trace = mutableListOf<String>()
    private fun focusName() = compose.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "(no text)"

    private fun assertNoGlide(what: String, keys: List<Key>) {
        val (gaps, moved) = glides(keys)
        assertTrue("$what: focus never moved: ${trace.joinToString(" | ")}", moved)
        assertTrue("$what glided (distance in px per press: ${gaps.map { "%.1f".format(it) }})", gaps.all { it < 1f })
    }

    private val downUp = List(4) { Key.DirectionDown } + List(2) { Key.DirectionUp }

    /** The emulator picker on the older layouts: B puts focus back on the very game Y was pressed on. */
    private fun classicPickerGivesFocusBack(layout: String) {
        val m = model()
        render(layout, MotionLevel.Normal) { HomeScreen(m) }
        fun at() = compose.onNode(isFocused()).fetchSemanticsNode().let { it.id to it.boundsInRoot }
        listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionRight, Key.DirectionRight).forEach(::press)
        val before = at()
        press(Key.ButtonY)
        pump(3_000) { m.state.value.picker != null }
        settle()
        assertTrue("Y opened the picker", m.state.value.picker != null)
        assertTrue("focus left the game", at().first != before.first)
        press(Key.ButtonB)
        pump(1_000) { false }
        settle()
        assertTrue("B closed it", m.state.value.picker == null)
        assertTrue("focus is back on the game: $before, now ${at()}", at() == before)
    }

    @Test fun classicShelvesPickerGivesFocusBack() = classicPickerGivesFocusBack("shelves")
    @Test fun classicGridPickerGivesFocusBack() = classicPickerGivesFocusBack("grid")

    // ---- Home's classic layouts (HomeScreen.kt: GamesShelves, GamesGrid, AppsPane) ------------

    @Test fun motionOffShelvesAreInstant() {
        val m = model()
        render("shelves", MotionLevel.Off) { HomeScreen(m) }
        assertNoGlide("shelves, across", List(7) { Key.DirectionRight } + List(3) { Key.DirectionLeft })
        assertNoGlide("shelves, down and up", List(3) { Key.DirectionDown } + List(3) { Key.DirectionUp })
    }

    @Test fun motionOffGamesGridIsInstant() {
        val m = model()
        render("grid", MotionLevel.Off) { HomeScreen(m) }
        assertNoGlide("games grid", downUp + List(2) { Key.DirectionRight } + List(2) { Key.DirectionLeft })
    }

    /** The control: with Motion Normal the same grid glides, so the no-glide checks above can fail. */
    @Test fun motionNormalGamesGridStillGlides() {
        val m = model()
        render("grid", MotionLevel.Normal) { HomeScreen(m) }
        val (gaps, moved) = glides(List(4) { Key.DirectionDown } + List(2) { Key.DirectionUp })
        assertTrue("focus never moved: ${trace.joinToString(" | ")}", moved)
        assertTrue("Normal does not glide the grid (px per press: ${gaps.map { "%.1f".format(it) }})", gaps.any { it > 1f })
    }

    @Test fun motionCalmGamesGridStillGlides() {
        val m = model()
        render("grid", MotionLevel.Calm) { HomeScreen(m) }
        val (gaps, moved) = glides(List(4) { Key.DirectionDown } + List(2) { Key.DirectionUp })
        assertTrue("focus never moved: ${trace.joinToString(" | ")}", moved)
        assertTrue("Calm does not glide the grid (px per press: ${gaps.map { "%.1f".format(it) }})", gaps.any { it > 1f })
    }

    /** The apps list comes from the system; Robolectric has none, so the repository's list is set here (its private flow). */
    private fun injectApps(apps: List<AppEntry>) {
        val field = AppRepository::class.java.getDeclaredField("_apps").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(app.graph.apps) as MutableStateFlow<List<AppEntry>>).value = apps
    }

    @Test fun motionOffAppsPaneIsInstant() {
        val m = model()
        injectApps((1..30).map(::app))
        assertTrue("apps not in the view model", pump { m.state.value.apps.size == 30 })
        m.selectSection(Section.Apps)
        render("grid", MotionLevel.Off) { HomeScreen(m) }
        assertNoGlide("apps pane", downUp + List(2) { Key.DirectionRight })
    }

    // ---- The pickers ------------------------------------------------------------------------------

    private fun app(n: Int) = AppEntry("App $n", ComponentName("sample.app$n", "sample.Main"), Process.myUserHandle())

    @Test fun motionOffCollectionPickerIsInstant() {
        val many = (1..20).map { CollectionEntry("c:$it", "Set $it", emptyList(), suggested = it % 3 == 0) }
        render("hero", MotionLevel.Off) { CollectionPicker("Star Courier", many, onPick = {}, onNew = {}, onDismiss = {}) }
        assertNoGlide("collection picker", List(12) { Key.DirectionDown } + List(6) { Key.DirectionUp })
    }

    @Test fun motionOffDockPickerIsInstant() {
        val options = (1..24).map(::app)
        render("hero", MotionLevel.Off) { DockPickerDialog(DockPicker(0, options), current = options.first(), onPick = {}, onDismiss = {}) }
        assertNoGlide("dock picker", List(4) { Key.DirectionDown } + List(4) { Key.DirectionUp } + List(2) { Key.DirectionRight })
    }

    @Test fun motionOffAddTilePickerIsInstant() {
        val state = HomeUiState(apps = (1..30).map(::app))
        render("hero", MotionLevel.Off) { AddTilePicker(state, NoActions, onPick = { _, _ -> }, onDismiss = {}) }
        press(Key.DirectionDown)          // Games to Apps
        press(Key.ButtonA)                // open the Apps list
        assertNoGlide("add a tile, apps list", List(10) { Key.DirectionDown } + List(5) { Key.DirectionUp })
    }

    // ---- The quick panel scrolls on a short screen: Calm and Normal still glide, Motion Off does not ----

    private fun panelGlides(motion: MotionLevel) {
        render("hero", motion) { QuickPanel(onClose = {}, onOpenSettings = {}) }
        val keys = List(10) { Key.DirectionDown } + List(10) { Key.DirectionUp }
        val (gaps, moved) = glides(keys)
        assertTrue("focus never moved: ${trace.joinToString(" | ")}", moved)
        assertTrue("$motion does not glide the quick panel (${trace.joinToString(" | ")})", gaps.any { it > 1f })
    }

    @Config(qualifiers = "w538dp-h300dp-land-xhdpi")
    @Test fun motionNormalQuickPanelStillGlides() = panelGlides(MotionLevel.Normal)

    @Config(qualifiers = "w538dp-h300dp-land-xhdpi")
    @Test fun motionCalmQuickPanelStillGlides() = panelGlides(MotionLevel.Calm)

    /** A screen 300 dp high, so the panel's rows do not all fit and the focus has to scroll. */
    @Config(qualifiers = "w538dp-h300dp-land-xhdpi")
    @Test fun motionOffQuickPanelIsInstantWhenItScrolls() {
        render("hero", MotionLevel.Off) { QuickPanel(onClose = {}, onOpenSettings = {}) }
        assertNoGlide("quick panel", List(10) { Key.DirectionDown } + List(10) { Key.DirectionUp })
    }

    // ---- No-op HeroActions, as in HeroScreenshots (AddTilePicker only calls refreshWidgetLists) ----

    private object NoActions : HeroActions {
        override fun selectSection(section: Section) = Unit
        override fun cycleSection(delta: Int) = Unit
        override fun onStart() = Unit
        override fun openSystem(id: String) = Unit
        override fun closeView() = false
        override fun openCollection(id: String) = Unit
        override fun focusCollection(entry: CollectionEntry) = Unit
        override fun keepCollection(id: String) = Unit
        override fun renameCollection(id: String, name: String) = Unit
        override fun hideCollection(id: String) = Unit
        override fun addToCollection(id: String, game: Game) = Unit
        override fun removeFromCollection(id: String, game: Game) = Unit
        override fun createCollection(name: String, game: Game) = Unit
        override fun openSettings(page: String?) = Unit
        override fun closeSettings() = Unit
        override fun focusGame(game: Game) = Unit
        override fun focusSystem(entry: SystemEntry) = Unit
        override fun focusApp(app: AppEntry) = Unit
        override fun launchGame(game: Game) = Unit
        override fun openPicker(game: Game) = Unit
        override fun togglePin(game: Game, fromRow: Boolean) = Unit
        override fun launchApp(app: AppEntry) = Unit
        override fun openDockPicker(slot: Int) = Unit
        override fun focusApplied() = Unit
        override fun quietMoves() = Unit
        override fun pickFolder() = Unit
        override fun rescan() = Unit
    }
}
