package app.wiis.launcher.launch

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * What the 3D renderers found out about the device, for Settings › Report: the GL strings, the EGL config, each shader's result, the last error's
 * class and how many frames each window drew in its last run. Written from the GL threads, read from the main thread. It holds no keys, paths or
 * game names: only driver strings, numbers, short compiler messages and error class names.
 */
object LaunchGlReport {
    @Volatile var renderer = ""
    @Volatile var version = ""
    @Volatile var config = ""
    @Volatile var lastError = ""
    private val shaders = ConcurrentHashMap<String, String>()
    private val frames = ConcurrentHashMap<LaunchSide, AtomicInteger>()
    private val runOf = ConcurrentHashMap<LaunchSide, Long>()

    @Volatile var probeMs = -1L
    private val facts = ConcurrentHashMap<LaunchSide, ConcurrentHashMap<String, String>>()
    private val notes = ConcurrentHashMap<LaunchSide, java.util.concurrent.CopyOnWriteArrayList<String>>()
    @Volatile var readback = "not tried"

    /** One fact about a window (surface, display, projection rectangle, phase, why it stopped), replacing the last of the same [key]. */
    fun fact(side: LaunchSide, key: String, value: String) { facts.getOrPut(side) { ConcurrentHashMap() }[key] = value.take(160) }

    /** A note about a window's last run (where the cartridge or card landed); at most 8 are kept. */
    fun note(side: LaunchSide, text: String) { val l = notes.getOrPut(side) { java.util.concurrent.CopyOnWriteArrayList() }; if (l.size < 8) l += text.take(120) }

    fun shader(name: String, result: String) { shaders[name] = result.take(100) }

    /** A frame was drawn by [side] for run [runId]; the count starts again with a new run. */
    fun frame(side: LaunchSide, runId: Long) {
        if (runOf.put(side, runId) != runId) frames[side] = AtomicInteger()
        frames.getOrPut(side) { AtomicInteger() }.incrementAndGet()
    }

    fun error(t: Throwable) { lastError = (t.javaClass.simpleName + (t.message?.let { ": " + it.take(80) } ?: "")).take(120) }

    /** A new run: its notes start again. */
    fun newRun(side: LaunchSide) { notes.remove(side) }

    fun reset() { probeMs = -1L; readback = "not tried"; facts.clear(); notes.clear(); renderer = ""; version = ""; config = ""; lastError = ""; shaders.clear(); frames.clear(); runOf.clear() }

    /** The lines for the Report. */
    fun lines(): String = buildString {
        appendLine("  GL renderer: ${renderer.ifEmpty { "-" }}")
        appendLine("  GL version: ${version.ifEmpty { "-" }}")
        appendLine("  EGL config: ${config.ifEmpty { "-" }}")
        appendLine("  Shaders: " + (if (shaders.isEmpty()) "-" else shaders.toSortedMap().entries.joinToString("; ") { "${it.key} ${it.value}" }))
        appendLine("  Last renderer error: ${lastError.ifEmpty { "none" }}")
        appendLine("  EGL probe on the main thread: ${if (probeMs < 0) "-" else "$probeMs ms"}; draw check (occlusion query): $readback")
        for (side in LaunchSide.entries) {
            val f = facts[side].orEmpty()
            appendLine("  ${side.name} window: surface ${f["surface"] ?: "-"}; display ${f["display"] ?: "-"}; world rectangle ${f["rect"] ?: "-"}")
            appendLine("    last phase ${f["phase"] ?: "-"}; stopped: ${f["stop"] ?: "-"}; GL view now: ${f["view"] ?: "not composed"}")
            notes[side]?.forEach { appendLine("    $it") }
        }
        append("  Frames in the last run: " + LaunchSide.entries.joinToString(", ") { "${it.name.lowercase()} ${frames[it]?.get() ?: 0}" })
    }
}
