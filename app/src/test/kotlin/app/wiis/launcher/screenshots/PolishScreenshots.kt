package app.wiis.launcher.screenshots

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ConsoleGlyph
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.Focus
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.rows.BigValue
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.BatteryHealth
import app.wiis.system.controls.PowerState
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

private const val LONG_SSID = "The-Longest-Network-Name-In-The-Whole-Street-And-Then-Some-5G-!!"

/** Production polish, round 1: the console drawings, the changed Settings panes dark and at large text, Details with Pin. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishScreenshots {
    @get:Rule val compose = createComposeRule()

    private fun show(dark: Boolean = false, scale: Float = 1f, controls: SystemControls = PreviewSystemControls(), content: @androidx.compose.runtime.Composable () -> Unit) {
        graph.setAppearance(if (dark) "dark" else "light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) { content() }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    /** Every console drawing at the two weights: detailed (56 dp) and as on a small tile (18 dp). */
    private fun drawings(dark: Boolean, name: String) {
        show(dark) {
            val style = LocalWiis.current
            val ids = ThemeSpec().systemColors.keys.toList() + listOf("all", "something else")
            Column(Modifier.fillMaxSize().background(if (dark) style.glassFill else androidx.compose.ui.graphics.Color.White).padding(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (size in listOf(56.dp, 28.dp, 18.dp)) {
                    ids.distinct().chunked(8).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            row.forEach { Box(Modifier.size(56.dp.coerceAtMost(size + 4.dp)), contentAlignment = Alignment.Center) { ConsoleGlyph(it, size, style.glassText) } }
                        }
                    }
                }
            }
        }
        shot(name)
    }

    @Test fun consoleDrawings() = drawings(false, "polish-consoles")
    @Test fun consoleDrawingsDark() = drawings(true, "polish-consoles-dark")

    // ---- The changed Settings panes ----

    private val panes = listOf(
        "thor" to "screen", "thor" to "sound", "thor" to "battery",
        "wiis" to "theme", "wiis" to "clock", "wiis" to "sounds", "wiis" to "art", "wiis" to "widgets", "wiis" to "games", "wiis" to "bottom", "wiis" to "homeapp",
        "help" to "about", "help" to "android",
    )

    private fun settings(dark: Boolean, scale: Float, tag: String) {
        graph.shared.openSettings(SettingsRoute("thor", "screen"))
        val long = PreviewSystemControls(wifi = WifiState(enabled = true, connection = WifiConnection(LONG_SSID, bars = 4, internet = true, linkMbps = 866, ip = "192.168.1.23")))
        show(dark, scale, long) {
            val r by graph.shared.settings.collectAsState()
            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
        }
        for ((card, row) in panes) {
            graph.shared.moveSettings { SettingsRoute(card, row) }
            shot("polish-settings-$tag-$row")
        }
    }

    @Test fun settingsDark() = settings(dark = true, scale = 1f, tag = "dark")
    @Test fun settingsLargeText() = settings(dark = false, scale = 1.3f, tag = "1.3x")
    @Test fun settingsLargestText() = settings(dark = false, scale = 1.3f, tag = "13x")
    @Test fun settingsLargestTextDark() = settings(dark = true, scale = 1.3f, tag = "13x-dark")

    // ---- Home app when another app holds Home, and the battery on charge ----

    private fun anotherHomeAndCharging(scale: Float, tag: String, dark: Boolean = false) {
        graph.shared.openSettings(SettingsRoute("wiis", "homeapp"))
        val controls = PreviewSystemControls(
            access = Access(nearby = true, writeSettings = true, home = false),
            power = PowerState(percent = 76, charging = true, temperatureC = 31.5f, health = BatteryHealth.Good),
        )
        show(dark, scale, controls) {
            val r by graph.shared.settings.collectAsState()
            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
        }
        shot("polish-settings-$tag-homeapp-other")
        // The button's label is all there, on two lines if it must be, with its arrow beside it.
        val button = compose.onNodeWithText("Make Wii-S the home app", useUnmergedTree = true).fetchSemanticsNode()
        val laid = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        button.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(laid)
        assertTrue("shortened", (0 until laid.first().lineCount).none { laid.first().isLineEllipsized(it) })
        val value = compose.onNodeWithText("Another app").getUnclippedBoundsInRoot()
        val caption = compose.onNodeWithText("is the home app now").getUnclippedBoundsInRoot()
        assertTrue("the value and its caption don't overlap", caption.top >= value.bottom || caption.left >= value.right)
        // Brought fully into view, as taking focus does: both lines and the arrow.
        compose.onNodeWithText("Make Wii-S the home app").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        shot("polish-settings-$tag-homeapp-button")
        graph.shared.moveSettings { SettingsRoute("thor", "battery") }
        shot("polish-settings-$tag-battery-charging")
    }

    @Test fun anotherHomeApp() = anotherHomeAndCharging(1f, "1x")
    @Test fun anotherHomeAppLargeText() = anotherHomeAndCharging(1.3f, "1.3x")
    @Test fun anotherHomeAppLargestText() = anotherHomeAndCharging(1.3f, "13x")
    @Test fun anotherHomeAppDark() = anotherHomeAndCharging(1f, "1x-dark", dark = true)
    @Test fun anotherHomeAppLargeTextDark() = anotherHomeAndCharging(1.3f, "1.3x-dark", dark = true)
    @Test fun anotherHomeAppLargestTextDark() = anotherHomeAndCharging(1.3f, "13x-dark-home", dark = true)

    // ---- The one big value ----

    @Test fun `a caption drops under a big value only when both don't fit`() {
        show {
            Column(Modifier.size(260.dp, 300.dp)) {
                BigValue("76%", "charged")
                BigValue("76%", "a caption far too long to sit beside its value")
            }
        }
        val values = compose.onAllNodes(androidx.compose.ui.test.hasText("76%"))
        val beside = values[0].getUnclippedBoundsInRoot()
        val short = compose.onNodeWithText("charged").getUnclippedBoundsInRoot()
        assertTrue("a short caption sits beside", short.left >= beside.right && short.top < beside.bottom)
        val above = values[1].getUnclippedBoundsInRoot()
        val under = compose.onNodeWithText("a caption far too long", substring = true).getUnclippedBoundsInRoot()
        assertTrue("a long caption drops under", under.top >= above.bottom && under.left == above.left)
    }
}

/** The bottom screen's Details for a game, with Play and the outlined Pin. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class PolishBottomScreenshots {
    @get:Rule val compose = createComposeRule()

    private fun details(dark: Boolean, scale: Float, name: String) {
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.setFocus(Focus.OnGame(Game("sample:gba/long", "sample", "long", "Star Courier and the Very Long Voyage", "long.rom", "gba", 1)))
        // RetroArch "installed", so Play shows beside Pin.
        shadowOf(ApplicationProvider.getApplicationContext<WiisApplication>().packageManager)
            .addOrUpdateActivity(ActivityInfo().apply { packageName = "com.retroarch"; this.name = "com.retroarch.browser.retroactivity.RetroActivityFuture"; applicationInfo = ApplicationInfo().apply { packageName = "com.retroarch" } })
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) { app.wiis.launcher.companion.CompanionScreen() }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
        val play = compose.onNodeWithText("Play").fetchSemanticsNode().size.height
        val pin = compose.onNodeWithText("Pin").fetchSemanticsNode().size.height
        assertTrue("Pin $pin is as tall as Play $play", kotlin.math.abs(play - pin) <= 1)
    }

    @Test fun pin() = details(false, 1f, "polish-details-pin")
    @Test fun pinDark() = details(true, 1f, "polish-details-pin-dark")
}
