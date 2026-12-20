package app.wiis.launcher.ui

import android.graphics.Bitmap
import androidx.compose.runtime.staticCompositionLocalOf
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.system.AppEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Where screens get pictures: box art and app icons. The app reads the art repository and the
 * package manager; screenshot tests and previews pass their own.
 */
interface ImageSource {
    /** Emits a game's stable key (see Game.stableKey) whenever its art arrives after the tile was drawn. */
    val artUpdates: Flow<String>

    /** Box art at roughly [sizePx] on its longest side, or null if there is none yet. */
    suspend fun art(game: Game, sizePx: Int): Bitmap?

    suspend fun icon(app: AppEntry): Bitmap?

    /** A small image from the web (RetroAchievements badges and icons). */
    suspend fun remote(url: String, sizePx: Int): Bitmap? = null

    object None : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
    }
}

class GraphImageSource(private val graph: AppGraph) : ImageSource {
    override val artUpdates: Flow<String> get() = graph.art.updates
    // Box art turned off in Settings hides the art already fetched too.
    override suspend fun art(game: Game, sizePx: Int): Bitmap? = if (!graph.artEnabled) null else graph.art.load(game, sizePx)
    override suspend fun icon(app: AppEntry): Bitmap? = graph.apps.icon(app)
    override suspend fun remote(url: String, sizePx: Int): Bitmap? = graph.remoteImages.load(url, sizePx)
}

val LocalImageSource = staticCompositionLocalOf<ImageSource> { ImageSource.None }
