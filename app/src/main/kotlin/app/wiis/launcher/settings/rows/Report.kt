package app.wiis.launcher.settings.rows

import app.wiis.designsystem.title
import android.content.Context
import app.wiis.launcher.AppGraph
import app.wiis.launcher.BuildConfigInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Moved from the 0.6 System screen: the text report (Settings › Report a problem), and box art's status line. */

fun artSummary(s: app.wiis.emulator.art.ArtStatus): String = when {
    s.running -> "Checking ${s.checked} of ${s.total}…"
    s.total == 0 -> "No games yet."
    else -> buildString {
        append("Art for ${s.found} of ${s.total} games")
        if (s.byProvider.isNotEmpty()) append(" (" + s.byProvider.entries.joinToString { "${providerLabel(it.key)} ${it.value}" } + ")")
        if (s.missingBySystem.isNotEmpty()) append(". Missing: " + s.missingBySystem.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" })
    }
}

private fun providerLabel(id: String) = when (id) {
    "libretro" -> "libretro"
    "folder" -> "your folder"
    "steamgriddb" -> "SteamGridDB"
    else -> id
}

fun buildReport(context: Context, g: AppGraph): String = buildString {
    val probe = g.displayProbe
    appendLine("Wii-s report — ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
    appendLine("Launcher ${BuildConfigInfo.versionName(context)}")
    appendLine(probe.deviceSummary())
    appendLine()
    appendLine("== Displays ==")
    probe.displays().forEach { d ->
        appendLine("#${d.id} \"${d.name}\" ${d.widthPx}x${d.heightPx} @${"%.0f".format(d.refreshHz)}Hz ${d.densityDpi}dpi ${d.state}")
        appendLine("    flags: ${d.flags.joinToString(" ")}")
        appendLine("    modes: ${d.supportedModes.joinToString(" ")}")
    }
    appendLine()
    appendLine("== Home resolution ==")
    append(probe.homeResolution())
    val c = g.shared.companion.value
    appendLine(if (c != null) "Companion: RUNNING on display ${c.displayId}, mode ${c.mode}" else "Companion: NOT visible")
    appendLine("Bottom screen method: ${g.bottomMethod.value}")
    appendLine("Last placement: ${g.companionPlacer.lastAttempt}")
    appendLine("Bottom screen picked: ${g.companionPlacer.secondaryDisplayId() ?: "none"}")
    appendLine("Home button: ${if (g.systemControls.access.value.homeButton) "on" else "off"}")
    appendLine()
    append(g.perf.report(probe.displays().firstOrNull { it.id == 0 }?.refreshHz))
    appendLine()
    appendLine("== Theme ==")
    val spec = g.themes.spec.value
    appendLine("${spec.title} (${if (g.themes.isImported) "imported" else "built-in"}), schema ${spec.schema}")
    appendLine("Fonts: ${g.fonts.status.value}")
    appendLine("Launch animation: ${g.effectiveLaunchSetting().title}")
    appendLine(g.shared.launchRenderer.value.line())
    appendLine(app.wiis.launcher.launch.LaunchGlReport.lines())
    appendLine("Sounds: ${if (g.sounds.menuSoundsOn(g.themes.theme.value.sounds.enabled)) "on" else "off"}${if (g.sounds.forceOn.value) " (turned on on this device)" else if (g.sounds.muted.value) " (turned off on this device)" else ""}; your files: ${g.sounds.custom.value.keys.joinToString().ifEmpty { "none" }}")
    appendLine()
    appendLine("== Box art ==")
    appendLine(artSummary(g.art.status.value))
    g.art.status.value.lastError?.let { appendLine("Last problem: $it") }
    appendLine("Sources: " + listOfNotNull(g.artFolder?.let { "your folder" }, "libretro".takeIf { g.artLibretro }, "SteamGridDB".takeIf { g.steamGridKey != null }).joinToString().ifEmpty { "none" } + if (g.artEnabled) "" else " (box art off)")
    appendLine()
    append(g.diagnostics.report(g.diagnostics.run()))
    appendLine()
    appendLine("== Library ==")
    val lib = g.libraryStore.load()
    if (lib == null) appendLine("No ROM folder scanned yet") else {
        appendLine("${lib.games.size} games from ${lib.rootUri}")
        lib.games.groupingBy { it.systemId }.eachCount().forEach { (s, n) -> appendLine("  $s: $n") }
        if (lib.unrecognized.isNotEmpty()) {
            appendLine("Skipped (not recognised): " + lib.unrecognized.entries.sortedByDescending { it.value }.joinToString { "${it.key}: ${it.value}" })
        }
    }
}

fun saveReport(context: Context, report: String): String? = runCatching {
    val dir = context.getExternalFilesDir(null) ?: return null
    File(dir, "wii-s-report.txt").apply { writeText(report) }.absolutePath
}.getOrNull()
