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
import android.content.ComponentName
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import app.wiis.emulator.Game
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.Buffer
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * A small software depth test behind the renderer's GL calls: the card's, the slot's and the cartridge's real triangles, drawn with the
 * renderer's own matrices into a half-size depth buffer (LEQUAL), with the lit shader's `discard` below the clip line. An occlusion query
 * says "any samples" exactly when one pixel of its draw passes. [rejectFrom] breaks the driver: from that judged mesh draw of a run on,
 * [rejectCard] / [rejectCart] draws leave nothing.
 */
@Implements(GLES20::class)
class SoftGles20 {
    class Draw(val vao: Int, val vp: FloatArray, val model: FloatArray, val clipY: Float, val depth: Boolean)

    companion object {
        var programs = 0
        var program = 0
        val vp = FloatArray(16)
        val model = FloatArray(16)
        var clipY = 1e9f
        var vao = 0
        var vaos = 0
        var depthOn = false
        var w = 416
        var h = 234
        val vertices = HashMap<Int, FloatArray>()
        val indices = HashMap<Int, IntArray>()
        private val before = ArrayList<Draw>()
        private var zbuf = FloatArray(0)
        private val uniformNames = listOf("uVP", "uModel", "uClipY")
        var rejectCard = false
        var rejectCart = false
        var rejectAfter = 0
        var judged = 0

        fun reset() {
            programs = 0; program = 0; vao = 0; vaos = 0; depthOn = false; vertices.clear(); indices.clear(); before.clear()
            rejectCard = false; rejectCart = false; rejectAfter = 0; judged = 0; SoftGles30.reset()
        }

        @JvmStatic @Implementation fun glGetString(name: Int): String = if (name == GLES30.GL_VERSION) "OpenGL ES 3.2" else "soft"
        @JvmStatic @Implementation fun glCreateShader(type: Int): Int = 1
        @JvmStatic @Implementation fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = 1 }
        @JvmStatic @Implementation fun glCreateProgram(): Int = ++programs
        @JvmStatic @Implementation fun glGetProgramiv(p: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = if (pname == GLES30.GL_ACTIVE_UNIFORMS) uniformNames.size else 1 }
        @JvmStatic @Implementation fun glGetActiveUniform(p: Int, index: Int, size: IntArray, so: Int, type: IntArray, to: Int): String = uniformNames[index]
        @JvmStatic @Implementation fun glGetUniformLocation(p: Int, name: String): Int = p * 100 + uniformNames.indexOf(name)
        @JvmStatic @Implementation fun glUseProgram(p: Int) { program = p }
        @JvmStatic @Implementation fun glUniform1f(location: Int, x: Float) { if (location % 100 == 2) clipY = x }
        @JvmStatic @Implementation fun glUniformMatrix4fv(location: Int, count: Int, transpose: Boolean, value: FloatArray, offset: Int) {
            if (location % 100 == 0) value.copyInto(vp, 0, offset, offset + 16) else value.copyInto(model, 0, offset, offset + 16)
        }
        @JvmStatic @Implementation fun glBufferData(target: Int, size: Int, data: Buffer, usage: Int) {
            if (target == GLES20.GL_ARRAY_BUFFER && data is FloatBuffer && size % 36 == 0) vertices[vao] = FloatArray(size / 4) { data.get(it) }
            if (target == GLES20.GL_ELEMENT_ARRAY_BUFFER && data is IntBuffer) indices[vao] = IntArray(size / 4) { data.get(it) }
        }
        @JvmStatic @Implementation fun glViewport(x: Int, y: Int, width: Int, height: Int) { w = maxOf(1, width / 4); h = maxOf(1, height / 4) }
        @JvmStatic @Implementation fun glEnable(cap: Int) { if (cap == GLES20.GL_DEPTH_TEST) depthOn = true }
        @JvmStatic @Implementation fun glDisable(cap: Int) { if (cap == GLES20.GL_DEPTH_TEST) depthOn = false }
        @JvmStatic @Implementation fun glClear(mask: Int) { before.clear(); SoftGles30.frame++ }
        @JvmStatic @Implementation fun glDrawArrays(mode: Int, first: Int, count: Int) { SoftGles30.passed() }

