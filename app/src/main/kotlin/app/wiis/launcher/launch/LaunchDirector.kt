package app.wiis.launcher.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.launch.LaunchTimeline
import app.wiis.designsystem.launch.SceneParams
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.LaunchResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the director asks of the screen's view model. All are called on the director's scope (the main thread in the app). */
interface LaunchOps {
    /** Builds and checks the launch (off the main thread). */
    suspend fun prepare(): EmulatorLauncher.Prepared

    /** Starts the prepared launch (off the main thread). */
    suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult

    /** The tile's pictures (its card and the box art), awaited a moment at most; null: draw the stand-ins. */
    suspend fun pictures(): LaunchPictures.Picture?

    /** A sound for the launch (the view model emits it so haptics and the menu-sound switch apply). */
    fun cue(event: UiEvent)

    /** The game started. */
    fun started(result: LaunchResult.Launched)

    /** The game could not start: the message shows (never a second error sound). */
    fun refused(result: LaunchResult)

    /** The sequence could not play (no first frame in time): launch the way Off does, with the veil. */
    fun fallback()

    /** The overlay is gone and the tile is back (or Home is stopped): the card is free again. */
    fun finished()
}

/**
 * Drives one launch sequence: the clock, the sounds, the click, the start of the game and the way out. Pure logic on [LaunchSequence]
 * with the real time passed in, so tests run it on virtual time. One director per view model.
 */
