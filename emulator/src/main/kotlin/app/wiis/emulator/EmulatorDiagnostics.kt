package app.wiis.emulator

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Checks every registry entry against what is actually installed. When a known package is
 * installed but its activity does not resolve, it lists the package's exported activities so the
 * registry can be corrected from a single report.
 */
class EmulatorDiagnostics(
    private val context: Context,
    private val registry: EmulatorRegistry,
    private val openGames: OpenGames? = null,
) {

    data class Row(
        val emulator: EmulatorDef,
        val installedPackage: String?,
        val versionName: String?,
        val activityResolves: Boolean,
        val exportedActivities: List<String>,
        /** The activity's `android:launchMode`, which decides what Android does when a game is sent again. */
        val launchMode: String? = null,
        /** Wii-S has a game it would go back into here. No title: the report gets shared. */
        val remembered: Boolean = false,
    )

    fun run(): List<Row> {
        val pm = context.packageManager
        openGames?.refresh()
        val open = openGames?.open?.value?.values.orEmpty().map { it.packageName }.toSet()
        return registry.emulators.map { def ->
            val installed = def.targets.firstOrNull { isInstalled(pm, it.`package`) }
            if (installed == null) {
                Row(def, null, null, false, emptyList())
            } else {
                val info = pm.getPackageInfo(installed.`package`, PackageManager.GET_ACTIVITIES)
                val activity = runCatching {
                    pm.getActivityInfo(ComponentName(installed.`package`, installed.activity), 0)
                }.getOrNull()
                val resolves = activity != null
                Row(
                    emulator = def,
                    installedPackage = installed.`package`,
                    versionName = info.versionName,
                    activityResolves = resolves,
                    exportedActivities = if (resolves) emptyList()
                    else info.activities.orEmpty().filter { it.exported }.map { it.name },
                    launchMode = activity?.let { launchModeName(it.launchMode) },
                    remembered = installed.`package` in open,
                )
            }
        }
    }

    private fun launchModeName(mode: Int) = when (mode) {
        ActivityInfo.LAUNCH_MULTIPLE -> "standard"
        ActivityInfo.LAUNCH_SINGLE_TOP -> "singleTop"
        ActivityInfo.LAUNCH_SINGLE_TASK -> "singleTask"
        ActivityInfo.LAUNCH_SINGLE_INSTANCE -> "singleInstance"
        ActivityInfo.LAUNCH_SINGLE_INSTANCE_PER_TASK -> "singleInstancePerTask"
        else -> "$mode"
    }

    private fun isInstalled(pm: PackageManager, pkg: String) =
        runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess

    fun report(rows: List<Row>): String = buildString {
        appendLine("== Emulators ==")
        for (r in rows) {
            val status = when {
                r.installedPackage == null -> "not installed"
                r.activityResolves -> "OK  ${r.installedPackage} v${r.versionName}"
                else -> "ACTIVITY MISSING  ${r.installedPackage} v${r.versionName}"
            }
            appendLine("${r.emulator.name.padEnd(12)} $status")
            r.exportedActivities.forEach { appendLine("    exported: $it") }
            if (r.installedPackage != null) {
                appendLine("    launch mode ${r.launchMode ?: "unknown"}, resume ${r.emulator.resume}, game remembered: ${if (r.remembered) "yes" else "no"}")
            }
        }
        // With this developer option on, Android closes a game the moment you leave it.
        val closing = Settings.Global.getInt(context.contentResolver, Settings.Global.ALWAYS_FINISH_ACTIVITIES, 0) != 0
        appendLine("Don't keep activities: ${if (closing) "on" else "off"}")
    }
}