        @JvmStatic @Implementation fun glDrawElements(mode: Int, count: Int, type: Int, offset: Int) {
            val draw = Draw(vao, vp.clone(), model.clone(), if (program == 1) clipY else Float.MAX_VALUE, depthOn)
            if (SoftGles30.active != 0) {
                judged++
                val broken = judged > rejectAfter && (if (program == 2) rejectCard else rejectCart)
                if (!broken && visible(draw)) SoftGles30.passed()
            }
            before += draw
        }

        private fun visible(d: Draw): Boolean {
            if (zbuf.size != w * h) zbuf = FloatArray(w * h)
            zbuf.fill(1f)
            for (b in before) if (b.depth) raster(b, true)
            return raster(d, false)
        }

        /** Draws [d] into the depth buffer ([write]), or says whether any of its pixels passes it. */
        private fun raster(d: Draw, write: Boolean): Boolean {
            val v = vertices.getValue(d.vao); val ix = indices.getValue(d.vao)
            val n = v.size / 9
            val sx = FloatArray(n); val sy = FloatArray(n); val sz = FloatArray(n); val iw = FloatArray(n); val wy = FloatArray(n)
            val m = d.model; val p = d.vp
            for (i in 0 until n) {
                val x = v[i * 9]; val y = v[i * 9 + 1]; val z = v[i * 9 + 2]
                val ax = m[0] * x + m[4] * y + m[8] * z + m[12]
                val ay = m[1] * x + m[5] * y + m[9] * z + m[13]
                val az = m[2] * x + m[6] * y + m[10] * z + m[14]
                val cw = p[3] * ax + p[7] * ay + p[11] * az + p[15]
                iw[i] = 1f / cw
                sx[i] = ((p[0] * ax + p[4] * ay + p[8] * az + p[12]) / cw + 1f) / 2f * w
                sy[i] = ((p[1] * ax + p[5] * ay + p[9] * az + p[13]) / cw + 1f) / 2f * h
                sz[i] = (p[2] * ax + p[6] * ay + p[10] * az + p[14]) / cw
                wy[i] = ay * iw[i]
            }
            var t = 0
            while (t < ix.size) {
                val a = ix[t]; val b = ix[t + 1]; val c = ix[t + 2]
                t += 3
                val area = (sx[b] - sx[a]) * (sy[c] - sy[a]) - (sx[c] - sx[a]) * (sy[b] - sy[a])
                if (area == 0f || !area.isFinite()) continue
                val x0 = maxOf(0, minOf(sx[a], sx[b], sx[c]).toInt()); val x1 = minOf(w - 1, maxOf(sx[a], sx[b], sx[c]).toInt())
                val y0 = maxOf(0, minOf(sy[a], sy[b], sy[c]).toInt()); val y1 = minOf(h - 1, maxOf(sy[a], sy[b], sy[c]).toInt())
                for (py in y0..y1) for (px in x0..x1) {
                    val cx = px + 0.5f; val cy = py + 0.5f
                    val l0 = ((sx[b] - cx) * (sy[c] - cy) - (sx[c] - cx) * (sy[b] - cy)) / area
                    val l1 = ((sx[c] - cx) * (sy[a] - cy) - (sx[a] - cx) * (sy[c] - cy)) / area
                    val l2 = 1f - l0 - l1
                    if (l0 < 0f || l1 < 0f || l2 < 0f) continue
                    val z = l0 * sz[a] + l1 * sz[b] + l2 * sz[c]
                    if (z < -1f || z > 1f) continue
                    if (d.clipY < 1e8f) {
                        val y = (l0 * wy[a] + l1 * wy[b] + l2 * wy[c]) / (l0 * iw[a] + l1 * iw[b] + l2 * iw[c])
                        if (y > d.clipY) continue
                    }
                    val at = py * w + px
                    if (z <= zbuf[at]) { if (write) zbuf[at] = z else return true }
                }
            }
            return false
        }
    }
}

