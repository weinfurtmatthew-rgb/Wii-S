package app.wiis.launcher.screenshots

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.art.SteamGridDb
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiNetwork
import app.wiis.system.controls.WifiScan
import app.wiis.system.controls.WifiSecurity
import app.wiis.system.controls.WifiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Breaker, polish round 3: the pages inside Settings. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR3PagesTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = context.graph
    private var controls = PreviewSystemControls()
    private val events = SettingsRoute("wiis", "sounds", page = "events")
    private val sources = SettingsRoute("wiis", "art", page = "sources")
    private val networks = SettingsRoute("thor", "wifi", page = "networks")

    private fun show(route: SettingsRoute, system: PreviewSystemControls = PreviewSystemControls()) {
        controls = system
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private val route get() = graph.shared.settings.value!!

    private fun words(n: SemanticsNode): String =
        (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.map(::words)).filter { it.isNotEmpty() }.joinToString(" ")

    private fun focused(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString(" ", transform = ::words)

    private val isText = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
    private fun texts() = compose.onAllNodes(isText, useUnmergedTree = true).fetchSemanticsNodes()
        .map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty() }

    @Test fun `a tap on a sound shows that sound's buttons`() {
        show(events)
        compose.onNode(hasText("Error") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).performTouchInput { click() }
        settle()
        assertTrue("after tapping Error the pane is still on: ${texts().filter { it == "Move" || it == "Error" }}", texts().count { it == "Error" } >= 2)
    }

    @Test fun `choosing a second art folder updates its row`() {
        graph.artFolder = Uri.parse("content://x/tree/primary%3AFirst")
        show(sources)
        // What SettingsRunner.onFolder does, twice.
        graph.settingsSession.say("art", "Art folder set. Looking for covers in it…")
        settle()
        graph.artFolder = Uri.parse("content://x/tree/primary%3ASecond")
        graph.settingsSession.say("art", "Art folder set. Looking for covers in it…")
        settle()
        assertTrue("the row still says: ${focused()}", "Second" in focused())
    }

    private fun list(vararg n: WifiNetwork) = PreviewSystemControls(
        wifi = WifiState(true, false, WifiConnection("x", 4, true)),
        networks = n.toList(),
        access = Access(nearby = true, writeSettings = true, home = true),
    ).also { it.wifiScan.value = WifiScan(n.toList(), false, null, 1) }

    @Test fun `the highlighted network stays on screen when a rescan moves it`() {
        val all = (10..24).map { WifiNetwork("Net $it", 3, WifiSecurity.Open, null) }
        show(networks, list(*all.toTypedArray()))
        assertTrue(focused(), focused().startsWith("Net 10"))
        // Its signal drops: the next scan sorts it to the end.
        controls.wifiScan.value = WifiScan(listOf(all.first().copy(bars = 0)) + all.drop(1), false, null, 2)
        settle()
        val node = compose.onNode(isFocused()).fetchSemanticsNode()
        assertTrue("focus is on '${focused()}'", focused().startsWith("Net 10"))
        assertTrue(
            "the focused row is off the page: ${node.boundsInRoot.height} of ${node.size.height} px shows, at ${node.positionInRoot.y}",
            node.boundsInRoot.height >= node.size.height - 1,
        )
    }

    @Test fun `Y scans from an empty list, as the hint says`() {
        show(networks, list())
        assertTrue(texts().contains("No networks found."))
        val before = controls.requests.count { it == "scanWifi" }
        compose.onRoot().performKeyInput { pressKey(Key.ButtonY) }
        settle()
        assertEquals(before + 1, controls.requests.count { it == "scanWifi" })
    }

    private fun steamGridAnswers(answer: (key: String?) -> ByteArray?) {
        val field = AppGraph::class.java.getDeclaredField("steamGrid\$delegate").apply { isAccessible = true }
        field.set(graph, lazyOf(SteamGridDb(key = { graph.steamGridKey }, get = { _, key -> answer(key) })))
    }

    @Test fun `testing a key with no network says there is no internet connection`() {
        steamGridAnswers { throw java.net.UnknownHostException("Unable to resolve host \"www.steamgriddb.com\": No address associated with hostname") }
        show(sources)
        press(Key.DirectionDown, 2)
        press(Key.ButtonA)
        press(Key.ButtonA)
        assertEquals(SettingsPopup.Text("art.key"), route.popup)
        graph.shared.editText { it.copy(text = "abc", done = true) }
        repeat(3) { settle() }
        val said = texts().firstOrNull { it.startsWith("Couldn't connect") || it.startsWith("No internet") }
        assertTrue("the page says: $said", said != null && "steamgriddb.com" !in said)
    }

    @Test fun `focus stays in the list when the network goes while its password is asked`() {
        val all = (10..12).map { WifiNetwork("Net $it", 3, WifiSecurity.Personal, null) }
        show(networks, list(*all.toTypedArray()))
        press(Key.DirectionDown)
        graph.shared.moveSettings { it.copy(popup = SettingsPopup.Text("networks.Net 11")) }
        settle()
        controls.wifiScan.value = WifiScan(all.filter { it.ssid != "Net 11" }, false, null, 2)
        settle()
        graph.shared.moveSettings { it.copy(popup = null) }
        settle()
        assertTrue("focused: ${focused()}", focused().startsWith("Net 1"))
    }

    @Test fun `what was said about a sound goes when another is highlighted`() {
        show(events)
        graph.settingsSession.say("sounds", "Couldn't use that file.")
        settle()
        assertTrue(texts().any { it == "Couldn't use that file." })
        press(Key.DirectionDown)
        assertTrue(texts().none { it == "Couldn't use that file." })
    }

    private fun rowWords() = app.wiis.designsystem.SOUND_EVENTS.map { e ->
        texts().count { it == "The theme's" } to texts().count { it == "Theme" }
    }.first()

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `every sound row says the same word on the smallest screen at the largest text`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        show(events)
        compose.onRoot().captureRoboImage("build/screenshots/r3-sounds-641-13x.png")
        val own = texts().count { it == "Your file" || it.endsWith(".ogg") }
        val (long, short) = rowWords()
        assertEquals("$long / $short", app.wiis.designsystem.SOUND_EVENTS.size - own, maxOf(long, short))
        assertEquals("$long / $short", 0, minOf(long, short))
    }

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `the sounds list's first frame is where it settles`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        graph.shared.openSettings(events)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                    SettingsScreen(events, onClose = {}, onPickRomFolder = {})
                }
            }
        }
        fun top() = compose.onAllNodes(hasText("Move") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().first().positionInRoot.y
        val first = top()
        settle()
        assertEquals(first, top(), 0.5f)
    }
}
