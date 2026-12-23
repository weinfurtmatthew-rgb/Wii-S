package app.wiis.launcher.launch

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.TileRect
import app.wiis.launcher.WiisApplication
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * Tester round 10: small tiles at many places around the slot, one screen (the slot is then on the top screen, under or beside the card).
 * A healthy driver must get no verdict and no empty judged draw, however the run is turned back; a broken one must be given a verdict on its
 * first launch from the same tiles. The stand-in GL draws the real slot, card and cartridge triangles into a quarter-size depth buffer.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [SoftGles20::class, SoftGles30::class])
class LaunchR10AroundSlotTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }

    @Before fun setUp() { SoftGles20.reset(); SoftGles30.lag = 0; LaunchGlReport.reset() }

    /** Tile centres across and above the slot (middle x 416), at two small sizes and the Board's. All stay on the 833 x 468 screen. */
    private val tiles: List<Pair<String, TileRect>> = buildList {
        for ((w, h) in listOf(92.0 to 92.0, 48.0 to 48.0)) for (cx in listOf(334.0, 392.0, 417.0, 442.0, 500.0)) for (cy in listOf(320.0, 350.0, 372.0, 396.0, 418.0)) {
            add("${w.toInt()} at ${cx.toInt()},${cy.toInt()}" to TileRect(cx - w / 2, minOf(cy - h / 2, 468.0 - h), w, h))
        }
        for (cx in listOf(350.0, 416.0, 482.0)) add("board at ${cx.toInt()}" to TileRect(cx - 57, 357.0, 114.0, 93.0))
    }

    private enum class Broken(val card: Boolean, val cart: Boolean) { Nothing(false, false), EveryMesh(true, true), CardOnly(true, false), CartOnly(false, true) }

    private inner class Window(lag: Int) {
        val seq = LaunchSequence()
        var now = 0.0
        private var id = 0L
        var verdict: LaunchRendererStatus? = null
        val renderer: LaunchRenderer
        val empty = ArrayList<String>()

        init {
            SoftGles20.programs = 0
            renderer = LaunchRenderer(LaunchSide.Top, assets, seq, { now }, { s -> if (s is LaunchRendererStatus.Rejected || s is LaunchRendererStatus.Unavailable) verdict = s })
            renderer.onSurfaceCreated(null, null); renderer.onSurfaceChanged(null, 1920, 1080)
            SoftGles30.lag = lag
        }

        fun launch(mode: LaunchMode, family: LaunchFamily, tile: TileRect, hz: Int, bAt: Double = Double.NaN, failAt: Double = Double.NaN, what: String = "") {
            val run = LaunchRun(
                id = ++id, gameKey = "g", title = "Game", params = testParams(mode, family, single = true, tile = tile), systemColor = 0xFFE60012.toInt(),
                cardRadiusDp = 18f, card = null, art = null, startedAtMs = now, needsBottom = false,
            )
            verdict = null
            check(seq.begin(run))
            val start = now
            var done = false
            while (now - start < run.marks.total + 400) {
                val speed = run.params.tokens.reverseSpeed.toDouble()
                if (!done && now - start >= bAt) { done = true; seq.cancel(now, speed) }
                if (!done && now - start >= failAt) { done = true; seq.fail(now, speed, 200.0) }
                renderer.onDrawFrame(null)
                val lines = if (what.isEmpty()) "" else LaunchGlReport.lines()
                if ("query: NOT drawn" in lines) { empty += "$what: " + (if ("card query: NOT drawn" in lines) "card" else "cartridge"); LaunchGlReport.newRun(LaunchSide.Top) }
                if (verdict != null) break
                val r = seq.current ?: break
                val clock = r.clock
                if (r.phase == LaunchPhase.Playing && clock != null && !r.seated && clock.timeAt(now) >= r.marks.click) seq.commitSeat()
                now += 1000.0 / hz
                if (seq.finishReverse(now, 0.0)) break
                if (seq.current?.phase == LaunchPhase.Releasing) break
            }
            seq.end()
            renderer.onDrawFrame(null)
            now += 500.0
        }
    }

    // ---- healthy --------------------------------------------------------------------------------------------

    private fun healthy(mode: LaunchMode) {
        val bad = ArrayList<String>(); var n = 0
        for (hz in listOf(60, 120)) for (lag in 0..3) {
            SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
            val w = Window(lag)
            val r = Random(hz * 10 + lag + mode.ordinal)
            val m = testParams(mode).marks
            for (family in LaunchFamily.entries) for ((name, tile) in tiles) {
                val what = "$mode $family $name $hz Hz lag $lag"
                // Plain, B at any time before the click, a start refused while the card flies, and a start failing after the click.
                val b = r.nextInt(m.click.toInt() - 1).toDouble()
                val early = r.nextInt(130).toDouble()
                val late = m.click + 1 + r.nextInt((m.total - m.click - 1).toInt())
                val ends = listOf(Triple("plain", Double.NaN, Double.NaN), Triple("B at $b", b, Double.NaN), Triple("refused at $early", Double.NaN, early), Triple("fails at $late", Double.NaN, late.toDouble()))
                for ((end, bAt, failAt) in listOf(ends[(lag + if (hz == 60) 0 else 2) % 4])) {
                    n++
                    w.launch(mode, family, tile, hz, bAt, failAt, "$what $end")
                    w.verdict?.let { bad += "$what $end: $it" }
                }
            }
            bad += w.empty
        }
        println("R10 healthy $mode: $n launches over ${tiles.size} tiles, bad ${bad.size}: ${bad.take(12)}")
        assertEquals("(${bad.size}): ${bad.take(8)}", 0, bad.size)
    }

    @Test fun `healthy around the slot - small tiles, On`() = healthy(LaunchMode.On)
    @Test fun `healthy around the slot - small tiles, Short`() = healthy(LaunchMode.Short)

    /** Every 16 ms of the card's life, turned back by B or a refusal, two launches running: the path that added misses up before. */
    @Test fun `healthy around the slot - turned back at every moment the card is up`() {
        val bad = ArrayList<String>(); var n = 0
        val near = listOf("92 at 417,418", "92 at 417,396", "92 at 392,418", "48 at 417,418", "board at 416")
        for (mode in LaunchMode.entries) for (hz in listOf(60, 120)) for (family in LaunchFamily.entries) for (name in near) {
            SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
            val w = Window(0)
            val tile = tiles.first { it.first == name }.second
            var at = 0.0
            val end = if (mode == LaunchMode.On) 880.0 else 180.0
            while (at <= end) {
                val what = "$mode $family $name $hz Hz B at $at"
                n++
                w.launch(mode, family, tile, hz, bAt = at, what = what)
                w.verdict?.let { bad += "$what: $it" }
                at += 16
            }
            bad += w.empty
        }
        println("R10 turned back: $n launches, bad ${bad.size}: ${bad.take(12)}")
        assertEquals("(${bad.size}): ${bad.take(8)}", 0, bad.size)
    }

    // ---- broken: a verdict on the first launch --------------------------------------------------------------

    private fun unseen(broken: Broken, mode: LaunchMode) {
        val missed = ArrayList<String>(); var n = 0
        // Short, card only: a 48 dp tile that low under the slot (not a place Home has a tile) shows its card for the first frame only, before the dim
        // (the control) is drawn, so there is nothing to judge it by. Every mesh and the cartridge are still caught there.
        val judged = tiles.filterNot { broken == Broken.CardOnly && mode == LaunchMode.Short && it.second.h == 48.0 && it.second.y >= 390 }
        for (family in LaunchFamily.entries) for ((name, tile) in judged) for (hz in listOf(60, 120)) for (lag in 0..3) {
            SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
            val w = Window(lag)
            SoftGles20.rejectCard = broken.card; SoftGles20.rejectCart = broken.cart
            n++
            w.launch(mode, family, tile, hz)
            if (w.verdict == null) missed += "$family $name $hz Hz lag $lag"
        }
        val byTile = missed.groupingBy { it.substringAfter(' ').substringBeforeLast(" Hz").substringBeforeLast(' ') }.eachCount()
        println("R10 $broken $mode: $n first launches, missed ${missed.size}; families ${missed.map { it.substringBefore(' ') }.distinct()}; tiles $byTile; ${missed.take(6)}")
        assertEquals("(${missed.size}): ${missed.take(8)}", 0, missed.size)
    }

    @Test fun `first launch - every mesh rejected, On`() = unseen(Broken.EveryMesh, LaunchMode.On)
    @Test fun `first launch - every mesh rejected, Short`() = unseen(Broken.EveryMesh, LaunchMode.Short)
    @Test fun `first launch - the card only rejected, On`() = unseen(Broken.CardOnly, LaunchMode.On)
    @Test fun `first launch - the card only rejected, Short`() = unseen(Broken.CardOnly, LaunchMode.Short)
    @Test fun `first launch - the cartridge only rejected, On`() = unseen(Broken.CartOnly, LaunchMode.On)
    @Test fun `first launch - the cartridge only rejected, Short`() = unseen(Broken.CartOnly, LaunchMode.Short)
}
