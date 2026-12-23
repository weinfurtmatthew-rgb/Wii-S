package app.wiis.launcher

import android.content.SharedPreferences
import androidx.core.content.edit
import app.wiis.emulator.Game
import kotlinx.serialization.json.Json

/**
 * The game being played, kept in its own prefs (`wiis_session`, left out of backups) so that play
 * time isn't lost when the launcher is killed during a game: the next start restores it and the
 * first time Home is in front it is closed (see HomeViewModel.closeSession).
 */
class SessionStore(private val prefs: SharedPreferences) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The stored session (marked [Session.recovered]), or null if there is none or it can't be read. */
    fun load(): Session? = runCatching {
        val game = prefs.getString(KEY_GAME, null) ?: return null
        Session(
            game = json.decodeFromString(Game.serializer(), game),
            emulatorName = prefs.getString(KEY_EMULATOR, null) ?: "",
            usesBothScreens = prefs.getBoolean(KEY_BOTH, false),
            startedAtMillis = prefs.getLong(KEY_START, 0L).also { require(it > 0L) },
            recovered = true,
        )
    }.getOrNull()

    fun save(s: Session) {
        runCatching {
            prefs.edit {
                putString(KEY_GAME, json.encodeToString(Game.serializer(), s.game))
                putString(KEY_EMULATOR, s.emulatorName)
                putBoolean(KEY_BOTH, s.usesBothScreens)
                putLong(KEY_START, s.startedAtMillis)
            }
        }
    }

    fun clear() {
        runCatching { prefs.edit { clear() } }
    }

    private companion object {
        const val KEY_GAME = "game"
        const val KEY_EMULATOR = "emulator"
        const val KEY_BOTH = "both"
        const val KEY_START = "start"
    }
}
