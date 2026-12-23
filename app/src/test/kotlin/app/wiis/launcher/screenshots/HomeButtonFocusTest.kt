package app.wiis.launcher.screenshots

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.controller.HomeButtonService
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

    private fun set(enabled: Boolean, connected: Boolean = enabled) = setHomeButton(preview, enabled, connected)

    private fun show(controls: SystemControls = preview) = compose.showControllers(graph, controls)

    private fun exists(text: String) =
        compose.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun returningFromAndroidReadsTheSwitchAgainWithoutReopening() {
        val real = AndroidSystemControls(app, graph.scope)
        show(real)
        compose.press(Key.DirectionRight)
        compose.downTo("Turn on in Android…")
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "${app.packageName}/.controller.HomeButtonService")
        HomeButtonService.connected.value = true
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.settle()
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
        compose.press(Key.DirectionRight)
        fun opened(label: String): String? {
            compose.downTo(label)
            compose.press(Key.DirectionCenter)
            return org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivityForResult?.intent?.action
        }
        org.junit.Assert.assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, opened("Turn on in Android…"))
        org.junit.Assert.assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened("App info…"))
    }

    @Test fun bStepsBackFromTheSectionToTheControllersRow() {
        set(true)
        show()
        compose.press(Key.DirectionRight)
        compose.downTo("Accessibility settings…")
        compose.press(Key.ButtonB)
        assertTrue("focus is on '${compose.focusedText()}'", "Controllers" in compose.focusedText())
    }

    /** Focus stays somewhere when the section changes under it without one of its buttons having been pressed. */
    private fun changedUnder(from: Pair<Boolean, Boolean>, on: String, to: Pair<Boolean, Boolean>) {
        set(from.first, from.second)
        show()
        compose.press(Key.DirectionRight)
        compose.downTo(on)
        set(to.first, to.second)
        compose.settle()
        val now = compose.focusedText()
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
        compose.press(Key.DirectionRight)
        compose.downTo("Turn on in Android…")
        compose.press(Key.DirectionCenter)
        HomeButtonService.connected.value = true
        compose.settle()
        set(true)
        compose.settle()
        assertTrue("focus is on '${compose.focusedText()}'", "Go Home on" in compose.focusedText())
    }

    /** And the other order: the switch is read first, the service binds a moment later. */
    @Test fun turnedOnWithTheBindArrivingLateFocusStaysOnAControl() {
        set(false)
        show()
        compose.press(Key.DirectionRight)
        compose.downTo("Turn on in Android…")
        compose.press(Key.DirectionCenter)
        set(true, connected = false)
        compose.settle()
        HomeButtonService.connected.value = true
        compose.settle()
        val now = compose.focusedText()
        assertTrue("focus is on '$now'", "Accessibility settings…" in now || "Go Home on" in now)
    }
}
