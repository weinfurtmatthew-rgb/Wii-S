package app.wiis.launcher.screenshots

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.controller.HOME_MODE_HOLD
import app.wiis.launcher.controller.HomeButtonService
import app.wiis.system.controls.PreviewSystemControls
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker round 1: focus in Settings, Controllers when nothing changed on the way back from one of
 * the Home button section's buttons and the state changes later.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class HomeButtonBreakerFocusTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val controls = PreviewSystemControls()

    private enum class State { Off, On, NotRunning }

    @After fun reset() {
        HomeButtonService.connected.value = false
        graph.setHomeButtonMode(HOME_MODE_HOLD)
    }

    private fun set(state: State) = setHomeButton(controls, state != State.Off, state == State.On)

    /**
     * Went to App info and came back with nothing changed, then stepped left to the list. A later
     * change of state must not pull focus out of the list.
     */
    @Test fun aLaterChangeDoesNotStealFocusFromTheList() {
        set(State.Off)
        graph.setAppearance("light")
        compose.showControllers(graph, controls)
        compose.press(Key.DirectionRight)
        compose.downTo("App info…")
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionLeft)
        val inList = compose.focusedText()
        set(State.On)
        compose.settle()
        assertTrue("focus jumped from '$inList' to '${compose.focusedText()}'", compose.focusedText() == inList)
    }
}