@Implements(GLES30::class)
class SoftGles30 {
    companion object {
        var active = 0
        var lag = 0
        var frame = 0
        private var ids = 0
        private val begun = HashMap<Int, Int>()
        private val results = HashMap<Int, Boolean>()

        fun reset() { active = 0; ids = 0; results.clear(); begun.clear() }
        fun passed() { if (active != 0) results[active] = true }

        @JvmStatic @Implementation fun glGenQueries(n: Int, out: IntArray, offset: Int) { for (i in 0 until n) out[offset + i] = ++ids }
        @JvmStatic @Implementation fun glBeginQuery(target: Int, id: Int) { active = id; results[id] = false; begun[id] = frame }
        @JvmStatic @Implementation fun glEndQuery(target: Int) { active = 0 }
        @JvmStatic @Implementation fun glGetQueryObjectuiv(id: Int, pname: Int, params: IntArray, offset: Int) {
            params[offset] = if (pname == GLES30.GL_QUERY_RESULT_AVAILABLE) (if (frame - (begun[id] ?: 0) > lag) 1 else 0) else if (results[id] == true) 1 else 0
        }
        @JvmStatic @Implementation fun glGenVertexArrays(n: Int, out: IntArray, offset: Int) { for (i in 0 until n) out[offset + i] = ++SoftGles20.vaos }
        @JvmStatic @Implementation fun glBindVertexArray(array: Int) { SoftGles20.vao = array }
    }
}

