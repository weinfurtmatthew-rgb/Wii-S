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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * Tester round 8: both windows' renderers on one sequence, with the status handled as the app handles it (an Unavailable sticks, the view
 * model hears only a change of value, and a Rejected or Unavailable ends the run). Behind them is the software depth test of round 7.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [SoftGles20::class, SoftGles30::class])
class LaunchR8SweepTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }

    @Before fun setUp() { SoftGles20.reset(); SoftGles30.lag = 0; SoftGles30.frame = 0; LaunchGlReport.reset() }

    private val onScreen = linkedMapOf<String, TileRect?>(
        "196" to TileRect(100.0, 120.0, 196.0, 196.0), "hero" to TileRect(20.0, 60.0, 376.0, 219.0), "pinned" to TileRect(100.0, 300.0, 92.0, 92.0),
        "bottom middle" to TileRect(370.0, 372.0, 92.0, 92.0), "bottom corner" to TileRect(0.0, 376.0, 92.0, 92.0), "top corner" to TileRect(741.0, 0.0, 92.0, 92.0),
        "cover" to TileRect(300.0, 120.0, 150.0, 210.0), "tiny" to TileRect(400.0, 200.0, 24.0, 24.0), "Play" to null,
    )
    /** A tile half scrolled off each edge: the cartridge starts partly off the screen. */
    private val offScreen = linkedMapOf<String, TileRect?>(
        "off left" to TileRect(-120.0, 120.0, 196.0, 196.0), "off right" to TileRect(760.0, 120.0, 196.0, 196.0),
        "off top" to TileRect(300.0, -120.0, 196.0, 196.0), "off bottom" to TileRect(300.0, 400.0, 196.0, 196.0),
        "off corner" to TileRect(780.0, 430.0, 92.0, 92.0),
    )

    private data class Cfg(val mode: LaunchMode, val family: LaunchFamily, val tile: String, val two: Boolean, val hz: Int) {
        override fun toString() = "$mode $family $tile ${if (two) "two" else "one"} $hz Hz"
    }

    private enum class Broken(val card: Boolean, val cart: Boolean) { Nothing(false, false), EveryMesh(true, true), CardOnly(true, false), CartOnly(false, true) }

    /** The two windows of one process: their renderers live across launches. */
    private inner class Device(val bottomFirst: Boolean = false, val lag: Int = 0) {
        val seq = LaunchSequence()
        var now = 0.0
        private var id = 0L
        var status: LaunchRendererStatus = LaunchRendererStatus.Unknown
        /** Times the view model was told (a change of value to Rejected or Unavailable). */
        var told = 0
        /** Every verdict a renderer reported, heard or not. */
        val verdicts = ArrayList<Pair<LaunchSide, LaunchRendererStatus>>()
        val top: LaunchRenderer
        val bottom: LaunchRenderer

        private fun make(side: LaunchSide, w: Int, h: Int): LaunchRenderer {
            SoftGles20.programs = 0 // each context numbers its programs from 1: lit, card, fx
            val r = LaunchRenderer(side, assets, seq, { now }, { s -> heard(side, s) })
            r.onSurfaceCreated(null, null); r.onSurfaceChanged(null, w, h)
            return r
        }

        init {
            top = make(LaunchSide.Top, 960, 540); bottom = make(LaunchSide.Bottom, 540, 620)
            // Two windows count two frames a tick: each still waits [lag] of its own frames.
            SoftGles30.lag = 2 * lag
        }

        private fun heard(side: LaunchSide, s: LaunchRendererStatus) {
            val verdict = s is LaunchRendererStatus.Rejected || s is LaunchRendererStatus.Unavailable
            if (verdict) verdicts += side to s
            val next = if (status is LaunchRendererStatus.Unavailable) status else s
            if (next == status) return
            status = next
            if (verdict) { told++; seq.end() }
        }

        private fun draw(two: Boolean) {
            if (two && bottomFirst) bottom.onDrawFrame(null)
            top.onDrawFrame(null)
            if (two && !bottomFirst) bottom.onDrawFrame(null)
        }

        /** One launch as the director plays it; [bAt] / [failAt] ms after the start. [dt] is the frame time. Returns the verdicts given in it. */
        fun launch(c: Cfg, tile: TileRect?, bAt: Double = Double.NaN, failAt: Double = Double.NaN, dt: () -> Double = { 1000.0 / c.hz }): List<Pair<LaunchSide, LaunchRendererStatus>> {
            val had = verdicts.size
            val run = LaunchRun(
                id = ++id, gameKey = "g", title = "Game", params = testParams(c.mode, c.family, single = !c.two, tile = tile), systemColor = 0xFFE60012.toInt(),
                cardRadiusDp = 18f, card = null, art = null, startedAtMs = now, needsBottom = c.two,
            )
            check(seq.begin(run))
            val start = now
            var pressed = false
            while (now - start < run.marks.total + 400) {
                if (!pressed && now - start >= bAt) { pressed = true; seq.cancel(now, run.params.tokens.reverseSpeed.toDouble()) }
                if (!pressed && now - start >= failAt) { pressed = true; seq.fail(now, run.params.tokens.reverseSpeed.toDouble(), 200.0) }
                draw(c.two)
                val r = seq.current ?: break
                val clock = r.clock
                if (r.phase == LaunchPhase.Playing && clock != null && !r.seated && clock.timeAt(now) >= r.marks.click) seq.commitSeat()
                now += dt()
                if (seq.finishReverse(now, 0.0)) break
                if (seq.current?.phase == LaunchPhase.Releasing) break
            }
            seq.end()
            draw(c.two) // the clearing frame
            now += 500.0
            return verdicts.subList(had, verdicts.size).toList()
        }
    }

    private fun tileOf(name: String) = if (name in onScreen) onScreen[name] else offScreen.getValue(name)

    private fun device(broken: Broken, lag: Int, bottomFirst: Boolean = false): Device {
        SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
        val d = Device(bottomFirst, lag)
        SoftGles20.rejectCard = broken.card; SoftGles20.rejectCart = broken.cart
        return d
    }

    // ---- a broken driver: a verdict on its first launch ---------------------------------------------------

    private fun unseen(broken: Broken, mode: LaunchMode): List<String> {
        val missed = ArrayList<String>()
        var n = 0
        for (family in LaunchFamily.entries) for (tile in onScreen.keys) for (two in listOf(false, true)) for (hz in listOf(60, 120)) for (lag in 0..3) {
            val c = Cfg(mode, family, tile, two, hz)
            val d = device(broken, lag)
            n++
            val v = d.launch(c, tileOf(tile))
            if (v.isEmpty()) missed += "$c lag $lag" else if (d.told != 1) missed += "$c lag $lag told ${d.told}: $v"
        }
        println("$broken $mode: $n first launches, missed ${missed.size}: ${missed.take(10)}")
        println("$broken $mode by world: one ${missed.count { " one " in it }} of ${n / 2}, two ${missed.count { " two " in it }} of ${n / 2}; Play ${missed.count { " Play " in it }}; tiles one " +
            onScreen.keys.associateWith { t -> missed.count { " $t one " in it } } + "; families one " + LaunchFamily.entries.associateWith { f -> missed.count { " $f " in it && " one " in it } })
        return missed
    }

    private fun assertNone(l: List<String>) = assertEquals("(${l.size}): ${l.take(10)}", 0, l.size)

    @Test fun `first launch - every mesh rejected, On`() = assertNone(unseen(Broken.EveryMesh, LaunchMode.On))
    @Test fun `first launch - every mesh rejected, Short`() = assertNone(unseen(Broken.EveryMesh, LaunchMode.Short))
    @Test fun `first launch - the card only rejected, On`() = assertNone(unseen(Broken.CardOnly, LaunchMode.On).filterNot { " Play " in it })
    @Test fun `first launch - the card only rejected, Short`() = assertNone(unseen(Broken.CardOnly, LaunchMode.Short).filterNot { " Play " in it })
    @Test fun `first launch - the cartridge only rejected, On`() = assertNone(unseen(Broken.CartOnly, LaunchMode.On))
    @Test fun `first launch - the cartridge only rejected, Short`() = assertNone(unseen(Broken.CartOnly, LaunchMode.Short))

    // ---- a second launch with a verdict: Unavailable ------------------------------------------------------

    @Test fun `second verdict - the same launch twice gives Unavailable, every failure kind`() {
        val bad = ArrayList<String>(); var n = 0
        for (broken in listOf(Broken.EveryMesh, Broken.CardOnly, Broken.CartOnly)) for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) {
            for (tile in listOf("196", "hero", "pinned", "bottom middle", "Play")) for (two in listOf(false, true)) for (lag in listOf(0, 3)) {
                if (broken == Broken.CardOnly && tile == "Play") continue
                val c = Cfg(mode, family, tile, two, 60)
                val d = device(broken, lag)
                d.launch(c, tileOf(tile))
                val first = d.status
                d.launch(c, tileOf(tile))
                n++
                if (first !is LaunchRendererStatus.Rejected || d.status !is LaunchRendererStatus.Unavailable) bad += "$broken $c lag $lag: first $first, then ${d.status} ${d.verdicts}"
            }
        }
        println("SAME TWICE $n, bad ${bad.size}: one ${bad.count { " one " in it }}, two ${bad.count { " two " in it }}, by kind " + Broken.entries.associateWith { b -> bad.count { it.startsWith("$b ") } })
        assertNone(bad)
    }

    /**
     * A person launches different games one after another on a broken driver. Two launches in a row that were each given a verdict must
     * leave the renderer off. Also reports how many launches with a verdict it can take, and how many launches in all.
     */
    private fun mixed(broken: Broken): List<String> {
        val bad = ArrayList<String>()
        var worstVerdicts = 0; var never = 0
        for (seed in 0 until 150) {
            val r = Random(seed)
            val lag = r.nextInt(4)
            val d = device(broken, lag, bottomFirst = r.nextBoolean())
            val trail = ArrayList<String>()
            var inARow = 0
            var verdictLaunches = 0
            var reported = false
            var launches = 0
            while (launches < 30 && d.status !is LaunchRendererStatus.Unavailable) {
                launches++
                val tile = onScreen.keys.toList().let { it[r.nextInt(it.size)] }
                val c = Cfg(LaunchMode.entries[r.nextInt(2)], LaunchFamily.entries[r.nextInt(LaunchFamily.entries.size)], tile, r.nextInt(4) != 0, if (r.nextBoolean()) 60 else 120)
                val v = d.launch(c, tileOf(tile))
                if (v.isNotEmpty()) { inARow++; verdictLaunches++ } else inARow = 0
                trail += "$c -> " + v.joinToString { "${it.first}:${it.second.javaClass.simpleName}" }
                if (inARow >= 2 && d.status !is LaunchRendererStatus.Unavailable && !reported) { reported = true; bad += "seed $seed lag $lag: ${trail.takeLast(2)}" }
            }
            if (d.status !is LaunchRendererStatus.Unavailable) never++
            worstVerdicts = maxOf(worstVerdicts, verdictLaunches)
        }
        println("MIXED $broken: two verdict launches in a row without Unavailable ${bad.size}; most verdict launches before off $worstVerdicts; still on after 30 launches $never\n" + bad.take(6).joinToString("\n"))
        return bad
    }

    @Test fun `second verdict - mixed launches, every mesh rejected`() = assertNone(mixed(Broken.EveryMesh))
    @Test fun `second verdict - mixed launches, the card only`() = assertNone(mixed(Broken.CardOnly))
    @Test fun `second verdict - mixed launches, the cartridge only`() = assertNone(mixed(Broken.CartOnly))

    /** The fixed case behind the mixed failures: the bottom window gives the first verdict and the top window the second. */
    @Test fun `second verdict - cartridge only, two screens, the bottom window then the top window`() {
        for (bottomFirst in listOf(false, true)) {
            val d = device(Broken.CartOnly, 0, bottomFirst)
            val a = d.launch(Cfg(LaunchMode.Short, LaunchFamily.Disc, "bottom corner", true, 60), tileOf("bottom corner"))
            val b = d.launch(Cfg(LaunchMode.On, LaunchFamily.Disc, "bottom middle", true, 60), tileOf("bottom middle"))
            println("HOME two windows, bottom drawn first $bottomFirst: $a then $b -> ${d.status}")
            assertEquals("two launches in a row with a verdict ($a, $b)", LaunchRendererStatus.Unavailable::class, d.status::class)
        }
    }

    // ---- a healthy driver: never a verdict ----------------------------------------------------------------

    /** Many launches on the same two renderers (miss counts carry across launches), with B, refusals, hitches and off-screen tiles. */
    @Test fun `healthy - long streams of launches on the same renderers never get a verdict`() {
        val bad = ArrayList<String>(); var n = 0
        val tiles = onScreen.keys.toList() + offScreen.keys
        for (seed in 0 until 40) {
            val r = Random(1000 + seed)
            val lag = r.nextInt(4)
            val d = device(Broken.Nothing, lag, bottomFirst = r.nextBoolean())
            for (i in 0 until 12) {
                val tile = tiles[r.nextInt(tiles.size)]
                val c = Cfg(LaunchMode.entries[r.nextInt(2)], LaunchFamily.entries[r.nextInt(LaunchFamily.entries.size)], tile, r.nextBoolean(), if (r.nextBoolean()) 60 else 120)
                val kind = r.nextInt(4)
                val at = r.nextInt(1500).toDouble()
                val hitches = r.nextInt(3) == 0
                val dt: () -> Double = if (hitches) ({ if (r.nextInt(8) == 0) r.nextInt(30, 450).toDouble() else 1000.0 / c.hz }) else ({ 1000.0 / c.hz })
                n++
                val v = d.launch(c, tileOf(tile), bAt = if (kind == 1) at else Double.NaN, failAt = if (kind == 2) at else Double.NaN, dt = dt)
                if (v.isNotEmpty()) { bad += "seed $seed launch $i lag $lag $c kind $kind at $at hitches $hitches: $v"; break }
            }
        }
        println("HEALTHY stream launches $n, bad ${bad.size}: ${bad.take(10)}")
        assertNone(bad)
    }

    @Test fun `healthy - B every 10 ms from the start to the click, both modes, on screen and partly off`() {
        val bad = ArrayList<String>(); var n = 0
        for (mode in LaunchMode.entries) {
            val d = device(Broken.Nothing, 1)
            var at = 0.0
            var k = 0
            val click = testParams(mode).marks.click
            while (at <= click + 20) {
                for (tile in listOf("196", "off bottom", "off corner")) {
                    val c = Cfg(mode, LaunchFamily.entries[k % LaunchFamily.entries.size], tile, true, if (k % 2 == 0) 60 else 120)
                    k++; n++
                    val v = d.launch(c, tileOf(tile), bAt = at)
                    if (v.isNotEmpty()) bad += "$c B at $at: $v"
                }
                at += 10
            }
        }
        println("HEALTHY B runs $n, bad ${bad.size}: ${bad.take(10)}")
        assertNone(bad)
    }

    @Test fun `healthy - tiles partly off the screen, every mode, shape, lag, rate and world`() {
        val bad = ArrayList<String>(); var n = 0
        for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (tile in offScreen.keys) for (two in listOf(false, true)) for (hz in listOf(60, 120)) for (lag in 0..3) {
            val c = Cfg(mode, family, tile, two, hz)
            val d = device(Broken.Nothing, lag)
            n++
            val v = d.launch(c, tileOf(tile))
            if (v.isNotEmpty()) bad += "$c lag $lag: $v"
        }
        println("HEALTHY off-screen runs $n, bad ${bad.size}: ${bad.take(10)}")
        assertNone(bad)
    }

    /** Why the one-screen cartridge-only fault goes unseen: in On mode a healthy driver is never even asked about the cartridge there. */
    @Test fun `one screen, On - the cartridge is judged at least once on a healthy driver`() {
        val never = ArrayList<String>()
        for (two in listOf(false, true)) for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (tile in onScreen.keys) {
            val d = device(Broken.Nothing, 0)
            d.launch(Cfg(mode, family, tile, two, 120), tileOf(tile))
            if (LaunchSide.entries.none { "cartridge query: drawn" in notesOf(it) }) never += "$mode $family $tile ${if (two) "two" else "one"}"
        }
        println("Cartridge never judged: ${never.size}; one screen On ${never.count { it.startsWith("On ") && it.endsWith(" one") }} of 63, " +
            "one screen Short ${never.count { it.startsWith("Short ") && it.endsWith(" one") }} of 63, two screens ${never.count { it.endsWith(" two") }} of 126")
        assertNone(never)
    }

    private fun notesOf(side: LaunchSide): String = LaunchGlReport.lines().substringAfter("${side.name} window:").substringBefore(if (side == LaunchSide.Top) "Bottom window:" else "Frames in the last run")

}
