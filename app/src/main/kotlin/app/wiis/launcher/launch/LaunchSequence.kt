package app.wiis.launcher.launch

import android.graphics.Bitmap
import app.wiis.designsystem.launch.LaunchClock
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.LaunchTimeline
import app.wiis.designsystem.launch.SceneParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where one launch sequence is. */
enum class LaunchPhase {
    /** A was pressed; the 3D windows have not yet drawn their first frame. The tile is still shown and the keys are locked. */
    Preroll,
    /** The clock runs forward (or is held while the result of the start is awaited). The tile is hidden. */
    Playing,
    /** B or a failed launch: the clock runs backwards to the tile. */
    Reversing,
    /** The black (or the reversed picture) fades out over Home. */
    Releasing,
}

/** Why a sequence turns back. */
enum class LaunchTurn { Cancel, Failure }

/** What the start of the game came to. */
enum class LaunchOutcome { Started, Failed }

/** The two 3D windows. */
enum class LaunchSide { Top, Bottom }

/**
 * One launch sequence, as an immutable value: every change makes a new one, so two threads can never see a half-changed
 * sequence. The time is not in it; it is read from [clock] against the real clock by whoever draws.
 */
class LaunchRun(
    val id: Long,
    val gameKey: String,
    val title: String,
    val params: SceneParams,
    /** The system colour as ARGB, for the placeholders, the glow and the LED. */
    val systemColor: Int,
    /** The tile's corner radius in world dp, for the card. */
    val cardRadiusDp: Float,
    /** The tile's picture (premultiplied ARGB), or null: a plain console-colour card is drawn. */
    val card: Bitmap?,
    /** The box art for the label, or null: the card's picture is used, else a plain console-colour label. */
    val art: Bitmap?,
    /** The pictures are in (or given up on): nothing is drawn before, so the card never shows as a stand-in and then changes. */
    val picturesReady: Boolean = true,
    /** Real time (ms) of the press. */
    val startedAtMs: Double,
    val phase: LaunchPhase = LaunchPhase.Preroll,
    val topReady: Boolean = false,
    val bottomReady: Boolean = false,
    /** A bottom screen is expected to draw; false for the single-screen world. */
    val needsBottom: Boolean = false,
    /** Null until the first frame. */
    val clock: LaunchClock? = null,
    /** The click has happened: the game's start has been (or is being) asked for. */
    val seated: Boolean = false,
    val outcome: LaunchOutcome? = null,
    val turn: LaunchTurn? = null,
    /** When the top view was lost (ms), or NaN while it is there. */
    val lostAtMs: Double = Double.NaN,
    val releaseAtMs: Double = Double.NaN,
    val releaseFadeMs: Double = 300.0,
) {
    val mode: LaunchMode get() = params.mode
    val marks get() = params.marks

    internal fun copy(
        phase: LaunchPhase = this.phase, topReady: Boolean = this.topReady, bottomReady: Boolean = this.bottomReady,
        needsBottom: Boolean = this.needsBottom, params: SceneParams = this.params, clock: LaunchClock? = this.clock, seated: Boolean = this.seated,
        outcome: LaunchOutcome? = this.outcome, turn: LaunchTurn? = this.turn, lostAtMs: Double = this.lostAtMs,
        releaseAtMs: Double = this.releaseAtMs, releaseFadeMs: Double = this.releaseFadeMs,
        card: Bitmap? = this.card, art: Bitmap? = this.art, picturesReady: Boolean = this.picturesReady,
    ) = LaunchRun(id, gameKey, title, params, systemColor, cardRadiusDp, card, art, picturesReady, startedAtMs, phase, topReady, bottomReady, needsBottom, clock, seated, outcome, turn, lostAtMs, releaseAtMs, releaseFadeMs)

    /** The sequence time at real time [nowMs], or 0 before the first frame. */
    fun timeAt(nowMs: Double): Double = clock?.timeAt(nowMs) ?: 0.0

    /** The tile is hidden (the 3D card stands in for it) from the first frame until the sequence is over or turned back to it. */
    val hidesTile: Boolean get() = phase == LaunchPhase.Playing || phase == LaunchPhase.Reversing
}

/**
 * The launch sequence's state machine, shared by both windows (it lives in the shared state). One run at a time. Every change is
 * one atomic compare-and-set on an immutable [LaunchRun], so "the click" and "B" can never both win, and a reader never sees a half-done change.
 *
 * Pure Kotlin apart from the bitmaps it carries: the driver ([LaunchDirector]) calls it with the real time, and the 3D views read [current].
 */
class LaunchSequence {
    private val state = MutableStateFlow<LaunchRun?>(null)

    /** The run now, for the tile (hide), the keys (lock) and the views (draw). Null: no sequence. */
    val run: StateFlow<LaunchRun?> = state.asStateFlow()
    val current: LaunchRun? get() = state.value

