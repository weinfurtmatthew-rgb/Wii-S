package app.wiis.launcher.launch

import android.opengl.GLES20
import android.opengl.GLES30
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.TileRect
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
import java.nio.FloatBuffer

/**
 * A HEALTHY driver: it answers each occlusion query from the renderer's own matrices and mesh vertices, with the depth test as GL does it
 * (LEQUAL against what the card wrote). It says "no samples" only when every vertex of the judged mesh is inside the card's quad on screen
 * and farther than it, so that no fragment of the mesh can pass. In every other case it says "drawn".
 */
@Implements(GLES20::class)
class HealthyGles20 {
    companion object {
        var programs = 0
        var program = 0
        val vp = FloatArray(16)
        val model = FloatArray(16)
        /** The card's four corners on screen (ndc x, y, depth), once it has written depth this frame. */
        var cardQuad: Array<DoubleArray>? = null
        var vao = 0
        var vaos = 0
        var depthOn = false
        val meshes = HashMap<Int, FloatArray>()
        private val uniformNames = listOf("uVP", "uModel")

        fun reset() { programs = 0; program = 0; cardQuad = null; vao = 0; vaos = 0; depthOn = false; meshes.clear(); HealthyGles30.reset() }

        @JvmStatic @Implementation fun glGetString(name: Int): String = if (name == GLES30.GL_VERSION) "OpenGL ES 3.2" else "healthy"
        @JvmStatic @Implementation fun glCreateShader(type: Int): Int = 1
        @JvmStatic @Implementation fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = 1 }
        @JvmStatic @Implementation fun glCreateProgram(): Int = ++programs
        @JvmStatic @Implementation fun glGetProgramiv(p: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = if (pname == GLES30.GL_ACTIVE_UNIFORMS) uniformNames.size else 1 }
        @JvmStatic @Implementation fun glGetActiveUniform(p: Int, index: Int, size: IntArray, so: Int, type: IntArray, to: Int): String = uniformNames[index]
        @JvmStatic @Implementation fun glGetUniformLocation(p: Int, name: String): Int = p * 100 + uniformNames.indexOf(name)
        @JvmStatic @Implementation fun glUseProgram(p: Int) { program = p }
        @JvmStatic @Implementation fun glUniformMatrix4fv(location: Int, count: Int, transpose: Boolean, value: FloatArray, offset: Int) {
            if (location % 100 == 0) value.copyInto(vp, 0, offset, offset + 16) else value.copyInto(model, 0, offset, offset + 16)
        }
        @JvmStatic @Implementation fun glBufferData(target: Int, size: Int, data: Buffer, usage: Int) {
            if (target == GLES20.GL_ARRAY_BUFFER && data is FloatBuffer && size % 36 == 0) meshes[vao] = FloatArray(size / 4) { data.get(it) }
        }
        @JvmStatic @Implementation fun glEnable(cap: Int) { if (cap == GLES20.GL_DEPTH_TEST) depthOn = true }
        @JvmStatic @Implementation fun glDisable(cap: Int) { if (cap == GLES20.GL_DEPTH_TEST) depthOn = false }
        @JvmStatic @Implementation fun glClear(mask: Int) { cardQuad = null; HealthyGles30.frame++ }
        @JvmStatic @Implementation fun glDrawArrays(mode: Int, first: Int, count: Int) { HealthyGles30.passed() }

        private fun project(x: Double, y: Double, z: Double): DoubleArray {
            val m = model
            val wx = m[0] * x + m[4] * y + m[8] * z + m[12]
            val wy = m[1] * x + m[5] * y + m[9] * z + m[13]
            val wz = m[2] * x + m[6] * y + m[10] * z + m[14]
            val v = vp
            val w = v[3] * wx + v[7] * wy + v[11] * wz + v[15]
            return doubleArrayOf((v[0] * wx + v[4] * wy + v[8] * wz + v[12]) / w, (v[1] * wx + v[5] * wy + v[9] * wz + v[13]) / w, (v[2] * wx + v[6] * wy + v[10] * wz + v[14]) / w)
        }

        /** Whether [p] is inside the card's quad on screen and behind it (so the depth test rejects it). */
        private fun hiddenByCard(p: DoubleArray, q: Array<DoubleArray>): Boolean {
            var sign = 0.0
            for (i in 0 until 4) {
                val a = q[i]; val b = q[(i + 1) % 4]
                val cross = (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])
                if (sign == 0.0) sign = cross else if (cross * sign < 0) return false
            }
            // The card is flat, so its depth is a plane over the screen: through three of its corners.
            val a = q[0]; val b = q[1]; val c = q[2]
            val det = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1])
            val l1 = ((p[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (p[1] - a[1])) / det
            val l2 = ((b[0] - a[0]) * (p[1] - a[1]) - (p[0] - a[0]) * (b[1] - a[1])) / det
            return p[2] > a[2] + l1 * (b[2] - a[2]) + l2 * (c[2] - a[2])
        }

        @JvmStatic @Implementation fun glDrawElements(mode: Int, count: Int, type: Int, offset: Int) {
            if (program == 2) {
                if (depthOn) cardQuad = arrayOf(project(-0.5, -0.5, 0.0), project(0.5, -0.5, 0.0), project(0.5, 0.5, 0.0), project(-0.5, 0.5, 0.0))
                HealthyGles30.passed()
                return
            }
            if (HealthyGles30.active == 0) return
            val q = cardQuad
            val d = meshes.getValue(vao)
            val visible = q == null || (0 until d.size / 9).any { !hiddenByCard(project(d[it * 9].toDouble(), d[it * 9 + 1].toDouble(), d[it * 9 + 2].toDouble()), q) }
            if (visible) HealthyGles30.passed()
        }
    }
}

