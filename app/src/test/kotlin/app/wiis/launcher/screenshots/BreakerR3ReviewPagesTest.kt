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

/** Breaker, polish round 3 review fixes: Wi-Fi popup focus, Save to Downloads. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR3ReviewPagesTest {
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

    private val secured = (10..24).map { WifiNetwork("Net $it", 3, WifiSecurity.Personal, null) }

    private fun list(vararg n: WifiNetwork) = PreviewSystemControls(
        wifi = WifiState(true, false, WifiConnection("x", 4, true)),
        networks = n.toList(),
        access = Access(nearby = true, writeSettings = true, home = true),
    ).also { it.wifiScan.value = WifiScan(n.toList(), false, null, 1) }

    private fun openPassword(down: Int) {
        show(networks, list(*secured.toTypedArray()))
        press(Key.DirectionDown, down)
        press(Key.ButtonA)
        assertEquals(SettingsPopup.Text("wifi.password:Net ${10 + down}"), route.popup)
    }

    /** Cancel on the bottom keyboard. */
    private fun cancel() = graph.shared.setText(null)

    private fun assertOneRowFocused(start: String) {
        assertEquals(1, compose.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        assertTrue("focused: ${focused()}", focused().startsWith(start))
        val node = compose.onNode(isFocused()).fetchSemanticsNode()
        assertTrue("the focused row is cut off at ${node.positionInRoot.y}", node.boundsInRoot.height >= node.size.height - 1)
    }

    @Test fun `every network gone while a password is asked leaves focus on the empty line`() {
        openPassword(9)
        controls.wifiScan.value = WifiScan(emptyList(), false, null, 2)
        settle(); cancel(); settle()
        assertOneRowFocused("No networks found")
    }

    @Test fun `Wi-Fi going off while a password is asked leaves focus on the panel button`() {
        openPassword(9)
        controls.wifi.value = WifiState(false, false, null)
        settle(); cancel(); settle()
        assertOneRowFocused("Wi-Fi on/off")
    }

    @Test fun `the network going just as its popup closes keeps a focused row`() {
        openPassword(9)
        for (frames in 0..3) {
            if (route.popup == null) { press(Key.ButtonA) }
            val name = route.item!!
            cancel()
            compose.waitForIdle()
            repeat(frames) { compose.mainClock.advanceTimeByFrame() }
            controls.wifiScan.value = WifiScan(controls.wifiScan.value.networks.filter { it.ssid != name }, false, null, 2L + frames)
            settle()
            assertOneRowFocused("Net ")
            assertTrue("highlight ${route.item}, focus ${focused()}", focused().startsWith(route.item!!))
        }
    }

    @Test fun `leaving the report while it is being saved still tells that it was saved`() {
        val writing = java.util.concurrent.CountDownLatch(1)
        val wrote = java.util.concurrent.CountDownLatch(1)
        var inserts = 0
        val downloads = object : android.content.ContentProvider() {
            override fun onCreate() = true
            override fun insert(uri: Uri, values: android.content.ContentValues?): Uri {
                inserts++
                writing.await(20, java.util.concurrent.TimeUnit.SECONDS)
                wrote.countDown()
                return Uri.parse("content://media/external/downloads/1")
            }
            override fun openAssetFile(uri: Uri, mode: String): android.content.res.AssetFileDescriptor {
                val f = java.io.File(ApplicationProvider.getApplicationContext<WiisApplication>().cacheDir, "r.txt")
                return android.content.res.AssetFileDescriptor(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_WRITE or android.os.ParcelFileDescriptor.MODE_CREATE), 0L, -1L)
            }
            override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
            override fun getType(uri: Uri) = "text/plain"
            override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
            override fun update(uri: Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
        }
        downloads.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "media" })
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("media", downloads)
        graph.settingsSession.report.value = "A report"
        show(SettingsRoute("wiis", "report", page = "report"))
        compose.onNode(hasText("Save to Downloads") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).performTouchInput { click() }
        settle()
        compose.onNode(hasText("Save to Downloads") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).performTouchInput { click() }
        settle()
        assertEquals("a second press while writing", 1, inserts)
        graph.shared.moveSettings { it.back() ?: it }
        settle()
        writing.countDown()
        assertTrue(wrote.await(20, java.util.concurrent.TimeUnit.SECONDS))
        repeat(3) { settle() }
        assertTrue("nothing says it was saved: ${graph.settingsSession.messages.value}", graph.settingsSession.messages.value["report"]?.startsWith("Saved") == true)
    }
}
