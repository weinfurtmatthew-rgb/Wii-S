package app.wiis.emulator

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The game Wii-S last started in one emulator package. [signature] can hold file paths: it is never reported. */
@Serializable
data class OpenRecord(
    val packageName: String,
    val gameKey: String,
    val signature: String,
    val emulator: String,
    val vars: Map<String, String> = emptyMap(),
    val bootCount: Int,
    val updateTime: Long,
    val startedAtMillis: Long,
    /** The document URI it was started with: it changes when the ROM folder is picked again, the game does not. */
    val uri: String = "",
    /** The emulator was opened as an app since: the next Continue puts the game's screen back on top. */
    val openedAsApp: Boolean = false,
    /** The registry entry's launch template it was started from. */
    val launch: String = "",
) {
    /** False after a reboot, or once the emulator is updated or removed. */
    fun stillOpen(bootCount: Int, updateTime: Long?): Boolean = this.bootCount == bootCount && this.updateTime == updateTime
}

/**
 * Which game is open in each emulator, so A can go back into it. Wii-S can't ask whether an
 * emulator is still running: "open" means Wii-S started it, and nothing since says it has gone.
 * Kept in its own prefs (`wiis_open`, left out of backups); anything unreadable counts as nothing open.
 */
class OpenGames(
    private val prefs: SharedPreferences,
    /** How many times the device has booted. */
    val bootCount: () -> Int,
    /** When the package was last installed or updated; null when it isn't installed. */
    val updateTime: (String) -> Long?,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences("wiis_open", Context.MODE_PRIVATE),
        { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) },
        { pkg -> kotlin.runCatching { context.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrNull() },
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val _open = MutableStateFlow<Map<String, OpenRecord>>(emptyMap())

    /** Every open record, oldest first. */
    @Volatile var records: List<OpenRecord> = emptyList()
        private set

    /** The open games by [Game.stableKey]; a game open in two emulators shows the latest start. */
    val open: StateFlow<Map<String, OpenRecord>> = _open.asStateFlow()

    init { refresh() }

    /** The stored record for [packageName], open or not. */
    fun record(packageName: String): OpenRecord? =
        runCatching { prefs.getString(packageName, null)?.let { json.decodeFromString(OpenRecord.serializer(), it) } }.getOrNull()

    /** Drops what a reboot, an update or an uninstall has closed. */
    @Synchronized
    fun refresh() {
        val boot = bootCount()
        val stored = runCatching { prefs.all.keys.toList() }.getOrDefault(emptyList())
        val (open, gone) = stored.map { it to record(it) }.partition { (pkg, r) -> r != null && r.stillOpen(boot, updateTime(pkg)) }
        if (gone.isNotEmpty()) prefs.edit { gone.forEach { remove(it.first) } }
        records = open.mapNotNull { it.second }.sortedBy { it.startedAtMillis }
        _open.value = records.associateBy { it.gameKey }
    }

    /** Where [gameKey] is open, the latest start first. */
    fun openFor(gameKey: String): List<OpenRecord> = records.asReversed().filter { it.gameKey == gameKey }

    /**
     * Drops games started from a registry entry that has changed since (a Wii-S update): A would send
     * something else, which is a new start, so nothing may say Continue.
     */
    @Synchronized
    fun dropOutdated(launch: (emulator: String) -> String?) {
        records.filter { it.launch.isNotEmpty() && it.launch != launch(it.emulator) }.forEach { forget(it.packageName) }
    }

    /** A game was started: it replaces whatever was open in that package. */
    @Synchronized
    fun save(record: OpenRecord) {
        prefs.edit { putString(record.packageName, json.encodeToString(OpenRecord.serializer(), record)) }
        refresh()
    }

    /** [packageName] was closed: nothing is open there any more. */
    @Synchronized
    fun forget(packageName: String) {
        prefs.edit { remove(packageName) }
        refresh()
    }

    /** [packageName] was opened as an app (not through a game). */
    @Synchronized
    fun openedAsApp(packageName: String) {
        record(packageName)?.let { save(it.copy(openedAsApp = true)) }
    }
}
