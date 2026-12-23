package app.wiis.launcher

import android.content.SharedPreferences
import androidx.core.content.edit
import app.wiis.emulator.GameKey
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardFile
import app.wiis.launcher.home.CollectionsFile
import app.wiis.launcher.home.Pins
import java.io.File

/**
 * Re-keys what was saved under a game's document URI (which changes when the ROM folder is picked
 * again) to its stable key (see [app.wiis.emulator.Game.stableKey]). Every function rewrites only
 * keys that still start with `content://`, so running it again changes nothing, and none of it
 * removes anything: a key that can't be translated stays as it was.
 */
object KeyMigration {
    /** Set in the "wiis" prefs once play time and pins have been re-keyed. */
    const val FLAG = "game_keys_v2"

    private fun key(k: String) = GameKey.migrate(k)

    fun rekeyPins(pins: List<String>): List<String> = pins.map(::key).distinct()

    fun rekeyCollections(file: CollectionsFile): CollectionsFile = file.copy(
        kept = file.kept.map { it.copy(added = it.added.map(::key).distinct(), removed = it.removed.map(::key).distinct()) },
        own = file.own.map { it.copy(games = it.games.map(::key).distinct()) },
    )

    fun rekeyBoard(file: BoardFile): BoardFile = file.copy(
        tiles = file.tiles.map { if (it.kind == Board.GAME) it.copy(ref = key(it.ref)) else it },
    )

    /** A tab-separated line whose first column is a game key (sessions.tsv, ra/matches.tsv). */
    fun rekeyTsvLine(line: String): String {
        val tab = line.indexOf('\t')
        if (tab <= 0) return line
        val first = line.substring(0, tab)
        if (!GameKey.isLegacy(first)) return line
        return GameKey.escape(key(first)) + line.substring(tab)
    }

    /** Copies [file] to `<name>.pre-keys` unless that copy exists already, before the file is rewritten. */
    fun backupOriginal(file: File) = GameKey.backupOriginal(file)

    /**
     * Play time (`pt:`, `lp:`) and pins in [prefs]: the new keys are written and the old ones removed
     * in one edit. When both exist, play time adds up, the last played is the later one and pins keep
     * their order without duplicates. Runs at every start and does nothing when no old-format key is left (so a backup restored later is migrated too); the flag only records that it has run.
     */
    fun migratePrefs(prefs: SharedPreferences) {
        val all = prefs.all
        val totals = HashMap<String, Long>()
        val lasts = HashMap<String, Long>()
        val remove = ArrayList<String>()
        for ((name, value) in all) {
            val isTotal = name.startsWith("pt:")
            val isLast = name.startsWith("lp:")
            if (!isTotal && !isLast) continue
            val old = name.substring(3)
            if (!GameKey.isLegacy(old)) continue
            val fresh = GameKey.ofUri(old) ?: continue
            val newName = name.substring(0, 3) + fresh
            val amount = (value as? Long) ?: continue
            remove += name
            if (isTotal) totals[newName] = (totals[newName] ?: prefs.getLong(newName, 0L)) + amount
            else lasts[newName] = maxOf(lasts[newName] ?: prefs.getLong(newName, 0L), amount)
        }
        val pins = prefs.getString("pinned_games", null)?.let { Pins.decode(it) }
        val newPins = pins?.let(::rekeyPins)?.takeIf { it != pins }
        if (remove.isEmpty() && newPins == null) {
            if (!prefs.getBoolean(FLAG, false)) prefs.edit { putBoolean(FLAG, true) }
            return
        }
        prefs.edit {
            totals.forEach { (k, v) -> putLong(k, v) }
            lasts.forEach { (k, v) -> putLong(k, v) }
            remove.forEach { remove(it) }
            if (newPins != null) putString("pinned_games", Pins.encode(newPins))
            putBoolean(FLAG, true)
        }
    }
}
