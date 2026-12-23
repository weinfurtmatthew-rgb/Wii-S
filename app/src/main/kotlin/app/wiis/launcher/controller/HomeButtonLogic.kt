package app.wiis.launcher.controller

import android.view.KeyEvent

/** Nintendo's pads send their Home button as Android's Home key; their Capture button is the one that arrives as BUTTON_MODE. */
internal const val NINTENDO_VENDOR = 0x057E

/** The hold time (motion.holdMs) is kept within these. */
internal const val HOLD_MIN_MS = 200L
internal const val HOLD_MAX_MS = 3_000L

/**
 * What a controller's Home or Guide button (KEYCODE_BUTTON_MODE) does away from Wii-S Home. Hold:
 * never consumed, and held for the hold time it goes Home. Press: down and up are consumed, always
 * as a pair, and the release goes Home. Every other key passes, so KEYCODE_HOME (the Thor's Home
 * and AYN buttons) is never touched. It runs on the main thread for every button press, so for
 * other keys it only compares and, while a press is pending, looks through that short list.
 */
internal class HomeButtonLogic(private val env: Env) {
    interface Env {
        /** True: Press; false: Hold. */
        val pressMode: Boolean
        val holdMs: Long

        /** Wii-S is running, its Home is not in front, and the screen is on and unlocked. */
        fun canGoHome(): Boolean
        fun vendorId(deviceId: Int): Int
        fun deviceExists(deviceId: Int): Boolean
        fun postDelayed(task: Runnable, delayMs: Long)
        fun cancel(task: Runnable)
        fun goHome()
    }

    /** A Home/Guide press that has not been released, one per controller. */
    private class Press(val deviceId: Int, val consumed: Boolean) {
        var timer: Runnable? = null
        var cancelled = false
    }

    private val pending = ArrayList<Press>(2)

    /** True when the event must be consumed. */
    fun onKey(keyCode: Int, action: Int, deviceId: Int, flags: Int, repeatCount: Int): Boolean {
        if (keyCode != KeyEvent.KEYCODE_BUTTON_MODE) {
            // Another button on the same controller: this was a shortcut, not a wish to go Home.
            if (action == KeyEvent.ACTION_DOWN && pending.isNotEmpty()) find(deviceId)?.let {
                it.cancelled = true
                stopTimer(it)
            }
            return false
        }
        return when (action) {
            KeyEvent.ACTION_DOWN -> down(deviceId, repeatCount)
            KeyEvent.ACTION_UP -> up(deviceId, flags)
            else -> false
        }
    }

    /** Forget every press and its timer. */
    fun clear() {
        pending.forEach(::stopTimer)
        pending.clear()
    }

    private fun down(deviceId: Int, repeatCount: Int): Boolean {
        find(deviceId)?.let {
            // Repeats, and a second down while a hold is timing, are ignored. Any other new down means the
            // release was lost (Android keeps some from the service), so this is a press of its own.
            if (repeatCount > 0 || it.timer != null) return it.consumed
            pending.remove(it)
        }
        if (repeatCount > 0 || env.vendorId(deviceId) == NINTENDO_VENDOR || !env.canGoHome()) return false
        val consume = env.pressMode
        val press = Press(deviceId, consume)
        pending.add(press)
        if (!consume) {
            val timer = Runnable { held(press) }
            press.timer = timer
            env.postDelayed(timer, env.holdMs.coerceIn(HOLD_MIN_MS, HOLD_MAX_MS))
        }
        return consume
    }

    private fun up(deviceId: Int, flags: Int): Boolean {
        val press = find(deviceId) ?: return false
        pending.remove(press)
        stopTimer(press)
        if (press.consumed && !press.cancelled && flags and KeyEvent.FLAG_CANCELED == 0) {
            goHomeIf { true }
        }
        return press.consumed
    }

    private fun held(press: Press) {
        press.timer = null
        if (press in pending) goHomeIf { env.deviceExists(press.deviceId) && !env.pressMode }
    }

    /** Never throws: a failure here must not leave a consumed down with a passed up, or crash from the timer. */
    private inline fun goHomeIf(stillWanted: () -> Boolean) {
        try {
            if (stillWanted() && env.canGoHome()) env.goHome()
        } catch (e: Exception) {
            // Nothing to do; the service writes no log.
        }
    }

    private fun stopTimer(press: Press) {
        press.timer?.let(env::cancel)
        press.timer = null
    }

    private fun find(deviceId: Int): Press? {
        for (i in pending.indices) if (pending[i].deviceId == deviceId) return pending[i]
        return null
    }
}