/**
 * BREAKER launch R2 pass 7 (the FAILING tests fail on 1f787b9; the rest are controls that pass).
 *
 * 1. "A second verdict in a row switches the renderer off" does not hold when anything passes a query earlier in the same launch (the card,
 *    when only the cartridge is broken): the pass resets the count just before the verdict, so every launch is a "first" one, for ever.
 * 2. In Short mode, a driver that rejects every mesh is given no verdict at all from many tiles once query results lag by a frame or more:
 *    the cartridge is judged only for a few frames between the card's end and the clip line, too few for three answers.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [SoftGles20::class, SoftGles30::class])
class BreakerLaunchR7Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }

    @Before fun setUp() { SoftGles20.reset(); SoftGles30.lag = 0; LaunchGlReport.reset() }

    private val tiles = linkedMapOf<String, TileRect?>(
        "196" to TileRect(100.0, 120.0, 196.0, 196.0), "hero" to TileRect(20.0, 60.0, 376.0, 219.0), "pinned" to TileRect(100.0, 300.0, 92.0, 92.0),
        "bottom middle" to TileRect(370.0, 372.0, 92.0, 92.0), "bottom corner" to TileRect(0.0, 376.0, 92.0, 92.0), "top corner" to TileRect(741.0, 0.0, 92.0, 92.0),
        "tiny" to TileRect(400.0, 200.0, 24.0, 24.0), "Play" to null,
    )

    /** One renderer that lives across launches, as a window's does. */
    private inner class Window(val side: LaunchSide) {
        val reports = ArrayList<LaunchRendererStatus>()
        val seq = LaunchSequence()
        var now = 0.0
        var origin = 0.0
        private var id = 0L
        val verdictAt = ArrayList<Int>()
        val renderer = LaunchRenderer(side, assets, seq, { now }, { reports += it }).also {
            it.onSurfaceCreated(null, null)
            if (side == LaunchSide.Top) it.onSurfaceChanged(null, 1920, 1080) else it.onSurfaceChanged(null, 1080, 1240)
        }
        val verdicts get() = reports.filter { it is LaunchRendererStatus.Rejected || it is LaunchRendererStatus.Unavailable }

        /** A whole launch; [at] ms in, [then] acts on the sequence (B, a failed start). The run ends as the director ends it after a verdict. */
        fun launch(mode: LaunchMode, family: LaunchFamily, tile: TileRect?, two: Boolean, hz: Int, at: Double = Double.NaN, then: (LaunchSequence, Double) -> Unit = { _, _ -> }) {
            SoftGles20.judged = 0
            val had = verdicts.size
            val run = LaunchRun(
                id = ++id, gameKey = "g", title = "Game", params = testParams(mode, family, single = !two, tile = tile), systemColor = 0xFFE60012.toInt(),
                cardRadiusDp = 18f, card = null, art = null, startedAtMs = now, needsBottom = two,
            )
            assertTrue(seq.begin(run))
            if (two) seq.frameDrawn(if (side == LaunchSide.Top) LaunchSide.Bottom else LaunchSide.Top, run.id, now)
            origin = now
            var acted = false
            while (now - origin < run.marks.total * 1.5) {
                if (!at.isNaN() && !acted && now - origin >= at) { then(seq, now); acted = true }
                renderer.onDrawFrame(null)
                if (verdicts.size > had) { verdictAt += (now - origin).toInt(); break }
                now += 1000.0 / hz
                seq.finishReverse(now, 0.0)
                if (seq.current?.phase == LaunchPhase.Releasing) break
                if (seq.current?.let { it.phase == LaunchPhase.Playing && it.timeAt(now) >= it.marks.total } == true) break
            }
            seq.end()
            renderer.onDrawFrame(null)
        }
    }

    // ---- can a healthy launch still be dropped? (controls) ------------------------------------------------

    @Test fun `control - no healthy launch is ever given a verdict, any shape, tile, window, rate or lag`() {
        val bad = ArrayList<String>()
        for (hz in listOf(60, 120)) for (lag in listOf(0, 1, 3)) for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for ((name, tile) in tiles) {
            for ((two, side) in listOf(false to LaunchSide.Top, true to LaunchSide.Top, true to LaunchSide.Bottom)) {
                SoftGles20.reset(); SoftGles30.lag = lag
                val w = Window(side)
                w.launch(mode, family, tile, two, hz)
                if (w.verdicts.isNotEmpty()) bad += "$hz Hz lag $lag $mode $family $name two=$two $side ${w.verdicts.first()}"
            }
        }
        assertEquals("healthy launches given a verdict (${bad.size}): ${bad.take(8)}", 0, bad.size)
    }

    @Test fun `control - B and a failed start at any moment never give a healthy launch a verdict`() {
        val bad = ArrayList<String>()
        for (hz in listOf(60, 120)) for (mode in LaunchMode.entries) for (family in listOf(LaunchFamily.Cart, LaunchFamily.HandheldWide, LaunchFamily.Disc)) for (two in listOf(false, true)) {
            for (at in listOf(20.0, 100.0, 300.0, 430.0, 450.0, 550.0, 700.0, 830.0, 850.0, 1000.0, 1200.0, 1500.0)) for (failure in listOf(false, true)) {
                SoftGles20.reset()
                val w = Window(LaunchSide.Top)
                w.launch(mode, family, tiles["196"], two, hz, at) { s, t -> if (failure) s.fail(t, 1.5, 200.0) else s.cancel(t, 1.5) }
                if (w.verdicts.isNotEmpty()) bad += "$hz Hz $mode $family two=$two ${if (failure) "failure" else "B"} at $at ${w.verdicts.first()}"
            }
        }
        assertEquals("(${bad.size}): ${bad.take(8)}", 0, bad.size)
    }

    // ---- the depth bug: every mesh rejected ---------------------------------------------------------------

    /** Every launch shape on which a driver that rejects every mesh is given no verdict at all. */
    private fun unseen(mode: LaunchMode): List<String> {
        val missed = ArrayList<String>()
        for (hz in listOf(60, 120)) for (lag in 0..3) for (family in LaunchFamily.entries) for ((name, tile) in tiles) for (two in listOf(false, true)) {
            var caught = false
            for (side in if (two) listOf(LaunchSide.Top, LaunchSide.Bottom) else listOf(LaunchSide.Top)) {
                SoftGles20.reset(); SoftGles30.lag = lag; SoftGles20.rejectCard = true; SoftGles20.rejectCart = true
                val w = Window(side)
                w.launch(mode, family, tile, two, hz)
                if (w.verdicts.isNotEmpty()) { caught = true; break }
            }
            if (!caught) missed += "$hz Hz lag $lag $family $name two=$two"
        }
        return missed
    }

    @Test fun `control - the depth bug is seen on the first launch in On mode, at 60 and 120 Hz with lag`() {
        val missed = unseen(LaunchMode.On)
        assertEquals("(${missed.size}): ${missed.take(8)}", 0, missed.size)
    }

    @Test fun `FAILING the depth bug is seen on the first launch in Short mode, at 60 and 120 Hz with lag`() {
        val missed = unseen(LaunchMode.Short)
        println("MISSED ${missed.size}\n" + missed.joinToString("\n"))
        assertEquals("depth bug not seen (${missed.size}): ${missed.filter { "lag 1" in it }.take(6)}", 0, missed.size)
    }

    // ---- is the count reset only when it should be? -------------------------------------------------------

    @Test fun `control - a card that never draws switches the renderer off on the second launch`() {
        SoftGles20.rejectCard = true; SoftGles20.rejectCart = true
        val w = Window(LaunchSide.Top)
        repeat(2) { w.launch(LaunchMode.On, LaunchFamily.Cart, tiles["196"], two = true, hz = 60) }
        assertTrue("${w.verdicts}", w.verdicts.last() is LaunchRendererStatus.Unavailable)
    }

    @Test fun `FAILING Short mode, a cartridge that never draws switches the renderer off by the second launch`() {
        SoftGles20.rejectCart = true
        val w = Window(LaunchSide.Top)
        repeat(4) { w.launch(LaunchMode.Short, LaunchFamily.Cart, tiles["196"], two = false, hz = 120) }
        assertTrue("${w.verdicts}", w.verdicts.any { it is LaunchRendererStatus.Unavailable })
    }

    @Test fun `FAILING a cartridge that never draws switches the renderer off by the second launch`() {
        // The lit program or its meshes are broken; the card (its own program) is fine.
        SoftGles20.rejectCart = true
        val w = Window(LaunchSide.Top)
        repeat(4) { w.launch(LaunchMode.On, LaunchFamily.Cart, tiles["196"], two = true, hz = 60) }
        assertTrue("4 launches in a row were dropped part-way (at ${w.verdictAt} ms) and the renderer is still on: ${w.verdicts}", w.verdicts.any { it is LaunchRendererStatus.Unavailable })
    }

    @Test fun `FAILING draws that pass once in each launch and then stop switch the renderer off by the second launch`() {
        // A fault that lets each launch's first judged draws through (one good frame is enough to reset the count).
        SoftGles20.rejectCard = true; SoftGles20.rejectCart = true; SoftGles20.rejectAfter = 2
        val w = Window(LaunchSide.Top)
        repeat(4) { w.launch(LaunchMode.On, LaunchFamily.Cart, tiles["196"], two = true, hz = 60) }
        assertTrue("4 launches in a row were dropped part-way and the renderer is still on: ${w.verdicts}", w.verdicts.any { it is LaunchRendererStatus.Unavailable })
    }
}

