package app.wiis.launcher.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The renderer builds its programs when its surface is first made; a hidden view has none, so a stage keeps its view in the window for a moment on resume. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", shadows = [BreakerShadowGles30::class, BreakerShadowGles30Queries::class])
class LaunchWarmUpTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    @Test fun `the renderer is warm once its programs are built and cold after a pause`() {
        BreakerShadowGles30.reset(); LaunchGlReport.reset()
        val r = LaunchRenderer(LaunchSide.Top, LaunchAssets(app.assets), LaunchSequence(), { 0.0 }, { })
        assertFalse(r.warm)
        r.onSurfaceCreated(null, null)
        assertTrue("programs built", r.warm)
        r.cold()
        assertFalse(r.warm)
    }

    @Test fun `a new stage is in the window while it warms up, then hidden`() {
        val real = app.graph.launchEglProbe
        app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {}
        try {
            var root: android.view.View? = null
            compose.setContent {
                root = androidx.compose.ui.platform.LocalView.current
                CompositionLocalProvider(LocalLaunchGraph provides app.graph) { Box(Modifier.fillMaxSize()) { LaunchStage(LaunchSide.Top) } }
            }
            compose.waitForIdle()
            assertTrue("warming: in the window", find(root!!.rootView)?.isInWindow == true)
            compose.mainClock.advanceTimeBy(2000); compose.waitForIdle()
            assertFalse("then hidden", find(root!!.rootView)?.isInWindow == true)
        } finally { app.graph.launchEglProbe = real }
    }

    private fun find(v: android.view.View): LaunchGlView? {
        if (v is LaunchGlView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
        return null
    }
}
