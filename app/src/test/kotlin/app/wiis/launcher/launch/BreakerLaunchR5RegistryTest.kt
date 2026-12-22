package app.wiis.launcher.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * BREAKER launch R2 pass 5 (FAILING on b18bc05). The bottom screen can have two 3D stages alive: the CompanionActivity Android
 * started as SECONDARY_HOME and the presentation window shown over it. The stage registry is a set, not a count, so when either
 * one leaves, the other is forgotten: every later launch plays the single-screen world although a bottom view is there.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerLaunchR5RegistryTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe

    @Before fun setUp() { app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {} }
    @After fun tearDown() { app.graph.launchEglProbe = realProbe }

    @Test fun `FAILING one of two bottom stages leaving keeps the bottom stage registered`() {
        var first by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalLaunchGraph provides app.graph) {
                Box(Modifier.fillMaxSize()) {
                    if (first) LaunchStage(LaunchSide.Bottom)
                    LaunchStage(LaunchSide.Bottom)
                }
            }
        }
        compose.waitForIdle()
        assertTrue(app.graph.shared.stageUp(LaunchSide.Bottom))
        first = false
        compose.waitForIdle()
        assertTrue("a bottom stage is still composed", app.graph.shared.stageUp(LaunchSide.Bottom))
    }
}
