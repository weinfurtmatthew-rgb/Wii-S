package app.wiis.launcher.launch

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
import kotlin.math.abs
import kotlin.random.Random

/**
 * Tester round 9: a healthy driver while the cartridge is partly inside the slot. The cartridge is now judged close to the slot's clip line,
 * so these runs linger there: the click, the clock held for a late result, a start that fails (the cartridge comes back out of the slot),
 * and B just before the click. The stand-in GL draws the real slot and card triangles into a depth buffer at quarter size. No launch may
 * get a verdict, and no judged draw may come back empty (misses carry over from launch to launch).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [SoftGles20::class, SoftGles30::class])
class LaunchR9SlotTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }

    @Before fun setUp() { SoftGles20.reset(); SoftGles30.lag = 0; LaunchGlReport.reset() }

    private val tiles = linkedMapOf<String, TileRect?>(
        "196" to TileRect(100.0, 120.0, 196.0, 196.0), "hero" to TileRect(20.0, 60.0, 376.0, 219.0), "pinned" to TileRect(100.0, 300.0, 92.0, 92.0),
        "bottom middle" to TileRect(370.0, 372.0, 92.0, 92.0), "bottom corner" to TileRect(0.0, 376.0, 92.0, 92.0), "top corner" to TileRect(741.0, 0.0, 92.0, 92.0),
        "Play" to null,
    )

    private enum class End { Plain, Held, FailAt, BAt }

    private inner class Device(lag: Int) {
        val seq = LaunchSequence()
        var now = 0.0
        private var id = 0L
        val verdicts = ArrayList<String>()
        val renderers: Map<LaunchSide, LaunchRenderer>
        private var current = ""
        private val plan = FramePlan()
        /** Frames in which a judged-height cartridge was partly below the clip line. */
        var straddling = 0
        var empty = ArrayList<String>()

        init {
            renderers = LaunchSide.entries.associateWith { side ->
                SoftGles20.programs = 0
                LaunchRenderer(side, assets, seq, { now }, { s -> if (s is LaunchRendererStatus.Rejected || s is LaunchRendererStatus.Unavailable) verdicts += "$side in [$current] $s" })
                    .also { it.onSurfaceCreated(null, null); if (side == LaunchSide.Top) it.onSurfaceChanged(null, 1920, 1080) else it.onSurfaceChanged(null, 1080, 1240) }
            }
            SoftGles30.lag = 2 * lag
        }

        private fun note(run: LaunchRun, side: LaunchSide) {
            LaunchFrame.plan(run, side, now, assets, plan)
            for (i in 0 until plan.count) {
                val c = plan.calls[i]
                if (c.kind != DrawKind.Cart || c.clipY >= DrawCall.NO_CLIP) continue
                val s = assets.size(c.mesh)
                val m = c.model
                val halfY = 0.5f * (abs(m[1]) * s[0] + abs(m[5]) * s[1] + abs(m[9]) * s[2])
                if (m[13] + halfY > c.clipY && m[13] - halfY < c.clipY) straddling++
            }
        }

        fun launch(mode: LaunchMode, family: LaunchFamily, tile: TileRect?, two: Boolean, hz: Int, end: End, at: Double, what: String) {
            val run = LaunchRun(
                id = ++id, gameKey = "g", title = "Game", params = testParams(mode, family, single = !two, tile = tile), systemColor = 0xFFE60012.toInt(),
                cardRadiusDp = 18f, card = null, art = null, startedAtMs = now, needsBottom = two,
            )
            current = what
            check(seq.begin(run))
            val start = now
            var done = false
            var heldAt = Double.NaN
            var frames = 0
            while (now - start < run.marks.total + 2500) {
                val speed = run.params.tokens.reverseSpeed.toDouble()
                if (end == End.BAt && !done && now - start >= at) { done = true; seq.cancel(now, speed) }
                if (end == End.FailAt && !done && now - start >= at) { done = true; seq.fail(now, speed, 200.0) }
                for (side in if (two) LaunchSide.entries else listOf(LaunchSide.Top)) {
                    seq.current?.let { if (it.clock != null) note(it, side) }
                    renderers.getValue(side).onDrawFrame(null)
                    for (n in listOf("card query: NOT drawn", "cartridge query: NOT drawn")) if (n in LaunchGlReport.lines()) { empty += "$what: $side $n"; LaunchGlReport.newRun(side) }
                }
                frames++
                val r = seq.current ?: break
                val clock = r.clock
                if (r.phase == LaunchPhase.Playing && clock != null) {
                    if (!r.seated && clock.timeAt(now) >= r.marks.click) seq.commitSeat()
                    if (end == End.Held && r.seated && heldAt.isNaN() && clock.timeAt(now) >= r.marks.seatEnd) { if (seq.holdClock(now)) heldAt = now }
                    if (!heldAt.isNaN() && now - heldAt >= 600) seq.resumeClock(now)
                }
                now += 1000.0 / hz
                if (seq.finishReverse(now, 0.0)) break
                if (seq.current?.phase == LaunchPhase.Releasing) break
            }
            assertTrue("$what drew nothing", frames > 0)
            seq.end()
            for (r in renderers.values) r.onDrawFrame(null)
            now += 500.0
        }
    }

    /** One device for many launches, so misses and counts carry over as on the Thor. */
    private fun sweep(two: Boolean, lag: Int): Pair<Int, List<String>> {
        SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
        val d = Device(lag)
        var n = 0
        val r = Random(lag * 2 + if (two) 1 else 0)
        for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) {
            val click = testParams(mode, family, single = !two).marks.click
            val total = testParams(mode, family, single = !two).marks.total
            for ((name, tile) in tiles) for (hz in listOf(60, 120)) {
                val what = "$mode $family $name $hz Hz lag $lag ${if (two) "two" else "one"}"
                d.launch(mode, family, tile, two, hz, End.Plain, 0.0, "$what plain"); n++
                d.launch(mode, family, tile, two, hz, End.Held, 0.0, "$what held"); n++
                // A start that fails at, just after and well after the click; B just before it.
                for (at in listOf(click + 1 + r.nextInt(60), click + 80 + r.nextInt((total - click - 80).toInt().coerceAtLeast(1)))) {
                    d.launch(mode, family, tile, two, hz, End.FailAt, at, "$what start fails at $at"); n++
                }
                val b = click - 1 - r.nextInt(250)
                d.launch(mode, family, tile, two, hz, End.BAt, b, "$what B at $b"); n++
            }
        }
        println("SLOT ${if (two) "two" else "one"} screen(s) lag $lag: $n launches, ${d.straddling} frames with the cartridge across the clip line, verdicts ${d.verdicts.size}, empty judged draws ${d.empty.size}, first verdicts ${d.verdicts.take(2)} first empty ${d.empty.take(2)}")
        assertTrue("the runs really put the cartridge across the line", d.straddling > 100)
        return n to (d.verdicts + d.empty)
    }

    private fun healthy(two: Boolean) {
        val bad = ArrayList<String>()
        for (lag in 0..3) bad += sweep(two, lag).second
        assertEquals("(${bad.size}): ${bad.take(8)}", 0, bad.size)
    }

    @Test fun `healthy around the slot - one screen`() = healthy(false)
    @Test fun `healthy around the slot - two screens`() = healthy(true)

    /** Every 10 ms from the drop to the end, the start fails: the cartridge passes the clip line on the way out at every phase. */
    @Test fun `healthy around the slot - a start that fails at every 10 ms after the drop`() {
        val bad = ArrayList<String>(); var n = 0
        for (two in listOf(false, true)) for (mode in LaunchMode.entries) {
            SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
            val d = Device(if (two) 1 else 0)
            val m = testParams(mode, LaunchFamily.Cart, single = !two).marks
            var at = m.click - 400
            var k = 0
            while (at <= m.total) {
                val family = LaunchFamily.entries[k++ % LaunchFamily.entries.size]
                d.launch(mode, family, tiles["196"], two, 120, End.FailAt, at, "$mode $family two=$two fails at $at"); n++
                at += 10
            }
            bad += d.verdicts + d.empty
        }
        println("SLOT fail sweep: $n launches, bad ${bad.size}: ${bad.take(10)}")
        assertEquals("(${bad.size}): ${bad.take(8)}", 0, bad.size)
    }

    /**
     * The fixed case behind the one-screen failure. In Short mode the slot plate rises over the fading card of a bottom-middle tile (and
     * writes depth), so the card's last frames are rightly empty; when the timeline is then turned back (B, or a start that fails) the card
     * comes back still covered and the misses add up. Two such launches must not switch a working renderer off.
     */
    @Test fun `healthy - one screen, Short, bottom-middle tile, two launches turned back`() {
        val bad = ArrayList<String>()
        val click = testParams(LaunchMode.Short, LaunchFamily.Cart, single = true).marks.click
        for (hz in listOf(60, 120)) for ((how, end, at) in listOf(Triple("B", End.BAt, click - 20), Triple("start fails", End.FailAt, click + 60))) {
            SoftGles20.reset(); LaunchGlReport.reset(); SoftGles30.frame = 0
            val d = Device(0)
            repeat(2) { d.launch(LaunchMode.Short, LaunchFamily.Cart, tiles["bottom middle"], false, hz, end, at, "$hz Hz $how launch ${it + 1}") }
            println("SLOT repro $hz Hz $how: ${d.verdicts} empty ${d.empty.size}")
            if (d.verdicts.isNotEmpty()) bad += "$hz Hz $how: ${d.verdicts}"
        }
        assertEquals("$bad", 0, bad.size)
    }
}