    private var nextId = 0L
    fun newId(): Long = synchronized(this) { ++nextId }

    private inline fun change(edit: (LaunchRun) -> LaunchRun?): Boolean {
        while (true) {
            val c = state.value ?: return false
            val n = edit(c) ?: return false
            if (state.compareAndSet(c, n)) return true
        }
    }

    /** The tile's pictures arrived (or none came in time): the first frame may be drawn. Only before the clock starts. */
    fun setPictures(runId: Long, card: Bitmap?, art: Bitmap?): Boolean = change { r ->
        if (r.id != runId || r.picturesReady) null else r.copy(card = card ?: r.card, art = art ?: r.art, picturesReady = true)
    }

    /** Starts [run] if none is in progress. False: one is, and nothing changes (a second A does nothing). */
    fun begin(run: LaunchRun): Boolean = state.compareAndSet(null, run)

    /** A view drew its first frame of this run. The clock starts once every window the run needs has drawn. Cheap when there is nothing to do. */
    fun frameDrawn(side: LaunchSide, runId: Long, nowMs: Double): Boolean {
        val c = state.value ?: return false
        if (c.id != runId || c.phase != LaunchPhase.Preroll || !c.picturesReady) return false
        if (side == LaunchSide.Top && c.topReady || side == LaunchSide.Bottom && c.bottomReady) return false
        return change { r ->
            if (r.id != runId || r.phase != LaunchPhase.Preroll || !r.picturesReady) return@change null
            val top = r.topReady || side == LaunchSide.Top
            val bottom = r.bottomReady || side == LaunchSide.Bottom
            val go = top && (bottom || !r.needsBottom)
            r.copy(topReady = top, bottomReady = bottom, phase = if (go) LaunchPhase.Playing else LaunchPhase.Preroll, clock = if (go) LaunchClock(nowMs, r.marks.total) else null)
        }
    }

    /** The bottom window did not draw in time: play in the single-screen world instead (the top has drawn). [params] is that world's. */
    fun playSingleScreen(params: SceneParams, nowMs: Double): Boolean = change { r ->
        if (r.phase != LaunchPhase.Preroll || !r.topReady) return@change null
        r.copy(phase = LaunchPhase.Playing, needsBottom = false, params = params, clock = LaunchClock(nowMs, params.marks.total))
    }

    /** The run is dropped without a trace (no first frame in time): the game launches the old way. Only before the clock starts. */
    fun drop(runId: Long): Boolean {
        val c = state.value ?: return false
        return c.id == runId && c.phase == LaunchPhase.Preroll && state.compareAndSet(c, null)
    }

    /** B before the click: the clock turns back. Wins or loses against [commitSeat] in one step. */
    fun cancel(nowMs: Double, reverseSpeed: Double): Boolean = change { r ->
        val clock = r.clock
        if (r.phase != LaunchPhase.Playing || r.seated || clock == null) return@change null
        if (!LaunchTimeline.canCancel(r.params.tokens, r.mode, clock.timeAt(nowMs))) return@change null
        r.copy(phase = LaunchPhase.Reversing, turn = LaunchTurn.Cancel, clock = clock.reversed(nowMs, reverseSpeed))
    }

    /** The click: from here the game's start is asked for and B does nothing. False: the sequence was cancelled, failed or ended first. */
    fun commitSeat(): Boolean = change { r ->
        if (r.phase != LaunchPhase.Playing || r.seated) null else r.copy(seated = true)
    }

    /**
     * The launch could not start: before the click or after it, the clock turns back and the card returns to its tile
     * ([Fail.Reversed]). Before the first frame there is nothing drawn to turn back ([Fail.Early]); once the screen is already
     * black there is nothing to run back through, so the overlay just fades out ([Fail.Late]). [Fail.None]: nothing was running or it was already turning back.
     */
    fun fail(nowMs: Double, reverseSpeed: Double, lateFadeMs: Double): Fail {
        var result = Fail.None
        change { r ->
            result = Fail.None
            if (r.phase == LaunchPhase.Reversing || r.phase == LaunchPhase.Releasing) return@change null
            val clock = r.clock
            if (r.phase == LaunchPhase.Preroll || clock == null) {
                result = Fail.Early
                // No picture yet: nothing to turn back.
                return@change r.copy(phase = LaunchPhase.Releasing, turn = LaunchTurn.Failure, outcome = LaunchOutcome.Failed, releaseAtMs = nowMs, releaseFadeMs = 0.0)
            }
            val black = r.marks.total - 1e-6
            if (clock.timeAt(nowMs) >= black) {
                result = Fail.Late
                r.copy(phase = LaunchPhase.Releasing, turn = LaunchTurn.Failure, outcome = LaunchOutcome.Failed, releaseAtMs = nowMs, releaseFadeMs = lateFadeMs)
            } else {
                result = Fail.Reversed
                r.copy(phase = LaunchPhase.Reversing, turn = LaunchTurn.Failure, outcome = LaunchOutcome.Failed, clock = clock.reversed(nowMs, reverseSpeed))
            }
        }
        return result
    }

