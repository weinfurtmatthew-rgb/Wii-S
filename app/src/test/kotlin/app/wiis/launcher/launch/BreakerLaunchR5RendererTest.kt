package app.wiis.launcher.launch

import android.opengl.GLES20
import android.opengl.GLES30
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.launcher.WiisApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.Buffer
import java.nio.ByteBuffer

/**
 * A two-pixel framebuffer behind the renderer's GL calls: the corner (2,2), which only the dim covers, and "the spot" the card is
 * read at. [cardRejected] is the Thor's device bug: every card draw call leaves no pixel behind.
 */
@Implements(GLES20::class)
class BreakerShadowGles30 {
    companion object {
        @JvmStatic var cardRejected = false
        @JvmStatic var cartRejected = false
        /** The occlusion queries: which one is running, and whether any sample passed in each. */
        @JvmStatic var queryActive = 0
        @JvmStatic val queryPassed = HashMap<Int, Boolean>()
        @JvmStatic var queryIds = 0
        @JvmStatic fun markPassed() { if (queryActive != 0) queryPassed[queryActive] = true }
        @JvmStatic var cornerAlpha = 0f
        @JvmStatic var spotAlpha = 0f
        @JvmStatic var cardDraws = 0
        @JvmStatic var reads = 0
        private var programs = 0
        private var program = 0
        private var pass = -1
        private var dim = 0f
        private val names = ArrayList<String>()
        private val programKind = HashMap<Int, Int>()
        private val uniformNames = listOf("uDim", "uPass", "uRadius", "uSize")

        @JvmStatic fun reset() { cardRejected = false; cartRejected = false; queryActive = 0; queryPassed.clear(); queryIds = 0; cornerAlpha = 0f; spotAlpha = 0f; cardDraws = 0; reads = 0; programs = 0; program = 0 }

        @JvmStatic @Implementation fun glGetString(name: Int): String = if (name == GLES30.GL_VERSION) "OpenGL ES 3.2" else "shadow"
        @JvmStatic @Implementation fun glCreateShader(type: Int): Int = 1
        @JvmStatic @Implementation fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = 1 }
        @JvmStatic @Implementation fun glCreateProgram(): Int = ++programs
        @JvmStatic @Implementation fun glGetProgramiv(p: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = if (pname == GLES30.GL_ACTIVE_UNIFORMS) uniformNames.size else 1 }
        @JvmStatic @Implementation fun glGetActiveUniform(p: Int, index: Int, size: IntArray, so: Int, type: IntArray, to: Int): String = uniformNames[index]
        @JvmStatic @Implementation fun glGetUniformLocation(p: Int, name: String): Int = p * 100 + uniformNames.indexOf(name)
        @JvmStatic @Implementation fun glUseProgram(p: Int) { program = p }
        @JvmStatic @Implementation fun glUniform1i(location: Int, x: Int) { if (location % 100 == uniformNames.indexOf("uPass")) pass = x }
        @JvmStatic @Implementation fun glUniform1f(location: Int, x: Float) { if (location % 100 == uniformNames.indexOf("uDim")) dim = x }
        @JvmStatic @Implementation fun glClear(mask: Int) { cornerAlpha = 0f; spotAlpha = 0f }
        /** The full-window effects: pass 0 is the dim, which covers the corner and the spot. */
        @JvmStatic @Implementation fun glDrawArrays(mode: Int, first: Int, count: Int) {
            if (pass == 0) { cornerAlpha = dim + cornerAlpha * (1 - dim); spotAlpha = dim + spotAlpha * (1 - dim); markPassed() }
        }
        /** Programs are made in the order lit (1), card (2), fx (3): program 2 is the card, drawn fully opaque here. */
        @JvmStatic @Implementation fun glDrawElements(mode: Int, count: Int, type: Int, offset: Int) {
            if (program == 2) { cardDraws++; if (!cardRejected) { spotAlpha = 1f; markPassed() } }
            if (program == 1 && !cartRejected) markPassed()
        }
        @JvmStatic @Implementation fun glReadPixels(x: Int, y: Int, w: Int, h: Int, format: Int, type: Int, pixels: Buffer) {
            reads++
            val a = if (x == 2 && y == 2) cornerAlpha else spotAlpha
            (pixels as ByteBuffer).put(3, (a * 255).toInt().toByte())
        }
    }
}