@Implements(GLES30::class)
class HealthyGles30 {
    companion object {
        var active = 0
        /** How many frames a result takes to become available, and the frame each query was begun in. */
        var lag = 0
        var frame = 0
        private val begun = HashMap<Int, Int>()
        private var ids = 0
        private val results = HashMap<Int, Boolean>()
        /** Query batches that came back with no samples, by query id (2 is the card's, 3 the cartridge's). */
        val empty = HashMap<Int, Int>()

        fun reset() { active = 0; ids = 0; results.clear(); empty.clear() }
        fun passed() { if (active != 0) results[active] = true }

        @JvmStatic @Implementation fun glGenQueries(n: Int, out: IntArray, offset: Int) { for (i in 0 until n) out[offset + i] = ++ids }
        @JvmStatic @Implementation fun glBeginQuery(target: Int, id: Int) { active = id; results[id] = false; begun[id] = frame }
        @JvmStatic @Implementation fun glEndQuery(target: Int) { if (results[active] == false) empty[active] = (empty[active] ?: 0) + 1; active = 0 }
        @JvmStatic @Implementation fun glGetQueryObjectuiv(id: Int, pname: Int, params: IntArray, offset: Int) {
            params[offset] = if (pname == GLES30.GL_QUERY_RESULT_AVAILABLE) (if (frame - (begun[id] ?: 0) > lag) 1 else 0) else if (results[id] == true) 1 else 0
        }
        @JvmStatic @Implementation fun glGenVertexArrays(n: Int, out: IntArray, offset: Int) { for (i in 0 until n) out[offset + i] = ++HealthyGles20.vaos }
        @JvmStatic @Implementation fun glBindVertexArray(array: Int) { HealthyGles20.vao = array }
    }
}

