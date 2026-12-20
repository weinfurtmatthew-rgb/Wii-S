package app.wiis.launcher.launch

import android.graphics.Bitmap
import app.wiis.designsystem.launch.LaunchLayout
import app.wiis.designsystem.launch.TileRect
import java.util.concurrent.ConcurrentHashMap

/**
 * What the launch sequence takes from Home: where each game tile is on screen, and the picture of the one that is focused (kept ready so
 * that A starts the sequence at once). Only the focused tile's picture is kept, and none is taken when the launch animation is Off.
 */
class LaunchPictures {
    /** A tile face on screen. The functions read the tile's place at the moment they are asked, so a tile still growing is measured as it looks. */
    class Face(
        /** The face's bounds in its window, in px, as drawn now (focus growth and lift included); null when it is not placed. */
        val bounds: () -> FloatArray?,
        /** The face's laid-out width in px (without focus growth). */
        val layoutWidth: () -> Int,
        /** The window's size in px. */
        val container: () -> IntArray,
        val radiusDp: Float,
        val density: Float,
        val dark: Boolean,
    )

    /** The focused tile's picture: its face (premultiplied ARGB) and the game's box art, either may be missing. */
    class Picture(val key: String, val card: Bitmap?, val art: Bitmap?)

    /** Where the sequence starts from. */
    class Start(val rect: TileRect, val radiusWorldDp: Float, val dark: Boolean)

    private val faces = ConcurrentHashMap<String, Face>()

    @Volatile var picture: Picture? = null
        private set

    /** Whether pictures are wanted at all (the launch animation is not Off and the renderer works). Set by the graph. */
    @Volatile var wanted: () -> Boolean = { false }

    /** The last tile look seen, for a launch that has no tile (the bottom screen's Play button). */
    @Volatile var dark: Boolean = false

    fun register(key: String, face: Face) { faces[key] = face }
    fun unregister(key: String, face: Face) { faces.remove(key, face) }

    /** Keeps [p] as the focused tile's picture; the one before is dropped. */
    fun put(p: Picture) { picture = p }

    /** The picture for [key], or null when it is not the focused tile's. */
    fun pictureFor(key: String): Picture? = picture?.takeIf { it.key == key }

    /** Drops every picture (the sequence is over, or the animation was turned off). */
    fun clear() { picture = null }

    fun hasFace(key: String): Boolean = faces.containsKey(key)

    /** The tile for [key] in world dp, or null when it is not on screen. */
    fun start(key: String): Start? {
        val f = faces[key] ?: return null
        val b = runCatching { f.bounds() }.getOrNull() ?: return null
        val c = f.container()
        if (c[0] <= 0 || c[1] <= 0 || b[2] - b[0] <= 1f || b[3] - b[1] <= 1f) return null
        val sx = LaunchLayout.TOP_W / c[0]
        val sy = LaunchLayout.TOP_H / c[1]
        val grow = f.layoutWidth().let { if (it > 0) (b[2] - b[0]) / it else 1f }
        return Start(
            TileRect(b[0] * sx, b[1] * sy, (b[2] - b[0]) * sx, (b[3] - b[1]) * sy),
            f.radiusDp * f.density * grow * sx.toFloat(),
            f.dark,
        )
    }
}