class LaunchDirector(
    private val scope: CoroutineScope,
    private val sequence: LaunchSequence,
    private val io: CoroutineDispatcher,
    private val now: () -> Double,
    private val pollMs: Long = 8,
) {

    /** Whether a sequence is running (any phase). */
    val active: Boolean get() = sequence.current != null

    /**
     * Starts [run]. False when one is already going (nothing changes). [singleWorld] makes the world for a bottom screen that
     * did not draw in time.
     */
    fun begin(run: LaunchRun, ops: LaunchOps, singleWorld: (LaunchRun) -> SceneParams): Boolean {
        if (!sequence.begin(run)) return false
        scope.launch { drive(run, ops, singleWorld) }
        return true
    }

    /** B: turns the sequence back if the click has not happened. True when it did. */
    fun cancel(ops: LaunchOps): Boolean {
        val r = sequence.current ?: return false
        val k = r.params.tokens
        if (!sequence.cancel(now(), k.reverseSpeed.toDouble())) return false
        ops.cue(UiEvent.Back)
        return true
    }

    /**
     * Home stopped or came back: the sequence ends at once. Before the click nothing is launched (the click never comes);
     * after it the game is already starting and nothing is undone.
     */
    fun end() {
        // The driver sees the run gone, tells the screen and stops; a new sequence is never confused with this one.
        sequence.end()
    }

    /** The 3D view of [side] is gone ([lost]) or back. A lost top view for too long before the click skips to it. */
    fun viewLost(side: LaunchSide, lost: Boolean) {
        if (side == LaunchSide.Top) sequence.viewLost(now(), lost)
    }

    private suspend fun drive(run0: LaunchRun, ops: LaunchOps, singleWorld: (LaunchRun) -> SceneParams) {
        val id = run0.id
        val k: LaunchTokens = run0.params.tokens
        val cues = LaunchTimeline.cues(k, run0.mode)
        var cueAt = 0
        val prep: Deferred<EmulatorLauncher.Prepared> = scope.async(io) {
            try { ops.prepare() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                // Never the exception's text: it may name a file.
                EmulatorLauncher.Prepared.Refused(LaunchResult.Failed(null, "Couldn't get it ready"))
            }
        }
        var start: Deferred<LaunchResult>? = null
        // The picture of the tile is waited for a moment; the first frame is not drawn before it is in or given up on.
        val pictures = scope.launch {
            val pic = if (run0.picturesReady) null else kotlinx.coroutines.withTimeoutOrNull(PICTURE_WAIT_MS) { ops.pictures() }
            if (!run0.picturesReady) sequence.setPictures(id, pic?.card, pic?.art)
        }
        var resultHandled = false
        var heldSince = Double.NaN
        var gaveUp = false
        var pendingMessage: LaunchResult? = null
        try {
            while (true) {
                val r = sequence.current
                if (r == null || r.id != id) { if (r == null) ops.finished(); return }
                val tNow = now()
                when (r.phase) {
                    LaunchPhase.Preroll -> {
                        if (tNow - r.startedAtMs >= k.prerollMs) {
                            if (r.topReady) {
                                // The bottom screen did not draw in time: the world is the top screen alone.
                                sequence.playSingleScreen(singleWorld(r), tNow)
                            } else if (sequence.drop(id)) {
                                prep.cancel()
                                ops.fallback()
                                return
                            }
                        }
                    }
                    LaunchPhase.Playing -> {
                        val clock = r.clock
                        if (clock != null) {
                            val t = clock.timeAt(tNow)
                            var reversed = false
                            // A top view lost for too long before the click: the click and the launch happen at once.
                            if (!r.seated && !r.lostAtMs.isNaN() && tNow - r.lostAtMs > LOST_LIMIT_MS) {
                                sequence.jumpToClick(tNow)
                                continue
                            }
                            // A launch that is refused is known in a few ms: the card flies back to its tile.
                            if (!r.seated && prep.isCompleted && !prep.isCancelled) {
                                val p = prep.await()
                                if (p is EmulatorLauncher.Prepared.Refused) {
                                    reversed = true
                                    when (sequence.fail(tNow, k.reverseSpeed.toDouble(), k.lateFailFadeMs.toDouble())) {
                                        LaunchSequence.Fail.Reversed -> { ops.cue(UiEvent.Bump); pendingMessage = p.result }
                                        LaunchSequence.Fail.Late, LaunchSequence.Fail.Early -> ops.refused(p.result)
                                        LaunchSequence.Fail.None -> Unit
                                    }
                                }
                            }
                            if (!reversed) {
                                // Sounds, each a little early to cover the audio's delay. The hum waits for the game to have started.
                                while (cueAt < cues.size && t >= cues[cueAt].atMs - k.soundLeadMs) {
                                    val cue = cues[cueAt]
                                    if (cue.event == "hum" && r.outcome != LaunchOutcome.Started) break
                                    cueFor(cue.event)?.let(ops::cue)
                                    cueAt++
                                }
                                // The click: the game starts here. Committing the seat and B are one step; exactly one wins.
                                if (!r.seated && t >= r.marks.click) {
                                    val p = prep.await()
                                    if (p is EmulatorLauncher.Prepared.Go) {
                                        if (sequence.commitSeat()) start = scope.async(io) {
                                            try { ops.start(p.ready) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                                                LaunchResult.Failed(p.ready.emulator, "Couldn't open it")
                                            }
                                        }
                                    } else if (p is EmulatorLauncher.Prepared.Refused) {
                                        when (sequence.fail(tNow, k.reverseSpeed.toDouble(), k.lateFailFadeMs.toDouble())) {
                                            LaunchSequence.Fail.Reversed -> { ops.cue(UiEvent.Bump); pendingMessage = p.result }
                                            LaunchSequence.Fail.Late, LaunchSequence.Fail.Early -> ops.refused(p.result)
                                            LaunchSequence.Fail.None -> Unit
                                        }
                                    }
                                    continue
                                }
                                val s = start
                                if (s != null && s.isCompleted && !resultHandled) {
                                    resultHandled = true
                                    val res = s.await()
                                    if (res is LaunchResult.Launched) {
                                        sequence.started(tNow)
                                        ops.started(res)
                                    } else {
                                        when (sequence.fail(tNow, k.reverseSpeed.toDouble(), k.lateFailFadeMs.toDouble())) {
                                            LaunchSequence.Fail.Reversed -> { ops.cue(UiEvent.Bump); pendingMessage = res }
                                            LaunchSequence.Fail.Late, LaunchSequence.Fail.Early -> ops.refused(res)
                                            LaunchSequence.Fail.None -> Unit
                                        }
                                    }
                                    continue
                                }
                                // The glow waits for the result: the cartridge rests seated with the LED lit, up to the wait cap.
                                if (r.seated && r.outcome == null && !gaveUp && !clock.isHeld && t >= r.marks.seatEnd) {
                                    if (sequence.holdClock(tNow)) heldSince = tNow
                                } else if (clock.isHeld && !heldSince.isNaN() && tNow - heldSince >= k.resultWaitMs) {
                                    sequence.resumeClock(tNow)
                                    heldSince = Double.NaN
                                    gaveUp = true
                                }
                                // Black holds until Home stops or the limit from A.
                                if (!clock.isHeld && tNow - r.startedAtMs >= k.holdMs && t >= r.marks.total) {
                                    sequence.release(tNow, k.releaseFadeMs.toDouble().coerceAtLeast(MIN_RELEASE_MS))
                                }
                            }
                        }
                    }
                    LaunchPhase.Reversing -> {
                        // Where the card is back at its tile: the message (a failure) shows and the picture goes.
                        if (sequence.finishReverse(tNow, 0.0)) {
                            pendingMessage?.let(ops::refused)
                            pendingMessage = null
                        }
                    }
                    LaunchPhase.Releasing -> {
                        if (sequence.finishRelease(tNow)) { ops.finished(); return }
                    }
                }
                delay(pollMs)
            }
        } finally {
            if (prep.isActive) prep.cancel()
            if (pictures.isActive) pictures.cancel()
        }
    }

    private fun cueFor(name: String): UiEvent? = when (name) {
        "whoosh" -> UiEvent.Whoosh
        "seat" -> UiEvent.Seat
        "hum" -> UiEvent.Hum
        else -> null
    }

    companion object {
        /** A top view gone this long before the click skips to it. */
        const val LOST_LIMIT_MS = 300.0
        const val MIN_RELEASE_MS = 300.0
        /** How long A waits for the tile's picture before the stand-in is drawn. */
        const val PICTURE_WAIT_MS = 120L

        /** The world with one screen, for the same run. */
        fun singleWorld(r: LaunchRun): SceneParams {
            val p = r.params
            return SceneParams(p.tokens, p.mode, p.family, p.dark, true, r.tileRect(), p.tileW, p.tileH)
        }
    }
}

/** The tile the run began from; null for a launch from the bottom screen's Play button. */
internal fun LaunchRun.tileRect(): app.wiis.designsystem.launch.TileRect? =
    if (params.fromPlay) null else app.wiis.designsystem.launch.TileRect(params.tileCx - params.tileW / 2, params.tileCy - params.tileH / 2, params.tileW, params.tileH)