    enum class Fail { None, Early, Reversed, Late }

    /** The game started: the glow may go on (the clock runs again if it was held). */
    fun started(nowMs: Double): Boolean = change { r ->
        if (r.phase != LaunchPhase.Playing || r.outcome != null) return@change null
        val c = r.clock
        r.copy(outcome = LaunchOutcome.Started, clock = if (c != null && c.isHeld) c.resumed(nowMs) else c)
    }

    /** The result is late: the clock waits at the end of the seat for it. */
    fun holdClock(nowMs: Double): Boolean = change { r ->
        val c = r.clock
        if (r.phase != LaunchPhase.Playing || c == null || c.isHeld || r.outcome != null) null else r.copy(clock = c.held(nowMs))
    }

    /** The result took too long: the glow goes on anyway (the outcome is still to come). */
    fun resumeClock(nowMs: Double): Boolean = change { r ->
        val c = r.clock
        if (r.phase != LaunchPhase.Playing || c == null || !c.isHeld) null else r.copy(clock = c.resumed(nowMs))
    }

    /** A turned-back clock has reached the tile: the picture fades out over Home. */
    fun finishReverse(nowMs: Double, fadeMs: Double): Boolean = change { r ->
        val c = r.clock
        if (r.phase != LaunchPhase.Reversing || c == null || !c.finishedReverse(nowMs)) null
        else r.copy(phase = LaunchPhase.Releasing, releaseAtMs = nowMs, releaseFadeMs = fadeMs)
    }

    /** The black has been held long enough (or Home let go of the screen): the overlay fades out. */
    fun release(nowMs: Double, fadeMs: Double): Boolean = change { r ->
        if (r.phase != LaunchPhase.Playing) null else r.copy(phase = LaunchPhase.Releasing, releaseAtMs = nowMs, releaseFadeMs = fadeMs)
    }

    // ---- the draw verdicts of the windows, as one count for the launch ----------------------------------

    private var verdictRun = -1L
    private var runPassed = false
    private var runVerdict = false
    private var inARow = 0

    /** Closes the books on the run before [runId] when a new one is named: one that passed and had no verdict (in any window) ends the count of launches in a row with one. */
    private fun accountFor(runId: Long) {
        if (runId == verdictRun) return
        if (runPassed && !runVerdict) inARow = 0
        verdictRun = runId; runPassed = false; runVerdict = false
    }

    /** Launch animation was turned Off: what the draw checks found is forgotten (the next On is a fresh start). */
    @Synchronized fun resetVerdicts() { verdictRun = -1L; runPassed = false; runVerdict = false; inARow = 0 }

    /** A window's draw check passed on run [runId]. */
    @Synchronized fun passedOn(runId: Long) { accountFor(runId); runPassed = true }

    /** A window gave run [runId] a verdict; how many launches in a row have had one (a run counts once, however many windows give one). */
    @Synchronized fun verdictOn(runId: Long): Int {
        accountFor(runId)
        if (!runVerdict) { runVerdict = true; inARow++ }
        return inARow
    }

    /** The top view is gone (NaN: back). */
    fun viewLost(nowMs: Double, lost: Boolean): Boolean = change { r ->
        if (lost == !r.lostAtMs.isNaN()) null else r.copy(lostAtMs = if (lost) nowMs else Double.NaN)
    }

    /** Skips ahead to the click (a view that was gone too long): the clock jumps to the click and [commitSeat] follows. */
    fun jumpToClick(nowMs: Double): Boolean = change { r ->
        val c = r.clock
        if (r.phase != LaunchPhase.Playing || r.seated || c == null) null else r.copy(clock = c.seeked(nowMs, r.marks.click), lostAtMs = Double.NaN)
    }

    /** Ends the run at once, whatever its phase. True when one was ended. */
    fun end(): Boolean { while (true) { val c = state.value ?: return false; if (state.compareAndSet(c, null)) return true } }

    /** Ends the run [runId] only. */
    fun end(runId: Long): Boolean {
        val c = state.value ?: return false
        return c.id == runId && state.compareAndSet(c, null)
    }

    /** The release fade is over. */
    fun finishRelease(nowMs: Double): Boolean {
        val c = state.value ?: return false
        if (c.phase != LaunchPhase.Releasing || nowMs < c.releaseAtMs + c.releaseFadeMs) return false
        return state.compareAndSet(c, null)
    }
}