/** The occlusion queries of the renderer's card check, over the same pretend framebuffer. */
@Implements(GLES30::class)
class BreakerShadowGles30Queries {
    companion object {
        @JvmStatic @Implementation fun glGenQueries(n: Int, ids: IntArray, offset: Int) { for (i in 0 until n) ids[offset + i] = ++BreakerShadowGles30.queryIds }
        @JvmStatic @Implementation fun glBeginQuery(target: Int, id: Int) { BreakerShadowGles30.queryActive = id; BreakerShadowGles30.queryPassed[id] = false }
        @JvmStatic @Implementation fun glEndQuery(target: Int) { BreakerShadowGles30.queryActive = 0 }
        @JvmStatic @Implementation fun glGetQueryObjectuiv(id: Int, pname: Int, params: IntArray, offset: Int) {
            params[offset] = if (pname == GLES30.GL_QUERY_RESULT_AVAILABLE) 1 else if (BreakerShadowGles30.queryPassed[id] == true) 1 else 0
        }
    }
}

/**
 * BREAKER launch R2 pass 5 (the two FAILING tests fail on b18bc05).
 *
 * The card pixel check is the safety net for the device bug (only the dim on screen): "a card that is not on the screen for its first
 * 3 opaque frames ends the renderer". For a launch from a tile the card is opaque from t = 0, while the dim is still at 0, so the
 * control corner reads as clear; each of those frames is still counted as one of the 3, and the check is over before the dim has
 * reached the 40/255 it asks for. It never runs.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [BreakerShadowGles30::class, BreakerShadowGles30Queries::class])
class BreakerLaunchR5RendererTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val reports = ArrayList<LaunchRendererStatus>()

    @Before fun setUp() { BreakerShadowGles30.reset(); LaunchGlReport.reset() }

    /** One whole run through the real renderer, a frame every [step] ms. */
    private fun play(run: LaunchRun, step: Double = 16.0) {
        var now = 0.0
        val seq = LaunchSequence()
        val r = LaunchRenderer(LaunchSide.Top, LaunchAssets(app.assets), seq, { now }, { reports += it })
        r.onSurfaceCreated(null, null)
        r.onSurfaceChanged(null, 1920, 1080)
        assertTrue("the shadow GL starts the renderer: $reports", reports.single() is LaunchRendererStatus.Ok)
        assertTrue(seq.begin(run))
        while (now < run.marks.total) { r.onDrawFrame(null); now += step }
    }

    private val unavailable get() = reports.any { it is LaunchRendererStatus.Unavailable || it is LaunchRendererStatus.Rejected }

    private fun tileRun(mode: LaunchMode) = testRun(1, mode)

    private fun playRun() = LaunchRun(
        id = 1, gameKey = "g", title = "Game", params = testParams(tile = null), systemColor = 0xFFE60012.toInt(),
        cardRadiusDp = 18f, card = null, art = null, startedAtMs = 0.0,
    )

    @Test fun `FAILING a card missing from the screen ends the renderer on a launch from a tile (On)`() {
        BreakerShadowGles30.cardRejected = true
        play(tileRun(LaunchMode.On))
        assertTrue("the card was drawn and rejected ${BreakerShadowGles30.cardDraws} times", BreakerShadowGles30.cardDraws >= 3)
        assertTrue("nothing noticed; readback: ${LaunchGlReport.drawCheck}", unavailable)
    }

    @Test fun `FAILING a healthy launch from a tile reads the card back`() {
        play(tileRun(LaunchMode.On))
        assertEquals("the Report's readback line after a normal launch", "ok", LaunchGlReport.drawCheck)
    }

    /** Control: the same harness, a launch from the bottom Play button (the card fades in after the dim): the check does run. */
    @Test fun `control - a card missing from the screen ends the renderer on a launch from Play`() {
        BreakerShadowGles30.cardRejected = true
        play(playRun())
        assertTrue("readback: ${LaunchGlReport.drawCheck}, reads ${BreakerShadowGles30.reads}", unavailable)
    }

    /** Control: a healthy Play launch reads "ok" and keeps the renderer. */
    @Test fun `control - a healthy launch from Play keeps the renderer`() {
        play(playRun())
        assertEquals("ok", LaunchGlReport.drawCheck)
        assertTrue(!unavailable)
    }
}