/**
 * BREAKER launch R2 pass 6 (the FAILING tests fail on 9633013).
 *
 * At the start of the unbox the cartridge is directly behind the card ("The cartridge, already behind the card, slides out of the card's
 * bottom edge"), the card has written depth, and so a perfectly working driver gives the cartridge's occlusion query no samples. Three such
 * frames in a row are read as "Cartridge not on the screen": the renderer is marked unavailable for the whole process.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [HealthyGles20::class, HealthyGles30::class])
class BreakerLaunchR6OcclusionTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    @Before fun setUp() { HealthyGles20.reset(); LaunchGlReport.reset() }

    private fun run(mode: LaunchMode, family: LaunchFamily, tile: TileRect?, twoScreens: Boolean = false) = LaunchRun(
        id = 1, gameKey = "g", title = "Game", params = testParams(mode, family, single = !twoScreens, tile = tile), systemColor = 0xFFE60012.toInt(),
        cardRadiusDp = 18f, card = null, art = null, startedAtMs = 0.0, needsBottom = twoScreens,
    )

    /** One whole launch at [hz]: null when the renderer was kept, else why it was dropped. */
    private fun play(run: LaunchRun, hz: Int, side: LaunchSide = LaunchSide.Top, cancelAt: Double? = null): String? {
        HealthyGles20.reset(); LaunchGlReport.reset()
        val reports = ArrayList<LaunchRendererStatus>()
        var now = 0.0
        val seq = LaunchSequence()
        val r = LaunchRenderer(side, LaunchAssets(app.assets), seq, { now }, { reports += it })
        r.onSurfaceCreated(null, null)
        if (side == LaunchSide.Top) r.onSurfaceChanged(null, 1920, 1080) else r.onSurfaceChanged(null, 1080, 1240)
        assertTrue("$reports", reports.single() is LaunchRendererStatus.Ok)
        assertTrue(seq.begin(run))
        if (run.needsBottom) seq.frameDrawn(if (side == LaunchSide.Top) LaunchSide.Bottom else LaunchSide.Top, run.id, 0.0)
        var cancelled = false
        while (now < run.marks.total) {
            // B: the director turns the clock back at 1.5x; the run goes once it is back at the tile.
            if (cancelAt != null && !cancelled && now >= cancelAt) { assertTrue("B is taken at $now", seq.cancel(now, run.params.tokens.reverseSpeed.toDouble())); cancelled = true }
            r.onDrawFrame(null); now += 1000.0 / hz
            if (cancelled) seq.finishReverse(now, 0.0)
            if (seq.current?.phase == LaunchPhase.Releasing) break
        }
        val bad = reports.filterIsInstance<LaunchRendererStatus.Unavailable>().firstOrNull() ?: return null
        return "${bad.reason} (${HealthyGles30.empty[3]} cartridge queries empty; ${LaunchGlReport.lines().lines().filter { "query" in it }.joinToString { it.trim() }})"
    }

    private val tile = TileRect(100.0, 120.0, 196.0, 196.0)

    @Test fun `FAILING a healthy 120 Hz launch from a tile keeps the renderer`() {
        assertEquals(null, play(run(LaunchMode.On, LaunchFamily.Cart, tile), 120))
    }

    @Test fun `FAILING a healthy 120 Hz launch from the Play button keeps the renderer`() {
        assertEquals(null, play(run(LaunchMode.On, LaunchFamily.Cart, null), 120))
    }

    /** Every shape and tile, at the Thor's two refresh rates. Lists each healthy launch that was dropped. */
    @Test fun `FAILING no healthy launch of any shape is sent the plain way`() {
        val dropped = ArrayList<String>()
        val tiles = mapOf("tile 196" to tile, "tile 120" to TileRect(60.0, 200.0, 120.0, 120.0), "hero 380x214" to TileRect(40.0, 110.0, 380.0, 214.0), "cover 150x210" to TileRect(300.0, 120.0, 150.0, 210.0), "Play" to null)
        for (hz in listOf(60, 120)) for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for ((name, t) in tiles) {
            val why = play(run(mode, family, t), hz)
            if (why != null) dropped += "$hz Hz $mode $family $name: ${why.substringBefore(';')}"
        }
        println("DROPPED ${dropped.size}\n" + dropped.joinToString("\n"))
        assertEquals("healthy launches sent the plain way (${dropped.size}): ${dropped.take(6)}", 0, dropped.size)
    }

    /** The Thor's own world (two screens, the top window), with query results that arrive 0 to 3 frames late. */
    @Test fun `FAILING the Thor's two-screen world keeps the renderer whatever the result lag`() {
        val dropped = ArrayList<String>()
        val tiles = mapOf("tile 196" to tile, "tile 120" to TileRect(60.0, 200.0, 120.0, 120.0), "hero 380x214" to TileRect(40.0, 110.0, 380.0, 214.0), "cover 150x210" to TileRect(300.0, 120.0, 150.0, 210.0), "Play" to null)
        for (hz in listOf(60, 120)) for (lag in 0..3) for (family in LaunchFamily.entries) for ((name, t) in tiles) {
            HealthyGles30.lag = lag
            if (play(run(LaunchMode.On, family, t, twoScreens = true), hz) != null) dropped += "$hz Hz lag $lag $family $name"
        }
        HealthyGles30.lag = 0
        println("LAGGED ${dropped.size}\n" + dropped.joinToString("\n"))
        assertEquals("healthy two-screen launches sent the plain way (${dropped.size}): $dropped", 0, dropped.size)
    }

    /** Control: the bottom window of the two-screen world (no card there) is never wrongly dropped. */
    @Test fun `control - the bottom window is never sent the plain way`() {
        val dropped = ArrayList<String>()
        for (hz in listOf(60, 120)) for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) {
            if (play(run(mode, family, tile, twoScreens = true), hz, LaunchSide.Bottom) != null) dropped += "$hz Hz $mode $family"
        }
        assertEquals(emptyList<String>(), dropped)
    }

    /** B during the unbox in the Thor's own two-screen world: the cartridge goes back behind the card. */
    @Test fun `FAILING B during the unbox never costs the renderer (two screens)`() {
        val dropped = ArrayList<String>()
        for (hz in listOf(60, 120)) for (lag in 0..2) for (at in listOf(430.0, 450.0, 470.0, 500.0, 600.0, 700.0, 900.0, 1200.0)) {
            HealthyGles30.lag = lag
            if (play(run(LaunchMode.On, LaunchFamily.Cart, tile, twoScreens = true), hz, cancelAt = at) != null) dropped += "$hz Hz lag $lag B at ${at.toInt()} ms"
        }
        HealthyGles30.lag = 0
        println("CANCEL ${dropped.size}\n" + dropped.joinToString("\n"))
        assertEquals("healthy cancels that lost the renderer (${dropped.size}): $dropped", 0, dropped.size)
    }

    /** Control: the same harness on the Short timeline (no unbox) keeps the renderer. */
    @Test fun `control - a healthy Short launch keeps the renderer`() {
        assertEquals(null, play(run(LaunchMode.Short, LaunchFamily.Cart, tile), 120))
        assertEquals("ok", LaunchGlReport.drawCheck)
    }
}
