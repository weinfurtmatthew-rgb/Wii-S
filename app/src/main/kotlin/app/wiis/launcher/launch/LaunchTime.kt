package app.wiis.launcher.launch

import android.os.SystemClock

/** The one clock both windows and the driver read: elapsed real time in ms, monotonic. Tests swap [source]. */
object LaunchTime {
    @Volatile var source: () -> Double = { SystemClock.elapsedRealtimeNanos() / 1_000_000.0 }
    fun now(): Double = source()
}
