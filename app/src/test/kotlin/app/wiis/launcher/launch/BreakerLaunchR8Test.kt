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

/**
 * BREAKER launch R2 pass 8 (the FAILING tests fail on 760d1df; the control passes).
 *
 * A driver that draws the card but not the cartridge is never found when there is one screen (the bottom screen closed or slow): in On mode the
 * cartridge is never judged at all. While the card is up their bounds overlap, and by the time the card has faded the cartridge is already within
 * its own height of the slot's clip line (the slot is on the top screen, not two screens down). Every launch plays with no cartridge, for ever.
 * The plan (fix round 8) says "a driver that draws only the card gets a verdict on every launch and the second in a row switches the renderer off".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [SoftGles20::class, SoftGles30::class])
class BreakerLaunchR8Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }

    @Before fun setUp() { SoftGles20.reset(); SoftGles30.lag = 0; LaunchGlReport.reset() }

    /** Places on the default Home: Jump back in, a pinned tile, a tile of the page below's bottom row, and the bottom screen's Play. */
    private val tiles = linkedMapOf<String, TileRect?>(
        "hero" to TileRect(28.0, 78.0, 360.0, 209.0), "pinned" to TileRect(28.0, 306.0, 96.0, 88.0),
        "board" to TileRect(293.0, 301.0, 114.0, 93.0), "Play" to null,
    )

    /** The last [fourLaunches]' outcomes, one letter per launch: R Rejected, U Unavailable, - no verdict. */
    private val history = StringBuilder()

    /** Four launches in a row on one top window whose driver draws no cartridge. Returns what was reported as a verdict. */
    private fun fourLaunches(mode: LaunchMode, family: LaunchFamily, tile: TileRect?, two: Boolean, side: LaunchSide, hz: Int): List<LaunchRendererStatus> {
        SoftGles20.reset(); LaunchGlReport.reset()
        SoftGles20.rejectCart = true
        val reports = ArrayList<LaunchRendererStatus>()
        val seq = LaunchSequence()
        var now = 0.0
        val renderer = LaunchRenderer(side, assets, seq, { now }, { reports += it })
        renderer.onSurfaceCreated(null, null)
        if (side == LaunchSide.Top) renderer.onSurfaceChanged(null, 1920, 1080) else renderer.onSurfaceChanged(null, 1080, 1240)
        history.setLength(0)
        for (id in 1L..4L) {
            val run = LaunchRun(
                id = id, gameKey = "g", title = "Game", params = testParams(mode, family, single = !two, tile = tile), systemColor = 0xFFE60012.toInt(),
                cardRadiusDp = 18f, card = null, art = null, startedAtMs = now, needsBottom = two,
            )
            seq.begin(run)
            if (two) seq.frameDrawn(if (side == LaunchSide.Top) LaunchSide.Bottom else LaunchSide.Top, run.id, now)
            val start = now
            val had = reports.size
            while (now - start < run.marks.total) {
                renderer.onDrawFrame(null)
                if (reports.drop(had).any { it is LaunchRendererStatus.Rejected || it is LaunchRendererStatus.Unavailable }) break
                now += 1000.0 / hz
            }
            history.append(when (reports.drop(had).lastOrNull { it is LaunchRendererStatus.Rejected || it is LaunchRendererStatus.Unavailable }) {
                is LaunchRendererStatus.Rejected -> "R"
                is LaunchRendererStatus.Unavailable -> "U"
                else -> "-"
            })
            seq.end()
            renderer.onDrawFrame(null)
            if (reports.any { it is LaunchRendererStatus.Unavailable }) break
        }
        return reports.filter { it is LaunchRendererStatus.Rejected || it is LaunchRendererStatus.Unavailable }
    }

    private fun neverOff(mode: LaunchMode, two: Boolean, side: LaunchSide): List<String> {
        val out = ArrayList<String>()
        for (family in listOf(LaunchFamily.HandheldWide, LaunchFamily.Cart, LaunchFamily.Disc)) for ((name, tile) in tiles) for (hz in listOf(60, 120)) {
            val v = fourLaunches(mode, family, tile, two, side, hz)
            if (v.none { it is LaunchRendererStatus.Unavailable }) out += "$family $name $hz Hz $history"
        }
        println("R8 cart-only $mode ${if (two) "two" else "one"}/$side never off ${out.size}/24: ${out.joinToString("; ")}")
        return out
    }

    @Test fun `control - two screens, a cartridge that is never drawn switches the renderer off in On mode`() =
        assertEquals(emptyList<String>(), neverOff(LaunchMode.On, true, LaunchSide.Bottom))

    @Test fun `FAILING - one screen, On mode, a cartridge that is never drawn switches the renderer off`() =
        assertEquals("launches with no cartridge that never switch the animation off", emptyList<String>(), neverOff(LaunchMode.On, false, LaunchSide.Top))

    @Test fun `FAILING - one screen, Short mode, a cartridge that is never drawn switches the renderer off`() =
        assertEquals("launches with no cartridge that never switch the animation off", emptyList<String>(), neverOff(LaunchMode.Short, false, LaunchSide.Top))
}
