package app.wiis.launcher.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import android.view.View
import app.wiis.emulator.art.SaveGuard
import app.wiis.emulator.art.TooBigException
import app.wiis.emulator.art.copyCapped
import app.wiis.emulator.art.writeAtomically
import app.wiis.launcher.SaveFailedException
import app.wiis.launcher.BackgroundErrors
import app.wiis.designsystem.HapticTokens
import app.wiis.designsystem.DEFAULT_HAPTICS
import app.wiis.designsystem.DEFAULT_SOUNDS
import app.wiis.designsystem.LAUNCH_SOUND_EVENTS
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.UiFeedback
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Interface sounds. Each event plays either your own audio file (imported on the device) or the
 * theme's synthesised sound, rendered to a WAV once and played through SoundPool for low latency.
 */
class SoundEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    /** Turns a sound spec into WAV bytes; tests swap it to make one sound fail. */
    private val render: (app.wiis.designsystem.SynthSpec) -> ByteArray = { Synth.wav(Synth.render(it)) },
) {
    private val customDir = File(context.filesDir, "sounds").apply { mkdirs() }
    private val renderDir = File(context.cacheDir, "synth").apply { mkdirs() }
    // A pick that was cut short by the process dying leaves its copy behind.
    init { customDir.listFiles()?.filter { it.extension == "tmp" && it.path !in importing }?.forEach { it.delete() } }
    private val prefs = context.getSharedPreferences("sounds", Context.MODE_PRIVATE)
    private val lock = Mutex()

    @Volatile private var pool: SoundPool? = null
    @Volatile private var ids: Map<String, Int> = emptyMap()
    @Volatile private var tokens = SoundTokens()
    @Volatile private var suppressMoveUntil = 0L
    // The newest action on an event always wins. Each clear or import bumps the event's counter; [cleared] holds the events whose newest
    // action is a clear. A rebuild notes the counters when it starts, so it can tell an action made while it ran from one it already saw.
    private val actionLock = Any()
    private val actions = HashMap<String, Int>()
    private val cleared = HashSet<String>()

    private val _muted = MutableStateFlow(prefs.getBoolean(KEY_MUTED, false))
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _custom = MutableStateFlow(customFiles())
    /** event -> your file's name, for events that use your own sound. */
    val custom: StateFlow<Map<String, String>> = _custom.asStateFlow()

    /** The events that have a sound loaded right now (for tests). */
    internal val loadedEvents: Set<String> get() = ids.keys

    fun apply(sounds: SoundTokens) {
        tokens = sounds
        reload()
    }

    fun setMuted(value: Boolean) {
        prefs.edit { putBoolean(KEY_MUTED, value) }
        _muted.value = value
    }

    private val _forceOn = MutableStateFlow(prefs.getBoolean(KEY_FORCE_ON, false))
    /** Menu sounds were turned on on this device: they play even when the theme turns sounds off. */
    val forceOn: StateFlow<Boolean> = _forceOn.asStateFlow()

    /** Settings › Menu sounds: on (even over a theme that has sounds off) or off. */
    fun setMenuSounds(on: Boolean) {
        prefs.edit { putBoolean(KEY_MUTED, !on); putBoolean(KEY_FORCE_ON, on) }
        _muted.value = !on
        _forceOn.value = on
    }

    /** Whether menu sounds play, for a theme whose sounds are [themeEnabled]. */
    fun menuSoundsOn(themeEnabled: Boolean, muted: Boolean = _muted.value, forceOn: Boolean = _forceOn.value): Boolean =
        menuSoundsPlay(themeEnabled, muted, forceOn)

    /** Quiet the focus "move" sound briefly, e.g. while a screen restores focus on its own. */
    fun quietMoves(ms: Long = 400) {
        suppressMoveUntil = SystemClock.uptimeMillis() + ms
    }

    fun movesQuiet(): Boolean = SystemClock.uptimeMillis() < suppressMoveUntil

    fun play(event: String, force: Boolean = false) {
        if (!force && !menuSoundsOn(tokens.enabled)) return
        if (!force && event == "move" && SystemClock.uptimeMillis() < suppressMoveUntil) return
        val id = ids[event] ?: return
        val perEvent = if (_custom.value.containsKey(event)) tokens.events[event]?.volume ?: 1f else 1f
        val volume = (tokens.volume * perEvent).coerceIn(0f, 1f)
        pool?.play(id, volume, volume, 1, 0, 1f)
    }

    /**
     * Copies an audio file you picked into app storage and uses it for [event]. The copy goes to a
     * .tmp file first, so a refused or failed pick leaves the sound that was there.
     */
    fun importCustom(event: String, uri: Uri): Result<String> = runCatching {
        require(event in SOUND_EVENTS)
        val name = displayName(uri) ?: "sound"
        val ext = name.substringAfterLast('.', "").lowercase().takeIf { it in AUDIO_EXTENSIONS } ?: "ogg"
        val target = File(customDir, "$event.$ext")
        val tmp = File(customDir, target.name + ".tmp")
        importing += tmp.path
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Couldn't open that file.")
            val size = input.use { source ->
                customDir.mkdirs()
                val out = try { tmp.outputStream() } catch (e: java.io.IOException) { throw SaveFailedException(SOUND_SAVE_FAILED) }
                out.use { copyCapped(source, SaveGuard(out) { SaveFailedException(SOUND_SAVE_FAILED) }, MAX_CUSTOM_BYTES) }
            }
            require(size > 0) { "Pick a short sound (under 5 MB)." }
            try {
                java.nio.file.Files.move(
                    tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (e: java.io.IOException) {
                throw SaveFailedException(SOUND_SAVE_FAILED)
            }
        } catch (e: TooBigException) {
            throw IllegalArgumentException("Pick a short sound (under 5 MB).")
        } finally {
            tmp.delete()
            importing -= tmp.path
        }
        customDir.listFiles()?.filter { it.nameWithoutExtension == event && it.name != target.name }?.forEach { it.delete() }
        prefs.edit { putString("name_$event", name) }
        synchronized(actionLock) { actions[event] = (actions[event] ?: 0) + 1; cleared -= event }
        _custom.value = customFiles()
        reload()
        name
    }

    fun clearCustom(event: String) {
        customDir.listFiles()?.filter { it.nameWithoutExtension == event }?.forEach { it.delete() }
        prefs.edit { remove("name_$event") }
        synchronized(actionLock) { actions[event] = (actions[event] ?: 0) + 1; cleared += event }
        ids = ids - event
        _custom.value = customFiles()
        reload()
    }

    private fun customFile(event: String): File? =
        customDir.listFiles()?.firstOrNull { it.extension != "tmp" && it.nameWithoutExtension == event }

    private fun customFiles(): Map<String, String> =
        customDir.listFiles().orEmpty()
            .filter { it.extension != "tmp" && it.nameWithoutExtension in SOUND_EVENTS }
            .associate { it.nameWithoutExtension to (prefs.getString("name_${it.nameWithoutExtension}", null) ?: it.name) }

    private fun reload() {
        scope.launch(Dispatchers.IO) {
            try {
                lock.withLock { rebuild() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Sounds are a nicety: a full disk or a bad sound must never stop the launcher.
                BackgroundErrors.report(e)
            }
        }
    }

    /** Builds a pool from the custom files and the theme's synthesised sounds; one bad event stays silent, the rest load. */
    private fun rebuild() {
        // What this build starts from; a clear or import that lands while it runs is judged against it at the end.
        val seen = synchronized(actionLock) { HashMap(actions) }
        val newPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        try {
            val newIds = HashMap<String, Int>()
            var failed = false
            for (event in SOUND_EVENTS) {
                try {
                    val file = soundFile(event) ?: continue
                    newIds[event] = newPool.load(file.path, 1)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    failed = true
                    BackgroundErrors.report(e)
                }
            }
            if (failed && newIds.isEmpty() && pool != null) {
                // Nothing rendered this time: the sounds that were playing keep playing, except one whose own sound was just cleared.
                newPool.release()
                ids = ids - synchronized(actionLock) { HashSet(cleared) }
                return
            }
            val old = pool
            pool = newPool
            // A clear that came in while this build ran may have been listed before its file was deleted: that event stays silent.
            // An event whose newest action is a clear that came in during this build stays silent (the build may have listed its file
            // before it was deleted); one cleared before the build started is reflected in it, so its mark is dropped.
            val silent = synchronized(actionLock) {
                val during = cleared.filter { (actions[it] ?: 0) != (seen[it] ?: 0) }.toSet()
                cleared.removeAll(cleared - during)
                during
            }
            ids = newIds - silent
            old?.release()
        } catch (e: Throwable) {
            // The old pool stays; this half-built one goes.
            runCatching { newPool.release() }
            throw e
        }
    }

    private fun soundFile(event: String): File? =
        // A theme file from before the launch sounds has no whoosh, seat or hum: they come from the defaults.
        customFile(event) ?: (tokens.events[event] ?: DEFAULT_SOUNDS[event]?.takeIf { event in LAUNCH_SOUND_EVENTS })?.let { spec ->
            File(renderDir, "$event-${spec.hashCode().toUInt()}.wav").also {
                if (!it.exists()) writeAtomically(it, render(spec), makeDirs = false)
            }
        }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private companion object {
        /** Copies being made right now (by any engine in this process), so a new engine's cleanup of leftovers leaves them alone. */
        val importing: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        const val KEY_MUTED = "muted"
        const val KEY_FORCE_ON = "force_on"
        const val MAX_CUSTOM_BYTES = 5L * 1024 * 1024
        const val SOUND_SAVE_FAILED = "Couldn't save that sound. The storage may be full."
        val AUDIO_EXTENSIONS = setOf("ogg", "wav", "mp3", "m4a", "aac", "flac", "opus")
    }
}

/** Sound plus the theme's haptic for each interface event. */
class AppFeedback(
    private val engine: SoundEngine,
    private val view: View,
    private val haptics: HapticTokens,
) : UiFeedback {
    override fun emit(event: UiEvent) {
        if (event == UiEvent.Move && engine.movesQuiet()) return
        engine.play(event.key)
        if (!haptics.enabled) return
        val constant = when (haptics.events[event.key] ?: DEFAULT_HAPTICS[event.key]) {
            "light" -> HapticFeedbackConstants.CLOCK_TICK
            "medium" -> HapticFeedbackConstants.KEYBOARD_TAP
            "heavy" -> HapticFeedbackConstants.LONG_PRESS
            else -> return
        }
        view.performHapticFeedback(constant)
    }
}

/** The rule behind "Menu sounds: On": not turned off here, and the theme has them on or they were turned on here. */
fun menuSoundsPlay(themeEnabled: Boolean, muted: Boolean, forceOn: Boolean): Boolean = !muted && (themeEnabled || forceOn)
