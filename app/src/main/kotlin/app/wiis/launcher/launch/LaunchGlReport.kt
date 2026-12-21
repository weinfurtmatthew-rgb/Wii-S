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

    fun shader(name: String, result: String) { shaders[name] = result.take(100) }

    /** A frame was drawn by [side] for run [runId]; the count starts again with a new run. */
    fun frame(side: LaunchSide, runId: Long) {
        if (runOf.put(side, runId) != runId) frames[side] = AtomicInteger()
        frames.getOrPut(side) { AtomicInteger() }.incrementAndGet()
    }

    fun error(t: Throwable) { lastError = (t.javaClass.simpleName + (t.message?.let { ": " + it.take(80) } ?: "")).take(120) }

    fun reset() { renderer = ""; version = ""; config = ""; lastError = ""; shaders.clear(); frames.clear(); runOf.clear() }

    /** The lines for the Report. */
    fun lines(): String = buildString {
        appendLine("  GL renderer: ${renderer.ifEmpty { "-" }}")
        appendLine("  GL version: ${version.ifEmpty { "-" }}")
        appendLine("  EGL config: ${config.ifEmpty { "-" }}")
        appendLine("  Shaders: " + (if (shaders.isEmpty()) "-" else shaders.toSortedMap().entries.joinToString("; ") { "${it.key} ${it.value}" }))
        appendLine("  Last renderer error: ${lastError.ifEmpty { "none" }}")
        append("  Frames in the last run: " + LaunchSide.entries.joinToString(", ") { "${it.name.lowercase()} ${frames[it]?.get() ?: 0}" })
    }
}
