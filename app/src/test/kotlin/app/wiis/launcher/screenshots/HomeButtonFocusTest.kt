package app.wiis.launcher.screenshots

import android.provider.Settings
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.controller.HomeButtonService
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.AndroidSystemControls
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tester round 1: the Home button section follows Android without reopening Settings, and focus is never lost. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class HomeButtonFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val preview = PreviewSystemControls()

    @After fun reset() {
        HomeButtonService.connected.value = false
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
    }

    private fun set(enabled: Boolean, connected: Boolean = enabled) {
        HomeButtonService.connected.value = connected
        preview.access.value = Access(nearby = true, writeSettings = true, home = true, homeButton = enabled)
    }

    private fun show(controls: SystemControls = preview) {
        graph.shared.openSettings(SettingsRoute("thor", "controllers"))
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
                        r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun texts(n: SemanticsNode): List<String> =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::texts)

    private fun focusedText() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.let(::texts)?.joinToString(" ") ?: "nothing"

    private fun exists(text: String) =
        compose.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun downTo(label: String) {
        repeat(14) {
            if (label in focusedText()) return
            press(Key.DirectionDown)
        }
        error("never reached '$label', on '${focusedText()}'")
    }

    @Test fun returningFromAndroidReadsTheSwitchAgainWithoutReopening() {
        val real = AndroidSystemControls(app, graph.scope)
        show(real)
        press(Key.DirectionRight)
        downTo("Turn on in Android…")
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "${app.packageName}/.controller.HomeButtonService")
        HomeButtonService.connected.value = true
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle()
        assertTrue("still reads Off", exists("hold to go Home"))
    }

    @Test fun theButtonsOpenAndroidsAccessibilityAndAppInfo() {
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS to null, Settings.ACTION_APPLICATION_DETAILS_SETTINGS to "package").forEachIndexed { i, (action, scheme) ->
            val name = android.content.ComponentName("com.android.settings", "com.android.settings.A$i")
            pm.addActivityIfNotPresent(name)
            pm.addIntentFilterForActivity(name, android.content.IntentFilter(action).apply { addCategory(android.content.Intent.CATEGORY_DEFAULT); scheme?.let { addDataScheme(it) } })
        }
        show(AndroidSystemControls(app, graph.scope))
        press(Key.DirectionRight)
        fun opened(label: String): String? {
            downTo(label)
            press(Key.DirectionCenter)
            return org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivityForResult?.intent?.action
        }
        org.junit.Assert.assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, opened("Turn on in Android…"))
        org.junit.Assert.assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened("App info…"))
    }

    @Test fun bStepsBackFromTheSectionToTheControllersRow() {
        set(true)
        show()
        press(Key.DirectionRight)
        downTo("Accessibility settings…")
        press(Key.ButtonB)
        assertTrue("focus is on '${focusedText()}'", "Controllers" in focusedText())
    }

    /** Focus stays somewhere when the section changes under it without one of its buttons having been pressed. */
    private fun changedUnder(from: Pair<Boolean, Boolean>, on: String, to: Pair<Boolean, Boolean>) {
        set(from.first, from.second)
        show()
        press(Key.DirectionRight)
        downTo(on)
        set(to.first, to.second)
        settle()
        val now = focusedText()
        println("FOCUS after $from -> $to under '$on': '$now'")
        assertTrue("focus lost after the section changed under '$on', now '$now'", now != "nothing" && now.isNotBlank())
    }

    @Test fun focusKeptWhenSwitchedOnWhileOnTurnOn() = changedUnder(false to false, "Turn on in Android…", true to true)
    @Test fun focusKeptWhenSwitchedOnWhileOnAppInfo() = changedUnder(false to false, "App info…", true to true)
    @Test fun focusKeptWhenSwitchedOffWhileOnTheChoice() = changedUnder(true to true, "Go Home on", false to false)
    @Test fun focusKeptWhenTheServiceDiesWhileOnTheChoice() = changedUnder(true to true, "Go Home on", true to false)
    @Test fun focusKeptWhenTheServiceDiesWhileOnAccessibilitySettings() = changedUnder(true to true, "Accessibility settings…", true to false)

    /** The real order on the device: the service binds while Android's screen is still in front, the switch is read on return. */
    @Test fun turnedOnWithTheBindArrivingFirstFocusLandsOnAControl() {
        set(false)
        show()
        press(Key.DirectionRight)
        downTo("Turn on in Android…")
        press(Key.DirectionCenter)
        HomeButtonService.connected.value = true
        settle()
        set(true)
        settle()
        assertTrue("focus is on '${focusedText()}'", "Go Home on" in focusedText())
    }

    /** And the other order: the switch is read first, the service binds a moment later. */
    @Test fun turnedOnWithTheBindArrivingLateFocusStaysOnAControl() {
        set(false)
        show()
        press(Key.DirectionRight)
        downTo("Turn on in Android…")
        press(Key.DirectionCenter)
        set(true, connected = false)
        settle()
        HomeButtonService.connected.value = true
        settle()
        val now = focusedText()
        println("FOCUS late bind: '$now'")
        assertTrue("focus is on '$now'", "Accessibility settings…" in now || "Go Home on" in now)
    }
}
