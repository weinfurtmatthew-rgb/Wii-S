package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeScreen
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Rows that 0.8.8 showed whole on Settings' full-page lists, which have no pane padding to give up. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookListRowsKeptTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun settle() = repeat(25) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(3) }

    private fun shown(tag: String, scale: Float, embedded: Boolean, route: SettingsRoute, row: String) {
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance("light")
        val vm = if (embedded) HomeViewModel(graph) else null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            val s = if (embedded) spec.copy(layout = spec.layout.copy(games = "grid")) else spec
            WiisTheme(spec = s.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                        if (vm != null) HomeScreen(vm) else {
                            val r by graph.shared.settings.collectAsState()
                            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        settle()
        if (vm != null) { compose.runOnIdle { vm.selectSection(Section.Collections) }; settle(); settle() }
        graph.shared.openSettings(route); settle()
        compose.onRoot().captureRoboImage(File(out, "newlook-rows-$tag.png").path)
        val node = compose.onAllNodes(hasText(row, substring = true)).fetchSemanticsNodes().firstOrNull()
        assertTrue("$row is not on the page", node != null)
        assertTrue("$row is not whole: ${node!!.boundsInRoot.height} of ${node.size.height} px", node.boundsInRoot.height >= node.size.height - 1.5f)
        // A list draws nothing of a row it cannot show whole, though the row keeps its place: look for its ink.
        val b = node.boundsInRoot
        val picture = android.graphics.BitmapFactory.decodeFile(File(out, "newlook-rows-$tag.png").path)
        val inked = (b.top.toInt() until b.bottom.toInt()).any { y -> (b.left.toInt() until b.right.toInt()).any { x -> android.graphics.Color.luminance(picture.getPixel(x, y)) < 0.15f } }
        assertTrue("$row has its place at $b but is not drawn", inked)
    }

    @Test fun thePowerOnSoundAtLargeText() = shown("events-13x", 1.3f, false, SettingsRoute("wiis", "sounds", page = "events"), "Power-on")
    @Test fun theSpeakerInTheOlderLayout() = shown("devices-embedded", 1f, true, SettingsRoute("thor", "bluetooth", page = "devices"), "JBL Flip 6")
}
