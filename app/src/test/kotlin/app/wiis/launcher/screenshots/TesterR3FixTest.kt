package app.wiis.launcher.screenshots

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.AddTilePicker
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.MenuEntry
import app.wiis.launcher.home.QuickMenu
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Tester, polish round 3: the review's fixes that had no test of their own. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TesterR3FixTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val context get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = context.graph
    private var bottom = false
    private var dark by mutableStateOf(false)

    private val events = SettingsRoute("wiis", "sounds", page = "events")
    private val networks = SettingsRoute("thor", "wifi", page = "networks")
    private val devices = SettingsRoute("thor", "bluetooth", page = "devices")
    private val report = SettingsRoute("help", "report", page = "report")

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun show(route: SettingsRoute, system: PreviewSystemControls = PreviewSystemControls(), scale: Float = 1f) {
        RuntimeEnvironment.setFontScale(scale)
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides remember { system }, LocalSettingsMotion provides MotionLevel.Off) {
                    val r by graph.shared.settings.collectAsState()
                    r?.let { if (bottom) SettingsBottom(it) else SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    private val isText = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
    private fun textNodes() = compose.onAllNodes(isText, useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun SemanticsNode.text() = config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()
    private fun texts() = textNodes().map { it.text() }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    // ---- The bottom screen's hints follow the page's state ---------------------------------------

    private fun bottomHints(route: SettingsRoute, system: PreviewSystemControls, shot: String): List<String> {
        bottom = true
        show(route, system)
        shot(shot)
        return texts()
    }

    @Test @Config(qualifiers = "w538dp-h468dp-land-xhdpi") fun `bottom hints ask to Allow when the network page may not list`() {
        val said = bottomHints(networks, PreviewSystemControls(access = Access(nearby = false)), "tester-r3-bottom-allow")
        assertTrue("$said", "Allow" in said && "Join" !in said && "Scan" !in said)
    }

    @Test @Config(qualifiers = "w538dp-h468dp-land-xhdpi") fun `bottom hints on an empty network list show A Scan alone`() {
        val said = bottomHints(networks.copy(item = "no-networks"), PreviewSystemControls(networks = emptyList()), "tester-r3-bottom-scan")
        assertEquals("$said", 1, said.count { it == "Scan" })
        assertTrue("$said", "Y" !in said && "Join" !in said)
    }

    @Test @Config(qualifiers = "w538dp-h468dp-land-xhdpi") fun `bottom hints on an empty device list show A Search alone`() {
        val said = bottomHints(devices.copy(item = "nothing-found"), PreviewSystemControls(), "tester-r3-bottom-search")
        assertEquals("$said", 1, said.count { it == "Search" })
        assertTrue("$said", "Y" !in said && "OK" !in said)
    }

    // ---- The header at large text ----------------------------------------------------------------

    private fun headerClear(route: SettingsRoute, title: String, scale: Float, tag: String) {
        show(route, scale = scale)
        shot("tester-r3-header-$tag-${scale}x")
        dark = true
        settle()
        shot("tester-r3-header-$tag-${scale}x-dark")
        val heading = textNodes().filter { it.text() == title }.minBy { it.positionInRoot.y }
        val end = heading.positionInRoot.y + heading.size.height
        val first = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.minOf { it.positionInRoot.y }
        assertTrue("the title ends at $end, the page's first control starts at $first", end <= first)
    }

    @Test fun `the sounds header clears the page at 13x`() = headerClear(events, "Menu sounds", 1.3f, "sounds")
    @Test fun `the networks header clears the page at 13x`() = headerClear(networks, "Wi-Fi networks", 1.3f, "networks")

    // ---- The sounds list -------------------------------------------------------------------------

    private fun soundWordsWhole(scale: Float, tag: String) {
        show(events, scale = scale)
        shot("tester-r3-sounds-$tag")
        // The rows only: the pane beside them wraps its words and centres its buttons.
        val pane = listOf("Play", "Use my file…")
        val cut = textNodes().filterNot { it.text() in pane || it.text().startsWith("The theme's sound") }.filter { n ->
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
            layout.first().let { it.lineCount > 1 || it.isLineEllipsized(0) || it.getLineRight(0) > n.size.width + 1f }
        }.map { it.text() }
        assertEquals("cut text", emptyList<String>(), cut)
        val words = texts().count { it == "The theme's" || it == "Theme" }
        assertEquals("every row has its word", SOUND_EVENTS.size, words)
    }

    @Test fun `no sound row is cut at 1x`() = soundWordsWhole(1f, "833-1x")
    @Test fun `no sound row is cut at 13x`() = soundWordsWhole(1.3f, "833-13x")
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `no sound row is cut on the smallest screen`() = soundWordsWhole(1f, "641-1x")
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `no sound row is cut on the smallest screen at 13x`() = soundWordsWhole(1.3f, "641-13x")

    @Test fun `what was said about a sound is gone when the page is left, and forgetting is not an action`() {
        show(events)
        graph.settingsSession.say("sounds", "Couldn't use that file.")
        settle()
        val before = graph.settingsSession.said.value
        graph.shared.moveSettings { it.copy(page = null, item = null) }
        settle()
        assertEquals(null, graph.settingsSession.messages.value["sounds"])
        assertEquals("leaving counts as nothing said", before, graph.settingsSession.said.value)
    }

    // ---- Save to Downloads -----------------------------------------------------------------------

    /** Downloads whose write waits for [gate], so presses land while a save is still being written. */
    private class SlowDownloads(private val cache: File) : ContentProvider() {
        val gate = CountDownLatch(1)
        @Volatile var inserts = 0
        var failFirst = false
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            inserts++
            return Uri.parse("content://media/external/downloads/$inserts")
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            gate.await(5, TimeUnit.SECONDS)
            if (failFirst && inserts == 1) throw java.io.IOException("No space left on device")
            return ParcelFileDescriptor.open(File(cache, "slow-$inserts.txt"), ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE)
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 1
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri) = "text/plain"
    }

    private fun downloads(): SlowDownloads {
        val provider = SlowDownloads(context.cacheDir)
        val info = ProviderInfo().apply { authority = MediaStore.AUTHORITY; packageName = context.packageName; exported = true }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, provider)
        return provider
    }

    private fun pressSave() {
        compose.onNode(hasClickAction() and hasText("Save to Downloads")).performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
    }

    private fun waitFor(check: () -> Boolean) {
        val until = System.currentTimeMillis() + 5000
        while (!check() && System.currentTimeMillis() < until) settle()
        settle()
    }

    private fun said() = graph.settingsSession.messages.value["report"]

    @Test fun `presses while the report is being saved are ignored, and a later one saves again`() {
        val provider = downloads()
        graph.settingsSession.report.value = null
        show(report)
        graph.settingsSession.report.value = "report text"
        settle()
        repeat(5) { pressSave() }
        assertEquals("nothing is claimed before it is written", null, said())
        provider.gate.countDown()
        waitFor { said() != null }
        assertEquals(1, provider.inserts)
        assertTrue("${said()}", said()!!.startsWith("Saved to Downloads as \""))
        pressSave()
        waitFor { provider.inserts == 2 }
        assertEquals(2, provider.inserts)
    }

    @Test fun `a failed save says so and can be pressed again`() {
        val provider = downloads().apply { failFirst = true; gate.countDown() }
        graph.settingsSession.report.value = null
        show(report)
        graph.settingsSession.report.value = "report text"
        settle()
        pressSave()
        waitFor { said() != null }
        assertEquals("Couldn't save: No space left on device", said())
        pressSave()
        waitFor { said()?.startsWith("Saved") == true }
        assertTrue("${said()}", said()!!.startsWith("Saved to Downloads"))
    }

    // ---- Menus and long lists --------------------------------------------------------------------

    private fun menu(lines: Int) = compose.setContent {
        WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) {
            QuickMenu("Game", "System", List(lines) { MenuEntry("Line $it", "pin") {} }, onDismiss = {})
        }
    }

    @Test fun `the menu's measured copy is not read out`() {
        menu(10)
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodes(hasText("Line 0")).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodes(hasText("Line 0") and hasClickAction()).fetchSemanticsNodes().size)
        shot("tester-r3-menu-long")
    }

    @Test fun `a short menu keeps its usual measures`() {
        menu(3)
        compose.waitForIdle()
        val row = compose.onNode(hasText("Line 0") and hasClickAction()).fetchSemanticsNode()
        assertEquals(with(compose.density) { 44.dp.roundToPx() }, row.size.height)
    }

    @Test fun `a finger's drag on a long Add a tile list comes to rest on a whole row`() {
        val games = List(30) { Game("g:$it", "g", "Game $it", "Game $it", "$it.nds", "nds", 1) }
        val none = java.lang.reflect.Proxy.newProxyInstance(HeroActions::class.java.classLoader, arrayOf(HeroActions::class.java)) { self, method, args ->
            when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
        } as HeroActions
        compose.setContent {
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) { AddTilePicker(HomeUiState(games = games), none, { _, _ -> }, {}) }
        }
        compose.waitForIdle()
        compose.onNode(hasClickAction() and hasText("Games")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        for (drag in listOf(75f, 33f, 140f)) {
            compose.onNode(hasScrollAction()).performTouchInput {
                down(center)
                repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, -drag / 20 * density), 40) }
                advanceEventTime(300)
                up()
            }
            compose.waitForIdle()
            val list = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
            val tops = compose.onAllNodes(hasClickAction() and hasText("Game ", substring = true)).fetchSemanticsNodes().map { it.positionInRoot.y }
            assertTrue("after $drag dp the list's top is ${list.top}, rows start at $tops", tops.any { kotlin.math.abs(it - list.top) <= 1.5f })
            shot("tester-r3-add-a-tile-drag-${drag.toInt()}")
        }
    }
}
