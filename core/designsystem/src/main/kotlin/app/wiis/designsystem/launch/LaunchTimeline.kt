package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTimes
import app.wiis.designsystem.LaunchTokens
import kotlin.math.abs

/** Which timeline plays. Off is today's instant launch and has no timeline. */
enum class LaunchMode { On, Short }

/** The absolute times, in ms from the first drawn 3D frame, that a [LaunchTimes] makes. */
class LaunchMarks(raw: LaunchTimes) {
    /** The times made safe (see [LaunchTimes.sanitized]), so the fade always ends after the click. */
    val times: LaunchTimes = raw.sanitized()
    val flyEnd = times.flyMs.toDouble()
    val unboxEnd = flyEnd + times.unboxMs
    val dropEnd = unboxEnd + times.dropMs
    val seatEnd = dropEnd + times.seatMs
    val click = dropEnd + times.clickMs
    val glowEnd = seatEnd + times.glowMs
    val fadeStart = times.fadeAtMs.toDouble()
    val total = fadeStart + times.fadeMs
}

/** A sound or haptic cue placed on the timeline. */
class LaunchCue(val event: String, val atMs: Double)

object LaunchTimeline {
    fun times(tokens: LaunchTokens, mode: LaunchMode): LaunchTimes = if (mode == LaunchMode.On) tokens.on else tokens.short
    fun marks(tokens: LaunchTokens, mode: LaunchMode) = LaunchMarks(times(tokens, mode))

    /** The sounds: a whoosh at the start of each fly (On has two), the click on seating, the hum with the glow. */
    fun cues(tokens: LaunchTokens, mode: LaunchMode): List<LaunchCue> {
        val m = marks(tokens, mode)
        val out = ArrayList<LaunchCue>(4)
        if (m.times.unboxMs > 0) out += LaunchCue("whoosh", 0.0)
        out += LaunchCue("whoosh", m.unboxEnd)
        out += LaunchCue("seat", m.click)
        out += LaunchCue("hum", m.seatEnd)
        return out
    }

    /** B cancels while the time is before the cancel limit and before the click; after the click nothing can. */
    fun canCancel(tokens: LaunchTokens, mode: LaunchMode, t: Double): Boolean {
        val m = marks(tokens, mode)
        return t < minOf(m.times.cancelUntilMs.toDouble(), m.click)
    }
}

/** Easing curves. Written so the workbench's JavaScript gets the same numbers (fixed iteration count, no library). */
object LaunchEase {
    fun clamp01(x: Double): Double = if (x < 0.0) 0.0 else if (x > 1.0) 1.0 else x
    fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
    fun smooth(x: Double): Double { val c = clamp01(x); return c * c * (3 - 2 * c) }
    fun outCubic(x: Double): Double { val c = 1 - clamp01(x); return 1 - c * c * c }

    /** CSS-style cubic bezier easing through (0,0) and (1,1) with controls (x1,y1) and (x2,y2). */
    fun bezier(x1: Double, y1: Double, x2: Double, y2: Double, x: Double): Double {
        val c = clamp01(x)
        if (c == 0.0 || c == 1.0) return c
        fun at(a: Double, b: Double, t: Double): Double { val u = 1 - t; return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t }
        var lo = 0.0
        var hi = 1.0
        for (i in 0 until 40) {
            val mid = (lo + hi) / 2
            if (at(x1, x2, mid) < c) lo = mid else hi = mid
        }
        return at(y1, y2, (lo + hi) / 2)
    }

    /** Compose's FastOutSlowInEasing. */
    fun std(x: Double): Double = bezier(0.4, 0.0, 0.2, 1.0, x)

    /** The drop's ease-in, (0.4, 0, 1, 1). */
    fun accel(x: Double): Double = bezier(0.4, 0.0, 1.0, 1.0, x)
}

/**
 * The shared clock of one sequence: time moves forward at 1x, and a failure or cancel turns it
 * round at [reverseSpeed]. A pure value, so both windows read the same instant, each at the start
 * of its own frame. Times are ms.
 */
class LaunchClock private constructor(
    private val anchorT: Double,
    private val anchorReal: Double,
    private val direction: Int,
    private val speed: Double,
    total: Double,
) {
    /** The length of the sequence; never negative. */
    val total: Double = if (total.isNaN() || total < 0.0) 0.0 else total

    constructor(startRealMs: Double, total: Double) : this(0.0, startRealMs, 1, 1.0, total)

    val reversing: Boolean get() = direction < 0

    /** The sequence time at real time [nowMs], clamped to 0..total. A clock never runs before its anchor. */
    fun timeAt(nowMs: Double): Double {
        if (nowMs.isNaN()) return anchorT.coerceIn(0.0, total)
        val elapsed = maxOf(0.0, nowMs - anchorReal)
        return (anchorT + direction * speed * elapsed).coerceIn(0.0, total)
    }

    /** Whether a reversing clock has got back to the start. */
    fun finishedReverse(nowMs: Double): Boolean = reversing && timeAt(nowMs) <= 0.0

    /** This clock turned round at [nowMs] to run backwards at [speed]x. Reversing again does nothing. */
    fun reversed(nowMs: Double, speed: Double): LaunchClock =
        if (reversing) this else LaunchClock(timeAt(nowMs), nowMs, -1, if (speed.isFinite() && speed > 0.0) speed else DEFAULT_REVERSE, total)

    /** This clock held still at [nowMs] (a launch that waits for its result). */
    fun held(nowMs: Double): LaunchClock = LaunchClock(timeAt(nowMs), nowMs, 1, 0.0, total)

    /** This clock running forward again at 1x from [nowMs] (after [held]). A reversing clock does not turn forward again. */
    fun resumed(nowMs: Double): LaunchClock = if (reversing) this else LaunchClock(timeAt(nowMs), nowMs, 1, 1.0, total)

    /** This clock running forward at 1x from sequence time [toT] at [nowMs] (a jump, for a view that was lost). */
    fun seeked(nowMs: Double, toT: Double): LaunchClock = if (reversing) this else LaunchClock(if (toT.isNaN()) 0.0 else toT.coerceIn(0.0, total), nowMs, 1, 1.0, total)

    /** Whether time stands still (held). */
    val isHeld: Boolean get() = speed == 0.0

    companion object {
        /** The reverse speed used when a theme's is not a positive number. */
        const val DEFAULT_REVERSE = 1.5
    }

    /** Two windows sampling at [aMs] and [bMs] see times at most this far apart. */
    fun skew(aMs: Double, bMs: Double): Double = abs(timeAt(aMs) - timeAt(bMs))
}
