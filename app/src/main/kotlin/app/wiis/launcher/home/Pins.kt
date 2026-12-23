package app.wiis.launcher.home

import app.wiis.emulator.Game
import app.wiis.emulator.GameKey

/**
 * Games pinned to the Home screen's bottom row with X. Kept as their stable keys (see Game.stableKey), newest first, so a new
 * pin shows at the start of the row. A pin whose game is missing (card out, folder changed) stays
 * saved and comes back with the game.
 */
object Pins {
    /** Pins [key] at the front, or unpins it if it was pinned. */
    fun toggle(pins: List<String>, key: String): List<String> = if (key in pins) pins - key else listOf(key) + pins

    /** The pinned games that are in the library, in pin order. */
    fun resolve(pins: List<String>, games: List<Game>): List<Game> {
        if (pins.isEmpty()) return emptyList()
        val byKey = games.associateBy { it.stableKey }
        return pins.mapNotNull(byKey::get)
    }

    fun encode(pins: List<String>): String = pins.joinToString("\n") { GameKey.escape(it) }

    fun decode(text: String?): List<String> = text?.split("\n")?.filter { it.isNotBlank() }?.map { GameKey.unescape(it) }?.distinct().orEmpty()
}
