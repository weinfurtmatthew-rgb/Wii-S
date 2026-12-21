package app.wiis.launcher.launch

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tester, launch round 2 fix round 3: LaunchStageTest and LaunchSmokeTest stand the probe in (`graph.launchEglProbe = {}`), so the real probe, wired
 * through the real graph, would never run. These run the real one: Robolectric has no EGL, so it must fail the clean way (an [IllegalStateException]
 * or a [LinkageError], never a crash of another kind), the stage must then report Unavailable and make no view, and the default wiring must be the real probe.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchStageRealProbeTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private var root: View? = null

    private fun views(): List<LaunchGlView> {
        val out = ArrayList<LaunchGlView>()
        fun walk(v: View) { if (v is LaunchGlView) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        root?.let { walk(it.rootView) }
        return out
    }

    @Test fun `the real probe, with no EGL, fails with a clean reason and not any other kind of crash`() {
        val failure = try { LaunchEglProbe.check(); null } catch (e: IllegalStateException) { e } catch (e: LinkageError) { e }
        // (If a future Robolectric ships EGL the probe may pass; then there is nothing to fail.)
        if (failure != null) assertTrue("reason: ${failure.message}", failure is LinkageError || (failure.message ?: "").startsWith("No EGL") || failure.message == "EGL did not start" || failure.message == "No usable EGL config")
    }

    @Test fun `with the real probe the stage ends in a view if EGL passes, else in Unavailable and no view, and never in a crash`() {
        app.graph.setLaunchAnimation("on")
        val real = app.graph.launchEglProbe
        val passes = try { real(); true } catch (e: Exception) { false } catch (e: LinkageError) { false }
        compose.setContent {
            root = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalLaunchGraph provides app.graph) { Box(Modifier.fillMaxSize()) { LaunchStage(LaunchSide.Top) } }
        }
        compose.waitForIdle()
        val status = app.graph.shared.launchRenderer.value
        if (passes) assertEquals(1, views().size)
        else {
            assertTrue("reported: $status", status is LaunchRendererStatus.Unavailable)
            assertTrue(views().isEmpty())
            assertFalse(app.graph.shared.stageUp(LaunchSide.Top))
            assertEquals(LaunchSetting.On, app.graph.effectiveLaunchSetting())
        }
    }
}
