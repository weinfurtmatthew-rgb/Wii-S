package app.wiis.launcher.launch

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.core.graphics.scale
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalWindowInfo
import app.wiis.designsystem.LocalWiis
import app.wiis.emulator.Game
import app.wiis.launcher.ui.LocalImageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext

/** Where the sequence reads tile places and pictures; provided by Home. Null (no sequence, as in a preview): the modifiers do nothing. */
internal val LocalLaunchPictures = staticCompositionLocalOf<LaunchPictures?> { null }

/** The app's graph, for the 3D layer; provided by [app.wiis.launcher.ui.WiisRoot]. Null in a preview or a test of one screen: the layer is not composed. */
internal val LocalLaunchGraph = staticCompositionLocalOf<app.wiis.launcher.AppGraph?> { null }

/** The key of the game whose tile the sequence has taken over (the 3D card stands in for it); null: none. */
internal val LocalLaunchHidden = compositionLocalOf<String?> { null }

/** The longest side of a picture kept for the card or the label, in px. */
internal const val LAUNCH_PICTURE_MAX_PX = 512

/**
 * On the face of a game tile: tells the launch sequence where the face is on screen (read at the moment of A, so a tile that is
 * still growing is measured as it looks), and, while the tile is [focused], keeps a picture of it ready: the card the sequence starts
 * from. Nothing is recorded for an unfocused tile or when the animation is Off.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun Modifier.launchFace(game: Game, focused: Boolean, radiusDp: Int): Modifier {
    val pictures = LocalLaunchPictures.current ?: return this
    val key = game.stableKey
    val density = LocalDensity.current.density
    val window = LocalWindowInfo.current
    val style = LocalWiis.current
    val dark = style.background.luminance() < 0.5f
    val coords = remember(key) { arrayOfNulls<LayoutCoordinates>(1) }
    val face = remember(key, radiusDp, density, dark, focused) {
        LaunchPictures.Face(
            bounds = {
                val c = coords[0]
                if (c == null || !c.isAttached) null else c.boundsInWindow().let { floatArrayOf(it.left, it.top, it.right, it.bottom) }
            },
            layoutWidth = { coords[0]?.takeIf { it.isAttached }?.size?.width ?: 0 },
            container = { window.containerSize.let { intArrayOf(it.width, it.height) } },
            radiusDp = radiusDp.toFloat(), density = density, dark = dark, focused = focused,
        )
    }
    DisposableEffect(pictures, key, face) { pictures.register(key, face); onDispose { pictures.unregister(key, face) } }
    val placed = Modifier.onGloballyPositioned { coords[0] = it }
    if (!focused) return this.then(placed)

    // Written after the composition, not during it.
    SideEffect { pictures.dark = dark }
    val graphicsContext = LocalGraphicsContext.current
    val layer = remember(key, graphicsContext) { graphicsContext.createGraphicsLayer() }
    DisposableEffect(layer) { onDispose { graphicsContext.releaseGraphicsLayer(layer) } }
    val images = LocalImageSource.current
    val epoch by pictures.epoch.collectAsState()
    LaunchedEffect(key, images, pictures, layer, epoch) {
        if (!pictures.wanted()) return@LaunchedEffect
        suspend fun take() {
            val card = try {
                if (layer.size.width <= 0 || layer.size.height <= 0) null else layer.toImageBitmap().asAndroidBitmap()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            val art = runCatching { images.art(game, LAUNCH_PICTURE_MAX_PX) }.getOrNull()
            val (c, a) = withContext(Dispatchers.Default) { launchBitmap(card) to launchBitmap(art) }
            if (c != null || a != null) pictures.put(LaunchPictures.Picture(key, c, a))
        }
        delay(PICTURE_DELAY_MS)
        take()
        // Art that arrives after the tile was drawn: the picture is taken again.
        images.artUpdates.filter { it == key }.debounce(150).collect { take() }
    }
    return this.then(placed).drawWithContent {
        if (pictures.wanted()) {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        } else {
            drawContent()
        }
    }
}

private const val PICTURE_DELAY_MS = 100L

/** [src] as a software ARGB bitmap of at most [LAUNCH_PICTURE_MAX_PX] on its longest side (a hardware bitmap cannot be uploaded to GL); null when it cannot be had. */
internal fun launchBitmap(src: Bitmap?): Bitmap? {
    if (src == null || src.isRecycled || src.width <= 0 || src.height <= 0) return null
    return try {
        val longest = maxOf(src.width, src.height)
        val scale = if (longest > LAUNCH_PICTURE_MAX_PX) LAUNCH_PICTURE_MAX_PX.toFloat() / longest else 1f
        val w = maxOf(1, (src.width * scale).toInt())
        val h = maxOf(1, (src.height * scale).toInt())
        val soft = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
        if (soft == null) null
        else if (w == soft.width && h == soft.height && soft.config == Bitmap.Config.ARGB_8888) soft
        else soft.scale(w, h, true).copy(Bitmap.Config.ARGB_8888, false).also { if (soft !== src) soft.recycle() }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}
