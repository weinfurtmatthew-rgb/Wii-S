package app.wiis.launcher.controller

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GUIDE = KeyEvent.KEYCODE_BUTTON_MODE

/** Tester round 1: two controllers, lost releases, removed controllers and mid-press changes. */
class HomeButtonLogicEdgeTest {
    private class Fake : HomeButtonLogic.Env {
        override var pressMode = false
        override var holdMs = 500L
        var usable = true
        var gone = mutableSetOf<Int>()
        var homes = 0
        private var now = 0L
        val timers = mutableListOf<Pair<Long, Runnable>>()

        override fun canGoHome() = usable
        override fun vendorId(deviceId: Int) = 0
        override fun deviceExists(deviceId: Int) = deviceId !in gone
        override fun postDelayed(task: Runnable, delayMs: Long) { timers += (now + delayMs) to task }
        override fun cancel(task: Runnable) { timers.removeAll { it.second === task } }
        override fun goHome() { homes++ }

        fun advance(ms: Long) {
            now += ms
            while (true) {
                val due = timers.filter { it.first <= now }.minByOrNull { it.first } ?: return
                timers.remove(due)
                due.second.run()
            }
        }
    }

    private val env = Fake()
    private val logic = HomeButtonLogic(env)

    private fun down(device: Int = 1, code: Int = GUIDE, repeat: Int = 0) = logic.onKey(code, KeyEvent.ACTION_DOWN, device, 0, repeat)
    private fun up(device: Int = 1, code: Int = GUIDE, flags: Int = 0) = logic.onKey(code, KeyEvent.ACTION_UP, device, flags, 0)

    @Test fun releasedOneMillisecondBeforeTheHoldTimeIsATap() {
        down(); env.advance(499); up(); env.advance(1)
        assertEquals(0, env.homes)
        down(); env.advance(500); up()
        assertEquals(1, env.homes)
    }

    @Test fun twoControllersInPressModeKeepTheirOwnPairs() {
        env.pressMode = true
        assertTrue(down(1)); assertTrue(down(2))
        env.pressMode = false
        assertTrue(up(2)); assertEquals(1, env.homes)
        assertTrue(up(1)); assertEquals(2, env.homes)
    }

    @Test fun aButtonCancelsOnlyItsOwnControllersPress() {
        env.pressMode = true
        down(1); down(2)
        assertFalse(down(2, KeyEvent.KEYCODE_BUTTON_A))
        assertTrue(up(2)); assertEquals(0, env.homes)
        assertTrue(up(1)); assertEquals(1, env.homes)
    }

    @Test fun aHoldOnOneControllerAndAPressPendingAcrossAModeChange() {
        down(1)
        env.pressMode = true
        assertTrue(down(2))
        env.advance(500)
        assertEquals("the hold's timer sees Press now", 0, env.homes)
        assertFalse(up(1))
        assertTrue(up(2))
        assertEquals(1, env.homes)
    }

    @Test fun aLostReleaseInPressModeGivesOneHomeAtTheNextRelease() {
        env.pressMode = true
        assertTrue(down())
        assertTrue(down())
        assertTrue(up())
        assertEquals(1, env.homes)
        assertFalse(up())
    }

    @Test fun aRemovedControllerNeverGoesHome() {
        down(); env.advance(100); env.gone += 1; env.advance(1_000)
        assertFalse(up(flags = KeyEvent.FLAG_CANCELED))
        env.pressMode = true
        assertTrue(down(2)); env.gone += 2
        assertTrue(up(2, flags = KeyEvent.FLAG_CANCELED))
        assertEquals(0, env.homes)
        assertTrue(env.timers.isEmpty())
    }

    @Test fun clearForgetsAConsumedPress() {
        env.pressMode = true
        down(); logic.clear()
        assertFalse(up())
        assertEquals(0, env.homes)
    }
}