/** Controls: what the view model does with a verdict that arrives at each moment of a run, and with the status it leaves behind. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerLaunchR7HomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph get() = app.graph
    private var vm: HomeViewModel? = null
    private lateinit var saved: () -> Double

    private fun game(n: Int): Game {
        val ext = graph.registry.system("gba")!!.extensions.first()
        return Game(
            "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FGame$n.$ext",
            "com.android.externalstorage.documents", "primary:roms/gba/Game$n.$ext", "Game $n", "Game$n.$ext", "gba", 1,
        )
    }

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end(); graph.artLibretro = false
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(ComponentName(t.`package`, t.activity))
        graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true)
        vm = HomeViewModel(graph).also { v -> v.viewModelScope.launch { v.state.collect { } } }
        advance(50)
    }

    @After fun tearDown() {
        LaunchTime.source = saved; graph.shared.launch.end(); graph.shared.setStage(LaunchSide.Top, false); vm?.viewModelScope?.cancel()
    }

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, 8L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)); left -= step
            graph.shared.launch.current?.let { if (it.phase == LaunchPhase.Preroll && it.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, it.id, LaunchTime.now()) }
        }
    }

    private fun settle(ms: Long) { repeat((ms / 40).toInt()) { settleIo(); advance(40) } }
    private fun starts(): Int { var n = 0; while (shadowOf(app).nextStartedActivity != null) n++; return n }
    private fun verdict() = graph.shared.setLaunchRenderer(LaunchRendererStatus.Rejected("Cartridge not on the screen", 1))

    @Test fun `control - a verdict mid-run starts the game once, and the status left behind does not block the next animation`() {
        vm!!.launchGame(game(1)); advance(400); settleIo(); advance(500)
        verdict(); settle(1200)
        assertEquals(1, starts()); assertNull(graph.shared.launch.current)
        vm!!.onReturnedHome(); advance(50)
        vm!!.launchGame(game(2)); advance(50)
        assertNotNull("the next launch animates", graph.shared.launch.current)
    }

    @Test fun `control - a verdict while B is turning the run back starts nothing`() {
        vm!!.launchGame(game(1)); advance(400); settleIo(); advance(300)
        assertTrue(vm!!.cancelLaunch()); advance(16)
        verdict(); settle(3000)
        assertEquals(0, starts()); assertNull(graph.shared.launch.current); assertNull(vm!!.state.value.launching)
    }

    @Test fun `control - a verdict after the click starts the game exactly once`() {
        vm!!.launchGame(game(1))
        var waited = 0
        while (graph.shared.launch.current?.seated != true && waited < 4000) { settleIo(); advance(16); waited += 16 }
        assertTrue(graph.shared.launch.current?.seated == true)
        verdict(); settle(3000)
        assertEquals(1, starts()); assertNull(graph.shared.launch.current)
    }
}
