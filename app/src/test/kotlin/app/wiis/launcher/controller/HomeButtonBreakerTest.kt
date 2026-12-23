package app.wiis.launcher.controller

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GUIDE = KeyEvent.KEYCODE_BUTTON_MODE
private const val DOWN = KeyEvent.ACTION_DOWN
private const val UP = KeyEvent.ACTION_UP

/**
 * Breaker round 1: a release that Android never hands to the service. Android 13's
 * AccessibilityInputFilter passes any key without FLAG_PASS_TO_USER (the power button, every key
 * while the screen is off) straight on and resets its keyboard state, so the matching release of a
 * press the service already saw is delivered around it. A second first-down (repeatCount 0) for a
 * controller is then a new press, not a repeat of the old one.
 */
class HomeButtonBreakerTest {
    private class Fake : HomeButtonLogic.Env {
        override var pressMode = false
        override var holdMs = 500L
        var usable = true
        var homes = 0
        private var now = 0L
        private val timers = mutableListOf<Pair<Long, Runnable>>()

        override fun canGoHome() = usable
        override fun vendorId(deviceId: Int) = 0
        override fun deviceExists(deviceId: Int) = true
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

    private fun down(code: Int = GUIDE) = logic.onKey(code, DOWN, 1, 0, 0)
    private fun up(code: Int = GUIDE) = logic.onKey(code, UP, 1, 0, 0)

    /** Press mode, the release is lost, then the user picks Hold: the next quick tap must reach the game. */
    @Test fun aLostReleaseInPressModeDoesNotMakeTheNextHoldModeTapGoHome() {
        env.pressMode = true
        assertTrue(down())
        // Screen off: the release goes round the service. Later the mode is changed to Hold.
        env.pressMode = false
        val consumed = down()
        env.advance(50)
        up()
        env.advance(5_000)
        assertFalse("the tap was taken from the game", consumed)
        assertEquals("a 50 ms tap in Hold mode went Home", 0, env.homes)
    }

    /** A shortcut (Guide then another button) whose Guide release is lost: the next press must still work. */
    @Test fun aLostReleaseAfterAShortcutDoesNotSwallowTheNextPress() {
        env.pressMode = true
        assertTrue(down())
        down(KeyEvent.KEYCODE_BUTTON_A)
        up(KeyEvent.KEYCODE_BUTTON_A)
        // Guide's release is lost. The next press is a new one.
        down()
        up()
        assertEquals("the next press was swallowed and did nothing", 1, env.homes)
    }

    /** Back on Wii-S Home, where Guide is Android's to handle, a new press must pass as it always does. */
    @Test fun aLostReleaseDoesNotKeepConsumingOnWiisHome() {
        env.pressMode = true
        assertTrue(down())
        env.usable = false
        assertFalse("a new press was consumed while Wii-S Home is in front", down())
    }
}
