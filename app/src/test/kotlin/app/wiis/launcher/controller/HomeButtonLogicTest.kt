package app.wiis.launcher.controller

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GUIDE = KeyEvent.KEYCODE_BUTTON_MODE
private const val DOWN = KeyEvent.ACTION_DOWN
private const val UP = KeyEvent.ACTION_UP

/** The Home/Guide state machine with a fake clock. */
class HomeButtonLogicTest {
    private class Fake : HomeButtonLogic.Env {
        override var pressMode = false
        override var holdMs = 500L
        var usable = true
        var vendors = mutableMapOf<Int, Int>()
        var gone = mutableSetOf<Int>()
        var homes = 0
        var now = 0L
        var throwOnGoHome = false
        private val timers = mutableListOf<Pair<Long, Runnable>>()
        val scheduled get() = timers.size

        override fun canGoHome() = usable
        override fun vendorId(deviceId: Int) = vendors[deviceId] ?: 0
        override fun deviceExists(deviceId: Int) = deviceId !in gone
        override fun postDelayed(task: Runnable, delayMs: Long) { timers += (now + delayMs) to task }
        override fun cancel(task: Runnable) { timers.removeAll { it.second === task } }
        override fun goHome() { homes++; if (throwOnGoHome) error("no") }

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

    private fun down(device: Int = 1, code: Int = GUIDE, repeat: Int = 0) = logic.onKey(code, DOWN, device, 0, repeat)
    private fun up(device: Int = 1, code: Int = GUIDE, flags: Int = 0) = logic.onKey(code, UP, device, flags, 0)

    @Test fun aTapInHoldModePassesAndNeverGoesHome() {
        assertFalse(down()); env.advance(499); assertFalse(up()); env.advance(5_000)
        assertEquals(0, env.homes)
        assertEquals(0, env.scheduled)
    }

    @Test fun aHoldGoesHomeOnceAtTheHoldTimeAndPassesBoth() {
        assertFalse(down()); env.advance(499); assertEquals(0, env.homes)
        env.advance(1); assertEquals(1, env.homes)
        assertFalse(down(repeat = 1)); env.advance(5_000); assertFalse(up())
        assertEquals(1, env.homes)
    }

    @Test fun pressConsumesBothAndGoesHomeOnRelease() {
        env.pressMode = true
        assertTrue(down()); env.advance(5_000); assertTrue(down(repeat = 1)); assertEquals(0, env.homes)
        assertTrue(up()); assertEquals(1, env.homes)
        assertFalse(up())
    }

    @Test fun aCanceledReleaseNeverGoesHome() {
        env.pressMode = true
        assertTrue(down()); assertTrue(up(flags = KeyEvent.FLAG_CANCELED))
        env.pressMode = false
        assertFalse(down()); env.advance(100); assertFalse(up(flags = KeyEvent.FLAG_CANCELED)); env.advance(1_000)
        assertEquals(0, env.homes)
    }

    @Test fun everyOtherKeyPasses() {
        for (press in listOf(false, true)) {
            env.pressMode = press
            for (code in 0..320) {
                if (code == GUIDE) continue
                assertFalse(down(code = code)); env.advance(1_000); assertFalse(up(code = code))
            }
            for (code in listOf(KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_A)) {
                assertFalse(down(code = code)); assertFalse(up(code = code))
            }
        }
        assertEquals(0, env.homes)
        assertEquals(0, env.scheduled)
    }

    @Test fun nintendosButtonModeIsCaptureAndDoesNothing() {
        env.vendors[1] = 0x057E
        for (press in listOf(false, true)) {
            env.pressMode = press
            assertFalse(down()); env.advance(1_000); assertFalse(up())
        }
        assertEquals(0, env.homes)
    }

    @Test fun anotherButtonOnTheSameControllerCancels() {
        down(); env.advance(100); assertFalse(down(code = KeyEvent.KEYCODE_BUTTON_A)); env.advance(1_000); assertFalse(up())
        env.pressMode = true
        assertTrue(down()); assertFalse(down(code = KeyEvent.KEYCODE_BUTTON_A)); assertTrue(up())
        assertEquals(0, env.homes)
    }

    @Test fun aButtonOnAnotherControllerDoesNotCancel() {
        down(1); assertFalse(down(2, KeyEvent.KEYCODE_BUTTON_A)); env.advance(500)
        assertEquals(1, env.homes)
    }

    @Test fun awayFromAGameNothingHappens() {
        env.usable = false
        for (press in listOf(false, true)) {
            env.pressMode = press
            assertFalse(down()); env.advance(1_000); assertFalse(up())
        }
        assertEquals(0, env.homes)
    }

    @Test fun consumedAndPassedStayPairedWhenTheModeOrForegroundFlips() {
        env.pressMode = true
        assertTrue(down()); env.pressMode = false; env.usable = false; assertTrue(up())
        assertEquals(0, env.homes)
        env.usable = true
        assertFalse(down()); env.pressMode = true; assertFalse(up())
        assertEquals(0, env.homes)
        env.usable = false
        assertFalse(down()); env.usable = true; assertFalse(up())
        assertEquals(0, env.homes)
    }

    @Test fun theTimerChecksAgainWhenItFires() {
        down(); env.gone += 1; env.advance(500); up()
        env.gone.clear()
        down(); env.usable = false; env.advance(500); env.usable = true; up()
        down(); env.pressMode = true; env.advance(500); assertFalse(up())
        assertEquals(0, env.homes)
    }

    @Test fun twoControllersAreSeparate() {
        down(1); env.advance(200); down(2); assertFalse(up(1)); env.advance(499); assertEquals(0, env.homes)
        env.advance(1); assertEquals(1, env.homes)
    }

    @Test fun tenFastTapsNeverGoHome() {
        repeat(10) { down(); env.advance(40); up(); env.advance(40) }
        env.advance(5_000)
        assertEquals(0, env.homes)
    }

    @Test fun theHoldTimeIsKeptWithinLimits() {
        env.holdMs = 0
        down(); env.advance(199); assertEquals(0, env.homes); env.advance(1); assertEquals(1, env.homes); up()
        env.holdMs = 60_000
        down(); env.advance(3_000); assertEquals(2, env.homes)
    }

    @Test fun aRepeatWithNoFirstDownStartsNothing() {
        assertFalse(down(repeat = 3)); env.advance(1_000); assertFalse(up())
        env.pressMode = true
        assertFalse(down(repeat = 1)); assertFalse(up())
        assertEquals(0, env.homes)
    }

    @Test fun aLostReleaseDoesNotStopTheNextHold() {
        down(); env.advance(500); assertEquals(1, env.homes)
        down(); env.advance(500); assertEquals(2, env.homes)
    }

    @Test fun clearCancelsAPendingHold() {
        down(); logic.clear(); env.advance(1_000)
        assertEquals(0, env.homes)
        assertEquals(0, env.scheduled)
    }

    @Test fun aFailureGoingHomeKeepsThePairAndDoesNotThrow() {
        env.throwOnGoHome = true
        env.pressMode = true
        assertTrue(down()); assertTrue(up())
        env.pressMode = false
        down(); env.advance(500)
        assertEquals(2, env.homes)
    }
}
